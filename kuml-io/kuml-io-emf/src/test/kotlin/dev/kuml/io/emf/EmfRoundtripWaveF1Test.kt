package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlParameter
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.eclipse.uml2.uml.UMLFactory
import org.eclipse.uml2.uml.UMLPackage
import java.io.File

/** Wave F1: packages, interface generalizations, id-based type references and class subtypes survive the EMF/XMI trip. */
class EmfRoundtripWaveF1Test :
    FunSpec({

        beforeSpec { EmfBootstrap.init() }

        fun model(vararg elements: KumlElement): KumlModel =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun viaEmf(m: KumlModel): KumlDiagram = EmfToUmlConverter().convert(UmlToEmfConverter().convert(m)).root as KumlDiagram

        fun viaXmi(m: KumlModel): KumlDiagram {
            val file = File.createTempFile("f1-", ".xmi")
            try {
                XmiExporter().export(model = m, outputFile = file)
                return XmiImporter().import(file).root as KumlDiagram
            } finally {
                file.delete()
            }
        }

        fun tree(
            e: KumlElement,
            withIds: Boolean,
            depth: Int = 0,
        ): List<String> {
            fun label(
                kind: String,
                id: String,
                name: String,
            ) = "${"  ".repeat(depth)}$kind ${if (withIds) "$id:" else ""}$name"
            return when (e) {
                is UmlPackage ->
                    listOf(label("pkg", e.id, e.name)) + e.members.flatMap { tree(it as KumlElement, withIds, depth + 1) }
                is UmlClass -> listOf(label("class", e.id, e.name))
                is UmlInterface -> listOf(label("iface", e.id, e.name))
                else -> emptyList()
            }
        }

        val pkgModel =
            model(
                UmlPackage(
                    id = "p-billing",
                    name = "billing",
                    members = listOf(UmlClass(id = "Invoice", name = "Invoice"), UmlInterface(id = "Payable", name = "Payable")),
                ),
                UmlPackage(
                    id = "p-core",
                    name = "core",
                    members =
                        listOf(
                            UmlPackage(id = "p-core-util", name = "util", members = listOf(UmlClass(id = "Helper", name = "Helper"))),
                            UmlPackage(id = "p-empty", name = "empty"),
                        ),
                ),
                UmlGeneralization(id = "g1", specificId = "Invoice", generalId = "Helper"),
            )
        val expectedTree =
            listOf(
                "pkg p-billing:billing",
                "  class Invoice:Invoice",
                "  iface Payable:Payable",
                "pkg p-core:core",
                "  pkg p-core-util:util",
                "    class Helper:Helper",
                "  pkg p-empty:empty",
            )
        val expectedNames = expectedTree.map { it.replace(Regex("[\\w-]+:"), "") }

        test("packages are preserved (EMF)") {
            val d = viaEmf(pkgModel)
            d.elements.filter { it is UmlPackage || it is UmlClass || it is UmlInterface }.flatMap { tree(it, withIds = false) } shouldBe
                expectedNames
            val gens = d.elements.filterIsInstance<UmlGeneralization>()
            gens shouldHaveSize 1
            gens[0].specificId shouldBe "Invoice"
            gens[0].generalId shouldBe "Helper"
        }

        test("packages are preserved (XMI)") {
            val d = viaXmi(pkgModel)
            d.elements.filter { it is UmlPackage || it is UmlClass || it is UmlInterface }.flatMap { tree(it, withIds = true) } shouldBe
                expectedTree
            d.elements.filterIsInstance<UmlGeneralization>().single().let {
                it.specificId shouldBe "Invoice"
                it.generalId shouldBe "Helper"
            }
        }

        test("interface generalization survives") {
            val m =
                model(
                    UmlInterface(id = "Base", name = "Base"),
                    UmlInterface(id = "Child", name = "Child"),
                    UmlGeneralization(id = "g", specificId = "Child", generalId = "Base"),
                )
            listOf(viaEmf(m), viaXmi(m)).forEach { d ->
                val gens = d.elements.filterIsInstance<UmlGeneralization>()
                gens shouldHaveSize 1
                gens[0].specificId shouldBe "Child"
                gens[0].generalId shouldBe "Base"
                d.elements.filterIsInstance<UmlClass>() shouldHaveSize 0
            }
        }

        test("same-named classes in different packages keep their identity") {
            val m =
                model(
                    UmlPackage(id = "pa", name = "a", members = listOf(UmlClass(id = "a-item", name = "Item"))),
                    UmlPackage(
                        id = "pb",
                        name = "b",
                        members =
                            listOf(
                                UmlClass(id = "b-item", name = "Item"),
                                UmlClass(
                                    id = "b-sub",
                                    name = "Sub",
                                    attributes =
                                        listOf(
                                            UmlProperty(
                                                id = "attr",
                                                name = "attr",
                                                type = UmlTypeRef(name = "Item", referencedId = "b-item"),
                                            ),
                                        ),
                                    operations =
                                        listOf(
                                            UmlOperation(
                                                id = "op",
                                                name = "op",
                                                returnType = UmlTypeRef(name = "Item", referencedId = "b-item"),
                                                parameters =
                                                    listOf(
                                                        UmlParameter(
                                                            id = "par",
                                                            name = "par",
                                                            type = UmlTypeRef(name = "Item", referencedId = "b-item"),
                                                        ),
                                                    ),
                                            ),
                                        ),
                                ),
                            ),
                    ),
                    UmlGeneralization(id = "g", specificId = "b-sub", generalId = "b-item"),
                )
            listOf(viaXmi(m)).forEach { d ->
                val gen = d.elements.filterIsInstance<UmlGeneralization>().single()
                gen.specificId shouldBe "b-sub"
                gen.generalId shouldBe "b-item"
                val pb = d.elements.filterIsInstance<UmlPackage>().single { it.name == "b" }
                val sub = pb.members.filterIsInstance<UmlClass>().single { it.name == "Sub" }
                sub.attributes
                    .single()
                    .type.referencedId shouldBe "b-item"
                sub.operations
                    .single()
                    .returnType
                    ?.referencedId shouldBe "b-item"
                sub.operations
                    .single()
                    .parameters
                    .single()
                    .type.referencedId shouldBe "b-item"
                d.elements
                    .filterIsInstance<UmlPackage>()
                    .single { it.name == "a" }
                    .members
                    .single()
                    .id shouldBe "a-item"
            }
        }

        test("class subtypes are not imported as phantom classes") {
            val factory = UMLFactory.eINSTANCE
            val emf = factory.createModel().also { it.name = "m" }
            emf.createOwnedClass("RealAbstract", true)
            emf.createPackagedElement("Comp", UMLPackage.Literals.COMPONENT)
            emf.createPackagedElement("Sm", UMLPackage.Literals.STATE_MACHINE)
            emf.createPackagedElement("N", UMLPackage.Literals.NODE)
            val d = EmfToUmlConverter().convert(emf).root as KumlDiagram
            val classes = d.elements.filterIsInstance<UmlClass>()
            classes.map { it.name } shouldBe listOf("RealAbstract")
            classes.single().isAbstract shouldBe true
        }

        test("abstract class keeps its CLASS subtype on export") {
            val emf = UmlToEmfConverter().convert(model(UmlClass(id = "A", name = "A", isAbstract = true)))
            val c = emf.packagedElements.single()
            c.eClass() shouldBe UMLPackage.Literals.CLASS
            (c as org.eclipse.uml2.uml.Class).isAbstract shouldBe true
            c shouldNotBe null
        }
    })
