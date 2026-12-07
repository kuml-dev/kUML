package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.AggregationKind
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

class XmiImportIdentityTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun model(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun xmiOf(model: KumlModel): String {
            val converter = UmlToEmfConverter()
            val emf = converter.convert(model)
            return XmiWriter().let { w ->
                val f =
                    kotlin.io.path
                        .createTempFile("kuml-ident-", ".xmi")
                        .toFile()
                        .also { it.deleteOnExit() }
                w.write(emfModel = emf, outputFile = f, xmiIds = converter.xmiIds)
                f.readText()
            }
        }

        fun roundtrip(model: KumlModel): List<KumlElement> {
            val back = EmfToUmlConverter().convert(XmiReader().readFromString(xmiOf(model)))
            return (back.root as KumlDiagram).elements
        }

        test("same-named classes keep distinct ids and generalizations target their own superclass") {
            val elements =
                roundtrip(
                    model(
                        UmlClass(id = "a.Shape", name = "Shape"),
                        UmlClass(id = "b.Shape", name = "Shape"),
                        UmlClass(id = "a.P", name = "P"),
                        UmlClass(id = "b.P", name = "P"),
                        UmlGeneralization(id = "g1", specificId = "a.P", generalId = "a.Shape"),
                        UmlGeneralization(id = "g2", specificId = "b.P", generalId = "b.Shape"),
                    ),
                )
            val classes = elements.filterIsInstance<UmlClass>()
            classes.map { it.id } shouldContainExactlyInAnyOrder listOf("a.Shape", "b.Shape", "a.P", "b.P")
            elements.filterIsInstance<UmlGeneralization>().map { it.specificId to it.generalId } shouldContainExactlyInAnyOrder
                listOf("a.P" to "a.Shape", "b.P" to "b.Shape")
        }

        test("unnamed classes stay separate elements with non-empty ids") {
            val elements =
                roundtrip(
                    model(
                        UmlClass(id = "u1", name = ""),
                        UmlClass(id = "u2", name = ""),
                        UmlGeneralization(id = "g", specificId = "u1", generalId = "u2"),
                    ),
                )
            elements.filterIsInstance<UmlClass>() shouldHaveSize 2
            val gen = elements.filterIsInstance<UmlGeneralization>().single()
            (gen.specificId == gen.generalId) shouldBe false
            gen.specificId shouldBe "u1"
            gen.generalId shouldBe "u2"
        }

        test("special characters in kUML ids survive the round trip") {
            val ids = listOf("s1", "x::y", "a b", "<&>", "q\"r")
            val elements = roundtrip(model(*ids.map { UmlClass(id = it, name = "N") }.toTypedArray()))
            elements.filterIsInstance<UmlClass>().map { it.id } shouldContainExactlyInAnyOrder ids
        }

        test("foreign XMI without xmi:id uses names, duplicate names get a counter") {
            val xmi =
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <xmi:XMI xmi:version="2.1" xmlns:xmi="http://schema.omg.org/spec/XMI/2.1" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML">
                  <uml:Model name="m">
                    <packagedElement xsi:type="uml:Class" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="A"/>
                    <packagedElement xsi:type="uml:Class" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="A"/>
                    <packagedElement xsi:type="uml:Class" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" name="B"/>
                  </uml:Model>
                </xmi:XMI>
                """.trimIndent()
            val ids =
                (EmfToUmlConverter().convert(XmiReader().readFromString(xmi)).root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlClass>()
                    .map { it.id }
            ids shouldContainExactlyInAnyOrder listOf("A", "A#1", "B")
        }

        test("associations survive: no assoc:: name, two between the same classes, ends intact") {
            fun end(
                type: String,
                role: String,
                mult: Multiplicity,
            ) = UmlAssociationEnd(typeId = type, role = role, multiplicity = mult)
            val source =
                model(
                    UmlClass(id = "p1", name = "P"),
                    UmlClass(id = "s1", name = "S"),
                    UmlAssociation(
                        id = "p1-->s1",
                        ends =
                            listOf(
                                end("p1", "owner", Multiplicity(lower = 1, upper = 1)),
                                end("s1", "items", Multiplicity(lower = 0, upper = null)),
                            ),
                        aggregation = AggregationKind.COMPOSITE,
                    ),
                    UmlAssociation(
                        id = "second",
                        name = "second",
                        ends =
                            listOf(
                                end("p1", "a", Multiplicity(lower = 0, upper = 1)),
                                end("s1", "b", Multiplicity(lower = 0, upper = 1)),
                            ),
                    ),
                )
            val xmi = xmiOf(source)
            xmi shouldNotContain "assoc::"
            val assocs = roundtrip(source).filterIsInstance<UmlAssociation>()
            assocs.map { it.id } shouldContainExactlyInAnyOrder listOf("p1-->s1", "second")
            val first = assocs.single { it.id == "p1-->s1" }
            first.aggregation shouldBe AggregationKind.COMPOSITE
            first.ends.map { it.typeId } shouldBe listOf("p1", "s1")
            first.ends.map { it.role } shouldBe listOf("owner", "items")
            first.ends[1].multiplicity shouldBe Multiplicity(lower = 0, upper = null)
        }

        test("legacy export with assoc:: name still yields the association through ownedEnds") {
            val xmi =
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <xmi:XMI xmi:version="2.1" xmlns:xmi="http://schema.omg.org/spec/XMI/2.1" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:uml="http://www.eclipse.org/uml2/5.0.0/UML">
                  <uml:Model name="m">
                    <packagedElement xsi:type="uml:Class" name="A"/>
                    <packagedElement xsi:type="uml:Class" name="B"/>
                    <packagedElement xsi:type="uml:Association" name="assoc::A--&gt;B" memberEnd="//assoc::A--%3EB/@ownedEnd.0 //assoc::A--%3EB/@ownedEnd.1">
                      <ownedEnd name="a" type="//A"/>
                      <ownedEnd name="b" type="//B"/>
                    </packagedElement>
                  </uml:Model>
                </xmi:XMI>
                """.trimIndent()
            val assocs =
                (EmfToUmlConverter().convert(XmiReader().readFromString(xmi)).root as KumlDiagram)
                    .elements
                    .filterIsInstance<UmlAssociation>()
            assocs shouldHaveSize 1
            assocs.single().ends.map { it.typeId } shouldBe listOf("A", "B")
        }

        test("template parameters are imported as parameters, not as classes") {
            val source =
                model(
                    UmlClass(
                        id = "Box",
                        name = "Box",
                        templateParameters = listOf(UmlTemplateParameter(name = "T"), UmlTemplateParameter(name = "k")),
                    ),
                    UmlClass(id = "Item", name = "Item"),
                    UmlClass(id = "ItemBox", name = "ItemBox"),
                    UmlTemplateBinding(
                        id = "b",
                        boundId = "ItemBox",
                        templateId = "Box",
                        substitutions = listOf(UmlTemplateSubstitution(formal = "T", actual = "Item")),
                    ),
                )
            val elements = roundtrip(source)
            elements.filterIsInstance<UmlClass>().map { it.id } shouldContainExactlyInAnyOrder listOf("Box", "Item", "ItemBox")
            elements
                .filterIsInstance<UmlClass>()
                .single { it.id == "Box" }
                .templateParameters
                .map { it.name } shouldBe listOf("T", "k")
            val binding = elements.filterIsInstance<UmlTemplateBinding>().single()
            binding.boundId shouldBe "ItemBox"
            binding.templateId shouldBe "Box"
            binding.substitutions shouldBe listOf(UmlTemplateSubstitution(formal = "T", actual = "Item"))
        }

        test("isDerived survives the round trip") {
            val elements =
                roundtrip(
                    model(
                        UmlClass(
                            id = "C",
                            name = "C",
                            attributes = listOf(UmlProperty(id = "C.x", name = "x", type = UmlTypeRef(name = "Int"), isDerived = true)),
                        ),
                    ),
                )
            elements
                .filterIsInstance<UmlClass>()
                .single()
                .attributes
                .single()
                .isDerived shouldBe true
        }
    })
