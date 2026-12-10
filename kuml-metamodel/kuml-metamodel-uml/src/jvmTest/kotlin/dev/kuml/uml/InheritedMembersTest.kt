package dev.kuml.uml

import dev.kuml.core.model.KumlElement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

/** UML-0016: inherited members derive from the generalization; nothing is stored. */
class InheritedMembersTest :
    FunSpec(body = {
        timeout = 60_000L

        fun prop(
            name: String,
            vis: Visibility = Visibility.PROTECTED,
            type: String = "Int",
            isStatic: Boolean = false,
            redefines: String? = null,
            redefinesId: String? = null,
        ) = UmlProperty(
            id = "p-$name-$type-${redefines.orEmpty()}",
            name = name,
            visibility = vis,
            type = UmlTypeRef(name = type),
            isStatic = isStatic,
            redefinedProperty = redefines,
            redefinedPropertyId = redefinesId,
        )

        fun op(
            name: String,
            vararg params: String,
            vis: Visibility = Visibility.PUBLIC,
            redefines: List<String> = emptyList(),
            redefinesIds: List<String> = emptyList(),
            id: String = "o-$name-${params.joinToString("-")}",
        ) = UmlOperation(
            id = id,
            name = name,
            visibility = vis,
            parameters =
                params.mapIndexed { i, t -> UmlParameter(id = "$id-$i", name = "a$i", type = UmlTypeRef(name = t)) } +
                    UmlParameter(id = "$id-r", name = "r", type = UmlTypeRef(name = "Int"), direction = ParameterDirection.RETURN),
            redefinedOperations = redefines,
            redefinedOperationIds = redefinesIds,
        )

        fun cls(
            id: String,
            attrs: List<UmlProperty> = emptyList(),
            ops: List<UmlOperation> = emptyList(),
        ) = UmlClass(id = id, name = id, attributes = attrs, operations = ops)

        fun gen(
            specific: String,
            general: String,
        ) = UmlGeneralization(id = "$specific-$general", specificId = specific, generalId = general)

        fun attrs(
            id: String,
            all: List<KumlElement>,
        ) = UmlInheritedMembers(all).attributesOf(id).map { it.property.name to it.declaredById }

        fun ops(
            id: String,
            all: List<KumlElement>,
        ) = UmlInheritedMembers(all).operationsOf(id).map { it.operation.name to it.declaredById }

        test("a simple specialization inherits attributes and operations (figure 9.11)") {
            val all =
                listOf(cls("A", listOf(prop("size", type = "Area")), listOf(op("area"))), cls("B"), gen("B", "A"))
            attrs("B", all) shouldBe listOf("size" to "A")
            ops("B", all) shouldBe listOf("area" to "A")
            attrs("A", all).shouldBeEmpty()
            inheritedLine(
                UmlInheritedMembers(all)
                    .attributesOf("B")
                    .single()
                    .property
                    .displayLine(),
            ) shouldBe "^# size: Area"
        }

        test("transitive inheritance lists the nearest parent first") {
            val all =
                listOf(
                    cls("G", listOf(prop("g"))),
                    cls("P", listOf(prop("p"))),
                    cls("C"),
                    gen("P", "G"),
                    gen("C", "P"),
                )
            attrs("C", all) shouldBe listOf("p" to "P", "g" to "G")
        }

        test("a diamond passes a member on once") {
            val all =
                listOf(
                    cls("A", listOf(prop("a"))),
                    cls("B"),
                    cls("C"),
                    cls("D"),
                    gen("B", "A"),
                    gen("C", "A"),
                    gen("D", "B"),
                    gen("D", "C"),
                )
            attrs("D", all) shouldBe listOf("a" to "A")
        }

        test("a name collision between two parents is won by the first parent") {
            val all =
                listOf(
                    cls("A", listOf(prop("x", type = "Int"))),
                    cls("B", listOf(prop("x", type = "String"))),
                    cls("C"),
                    gen("C", "A"),
                    gen("C", "B"),
                )
            val result = UmlInheritedMembers(all).attributesOf("C")
            result.size shouldBe 1
            result.single().declaredById shouldBe "A"
        }

        test("a generalization cycle and self-generalization terminate without exception") {
            val all = listOf(cls("A", listOf(prop("a"))), cls("B", listOf(prop("b"))), gen("A", "B"), gen("B", "A"), gen("A", "A"))
            attrs("A", all) shouldBe listOf("b" to "B")
            attrs("B", all) shouldBe listOf("a" to "A")
        }

        test("a missing parent is ignored") {
            val all = listOf(cls("A"), gen("A", "Missing"))
            attrs("A", all).shouldBeEmpty()
            attrs("Unknown", all).shouldBeEmpty()
        }

        test("a very deep chain does not overflow the stack") {
            val n = 3000
            val all =
                buildList<KumlElement> {
                    for (i in 0 until n) add(cls("C$i", listOf(prop("a$i"))))
                    for (i in 1 until n) add(gen("C$i", "C${i - 1}"))
                }
            val result = UmlInheritedMembers(all).attributesOf("C${n - 1}")
            (result.size < n) shouldBe true
        }

        test("an own attribute hides an inherited one by name, by redefines name and by redefines ID") {
            val parent = cls("A", listOf(prop("x"), prop("y"), prop("z")))
            val child =
                cls(
                    "B",
                    listOf(
                        prop("x", type = "Own"),
                        prop("y2", redefines = "y"),
                        prop("z2", redefinesId = parent.attributes[2].id),
                    ),
                )
            attrs("B", listOf(parent, child, gen("B", "A"))).shouldBeEmpty()
        }

        test("hiding is transitive") {
            val all =
                listOf(
                    cls("G", listOf(prop("x"))),
                    cls("P", listOf(prop("x", type = "P"))),
                    cls("C"),
                    gen("P", "G"),
                    gen("C", "P"),
                )
            attrs("C", all) shouldBe listOf("x" to "P")
        }

        test("operations are compared by name and parameter types") {
            val all =
                listOf(
                    cls("A", ops = listOf(op("f", "Int"), op("f", "String"), op("g"))),
                    cls("B", ops = listOf(op("f", "Int"))),
                    gen("B", "A"),
                )
            ops("B", all) shouldBe listOf("f" to "A", "g" to "A")
            UmlInheritedMembers(all)
                .operationsOf("B")[0]
                .operation.parameters[0]
                .type.name shouldBe "String"
        }

        test("an operation is hidden by redefinedOperations and by redefinedOperationIds") {
            val parent = cls("A", ops = listOf(op("f"), op("g", "Int", id = "gid")))
            val child = cls("B", ops = listOf(op("h", redefines = listOf("f")), op("k", redefinesIds = listOf("gid"))))
            ops("B", listOf(parent, child, gen("B", "A"))).shouldBeEmpty()
        }

        test("private members are not inherited, all other visibilities are") {
            val all =
                listOf(
                    cls(
                        "A",
                        listOf(
                            prop("pri", Visibility.PRIVATE),
                            prop("pro", Visibility.PROTECTED),
                            prop("pkg", Visibility.PACKAGE),
                            prop("pub", Visibility.PUBLIC),
                            prop("uns", Visibility.UNSPECIFIED),
                        ),
                        listOf(op("opri", vis = Visibility.PRIVATE), op("opub")),
                    ),
                    cls("B"),
                    gen("B", "A"),
                )
            attrs("B", all).map { it.first } shouldBe listOf("pro", "pkg", "pub", "uns")
            ops("B", all).map { it.first } shouldBe listOf("opub")
        }

        test("attributes are private by default and therefore not inherited") {
            val plain = UmlProperty(id = "p", name = "n", type = UmlTypeRef(name = "Int"))
            val all = listOf(UmlClass(id = "A", name = "A", attributes = listOf(plain)), cls("B"), gen("B", "A"))
            attrs("B", all).shouldBeEmpty()
        }

        test("without visibility the line reads ^size: Area") {
            val all = listOf(cls("A", listOf(prop("size", type = "Area"))), cls("B"), gen("B", "A"))
            val inherited = UmlInheritedMembers(all).attributesOf("B").single().property
            inheritedLine(inherited.displayLine(showVisibility = false)) shouldBe "^size: Area"
        }

        test("static members are inherited, enumeration literals are not") {
            val enum = UmlEnumeration(id = "E", name = "E", literals = listOf(UmlEnumerationLiteral(id = "l", name = "L")))
            val all =
                listOf(cls("A", listOf(prop("s", isStatic = true))), cls("B"), enum, gen("B", "A"), gen("E", "A"), gen("B", "E"))
            attrs("B", all) shouldBe listOf("s" to "A")
            attrs("E", all).shouldBeEmpty()
        }

        test("interfaces, data types and association classes inherit too") {
            val a = UmlProperty(id = "ia", name = "ia", visibility = Visibility.PUBLIC, type = UmlTypeRef(name = "Int"))
            val all =
                listOf(
                    UmlInterface(id = "I", name = "I", attributes = listOf(a)),
                    UmlInterface(id = "J", name = "J"),
                    UmlDataType(id = "D", name = "D", attributes = listOf(a.copy(id = "da", name = "da"))),
                    UmlDataType(id = "D2", name = "D2"),
                    UmlAssociationClass(id = "AC", name = "AC", ends = emptyList()),
                    cls("A", listOf(prop("x"))),
                    gen("J", "I"),
                    gen("D2", "D"),
                    gen("AC", "A"),
                )
            attrs("J", all) shouldBe listOf("ia" to "I")
            attrs("D2", all) shouldBe listOf("da" to "D")
            attrs("AC", all) shouldBe listOf("x" to "A")
        }
    })
