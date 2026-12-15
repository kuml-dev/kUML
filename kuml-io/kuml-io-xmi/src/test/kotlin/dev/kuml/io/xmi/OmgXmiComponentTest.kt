@file:Suppress("RequireNamedArguments")

package dev.kuml.io.xmi

import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.TagValue
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlCollaborationRole
import dev.kuml.uml.UmlCollaborationUse
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlPort
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlRoleBinding
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element

private class TestApplied(
    override val stereotypeName: String,
    override val profileNamespace: String = "kuml.test",
    override val tags: Map<String, TagValue> = emptyMap(),
) : AppliedStereotype

private fun comp(
    id: String,
    ports: List<UmlPort> = emptyList(),
    nested: List<UmlComponent> = emptyList(),
    provided: List<String> = emptyList(),
    required: List<String> = emptyList(),
    name: String = id,
) = UmlComponent(
    id = id,
    name = name,
    ports = ports,
    nestedComponents = nested,
    providedInterfaceIds = provided,
    requiredInterfaceIds = required,
)

private fun port(
    comp: String,
    name: String,
    type: UmlTypeRef? = null,
    conjugated: Boolean = false,
) = UmlPort(id = "$comp::$name", name = name, type = type, isConjugated = conjugated)

private fun iface(id: String) = UmlInterface(id = id, name = id)

private fun conn(
    id: String,
    a: String,
    b: String,
    name: String? = null,
) = UmlConnector(id = id, end1Id = a, end2Id = b, name = name)

private fun Document.componentNode(name: String): Element = byName(xmiType = "uml:Component", name = name)

private fun checked(result: OmgXmiResult): Document {
    val doc = parse(result.xml)
    assertWellFormed(doc)
    result.xml.none { it.code < 0x20 && it != '\n' && it != '\t' && it != '\r' } shouldBe true
    return doc
}

private fun OmgXmiResult.summary(): String? = warnings.singleOrNull { it.startsWith("OMG XMI export") }

