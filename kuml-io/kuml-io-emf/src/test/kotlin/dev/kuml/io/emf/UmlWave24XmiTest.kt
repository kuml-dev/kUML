package dev.kuml.io.emf

import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlModel
import dev.kuml.core.model.ModelLevel
import dev.kuml.core.model.ModelingLanguage
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTemplateParameterKind
import dev.kuml.uml.UmlTemplateSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.eclipse.uml2.uml.Classifier
import org.eclipse.uml2.uml.NamedElement
import org.eclipse.uml2.uml.Operation
import org.eclipse.uml2.uml.RedefinableTemplateSignature
import java.io.File

/** UML conformance wave 24 (UML-0040, UML-0049): template signatures of interfaces, enumerations and operations in XMI. */
class UmlWave24XmiTest :
    FunSpec(body = {
        beforeSpec { EmfBootstrap.init() }

        fun modelOf(vararg elements: KumlElement) =
            KumlModel(
                root = KumlDiagram(id = "d", name = "d", type = DiagramType.CLASS, elements = elements.toList()),
                language = ModelingLanguage.UML,
                level = ModelLevel.PIM,
                name = "m",
            )

        fun roundTrip(model: KumlModel): Pair<String, List<KumlElement>> {
            val file = File.createTempFile("kuml-wave24-", ".xmi")
            file.deleteOnExit()
            XmiExporter().export(model = model, outputFile = file)
            return file.readText() to (XmiImporter().import(file).root as KumlDiagram).elements
        }

        val operationParameters =
            listOf(
                UmlTemplateParameter(name = "U"),
                UmlTemplateParameter(name = "own", kind = UmlTemplateParameterKind.OPERATION),
                UmlTemplateParameter(name = "ref", kind = UmlTemplateParameterKind.OPERATION, parameteredElementId = "Util.other"),
            )

        test("interface, enumeration and class signatures round trip") {
            val (xml, back) =
                roundTrip(
                    modelOf(
                        UmlInterface(
                            id = "Repo",
                            name = "Repo",
                            templateParameters = listOf(UmlTemplateParameter(name = "T", default = "Repo")),
                        ),
                        UmlEnumeration(id = "Level", name = "Level", templateParameters = listOf(UmlTemplateParameter(name = "N"))),
                        UmlClass(id = "Box", name = "Box", templateParameters = listOf(UmlTemplateParameter(name = "E"))),
                    ),
                )
            xml shouldContain "uml:RedefinableTemplateSignature"
            back
                .filterIsInstance<UmlInterface>()
                .single()
                .templateParameters
                .map { it.name to it.default } shouldBe listOf("T" to "Repo")
            back
                .filterIsInstance<UmlEnumeration>()
                .single()
                .templateParameters
                .map { it.name } shouldBe listOf("N")
            back
                .filterIsInstance<UmlClass>()
                .single()
                .templateParameters
                .map { it.name } shouldBe listOf("E")
        }

        test("an operation owns a plain TemplateSignature with owned and referenced operation parameters") {
            val util =
                UmlClass(
                    id = "Util",
                    name = "Util",
                    operations =
                        listOf(
                            UmlOperation(id = "Util.max", name = "max", templateParameters = operationParameters),
                            UmlOperation(id = "Util.other", name = "other"),
                        ),
                )
            val (xml, back) = roundTrip(modelOf(util))
            xml shouldContain "uml:OperationTemplateParameter"
            xml shouldContain "<ownedTemplateSignature"
            xml shouldNotContain "RedefinableTemplateSignature"
            val max =
                back
                    .filterIsInstance<UmlClass>()
                    .single()
                    .operations
                    .first { it.name == "max" }
            max.templateParameters.map { Triple(it.name, it.kind, it.parameteredElementId) } shouldBe
                listOf(
                    Triple("U", UmlTemplateParameterKind.CLASSIFIER, null),
                    Triple("own", UmlTemplateParameterKind.OPERATION, null),
                    // A referencing parameter has no name of its own in UML: it takes the name of the operation it stands for.
                    Triple("other", UmlTemplateParameterKind.OPERATION, "Util.other"),
                )
            // The operation owned by a parameter is no operation of the class.
            back
                .filterIsInstance<UmlClass>()
                .single()
                .operations
                .map { it.name } shouldBe listOf("max", "other")
        }

        test("the signature of an operation is no RedefinableTemplateSignature, and its classifier parameter is a type of the operation") {
            val model =
                modelOf(
                    UmlClass(
                        id = "Util",
                        name = "Util",
                        operations =
                            listOf(
                                UmlOperation(
                                    id = "Util.id",
                                    name = "id",
                                    parameters =
                                        listOf(
                                            dev.kuml.uml.UmlParameter(id = "p", name = "x", type = UmlTypeRef(name = "T")),
                                        ),
                                    templateParameters = listOf(UmlTemplateParameter(name = "T")),
                                ),
                            ),
                    ),
                )
            val emf = UmlToEmfConverter().convert(model)
            val op = (emf.ownedTypes.single() as org.eclipse.uml2.uml.Class).ownedOperations.single()
            val signature = op.ownedTemplateSignature
            (signature is RedefinableTemplateSignature) shouldBe false
            val parameter = signature.ownedParameters.single().parameteredElement as NamedElement
            op.ownedParameters.single { it.name == "x" }.type shouldBe parameter
            emf.ownedTypes.size shouldBe 1
        }

        test("a parameter of the operation hides a parameter of its class of the same name") {
            val model =
                modelOf(
                    UmlClass(
                        id = "Util",
                        name = "Util",
                        templateParameters = listOf(UmlTemplateParameter(name = "T")),
                        operations =
                            listOf(
                                UmlOperation(
                                    id = "Util.id",
                                    name = "id",
                                    returnType = UmlTypeRef(name = "T"),
                                    templateParameters = listOf(UmlTemplateParameter(name = "T")),
                                ),
                            ),
                        attributes = listOf(UmlProperty(id = "Util.a", name = "a", type = UmlTypeRef(name = "T"))),
                    ),
                )
            val cls = UmlToEmfConverter().convert(model).ownedTypes.single() as org.eclipse.uml2.uml.Class
            val classT =
                cls.ownedTemplateSignature.ownedParameters
                    .single()
                    .parameteredElement
            val opT =
                cls.ownedOperations
                    .single()
                    .ownedTemplateSignature.ownedParameters
                    .single()
                    .parameteredElement
            cls.ownedOperations
                .single()
                .returnResult.type shouldBe opT
            cls.ownedAttributes.single().type shouldBe classT
        }

        test("a binding to an interface template exports and imports its substitutions") {
            val (_, back) =
                roundTrip(
                    modelOf(
                        UmlInterface(id = "Repo", name = "Repo", templateParameters = listOf(UmlTemplateParameter(name = "T"))),
                        UmlInterface(id = "UserRepo", name = "UserRepo"),
                        UmlClass(id = "User", name = "User"),
                        UmlTemplateBinding(
                            id = "b",
                            boundId = "UserRepo",
                            templateId = "Repo",
                            substitutions = listOf(UmlTemplateSubstitution(formal = "T", actual = "User")),
                        ),
                    ),
                )
            val binding = back.filterIsInstance<UmlTemplateBinding>().single()
            (binding.boundId to binding.templateId) shouldBe ("UserRepo" to "Repo")
            binding.substitutions shouldBe listOf(UmlTemplateSubstitution(formal = "T", actual = "User"))
        }

        test("an unresolvable parametered operation is left out with a warning, the export still succeeds") {
            val converter = UmlToEmfConverter()
            val emf =
                converter.convert(
                    modelOf(
                        UmlClass(
                            id = "Util",
                            name = "Util",
                            operations =
                                listOf(
                                    UmlOperation(
                                        id = "Util.m",
                                        name = "m",
                                        templateParameters =
                                            listOf(
                                                UmlTemplateParameter(
                                                    name = "f",
                                                    kind = UmlTemplateParameterKind.OPERATION,
                                                    parameteredElementId = "nowhere",
                                                ),
                                            ),
                                    ),
                                ),
                        ),
                    ),
                )
            val operation: Operation = (emf.ownedTypes.single() as org.eclipse.uml2.uml.Class).ownedOperations.single()
            operation.ownedTemplateSignature.ownedParameters
                .single()
                .parameteredElement shouldBe null
            converter.warnings.any { it.contains("nowhere") } shouldBe true
            (emf.ownedTypes.single() is Classifier) shouldBe true
        }
    })
