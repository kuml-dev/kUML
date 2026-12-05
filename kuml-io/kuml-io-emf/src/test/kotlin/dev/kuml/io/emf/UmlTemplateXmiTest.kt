package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateSubstitution
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl
import org.eclipse.emf.ecore.xmi.impl.XMIResourceFactoryImpl
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.UMLPackage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.eclipse.uml2.uml.Class as EmfClass
import org.eclipse.uml2.uml.Model as EmfModel

class UmlTemplateXmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun substitution(
            formal: String,
            actual: String,
        ) = UmlTemplateSubstitution(formal = formal, actual = actual)

        val model =
            KumlModel(
                root =
                    KumlDiagram(
                        id = "d",
                        name = "d",
                        type = DiagramType.CLASS,
                        elements =
                            listOf(
                                UmlClass(
                                    id = "Box",
                                    name = "Box",
                                    templateParameters = listOf(UmlTemplateParameter(name = "E"), UmlTemplateParameter(name = "K")),
                                ),
                                UmlClass(id = "Item", name = "Item"),
                                UmlClass(id = "ItemBox", name = "ItemBox"),
                                UmlTemplateBinding(
                                    id = "b",
                                    boundId = "ItemBox",
                                    templateId = "Box",
                                    substitutions =
                                        listOf(substitution("E", "Item"), substitution("K", "Nowhere"), substitution("X", "Item")),
                                ),
                            ),
                    ),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun check(emf: EmfModel) {
            emf.ownedTypes.map { it.name } shouldBe listOf("Box", "Item", "ItemBox")
            val classes = emf.ownedTypes.filterIsInstance<EmfClass>().associateBy { it.name }
            val signature = classes.getValue("Box").ownedTemplateSignature.shouldNotBeNull()
            signature.ownedParameters.map { (it.parameteredElement as NamedElement).name } shouldBe listOf("E", "K")
            val binding = classes.getValue("ItemBox").templateBindings.single()
            binding.signature shouldBe signature
            val only = binding.parameterSubstitutions.single()
            only.formal shouldBe signature.ownedParameters.first()
            (only.actual as NamedElement).name shouldBe "Item"
        }

        test("signature, parameter names and resolvable substitutions are exported") {
            check(UmlToEmfConverter().convert(model))
        }

        test("the export survives saving and loading as XML") {
            fun resourceSet() =
                ResourceSetImpl().also {
                    it.packageRegistry[UMLPackage.eNS_URI] = UMLPackage.eINSTANCE
                    it.resourceFactoryRegistry.extensionToFactoryMap["uml"] = XMIResourceFactoryImpl()
                }
            val out = ByteArrayOutputStream()
            val resource = resourceSet().createResource(URI.createURI("m.uml"))
            resource.contents.add(UmlToEmfConverter().convert(model))
            resource.save(out, null)
            val loaded = resourceSet().createResource(URI.createURI("m.uml"))
            loaded.load(ByteArrayInputStream(out.toByteArray()), null)
            check(loaded.contents.single() as EmfModel)
        }
    })