class OmgXmiComponentTest :
    FunSpec({
        test("a component with ports, attributes and operations is written") {
            val result =
                export(
                    iface("IPay"),
                    UmlComponent(
                        id = "C",
                        name = "Shop",
                        isAbstract = true,
                        visibility = Visibility.PRIVATE,
                        ports =
                            listOf(
                                port("C", "p", type = UmlTypeRef(name = "IPay", referencedId = "IPay")),
                                port("C", "q", conjugated = true),
                            ),
                        attributes = listOf(UmlProperty(id = "C::a", name = "a", type = UmlTypeRef(name = "String"))),
                    ),
                )
            val doc = checked(result)
            val component = doc.componentNode("Shop")
            component.getAttribute("isAbstract") shouldBe "true"
            component.getAttribute("visibility") shouldBe "private"
            val ports = component.childElements("ownedAttribute").filter { it.xmiType() == "uml:Port" }
            ports.map { it.getAttribute("name") } shouldBe listOf("p", "q")
            ports[0].getAttribute("isConjugated") shouldBe ""
            ports[1].getAttribute("isConjugated") shouldBe "true"
            ports[0].child("type").idref() shouldBe doc.byName("uml:Interface", "IPay").xmiId()
            component.childElements("ownedAttribute").any { it.xmiType() == "uml:Property" && it.getAttribute("name") == "a" } shouldBe true
            result.warnings.none { it.contains("UmlComponent") || it.contains("UmlPort") } shouldBe true
        }

        test("provided interfaces become interface realizations, required ones usages") {
            val doc =
                checked(
                    export(
                        iface("IA"),
                        iface("IB"),
                        comp("C", provided = listOf("IA"), required = listOf("IB")),
                    ),
                )
            val component = doc.componentNode("C")
            val realization = component.child("interfaceRealization")
            realization.xmiType() shouldBe "uml:InterfaceRealization"
            realization.child("client").idref() shouldBe component.xmiId()
            realization.child("supplier").idref() shouldBe doc.byName("uml:Interface", "IA").xmiId()
            realization.child("contract").idref() shouldBe doc.byName("uml:Interface", "IA").xmiId()
            val usage = component.childElements("packagedElement").single { it.xmiType() == "uml:Usage" }
            usage.child("client").idref() shouldBe component.xmiId()
            usage.child("supplier").idref() shouldBe doc.byName("uml:Interface", "IB").xmiId()
        }

        test("an explicit interface realization is not written twice; an unknown interface is a warning") {
            val result =
                export(
                    iface("IA"),
                    comp("C", provided = listOf("IA", "Missing"), required = listOf("Nope")),
                    UmlInterfaceRealization(id = "r", implementingId = "C", interfaceId = "IA"),
                )
            val doc = checked(result)
            doc.ofType("uml:InterfaceRealization").size shouldBe 1
            doc.ofType("uml:InterfaceRealization").single().xmiId() shouldBe "r"
            result.warnings.any { it.contains("provided interface 'Missing'") } shouldBe true
            result.warnings.any { it.contains("required interface 'Nope'") } shouldBe true
        }

        test("nested components are packaged elements of their parent") {
            val doc = checked(export(comp("P", nested = listOf(comp("K1"), comp("K2", nested = listOf(comp("K3")))))))
            val parent = doc.componentNode("P")
            parent.childElements("packagedElement").map { it.getAttribute("name") } shouldBe listOf("K1", "K2")
            doc
                .componentNode("K2")
                .childElements("packagedElement")
                .single()
                .getAttribute("name") shouldBe "K3"
        }

        test("parts of a class are composite properties with type and multiplicity") {
            val result =
                export(
                    UmlClass(id = "E", name = "Engine"),
                    UmlClass(
                        id = "Car",
                        name = "Car",
                        parts =
                            listOf(
                                UmlPart(id = "Car::e", name = "e", type = UmlTypeRef(name = "Engine", referencedId = "E")),
                                UmlPart(id = "Car::w", name = "", type = UmlTypeRef(name = "Engine"), multiplicity = Multiplicity(4, 4)),
                            ),
                    ),
                )
            val doc = checked(result)
            val car = doc.byName("uml:Class", "Car")
            val parts = car.childElements("ownedAttribute")
            parts.size shouldBe 2
            parts[0].getAttribute("aggregation") shouldBe "composite"
            parts[0].getAttribute("name") shouldBe "e"
            parts[0].child("type").idref() shouldBe doc.byName("uml:Class", "Engine").xmiId()
            parts[1].hasAttribute("name") shouldBe false
            parts[1].child("lowerValue").getAttribute("value") shouldBe "4"
            result.warnings.none { it.contains("parts not written") } shouldBe true
        }

        test("a connector between two parts belongs to their class") {
            val doc =
                checked(
                    export(
                        UmlClass(id = "E", name = "E"),
                        UmlClass(
                            id = "Car",
                            name = "Car",
                            parts =
                                listOf(
                                    UmlPart(id = "Car::a", name = "a", type = UmlTypeRef(name = "E")),
                                    UmlPart(id = "Car::b", name = "b", type = UmlTypeRef(name = "E")),
                                ),
                        ),
                        conn("c1", "Car::a", "Car::b", name = "link"),
                    ),
                )
            val car = doc.byName("uml:Class", "Car")
            val connector = car.child("ownedConnector")
            connector.getAttribute("name") shouldBe "link"
            val ends = connector.childElements("end")
            ends.map { it.xmiType() } shouldBe listOf("uml:ConnectorEnd", "uml:ConnectorEnd")
            val partIds = car.childElements("ownedAttribute").map { it.xmiId() }
            ends.map { it.child("role").idref() } shouldBe partIds
        }

        test("an assembly connector between sibling components gets a synthesized owner and parts") {
            val result =
                export(
                    comp("A", ports = listOf(port("A", "out"))),
                    comp("B", ports = listOf(port("B", "in"))),
                    conn("c1", "A::out", "B::in"),
                )
            val doc = checked(result)
            val assembly = doc.componentNode("Assembly")
            val parts = assembly.childElements("ownedAttribute")
            parts.map { it.getAttribute("name") } shouldBe listOf("A", "B")
            parts.forEach { it.getAttribute("aggregation") shouldBe "composite" }
            parts[0].child("type").idref() shouldBe doc.componentNode("A").xmiId()
            val connector = assembly.child("ownedConnector")
            val ends = connector.childElements("end")
            ends[0].child("role").idref() shouldBe doc.componentNode("A").child("ownedAttribute").xmiId()
            ends[0].child("partWithPort").idref() shouldBe parts[0].xmiId()
            ends[1].child("role").idref() shouldBe doc.componentNode("B").child("ownedAttribute").xmiId()
            ends[1].child("partWithPort").idref() shouldBe parts[1].xmiId()
            result.warnings.any { it.contains("synthesized") } shouldBe true
        }

        test("a component end without a port is the synthesized part itself") {
            val doc = checked(export(comp("A"), comp("B"), conn("c1", "A", "B")))
            val assembly = doc.componentNode("Assembly")
            val parts = assembly.childElements("ownedAttribute")
            val ends = assembly.child("ownedConnector").childElements("end")
            ends.map { it.child("role").idref() } shouldBe parts.map { it.xmiId() }
            ends.forEach { it.childElements("partWithPort").isEmpty() shouldBe true }
        }

        test("a delegation connector is owned by the enclosing component") {
            val doc =
                checked(
                    export(
                        comp(
                            "P",
                            ports = listOf(port("P", "outer")),
                            nested = listOf(comp("K", ports = listOf(port("K", "inner")))),
                        ),
                        conn("c1", "P::outer", "K::inner"),
                    ),
                )
            doc.ofType("uml:Component").none { it.getAttribute("name") == "Assembly" } shouldBe true
            val parent = doc.componentNode("P")
            val connector = parent.child("ownedConnector")
            val ends = connector.childElements("end")
            val outer = parent.childElements("ownedAttribute").single { it.getAttribute("name") == "outer" }
            val part = parent.childElements("ownedAttribute").single { it.getAttribute("name") == "K" }
            ends[0].child("role").idref() shouldBe outer.xmiId()
            ends[0].childElements("partWithPort").isEmpty() shouldBe true
            ends[1].child("partWithPort").idref() shouldBe part.xmiId()
            part.child("type").idref() shouldBe doc.componentNode("K").xmiId()
        }

        test("two nested siblings are connected inside their common parent") {
            val doc =
                checked(
                    export(
                        comp(
                            "P",
                            nested =
                                listOf(
                                    comp("K1", ports = listOf(port("K1", "x"))),
                                    comp("K2", ports = listOf(port("K2", "y"))),
                                ),
                        ),
                        conn("c1", "K1::x", "K2::y"),
                    ),
                )
            doc.componentNode("P").childElements("ownedConnector").size shouldBe 1
            doc.ofType("uml:Component").none { it.getAttribute("name") == "Assembly" } shouldBe true
        }

        test("a connector with an unknown end, a port of a part or an owner without a port is left out and named") {
            val result =
                export(
                    UmlClass(id = "Car", name = "Car", parts = listOf(UmlPart(id = "Car::a", name = "a", type = UmlTypeRef(name = "Car")))),
                    comp("A", ports = listOf(port("A", "out"))),
                    comp("P", nested = listOf(comp("K"))),
                    conn("c1", "A::out", "Ghost"),
                    conn("c2", "Car::a::p", "A::out"),
                    conn("c3", "P", "K"),
                    conn("c4", "Car::a", "A"),
                )
            val doc = checked(result)
            doc.allElements().none { it.tagName == "ownedConnector" } shouldBe true
            result.warnings.any { it.contains("end 'Ghost' is no exported component, port or part") } shouldBe true
            result.warnings.any { it.contains("port of a part") } shouldBe true
            result.warnings.any { it.contains("without a port") } shouldBe true
            result.warnings.any { it.contains("no common owner") } shouldBe true
            result.summary() shouldContain "4 x UmlConnector"
        }

        test("an anonymous connector has no name; stereotypes of component, port and connector reach the profile") {
            val result =
                export(
                    UmlComponent(
                        id = "A",
                        name = "A",
                        ports = listOf(UmlPort(id = "A::p", name = "p", appliedStereotypes = listOf(TestApplied("Pt")))),
                        appliedStereotypes = listOf(TestApplied("Co")),
                    ),
                    comp("B", ports = listOf(port("B", "q"))),
                    UmlConnector(id = "c1", end1Id = "A::p", end2Id = "B::q", appliedStereotypes = listOf(TestApplied("Cn"))),
                    UmlCollaboration(id = "K", name = "K", appliedStereotypes = listOf(TestApplied("Cl"))),
                )
            val doc = parse(result.xml)
            result.xml shouldContain "base_Component="
            result.xml shouldContain "base_Port="
            result.xml shouldContain "base_Connector="
            result.xml shouldContain "base_Collaboration="
            doc.ofType("uml:Connector").single().hasAttribute("name") shouldBe false
        }

        test("collaboration roles, uses and role bindings are written") {
            val result =
                export(
                    UmlClass(id = "Seller", name = "Seller"),
                    UmlCollaboration(
                        id = "Sale",
                        name = "Sale",
                        roles =
                            listOf(
                                UmlCollaborationRole(
                                    id = "Sale::s",
                                    name = "s",
                                    type = UmlTypeRef(name = "Seller", referencedId = "Seller"),
                                ),
                                UmlCollaborationRole(
                                    id = "Sale::b",
                                    name = "b",
                                    type = UmlTypeRef(name = "Seller"),
                                    multiplicity = Multiplicity(0, null),
                                ),
                            ),
                    ),
                    UmlClass(
                        id = "Shop",
                        name = "Shop",
                        attributes = listOf(UmlProperty(id = "Shop::x", name = "x", type = UmlTypeRef(name = "Seller"))),
                        collaborationUses =
                            listOf(
                                UmlCollaborationUse(
                                    id = "Shop::sale",
                                    name = "sale",
                                    typeId = "Sale",
                                    roleBindings =
                                        listOf(
                                            UmlRoleBinding(roleId = "Sale::s", targetId = "Shop::x"),
                                            UmlRoleBinding(roleId = "Sale::b", targetId = "Unknown"),
                                            UmlRoleBinding(roleId = "Sale::none", targetId = "Shop::x"),
                                        ),
                                ),
                            ),
                        representationId = "Shop::sale",
                    ),
                )
            val doc = checked(result)
            val sale = doc.byName("uml:Collaboration", "Sale")
            sale.childElements("ownedAttribute").map { it.getAttribute("name") } shouldBe listOf("s", "b")
            sale.childElements("collaborationRole").map { it.idref() } shouldBe sale.childElements("ownedAttribute").map { it.xmiId() }
            val shop = doc.byName("uml:Class", "Shop")
            val use = shop.child("collaborationUse")
            use.xmiType() shouldBe "uml:CollaborationUse"
            use.child("type").idref() shouldBe sale.xmiId()
            shop.child("representation").idref() shouldBe use.xmiId()
            val binding = use.child("roleBinding")
            binding.xmiType() shouldBe "uml:Dependency"
            binding.child("client").idref() shouldBe shop.childElements("ownedAttribute").single().xmiId()
            binding.child("supplier").idref() shouldBe sale.childElements("ownedAttribute")[0].xmiId()
            result.warnings.any { it.contains("target 'Unknown'") } shouldBe true
            result.warnings.any { it.contains("role 'Sale::none'") } shouldBe true
        }

        test("a collaboration use of an unknown collaboration and an unknown representation are warned about") {
            val result =
                export(
                    UmlClass(
                        id = "Shop",
                        name = "Shop",
                        collaborationUses = listOf(UmlCollaborationUse(id = "Shop::u", name = "u", typeId = "Missing")),
                        representationId = "Shop::u",
                    ),
                )
            val doc = checked(result)
            doc.allElements().none { it.tagName == "collaborationUse" || it.tagName == "representation" } shouldBe true
            result.warnings.any { it.contains("no exported collaboration") } shouldBe true
            result.warnings.any { it.contains("representation 'Shop::u'") } shouldBe true
        }

        test("an interface and a component can use a collaboration; ports are binding targets of a component") {
            val doc =
                checked(
                    export(
                        UmlCollaboration(
                            id = "K",
                            name = "K",
                            roles = listOf(UmlCollaborationRole(id = "K::r", name = "r", type = UmlTypeRef(name = "K"))),
                        ),
                        UmlComponent(
                            id = "C",
                            name = "C",
                            ports = listOf(port("C", "p")),
                            collaborationUses =
                                listOf(
                                    UmlCollaborationUse(
                                        id = "C::k",
                                        name = "k",
                                        typeId = "K",
                                        roleBindings = listOf(UmlRoleBinding(roleId = "K::r", targetId = "C::p")),
                                    ),
                                ),
                        ),
                        UmlInterface(
                            id = "I",
                            name = "I",
                            collaborationUses = listOf(UmlCollaborationUse(id = "I::k", name = "k", typeId = "K")),
                        ),
                    ),
                )
            val component = doc.componentNode("C")
            component
                .child("collaborationUse")
                .child("roleBinding")
                .child("client")
                .idref() shouldBe
                component.childElements("ownedAttribute").single().xmiId()
            doc
                .byName("uml:Interface", "I")
                .child("collaborationUse")
                .xmiType() shouldBe "uml:CollaborationUse"
        }

        test("the scope text names components and composite structures") {
            OmgXmi.SCOPE_TEXT shouldBe
                "static structure, instances, state machines, activities, interactions, components and composite structures"
        }

        test("deployment elements stay named as left out") {
            val result = export(comp("A"), UmlNode(id = "n", name = "n"), UmlArtifact(id = "a", name = "a"))
            checked(result)
            result.summary() shouldBe
                "OMG XMI export (${OmgXmi.SCOPE_TEXT}) " +
                "left out 2 element(s): 1 x UmlNode, 1 x UmlArtifact"
        }

        test("components in a package are written there; orphan ports are not exported") {
            val doc = checked(export(UmlPackage(id = "pkg", name = "pkg", members = listOf(comp("A", ports = listOf(port("A", "p")))))))
            doc.byName("uml:Package", "pkg").child("packagedElement").getAttribute("name") shouldBe "A"
        }

        test("hostile names are escaped, control characters replaced and warnings shortened") {
            val evil = "<a&\"'>\u0001" + "x".repeat(200)
            val result =
                export(
                    UmlComponent(
                        id = "A",
                        name = evil,
                        ports = listOf(UmlPort(id = "A::p", name = evil, type = UmlTypeRef(name = "Ghost"))),
                    ),
                    comp("B"),
                    UmlConnector(id = "c", end1Id = evil, end2Id = "B", name = evil),
                )
            val doc = checked(result)
            doc.componentNode("<a&\"'>�" + "x".repeat(200)).xmiType() shouldBe "uml:Component"
            result.warnings.forEach { (it.length < 700) shouldBe true }
            result.warnings.none { it.contains("\u0001") } shouldBe true
            result.warnings.any { it.contains("…") } shouldBe true
        }

        test("equal port names and duplicate ids give unique xmi ids and a warning") {
            val result =
                export(
                    UmlComponent(
                        id = "A",
                        name = "A",
                        ports =
                            listOf(
                                UmlPort(id = "A::p", name = "p"),
                                UmlPort(id = "A::p", name = "p"),
                                UmlPort(id = "A::p2", name = "p"),
                            ),
                    ),
                    comp("A::part::B", name = "X"),
                    comp("B", ports = listOf(port("B", "q"))),
                    conn("c", "A::p", "B::q"),
                )
            checked(result)
            result.warnings.any { it.contains("duplicate id 'A::p'") } shouldBe true
        }

        test("limits: ports, parts and connectors beyond the cap are left out with a warning") {
            val ports = (0..OmgComponentBuilder.MAX_PORTS).map { UmlPort(id = "A::p$it", name = "p$it") }
            val parts = (0..OmgComponentBuilder.MAX_PARTS).map { UmlPart(id = "C::p$it", name = "p$it", type = UmlTypeRef(name = "C")) }
            val connectors =
                (0..OmgComponentBuilder.MAX_CONNECTORS).map { UmlConnector(id = "c$it", end1Id = "A", end2Id = "B") }
            val result =
                export(
                    UmlComponent(id = "A", name = "A", ports = ports),
                    comp("B"),
                    UmlClass(id = "C", name = "C", parts = parts),
                    *connectors.toTypedArray(),
                )
            val doc = parse(result.xml)
            doc.componentNode("A").childElements("ownedAttribute").size shouldBe OmgComponentBuilder.MAX_PORTS
            doc.byName("uml:Class", "C").childElements("ownedAttribute").size shouldBe OmgComponentBuilder.MAX_PARTS
            doc.ofType("uml:Connector").size shouldBe OmgComponentBuilder.MAX_CONNECTORS
            result.warnings.any { it.contains("beyond the limit of ${OmgComponentBuilder.MAX_PORTS}") } shouldBe true
            result.warnings.any { it.contains("beyond the limit of ${OmgComponentBuilder.MAX_PARTS}") } shouldBe true
            result.warnings.any { it.contains("beyond the limit of ${OmgComponentBuilder.MAX_CONNECTORS}") } shouldBe true
        }

        test("limits: too many components and too deep nesting") {
            val many = (0..OmgComponentBuilder.MAX_COMPONENTS).map { comp("K$it") }
            val result = export(*many.toTypedArray())
            parse(result.xml).ofType("uml:Component").size shouldBe OmgComponentBuilder.MAX_COMPONENTS
            result.warnings.any { it.contains("components; the rest is left out") } shouldBe true

            var deep = comp("d0")
            for (i in 1..OmgXmi.MAX_PACKAGE_DEPTH + 2) deep = comp("d$i", nested = listOf(deep))
            shouldThrow<OmgXmiUnsupportedModelException> { export(deep) }.message shouldContain "nested deeper"

            var ok = comp("e0")
            for (i in 1..200) ok = comp("e$i", nested = listOf(ok))
            checked(export(ok))
        }

        test("the same component id twice terminates and keeps unique xmi ids") {
            val result = export(comp("A", nested = listOf(comp("A", ports = listOf(port("A", "p"))))), conn("c", "A::p", "A"))
            parse(result.xml)
            result.warnings.any { it.contains("duplicate id 'A'") } shouldBe true
        }

        test("without components the output is the same as before: no component text, no assembly") {
            val result = export(UmlClass(id = "A", name = "A"))
            result.xml shouldNotContain "Assembly"
            result.warnings shouldBe emptyList()
        }
    })
