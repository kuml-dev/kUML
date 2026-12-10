package dev.kuml.layout.bridge

import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutDirection
import dev.kuml.uml.Multiplicity
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlAssociationEnd
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTypeRef
import dev.kuml.uml.Visibility
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/**
 * Tests für die V2.x-"Connection-aware Sizing"-Heuristik in
 * [UmlContentSizeProvider]: Knoten mit vielen ein-/ausgehenden Kanten wachsen
 * auf der Seite, an der ELK voraussichtlich die Kanten andocken lässt.
 */
class UmlContentSizeProviderTest :
    FunSpec({

        // Baseline class — no connections, used to read out the un-puffered size.
        val baseline = UmlClass(id = "Base", name = "Base")

        // Hub class — same content as baseline, but many incoming associations.
        val hub = UmlClass(id = "Hub", name = "Hub")
        val spoke1 = UmlClass(id = "S1", name = "S1")
        val spoke2 = UmlClass(id = "S2", name = "S2")
        val spoke3 = UmlClass(id = "S3", name = "S3")

        fun assoc(
            id: String,
            sourceId: String,
            targetId: String,
        ): UmlAssociation =
            UmlAssociation(
                id = id,
                ends =
                    listOf(
                        UmlAssociationEnd(typeId = sourceId),
                        UmlAssociationEnd(typeId = targetId),
                    ),
            )

        val hubDiagram =
            KumlDiagram(
                name = "Hub",
                elements =
                    listOf(
                        baseline,
                        hub,
                        spoke1,
                        spoke2,
                        spoke3,
                        assoc("a1", "S1", "Hub"),
                        assoc("a2", "S2", "Hub"),
                        assoc("a3", "S3", "Hub"),
                    ),
            )

        test("Knoten ohne Kanten bekommt keinen Anschluss-Puffer (TopToBottom)") {
            val provider = UmlContentSizeProvider(diagram = hubDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            // Bekanntes Baseline-Format: DEFAULT_W × DEFAULT_H für eine namenlose
            // Klasse — hier kommt 4-Buchstaben-Name + Defaults raus.
            (baseSize.width >= UmlContentSizeProvider.DEFAULT_W) shouldBe true
            (baseSize.height >= UmlContentSizeProvider.DEFAULT_H) shouldBe true
        }

        test("TopToBottom-Layout: Hub-Knoten wächst horizontal (Breite > Baseline)") {
            val provider = UmlContentSizeProvider(diagram = hubDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            val hubSize = provider.sizeOf(elementId = "Hub", elementKind = "UmlClass")
            // 3 Kanten × 14 px = 42 px extra Breite, Höhe unverändert.
            hubSize.width shouldBeGreaterThan baseSize.width
            hubSize.height shouldBe baseSize.height
            (hubSize.width - baseSize.width) shouldBe 3 * UmlContentSizeProvider.CONNECTION_PUFFER_PX
        }

        test("LeftToRight-Layout: Hub-Knoten wächst vertikal (Höhe > Baseline)") {
            val provider = UmlContentSizeProvider(diagram = hubDiagram, layoutDirection = LayoutDirection.LeftToRight)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            val hubSize = provider.sizeOf(elementId = "Hub", elementKind = "UmlClass")
            // 3 Kanten × 14 px = 42 px extra Höhe, Breite unverändert.
            hubSize.height shouldBeGreaterThan baseSize.height
            hubSize.width shouldBe baseSize.width
            (hubSize.height - baseSize.height) shouldBe 3 * UmlContentSizeProvider.CONNECTION_PUFFER_PX
        }

        test("Puffer ist auf CONNECTION_PUFFER_MAX_PX gedeckelt") {
            // 30 Kanten würden roh 420 px ergeben — der Deckel greift bei 200 px.
            val spokes = (1..30).map { UmlClass(id = "S$it", name = "S$it") }
            val assocs = spokes.map { assoc(id = "a-${it.id}", sourceId = it.id, targetId = "Hub") }
            val megaHubDiagram =
                KumlDiagram(
                    name = "MegaHub",
                    elements = listOf(baseline, hub) + spokes + assocs,
                )
            val provider = UmlContentSizeProvider(diagram = megaHubDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            val hubSize = provider.sizeOf(elementId = "Hub", elementKind = "UmlClass")
            (hubSize.width - baseSize.width) shouldBe UmlContentSizeProvider.CONNECTION_PUFFER_MAX_PX
        }

        test("Self-Loops zählen als 2 Kanten") {
            val selfish = UmlClass(id = "Selfish", name = "Selfish")
            val selfishDiagram =
                KumlDiagram(
                    name = "Selfish",
                    elements =
                        listOf(
                            baseline,
                            selfish,
                            assoc("self", "Selfish", "Selfish"),
                        ),
                )
            val provider = UmlContentSizeProvider(diagram = selfishDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            val selfSize = provider.sizeOf(elementId = "Selfish", elementKind = "UmlClass")
            // 2 Endpunkte derselben Self-Loop-Association → 2 × 14 px = 28 px.
            (selfSize.width - baseSize.width) shouldBe 2 * UmlContentSizeProvider.CONNECTION_PUFFER_PX
        }

        test("Generalization-Kante zählt wie eine normale Assoziation") {
            val child = UmlClass(id = "Child", name = "Child")
            val parent = UmlClass(id = "Parent", name = "Parent")
            val genDiagram =
                KumlDiagram(
                    name = "Gen",
                    elements =
                        listOf(
                            baseline,
                            child,
                            parent,
                            UmlGeneralization(id = "g1", specificId = "Child", generalId = "Parent"),
                        ),
                )
            val provider = UmlContentSizeProvider(diagram = genDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = "Base", elementKind = "UmlClass")
            val childSize = provider.sizeOf(elementId = "Child", elementKind = "UmlClass")
            val parentSize = provider.sizeOf(elementId = "Parent", elementKind = "UmlClass")
            (childSize.width - baseSize.width) shouldBe UmlContentSizeProvider.CONNECTION_PUFFER_PX
            (parentSize.width - baseSize.width) shouldBe UmlContentSizeProvider.CONNECTION_PUFFER_PX
        }

        test("Default-Konstruktor nimmt TopToBottom an (Backward-Compat)") {
            val providerDefault = UmlContentSizeProvider(diagram = hubDiagram)
            val providerExplicit = UmlContentSizeProvider(diagram = hubDiagram, layoutDirection = LayoutDirection.TopToBottom)
            providerDefault.sizeOf(elementId = "Hub", elementKind = "UmlClass") shouldBe
                providerExplicit.sizeOf(elementId = "Hub", elementKind = "UmlClass")
        }

        // ADR-0017: plain display-label stereotype on an attribute (`stereotypes += "Column"`,
        // no profile/appliedStereotypes involved) must widen the class box just like an
        // appliedStereotype does — otherwise StereotypeHelper.featureStereotypeTspan() renders
        // a «Column» prefix the layout never made room for, and the line overflows the box.
        // Isolate the effect: same class name, same attribute name/type, only the stereotype
        // prefix differs between the two classes.
        test("Attribut mit plain Stereotyp verbreitert die Klassenbox gegenüber gleicher Klasse ohne Stereotyp") {
            fun classWith(stereotypes: List<String>) =
                UmlClass(
                    id = "C-${stereotypes.size}",
                    name = "WithPlainStereo",
                    attributes =
                        listOf(
                            dev.kuml.uml.UmlProperty(
                                id = "attr-${stereotypes.size}",
                                name = "name",
                                type = dev.kuml.uml.UmlTypeRef(name = "String"),
                                stereotypes = stereotypes,
                            ),
                        ),
                )
            val withoutStereo = classWith(emptyList())
            val withStereo = classWith(listOf("Column"))
            val plainDiagram = KumlDiagram(name = "PlainStereo", elements = listOf(withoutStereo, withStereo))
            val provider = UmlContentSizeProvider(diagram = plainDiagram, layoutDirection = LayoutDirection.TopToBottom)
            val baseSize = provider.sizeOf(elementId = withoutStereo.id, elementKind = "UmlClass")
            val stereoSize = provider.sizeOf(elementId = withStereo.id, elementKind = "UmlClass")
            stereoSize.width shouldBeGreaterThan baseSize.width
        }

        // ADR-0017 Wave D: an association class shares its box-sizing math with UmlClass
        // (both delegate to the same classLikeSize kernel) but additionally counts a
        // connection for its own tether (ASSOCIATION_CLASS_ANCHOR_SUFFIX), on top of the
        // two connections its ends contribute to the *other* nodes.
        test("association class box size matches an equally-filled UmlClass plus one tether connection step") {
            val attrs = listOf(UmlProperty(id = "ac::votes", name = "votes", type = UmlTypeRef(name = "Int")))
            val ops = listOf(UmlOperation(id = "ac::recount", name = "recount"))
            val equivalentClass = UmlClass(id = "PlainEquivalent", name = "Tally", attributes = attrs, operations = ops)
            val ac =
                UmlAssociationClass(
                    id = "Tally",
                    name = "Tally",
                    ends = listOf(UmlAssociationEnd(typeId = "Party"), UmlAssociationEnd(typeId = "District")),
                    attributes = attrs,
                    operations = ops,
                )
            val diagram =
                KumlDiagram(
                    name = "AC",
                    elements =
                        listOf(
                            equivalentClass,
                            UmlClass(id = "Party", name = "Party"),
                            UmlClass(id = "District", name = "District"),
                            ac,
                        ),
                )
            val provider = UmlContentSizeProvider(diagram = diagram, layoutDirection = LayoutDirection.TopToBottom)
            val plainSize = provider.sizeOf(elementId = "PlainEquivalent", elementKind = "UmlClass")
            val acSize = provider.sizeOf(elementId = "Tally", elementKind = "UmlAssociationClass")
            (acSize.width - plainSize.width) shouldBe UmlContentSizeProvider.CONNECTION_PUFFER_PX
            acSize.height shouldBe plainSize.height
        }

        test("association class with != 2 ends is sized without throwing (defensive)") {
            val degenerate = UmlAssociationClass(id = "Broken", name = "Broken", ends = listOf(UmlAssociationEnd(typeId = "Only")))
            val diagram = KumlDiagram(name = "Degenerate", elements = listOf(degenerate))
            val provider = UmlContentSizeProvider(diagram = diagram, layoutDirection = LayoutDirection.TopToBottom)
            val size = provider.sizeOf(elementId = "Broken", elementKind = "UmlAssociationClass")
            (size.width >= UmlContentSizeProvider.DEFAULT_W) shouldBe true
        }

        test("multiplicity and readOnly widen the box; hidden visibility never does") {
            fun width(
                decorated: Boolean,
                showVisibility: Boolean = true,
            ): Float {
                val attribute =
                    UmlProperty(
                        id = "a",
                        name = "aRatherLongNeutralAttributeName",
                        type = UmlTypeRef(name = "SomeNeutralType"),
                        multiplicity = if (decorated) Multiplicity(lower = 0, upper = 1) else Multiplicity(),
                        isReadOnly = decorated,
                    )
                val diagram =
                    KumlDiagram(
                        name = "W",
                        elements = listOf(UmlClass(id = "C", name = "C", attributes = listOf(attribute))),
                        config = ClassDiagramConfig(showVisibility = showVisibility),
                    )
                return UmlContentSizeProvider(diagram = diagram).sizeOf(elementId = "C", elementKind = "UmlClass").width
            }

            width(decorated = false) shouldBeGreaterThan UmlContentSizeProvider.DEFAULT_W
            width(decorated = true) shouldBeGreaterThan width(decorated = false)
            width(decorated = true) shouldBeGreaterThan width(decorated = true, showVisibility = false)
        }
        test("UML-0016: inherited members grow the box by exactly their lines; switch off changes nothing") {
            fun prop(name: String) =
                UmlProperty(id = "p$name", name = name, visibility = Visibility.PUBLIC, type = UmlTypeRef(name = "Int"))

            val parent =
                UmlClass(
                    id = "Parent",
                    name = "Parent",
                    attributes = listOf(prop("alpha"), prop("aVeryLongInheritedAttributeNameThatDominatesTheWidth")),
                    operations = listOf(UmlOperation(id = "oRun", name = "run")),
                )
            val child = UmlClass(id = "Child", name = "Child")
            val generalization = UmlGeneralization(id = "g", specificId = "Child", generalId = "Parent")

            fun size(
                on: Boolean,
                id: String,
                elements: List<dev.kuml.core.model.KumlElement>,
            ) = UmlContentSizeProvider(
                diagram = KumlDiagram(name = "I", elements = elements, config = ClassDiagramConfig(showInheritedMembers = on)),
            ).sizeOf(elementId = id, elementKind = "UmlClass")

            val all = listOf(parent, child, generalization)
            val off = size(on = false, id = "Child", elements = all)
            val on = size(on = true, id = "Child", elements = all)

            // The same box with three own lines (two attributes, one operation) is the reference for the height.
            val lonely =
                UmlClass(id = "Child", name = "Child", attributes = parent.attributes, operations = parent.operations)
            val ownBase = size(on = false, id = "Child", elements = listOf(child))
            val ownThree = size(on = false, id = "Child", elements = listOf(lonely))
            (on.height - off.height) shouldBe (ownThree.height - ownBase.height)
            on.width shouldBeGreaterThan off.width

            // Switch off: identical to a diagram without any switch.
            size(on = false, id = "Child", elements = all) shouldBe
                UmlContentSizeProvider(
                    diagram = KumlDiagram(name = "I", elements = all),
                ).sizeOf(elementId = "Child", elementKind = "UmlClass")
        }
    })
