package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import dev.kuml.uml.constraint.ClassifierChecks
import dev.kuml.uml.constraint.GeneralizationSetChecks
import dev.kuml.uml.constraint.UmlFindingCodes
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** UML-0043/0048/0050/0052/0057: new flags, their display form, JSON form and validation rules. */
class MetamodelFlagsTest :
    FunSpec(body = {
        val int = UmlTypeRef(name = "Int")
        val json =
            Json {
                serializersModule = UmlSerializersModule
                classDiscriminator = "@type"
            }

        fun property(
            name: String = "p",
            vararg flags: Pair<String, Any>,
        ): UmlProperty {
            val f = flags.toMap()
            return UmlProperty(
                id = name,
                name = name,
                type = int,
                isReadOnly = f["readOnly"] == true,
                isDerived = f["derived"] == true,
                isDerivedUnion = f["union"] == true,
                isID = f["id"] == true,
                isOrdered = f["ordered"] == true,
                isUnique = f["unique"] != false,
                subsettedProperties = (f["subsets"] as? List<*>)?.map { it.toString() } ?: emptyList(),
                redefinedProperty = f["redefines"] as? String,
            )
        }

        fun parameter(
            name: String = "a",
            direction: ParameterDirection = ParameterDirection.IN,
            effect: ParameterEffectKind? = null,
            isException: Boolean = false,
            isStream: Boolean = false,
            isOrdered: Boolean = false,
            isUnique: Boolean = true,
            multiplicity: Multiplicity = Multiplicity(),
            defaultValue: String? = null,
        ) = UmlParameter(
            id = name,
            name = name,
            type = int,
            direction = direction,
            effect = effect,
            isException = isException,
            isStream = isStream,
            isOrdered = isOrdered,
            isUnique = isUnique,
            multiplicity = multiplicity,
            defaultValue = defaultValue,
        )

        // ── display ───────────────────────────────────────────────────────────

        test("property modifiers appear in the fixed order") {
            property("a", "union" to true).displayLine(showVisibility = false) shouldBe "a: Int {union}"
            property("a", "subsets" to listOf("x", "y")).displayLine(showVisibility = false) shouldBe "a: Int {subsets x, subsets y}"
            property("a", "id" to true).displayLine(showVisibility = false) shouldBe "a: Int {id}"
            property("a", "ordered" to true, "unique" to false).displayLine(showVisibility = false) shouldBe "a: Int {ordered, nonunique}"
            property(
                "a",
                "readOnly" to true,
                "union" to true,
                "subsets" to listOf("x"),
                "redefines" to "r",
                "ordered" to true,
                "unique" to false,
                "id" to true,
            ).displayLine(showVisibility = false) shouldBe "a: Int {readOnly, union, subsets x, redefines r, ordered, nonunique, id}"
        }

        test("operation shows query and redefines, parameter shows multiplicity, default and flags") {
            val op = UmlOperation(id = "o", name = "size", isQuery = true, redefinedOperations = listOf("A::size"), returnType = int)
            op.displayLine(showVisibility = false) shouldBe "size(): Int {query, redefines A::size}"
            parameter("n").displayLine() shouldBe "n: Int"
            parameter("n", multiplicity = Multiplicity(lower = 0, upper = null)).displayLine() shouldBe "n: Int [0..*]"
            parameter("n", defaultValue = "3").displayLine() shouldBe "n: Int = 3"
            parameter("n", isOrdered = true, isUnique = false, isStream = true).displayLine() shouldBe "n: Int {ordered, nonunique, stream}"
            parameter("n", direction = ParameterDirection.OUT, isException = true).displayLine() shouldBe "n: Int {exception}"
        }

        // ── JSON ──────────────────────────────────────────────────────────────

        test("default flags are not written, set flags survive a round trip") {
            val plain: KumlElement = UmlInterface(id = "i", name = "i")
            val text = json.encodeToString(plain)
            for (key in listOf("isAbstract", "isFinalSpecialization", "isLeaf")) text shouldNotContain key
            json.decodeFromString<KumlElement>(text) shouldBe plain

            val classifiers: List<KumlElement> =
                listOf(
                    UmlInterface(id = "i", name = "i", isAbstract = true, isFinalSpecialization = true, isLeaf = true),
                    UmlEnumeration(id = "e", name = "e", isAbstract = true),
                    UmlActor(id = "a", name = "a", isAbstract = true, isLeaf = true),
                    UmlUseCase(id = "u", name = "u", isAbstract = true, isFinalSpecialization = true),
                    UmlComponent(id = "c", name = "c", isFinalSpecialization = true),
                    UmlGeneralization(id = "g", specificId = "a", generalId = "b", isSubstitutable = false),
                )
            classifiers.forEach { json.decodeFromString<KumlElement>(json.encodeToString(it)) shouldBe it }
            json.encodeToString<KumlElement>(UmlGeneralization(id = "g", specificId = "a", generalId = "b")) shouldNotContain
                "isSubstitutable"
        }

        test("feature flags: defaults stay out of the JSON, isUnique false is written, everything round-trips") {
            val defaultClass =
                UmlClass(
                    id = "c",
                    name = "c",
                    attributes = listOf(property("a")),
                    operations = listOf(UmlOperation(id = "o", name = "o", parameters = listOf(parameter()))),
                )
            val text = json.encodeToString<KumlElement>(defaultClass)
            for (key in listOf(
                "isUnique",
                "isOrdered",
                "isID",
                "subsettedProperties",
                "isQuery",
                "concurrency",
                "effect",
                "isStream",
                "isException",
            )) {
                text shouldNotContain key
            }
            val flagged =
                UmlClass(
                    id = "c",
                    name = "c",
                    attributes =
                        listOf(
                            UmlProperty(
                                id = "p",
                                name = "p",
                                type = int,
                                isDerived = true,
                                isReadOnly = true,
                                isDerivedUnion = true,
                                isID = true,
                                isOrdered = true,
                                isUnique = false,
                                isLeaf = true,
                                subsettedProperties = listOf("x"),
                            ),
                        ),
                    operations =
                        listOf(
                            UmlOperation(
                                id = "o",
                                name = "o",
                                isLeaf = true,
                                isQuery = true,
                                raisedExceptions = listOf(UmlTypeRef(name = "Err")),
                                redefinedOperations = listOf("A::o"),
                                concurrency = CallConcurrencyKind.GUARDED,
                                parameters =
                                    listOf(
                                        parameter(
                                            direction = ParameterDirection.OUT,
                                            effect = ParameterEffectKind.CREATE,
                                            isStream = true,
                                            isOrdered = true,
                                            isUnique = false,
                                            multiplicity = Multiplicity(lower = 0, upper = null),
                                        ),
                                    ),
                            ),
                        ),
                )
            val flaggedText = json.encodeToString<KumlElement>(flagged)
            flaggedText shouldNotContain "\"isUnique\":true"
            json.decodeFromString<KumlElement>(flaggedText) shouldBe flagged
        }

        // ── rules ─────────────────────────────────────────────────────────────

        fun codes(vararg elements: KumlElement) = ClassifierChecks.check(elements.toList()).map { it.code }

        test("E001: a generalization whose general classifier is a final specialization") {
            val parent = UmlClass(id = "P", name = "P", isFinalSpecialization = true)
            val child = UmlClass(id = "C", name = "C")
            val gen = UmlGeneralization(id = "g", specificId = "C", generalId = "P")
            val findings = ClassifierChecks.check(listOf(parent, child, gen))
            findings.map { it.code } shouldBe listOf(UmlFindingCodes.CLASSIFIER_FINAL_PARENT)
            findings.single().subjectId shouldBe "g"
            findings.single().isError shouldBe true
            codes(UmlClass(id = "P", name = "P"), child, gen).shouldBeEmpty()
            codes(UmlInterface(id = "P", name = "P", isFinalSpecialization = true), child, gen) shouldBe
                listOf(UmlFindingCodes.CLASSIFIER_FINAL_PARENT)
        }

        test("E002 and E003: a derived union must be derived and read-only") {
            fun owner(vararg p: UmlProperty) = UmlClass(id = "C", name = "C", attributes = p.toList())
            codes(owner(property("a", "union" to true))) shouldBe
                listOf(UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_DERIVED, UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_READONLY)
            codes(owner(property("a", "union" to true, "derived" to true))) shouldBe
                listOf(UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_READONLY)
            codes(owner(property("a", "union" to true, "readOnly" to true))) shouldBe
                listOf(UmlFindingCodes.PROPERTY_DERIVED_UNION_NOT_DERIVED)
            codes(owner(property("a", "union" to true, "readOnly" to true, "derived" to true))).shouldBeEmpty()
            codes(owner(property("a"))).shouldBeEmpty()
        }

        test("E004: effect has to fit the direction") {
            fun owner(p: UmlParameter) =
                UmlClass(id = "C", name = "C", operations = listOf(UmlOperation(id = "o", name = "o", parameters = listOf(p))))
            val e = UmlFindingCodes.PARAM_EFFECT_DIRECTION
            codes(owner(parameter(direction = ParameterDirection.OUT, effect = ParameterEffectKind.DELETE))) shouldBe listOf(e)
            codes(owner(parameter(direction = ParameterDirection.IN, effect = ParameterEffectKind.CREATE))) shouldBe listOf(e)
            codes(owner(parameter(direction = ParameterDirection.IN, effect = ParameterEffectKind.DELETE))).shouldBeEmpty()
            codes(owner(parameter(direction = ParameterDirection.INOUT, effect = ParameterEffectKind.CREATE))).shouldBeEmpty()
            codes(owner(parameter(direction = ParameterDirection.RETURN, effect = ParameterEffectKind.CREATE))).shouldBeEmpty()
            codes(owner(parameter(direction = ParameterDirection.IN, effect = ParameterEffectKind.READ))).shouldBeEmpty()
        }

        test("E005 and E006: exception parameters") {
            fun owner(p: UmlParameter) =
                UmlInterface(id = "I", name = "I", operations = listOf(UmlOperation(id = "o", name = "o", parameters = listOf(p))))
            codes(owner(parameter(direction = ParameterDirection.IN, isException = true))) shouldBe
                listOf(UmlFindingCodes.PARAM_INPUT_EXCEPTION)
            codes(owner(parameter(direction = ParameterDirection.INOUT, isException = true))) shouldBe
                listOf(UmlFindingCodes.PARAM_INPUT_EXCEPTION)
            codes(owner(parameter(direction = ParameterDirection.OUT, isException = true))).shouldBeEmpty()
            codes(owner(parameter(direction = ParameterDirection.OUT, isException = true, isStream = true))) shouldBe
                listOf(UmlFindingCodes.PARAM_STREAM_AND_EXCEPTION)
            codes(owner(parameter(direction = ParameterDirection.IN, isStream = true))).shouldBeEmpty()
        }

        test("rules also see features of packaged and nested classifiers") {
            val nested = UmlComponent(id = "In", name = "In", attributes = listOf(property("a", "union" to true)))
            val outer = UmlComponent(id = "Out", name = "Out", nestedComponents = listOf(nested))
            codes(UmlPackage(id = "pk", name = "pk", members = listOf(outer))).size shouldBe 2
        }

        // ── UML-0057 ──────────────────────────────────────────────────────────

        test("E007: the power type of a generalization set must not be in its own hierarchy") {
            val a = UmlClass(id = "A", name = "A")
            val b = UmlClass(id = "B", name = "B")
            val c = UmlClass(id = "C", name = "C")
            val top = UmlClass(id = "Top", name = "Top")
            val outside = UmlClass(id = "Kind", name = "Kind")
            val gAB = UmlGeneralization(id = "g1", specificId = "B", generalId = "A")
            val gAC = UmlGeneralization(id = "g2", specificId = "C", generalId = "A")
            val gTopA = UmlGeneralization(id = "g3", specificId = "A", generalId = "Top")
            val base: List<KumlElement> = listOf(a, b, c, top, outside, gAB, gAC, gTopA)

            fun check(powertype: String?): List<String> =
                GeneralizationSetChecks
                    .check(
                        elements =
                            base +
                                UmlGeneralizationSet(id = "s", name = "s", powertypeId = powertype, generalizationIds = listOf("g1", "g2")),
                        diagramMergeEdges = false,
                    ).map { it.code }

            check("A") shouldBe listOf(UmlFindingCodes.GSET_POWERTYPE_IN_HIERARCHY) // the general classifier
            check("B") shouldBe listOf(UmlFindingCodes.GSET_POWERTYPE_IN_HIERARCHY) // a specific classifier
            check("Top") shouldBe listOf(UmlFindingCodes.GSET_POWERTYPE_IN_HIERARCHY) // transitive ancestor
            check("Kind").shouldBeEmpty()
            check(null).shouldBeEmpty()
            check("Missing") shouldBe listOf(UmlFindingCodes.GSET_UNKNOWN_POWERTYPE) // only the existing finding

            // a generalization cycle must terminate
            val cyclic = base + UmlGeneralization(id = "g4", specificId = "Top", generalId = "B")
            GeneralizationSetChecks
                .check(
                    elements = cyclic + UmlGeneralizationSet(id = "s", name = "s", powertypeId = "Kind", generalizationIds = listOf("g1")),
                    diagramMergeEdges = false,
                ).shouldBeEmpty()
        }
    })
