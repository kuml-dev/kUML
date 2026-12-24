package dev.kuml.layout.bridge

import dev.kuml.core.model.ActivityDiagramConfig
import dev.kuml.core.model.ActivityOrientation
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.layout.EdgeHints
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EndpointRef
import dev.kuml.layout.GroupId
import dev.kuml.layout.Insets
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.LayoutEdge
import dev.kuml.layout.LayoutGraph
import dev.kuml.layout.LayoutGroup
import dev.kuml.layout.LayoutHints
import dev.kuml.layout.LayoutNode
import dev.kuml.layout.NodeId
import dev.kuml.layout.PortId
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry
import dev.kuml.uml.GeneralizationSets
import dev.kuml.uml.PseudostateKind
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlConnectorEnds
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlExceptionHandler
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlFinalState
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlGeneralizationSet
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPseudostate
import dev.kuml.uml.UmlRelationship
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlUseCaseSubject
import dev.kuml.uml.UmlVertex
import dev.kuml.uml.displayLabel
import dev.kuml.uml.labelLines

/**
 * Übersetzt ein UML-Diagramm in einen [LayoutGraph].
 *
 * Liest `kuml.layout.*` aus den Element-`metadata`-Maps und materialisiert
 * sie als [LayoutNode.hints] (NodeHints). Beziehungen werden zu [LayoutEdge].
 * UML-Packages werden zu [LayoutGroup]s (V1: keine Verschachtelung).
 *
 * Diagrammtypen: Class, Component, UseCase, State. Sequenzdiagramme sind
 * nicht im Scope — sie haben ihre eigene Pipeline.
 *
 * Beispiel:
 * ```kotlin
 * val graph = UmlLayoutBridge.toLayoutGraph(diagram)
 * ```
 */
public object UmlLayoutBridge {
    /**
     * Insets eines zusammengesetzten UML-Zustands (Composite State).
     *
     * 28 px Top-Padding: 14 px Name-Label-Baseline + 14 px Atemluft bis zum
     * ersten Substate-Knoten. Seiten und Boden auf 12 px, damit Substates
     * nicht direkt an die Composite-Wand stoßen.
     */
    internal val COMPOSITE_STATE_INSETS: Insets = Insets(top = 28f, right = 12f, bottom = 12f, left = 12f)

    /**
     * Insets eines UML-Pakets (Folder-Tab + Name-Bereich oben).
     *
     * 18 px Tab-Höhe (siehe `KumlSvgRenderer.renderPackageGroup`) plus 10 px
     * Atemluft bis zum ersten Member-Knoten = 28 px Top-Padding. Seiten und
     * Boden kriegen 12 px, damit Klassenboxen nicht direkt an die Paket-Wand
     * stoßen.
     */
    internal val PACKAGE_GROUP_INSETS: Insets = Insets(top = 28f, right = 12f, bottom = 12f, left = 12f)

    /**
     * Insets einer UML-Use-Case-Subject-Box (Systemgrenze).
     *
     * 28 px Top-Padding: 18 px für den Namens-Label (Text-Baseline bei y=18)
     * plus 10 px Atemluft bis zum ersten enthaltenen Use-Case-Ellipsen-Rand.
     * Seiten und Boden bekommen 20 px, damit Ellipsen nicht an den Rand stoßen.
     */
    internal val USE_CASE_SUBJECT_INSETS: Insets = Insets(top = 28f, right = 20f, bottom = 20f, left = 20f)

    /**
     * Insets eines Deployment-Node-Groups (3-D-Cube-Rahmen mit Stereotyp + Name oben).
     *
     * Der `renderUmlNode`-Renderer zeichnet:
     *  - Oberes 3-D-Dach: 8 px (depth)
     *  - Stereotyp-Text bei cy = depth + 16 = 24 px (Baseline)
     *  - Name-Text bei cy = 38 px (Baseline, wenn Stereotyp vorhanden)
     *  - Plus ~8 px Atemluft bis zum ersten Kindknoten → Top-Padding = 50 px
     *
     * Seiten und Boden: 14 px, damit Kinder nicht direkt an den Rahmen stoßen.
     */
    internal val DEPLOYMENT_NODE_GROUP_INSETS: Insets = Insets(top = 50f, right = 14f, bottom = 14f, left = 14f)

    /**
     * Insets eines UML-State-Machine-Frames.
     *
     * `renderUmlStateMachine` zeichnet:
     *  - Label `stateMachine` oben links (Baseline y = 16)
     *  - State-Machine-Name zentriert (Baseline y = 46, ~18 px Texthöhe → Boden ≈ 50)
     *
     * Top-Padding = 60 px, damit der erste Vertex (typischerweise der Initial-
     * Pseudostate, den ELK horizontal mittig platziert) klar **unter** dem
     * zentrierten Titel beginnt und nicht mit ihm kollidiert. Seiten/Boden
     * 16/24 px wie zuvor.
     */
    internal val STATE_MACHINE_GROUP_INSETS: Insets = Insets(top = 60f, right = 16f, bottom = 24f, left = 16f)

    /** Default-/Fallback-Größe eines UML-Artefakts (Deployment-Diagramm).
     *
     * Passend zu `renderUmlArtifact`: «artifact»-Label bei y=20, Name bei y=36,
     * dog-eared rectangle füllt die gesamte Box. Seit dem Content-aware-Sizing-Fix
     * (Titel-Overflow bei langen Artefakt-Namen) wird die Breite pro Artefakt über
     * `UmlContentSizeProvider.deploymentArtifactSize()` gemessen — nur die Höhe
     * hier bleibt die feste Referenz (analog `BpmnLayoutBridge.DEFAULT_TASK_SIZE`,
     * dessen `.height` `BpmnContentSizeProvider.taskBoxSize()` genauso spiegelt).
     * Ohne einen Content-aware [SizeProvider] (z. B. `SizeProvider.constant()` in
     * Tests) bleibt `.width` weiterhin die bisherige Default-Breite für Artefakte.
     */
    internal val DEPLOYMENT_ARTIFACT_SIZE: Size = Size(width = 120f, height = 52f)

    // ── UML 2.x Activity-Diagramm: per-Kind Default-Größen (V2.0.46) ──
    //
    // Die `dev.kuml.io.svg.uml.renderUmlActivityNode`-SVG-Routine zeichnet
    // INITIAL/ACTIVITY_FINAL/FLOW_FINAL als kleine Kreise (r = 10 bzw. 12)
    // und DECISION/MERGE als bounds-füllende Raute. Wenn das Layout pro
    // Knoten die Default-160×80-Box reserviert, ist die gezeichnete Form
    // entweder ein winziger Kreis in einer riesigen leeren Box (Pseudo-
    // Knoten) oder eine bounds-füllende Riesen-Raute (Decision). In beiden
    // Fällen enden Kanten an der **Bounding-Box-Kante**, also weit
    // außerhalb des sichtbaren Shapes — Pfeile „schweben". Diese Konstanten
    // geben dem `UmlLayoutBridge` Activity-Pfad realistische Default-Größen,
    // damit die Bounding-Box etwa dem sichtbaren Shape entspricht.

    /**
     * Default-Größe (quadratisch) für Pseudo- und Schaltknoten in UML-1.1-
     * Activity-Diagrammen: Initial (10-px-Kreis), Activity-Final (12-px-
     * Donut), Flow-Final (10-px-Kreis mit X), Decision / Merge (bounds-
     * füllende Raute). 28 px gibt der Bounding-Box gerade so viel Atem-
     * luft, dass ein 12-px-Final-Kreis bequem hineinpasst.
     */
    public const val ACTIVITY_PSEUDO_SIZE: Float = 28f

    /** Width per character of a handler label (estimate), for the room the layout reserves next to a handler line. */
    private const val HANDLER_LABEL_CHAR_PX: Float = 6.2f

    /**
     * Default-Breite einer Action- oder Object-Node-Box in einem UML-1.1-
     * Activity-Diagramm. 160 px reicht für Standard-Action-Namen ohne
     * Wort-Wrap (V2.x bringt content-aware Sizing analog zur
     * [UmlContentSizeProvider]-Heuristik für Klassendiagramme).
     */
    public const val ACTIVITY_ACTION_WIDTH: Float = 160f

    /** Default-Höhe einer Action- oder Object-Node-Box (V2.0.46). */
    public const val ACTIVITY_ACTION_HEIGHT: Float = 60f

    /**
     * Default-Breite einer Fork-/Join-Synchronisations-Bar. Die SVG-Routine
     * zeichnet einen 8-px-Balken zentriert in der Bounds — eine breite Bar
     * gibt der ELK-Engine genug Andock-Fläche für die typischerweise drei
     * bis fünf parallelen Edges einer Fork.
     */
    public const val ACTIVITY_BAR_WIDTH: Float = 120f

    /**
     * Default-Höhe einer Fork-/Join-Bar. 12 px sorgt für 2 px Atemluft
     * unter und über dem gezeichneten 8-px-Balken.
     */
    public const val ACTIVITY_BAR_HEIGHT: Float = 12f

    /**
     * ID-Suffix der unsichtbaren Anker-Kante einer [UmlAssociationClass].
     *
     * Eine Assoziationsklasse ist gleichzeitig Knoten (Klassenbox) und Kante
     * (Assoziationslinie) unter derselben Element-ID. Damit ELK die Klassenbox
     * in der Naehe ihrer Assoziationslinie platziert, wird zusaetzlich eine
     * dritte, rein layout-interne Kante von der Assoziationsklasse zu ihrem
     * ersten Ende emittiert -- eine reine Schwerkraft-Kante ohne visuelles
     * Gegenstueck.
     *
     * Das Suffix ist im ID-Alphabet von UmlIds nicht erzeugbar (`#` kommt in
     * keinem der dort erzeugten Muster vor), kollidiert also nie mit einer
     * echten Element-ID. KumlSvgRenderer ueberspringt eine unbekannte
     * Kanten-ID beim Rendern still -- die Anker-Kante wird daher nie
     * gezeichnet.
     */
    internal const val ASSOCIATION_CLASS_ANCHOR_SUFFIX: String = "#assocClassAnchor"

    /** Label of a parameter node (UML-0076): the parameter's label, else the node name. */
    private fun activityParameterLabel(
        diagram: KumlDiagram,
        node: UmlActivityNode,
    ): String {
        val parameterId = node.parameterId
        val parameter =
            if (parameterId == null) {
                null
            } else {
                // UML-0077: any activity may own the parameter (several frames).
                diagram.elements
                    .asSequence()
                    .filterIsInstance<UmlActivity>()
                    .flatMap { it.parameters.asSequence() }
                    .firstOrNull { it.id == parameterId }
            }
        return parameter?.displayLabel() ?: node.name
    }

    /**
     * The layout flow of an activity diagram, derived as [DiagramLayoutSetup] does (`config.orientation`, then the
     * `layout { }` direction). The SVG renderer passes it to the frame fit so that expansion nodes and edges match.
     */
    public fun expansionFlowOf(diagram: KumlDiagram): LayoutDirection {
        val config = diagram.config as? ActivityDiagramConfig
        val base =
            if (config?.orientation == ActivityOrientation.LEFT_RIGHT) LayoutDirection.LeftToRight else LayoutDirection.TopToBottom
        return LayoutSpecRunner.hintsWith(base = LayoutHints.DEFAULT.copy(direction = base), spec = diagram.layout).direction
    }

    /**
     * Übersetzt [diagram] in einen [LayoutGraph].
     *
     * Elemente in [KumlDiagram.elements] werden wie folgt verarbeitet:
     * - [UmlPackage] → [LayoutGroup] (parent = null, V1: keine Verschachtelung);
     *   direkte Members werden zu [LayoutNode] mit gesetztem groupId.
     * - Weitere [UmlNamedElement]-Subtypen (außer [UmlPackage]) → [LayoutNode].
     * - [UmlRelationship]-Subtypen → [LayoutEdge] (EdgeHints.NONE in V1).
     * - Alles andere wird schweigend ignoriert.
     *
     * @param diagram Das zu übersetzende UML-Diagramm.
     * @param sizeProvider Liefert die intrinsische Größe pro Knoten. Default:
     *   [UmlContentSizeProvider] — content-aware sizing so classifiers with
     *   attributes/operations don't render at a fixed 160×80 box regardless
     *   of content. Previously defaulted to [SizeProvider.constant]; only
     *   `kuml-cli` opted into content-aware sizing explicitly, so every other
     *   render pipeline (web, desktop, gradle-plugin, mcp, ai-tools,
     *   markdown, asciidoc, widget-compose) silently rendered fixed-size UML
     *   class boxes that could overflow with any real content. Callers that
     *   need a specific [LayoutDirection] for sizing should still pass
     *   `UmlContentSizeProvider(diagram, direction)` explicitly.
     */

    public fun toLayoutGraph(
        diagram: KumlDiagram,
        sizeProvider: SizeProvider = UmlContentSizeProvider(diagram = diagram),
    ): LayoutGraph {
        // UML-0027: bound-name bindings are titles, not edges; a template that only served them is not a node.
        // UML-0093: structured activity nodes and interruptible regions become compound groups; edges that end at a
        // structured node move to its entry/exit child. Empty (and nothing changes) without regions and structured nodes.
        val bound = UmlEmbeddedActionView.apply(UmlBoundNameView.apply(diagram))
        val clusterAnalysis = UmlActClusterLayout.analyze(bound.elements)

        @Suppress("NAME_SHADOWING")
        val diagram = if (clusterAnalysis.isEmpty) bound else bound.copy(elements = clusterAnalysis.remapped)
        val nodes = mutableListOf<LayoutNode>()
        val edges = mutableListOf<LayoutEdge>()
        val groups = mutableListOf<LayoutGroup>()
        // UML-0053: n-ary associations are registered after all nodes, once the visible end classifiers are known.
        val naryAssociations = mutableListOf<UmlAssociation>()

        // Pre-pass: collect port names per component for connector-endpoint
        // splitting (componentId::portName → nodeId+portId). Walks packages,
        // sub-packages and nested components transitively.
        val componentPorts: Map<String, Set<String>> = collectComponentPorts(diagram)

        // Pre-pass: arrowhead choice of the generalization set members (UML-0002).
        val setHints: Map<String, EdgeHints> = generalizationSetHints(diagram)

        // Pre-pass: collect IDs of nested-part components (i.e. components that
        // appear as nestedComponents of another component). These are NOT top-level
        // ELK nodes — they are drawn by the SVG renderer inside their parent box.
        // UmlConnectors whose BOTH endpoints resolve to nested-part node IDs are
        // "internal connectors" that must NOT become LayoutEdges — the SVG renderer
        // draws them with pure math inside the parent's local coordinate frame.
        // Also includes the parent component id for boundary ports
        // (e.g. "OrderService::api" → nodeId="OrderService", which IS a top-level
        // ELK node and must NOT be filtered).
        val nestedPartIds: Set<String> = collectNestedPartIds(diagram)
        // UML-0009: parts of a class are not layout nodes.
        val partOwners = UmlConnectorEnds.partOwnersById(diagram.elements)

        // Note: boundary-to-boundary connectors (both endpoint nodeIds resolve to the
        // SAME top-level component, e.g. "OrderService::api1" → "OrderService::api2")
        // are excluded from ELK unconditionally — see the same-node guard below at the
        // UmlConnector filter. This covers both composite-structure parents (with nested
        // parts) and flat components (no nested parts), preventing spurious ELK self-edges.

        // Pre-pass: collect UmlUseCaseSubject elements → LayoutGroups and build
        // a reverse map (useCaseId → groupId) so that individual UmlUseCase nodes
        // receive the correct groupId when encountered in the main loop below.
        // Must run before the main loop because the subject may appear after its
        // contained use cases in diagram.elements.
        val useCaseGroupMap = mutableMapOf<String, GroupId>()
        for (element in diagram.elements) {
            if (element is UmlUseCaseSubject) {
                val groupId = GroupId(element.id)
                groups.add(
                    LayoutGroup(
                        id = groupId,
                        parent = null,
                        padding = USE_CASE_SUBJECT_INSETS,
                        layoutAsCompound = true,
                    ),
                )
                for (ucId in element.useCaseIds) {
                    useCaseGroupMap[ucId] = groupId
                }
            }
        }

        // UML-0077: several or nested activity frames become compound groups (outer before inner); nodes get the group
        // of the frame that owns them. A diagram with one frame and no owner reference keeps the legacy path.
        val framedGroups = mutableMapOf<String, GroupId>()
        if (dev.kuml.uml.ActivityFrames
                .mode(diagram.elements) == dev.kuml.uml.ActivityFrames.Mode.GROUPED
        ) {
            val ownership = UmlActivityFrameGeometry.ownership(diagram.elements)
            for (activity in ownership.activities) {
                val padding =
                    UmlActivityFrameGeometry.groupPadding(activity = activity, elements = diagram.elements) { n ->
                        UmlContentSizeProvider.activityParameterWidth(activityParameterLabel(diagram = diagram, node = n))
                    }
                groups.add(
                    LayoutGroup(
                        id = GroupId(activity.id),
                        parent = ownership.parentOf[activity.id]?.let(::GroupId),
                        padding = padding,
                        layoutAsCompound = true,
                        minSize =
                            Size(
                                width =
                                    UmlActivityFrameGeometry.minFrameWidth(
                                        activity = activity,
                                        elements = diagram.elements,
                                    ) + padding.left +
                                        padding.right,
                                height = padding.top + padding.bottom,
                            ),
                    ),
                )
            }
            for ((nodeId, activityId) in ownership.nodeOwner) framedGroups[nodeId] = GroupId(activityId)
        }
        if (!clusterAnalysis.isEmpty) {
            val clusterNames =
                diagram.elements
                    .filterIsInstance<UmlActivityNode>()
                    .filter { it.id in clusterAnalysis.clusters }
                    .associate { it.id to it.name }
            groups.addAll(
                UmlActClusterLayout.groups(
                    analysis = clusterAnalysis,
                    nameOf = { clusterNames[it].orEmpty() },
                    flow = expansionFlowOf(diagram),
                ) { framedGroups[it] },
            )
        }

        // Nacharbeit 39: a sequence diagram keeps notes out of the graph. The lifelines are fixed columns, and a comment node with
        // an edge to a lifeline would let ELK move them; the renderer places the notes after the layout (SeqNotePlacer).
        val isSequence = diagram.elements.any { it is UmlInteraction }
        for (element in diagram.elements) {
            if (isSequence && (element is UmlComment || element is dev.kuml.uml.UmlCommentLink)) continue
            when (element) {
                is UmlPackage -> {
                    // V1: max. 1 Ebene — Package wird zur Group, Members zu Nodes.
                    // Top-Padding reserviert Platz für den UML-Folder-Tab + Paketnamen,
                    // damit der KumlSvgRenderer die Tab-Lasche zeichnen kann, ohne dass
                    // Mitglieds-Klassen darunter geclippt werden. Side/bottom auf 12,
                    // top auf 28 (Tab-Höhe 18 + 10 px Atemluft zum ersten Member-Knoten).
                    val groupId = GroupId(element.id)
                    groups.add(
                        LayoutGroup(
                            id = groupId,
                            parent = null,
                            padding = PACKAGE_GROUP_INSETS,
                            layoutAsCompound = true,
                        ),
                    )
                    for (member in element.members) {
                        when (member) {
                            is UmlPackage -> {
                                // Sub-Package: eigene eigenständige Group ohne parent (V1: keine Verschachtelung)
                                val subGroupId = GroupId(member.id)
                                groups.add(
                                    LayoutGroup(
                                        id = subGroupId,
                                        parent = null,
                                        padding = PACKAGE_GROUP_INSETS,
                                        layoutAsCompound = true,
                                    ),
                                )
                                for (subMember in member.members) {
                                    if (subMember is UmlAssociationClass) {
                                        // Must come BEFORE the `!is UmlPackage && !is UmlRelationship`
                                        // filter below — UmlAssociationClass IS a UmlRelationship, so
                                        // without this branch it falls through that filter entirely
                                        // (no node, no edges, no tether) instead of getting the same
                                        // node+2-edges registration the 1-level and top-level branches
                                        // already give it. See ASSOCIATION_CLASS_ANCHOR_SUFFIX KDoc.
                                        addAssociationClass(
                                            ac = subMember,
                                            groupId = subGroupId,
                                            sizeProvider = sizeProvider,
                                            nodes = nodes,
                                            edges = edges,
                                        )
                                    } else if (subMember !is UmlPackage &&
                                        subMember !is UmlRelationship &&
                                        subMember !is UmlGeneralizationSet
                                    ) {
                                        nodes.add(
                                            LayoutNode(
                                                id = NodeId(subMember.id),
                                                intrinsicSize =
                                                    sizeProvider.sizeOf(
                                                        elementId = subMember.id,
                                                        elementKind = subMember::class.simpleName ?: "Unknown",
                                                    ),
                                                hints = HintsReader.read(subMember.metadata),
                                                groupId = subGroupId,
                                            ),
                                        )
                                    }
                                }
                            }
                            is UmlGeneralizationSet -> {
                                // UML-0056: a set owned by a package is neither a node nor an edge.
                            }
                            is UmlAssociationClass -> {
                                // Must come BEFORE the generic `is UmlRelationship` branch below —
                                // UmlAssociationClass also matches it, which would register only
                                // an edge and silently drop the classifier box. See ASSOCIATION_CLASS_ANCHOR_SUFFIX KDoc.
                                addAssociationClass(
                                    ac = member,
                                    groupId = groupId,
                                    sizeProvider = sizeProvider,
                                    nodes = nodes,
                                    edges = edges,
                                )
                            }
                            is UmlRelationship -> {
                                // Relationships inside packages are treated as edges
                                val endpoints = EndpointResolver.resolveWithPorts(relationship = member, componentPorts = componentPorts)
                                if (endpoints != null) {
                                    edges.add(toEdge(edgeId = member.id, endpoints = endpoints, relationship = member, setHints = setHints))
                                }
                            }
                            is dev.kuml.uml.UmlInstanceSpecification ->
                                if (member.deployedInstances.isEmpty()) {
                                    nodes.add(
                                        LayoutNode(
                                            id = NodeId(member.id),
                                            intrinsicSize =
                                                sizeProvider.sizeOf(elementId = member.id, elementKind = "UmlInstanceSpecification"),
                                            hints = HintsReader.read(member.metadata),
                                            groupId = groupId,
                                        ),
                                    )
                                } else {
                                    addDeploymentInstance(
                                        instance = member,
                                        parentGroupId = groupId,
                                        nodes = nodes,
                                        groups = groups,
                                        sizeProvider = sizeProvider,
                                    )
                                }
                            else -> {
                                // Regular named element inside a package
                                nodes.add(
                                    LayoutNode(
                                        id = NodeId(member.id),
                                        intrinsicSize =
                                            sizeProvider.sizeOf(
                                                elementId = member.id,
                                                elementKind = member::class.simpleName ?: "Unknown",
                                            ),
                                        hints = HintsReader.read(member.metadata),
                                        groupId = groupId,
                                    ),
                                )
                            }
                        }
                    }
                }
                is UmlAssociationClass -> {
                    // Must come BEFORE the generic `is UmlRelationship` branch below —
                    // UmlAssociationClass also matches it, which would register only an
                    // edge and silently drop the classifier box (no class box in the
                    // diagram). It also matches `is UmlNamedElement` further below, which
                    // would register only a node with no association line at all. See
                    // ASSOCIATION_CLASS_ANCHOR_SUFFIX KDoc for the one-ID, two-roles design.
                    addAssociationClass(ac = element, groupId = null, sizeProvider = sizeProvider, nodes = nodes, edges = edges)
                }
                is UmlRelationship -> {
                    // Skip UmlConnectors whose BOTH endpoint nodeIds are nested
                    // parts — these are "internal connectors" drawn by the SVG
                    // renderer inside the parent component's local frame.
                    // A boundary-port connector (e.g. "OrderService::api" → nodeId
                    // "OrderService") has at least one top-level node id, so it
                    // only qualifies as internal if BOTH resolved nodeIds are in
                    // the nested-part set.
                    if (element is UmlAssociation && element.ends.size >= 3) {
                        naryAssociations += element
                    } else if (element is UmlConnector) {
                        val endpoints = EndpointResolver.resolveWithPorts(relationship = element, componentPorts = componentPorts)
                        if (UmlConnectorEnds.partIdOf(endId = element.end1Id, partOwners = partOwners) != null ||
                            UmlConnectorEnds.partIdOf(endId = element.end2Id, partOwners = partOwners) != null
                        ) {
                            // UML-0009: a connector that touches a part is drawn by the SVG renderer inside the
                            // class box, or reported as not drawn (KUML-UML-W002); never an ELK edge.
                        } else if (endpoints != null &&
                            (
                                endpoints.sourceNodeId in nestedPartIds ||
                                    endpoints.targetNodeId in nestedPartIds
                            )
                        ) {
                            // At least one endpoint is a nested part → internal connector,
                            // skip from ELK graph entirely.
                            // This covers both assembly connectors (part→part, both in
                            // nestedPartIds) and delegation connectors (boundary-port→part,
                            // only the target is a nested part). In either case the SVG
                            // renderer handles drawing inside the parent's local frame.
                        } else if (endpoints != null &&
                            endpoints.sourceNodeId == endpoints.targetNodeId
                        ) {
                            // Both endpoints resolve to the same node
                            // (e.g. "OrderService::api1" → "OrderService::api2",
                            // both resolving to nodeId "OrderService"). This covers:
                            //  • Flat components (no nested parts): boundary-to-boundary
                            //    connectors would produce a meaningless ELK self-edge and
                            //    are not drawn by the SVG renderer either; drop silently.
                            //  • Composite-structure parents (with nested parts): the SVG
                            //    renderer draws these boundary-to-boundary connectors inside
                            //    the parent box via drawInternalConnectors(); routing them
                            //    through ELK as well would cause a double-draw.
                            // In both cases: exclude from ELK unconditionally.
                        } else if (endpoints != null) {
                            edges.add(toEdge(edgeId = element.id, endpoints = endpoints, relationship = element, setHints = setHints))
                        }
                    } else {
                        val endpoints = EndpointResolver.resolveWithPorts(relationship = element, componentPorts = componentPorts)
                        if (endpoints != null) {
                            edges.add(toEdge(edgeId = element.id, endpoints = endpoints, relationship = element, setHints = setHints))
                        }
                    }
                }
                is UmlInteraction -> {
                    // SEQ: one LayoutNode per lifeline, height from message count. No edges —
                    // messages and fragments are rendered directly by KumlSvgRenderer.
                    val maxSeq = element.messages.maxOfOrNull { it.sequence } ?: 0
                    val rowCount = if (maxSeq < 1) 1 else maxSeq
                    // Each non-empty combined-fragment operand reserves one header
                    // band of extra vertical space above its first message (so the
                    // guard is never overpainted by that message's label — see
                    // FRAGMENT_HEADER_BAND in UmlSequenceSvg). Grow the lifeline
                    // height by the total so those bands are not clipped.
                    val msgIds = element.messages.mapTo(HashSet()) { it.id }
                    val operandBandCount =
                        element.fragments.sumOf { frag ->
                            frag.operands.count { op -> op.messageIds.any { it in msgIds } }
                        }
                    val nodeH =
                        Sysml2LayoutBridge.SEQ_LIFELINE_HEAD_HEIGHT +
                            (rowCount + 1) * Sysml2LayoutBridge.SEQ_MESSAGE_ROW_HEIGHT +
                            operandBandCount * Sysml2LayoutBridge.SEQ_FRAGMENT_HEADER_BAND +
                            Sysml2LayoutBridge.SEQ_LIFELINE_TAIL_PADDING
                    for (lifeline in element.lifelines) {
                        // Content-aware width: the header box must be at least wide enough
                        // for the lifeline's own name (single-line, no wrapping) — otherwise
                        // long names (e.g. "Hostsprachen-Compiler") overflow the box. Falls
                        // back to the SEQ_LIFELINE_WIDTH default for short names.
                        val nameWidth =
                            seqHeadLines(name = lifeline.name).maxOf { it.length } * UmlContentSizeProvider.TITLE_CHAR_PX +
                                UmlContentSizeProvider.BOX_H_PADDING
                        val lifelineWidth = minOf(maxOf(Sysml2LayoutBridge.SEQ_LIFELINE_WIDTH, nameWidth), SEQ_HEAD_MAX_WIDTH)
                        nodes.add(
                            LayoutNode(
                                id = NodeId(lifeline.id),
                                intrinsicSize = Size(width = lifelineWidth, height = nodeH),
                            ),
                        )
                    }
                }
                is UmlStateMachine -> {
                    // Create a group for the state machine frame so ELK encloses all vertices
                    val smGroupId = GroupId(element.id)
                    // layoutAsCompound = true so ELK treats the SM frame as a real
                    // compound node.  Without this flag, all vertex nodes (Draft,
                    // Confirmed, …) are placed flat at root and ResultMapper computes
                    // the SM-frame bounds only from those nodes — ignoring nested
                    // composite-state LayoutGroups (e.g. Processing with Picking +
                    // Packing side by side), which causes the SM frame to be too
                    // narrow and the composite state to overflow.
                    groups.add(
                        LayoutGroup(
                            id = smGroupId,
                            parent = null,
                            padding = STATE_MACHINE_GROUP_INSETS,
                            layoutAsCompound = true,
                        ),
                    )

                    // Collect vertices recursively.
                    // Composite states (substates.isNotEmpty()) become a nested LayoutGroup so
                    // ELK positions their substates inside the composite state's bounds.
                    // Simple states and pseudo-states remain flat LayoutNodes in their parent group.
                    fun collectVertices(
                        vertices: List<UmlVertex>,
                        parentGroupId: GroupId,
                    ) {
                        for (vertex in vertices) {
                            if (vertex is UmlState && vertex.substates.isNotEmpty()) {
                                // Composite state → dedicated LayoutGroup nested inside parent
                                val compositeGroupId = GroupId(vertex.id)
                                groups.add(
                                    LayoutGroup(
                                        id = compositeGroupId,
                                        parent = parentGroupId,
                                        padding = COMPOSITE_STATE_INSETS,
                                        layoutAsCompound = true,
                                    ),
                                )
                                collectVertices(vertex.substates, compositeGroupId)
                            } else {
                                val size =
                                    when (vertex) {
                                        is UmlPseudostate -> Size(width = 24f, height = 24f)
                                        is UmlFinalState -> Size(width = 28f, height = 28f)
                                        is UmlState -> sizeProvider.sizeOf(elementId = vertex.id, elementKind = "UmlState")
                                    }
                                nodes.add(
                                    LayoutNode(
                                        id = NodeId(vertex.id),
                                        intrinsicSize = size,
                                        hints =
                                            HintsReader.read(vertex.metadata).let {
                                                if (vertex is UmlPseudostate && vertex.kind == PseudostateKind.INITIAL) {
                                                    it.copy(initialState = true)
                                                } else {
                                                    it
                                                }
                                            },
                                        groupId = parentGroupId,
                                    ),
                                )
                            }
                        }
                    }
                    collectVertices(element.vertices, smGroupId)

                    // Transitions as edges
                    for (transition in element.transitions) {
                        edges.add(
                            LayoutEdge(
                                id = EdgeId(transition.id),
                                source = EndpointRef(nodeId = NodeId(transition.sourceId)),
                                target = EndpointRef(nodeId = NodeId(transition.targetId)),
                                hints = EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE),
                            ),
                        )
                    }
                }
                is UmlUseCaseSubject -> {
                    // Already handled in the pre-pass above (LayoutGroup + useCaseGroupMap).
                    // Do NOT add as a LayoutNode — the subject is the bounding box, not a node.
                }
                is UmlGeneralizationSet -> {
                    // A set is neither a node nor an edge; it only steers the arrowheads of its members.
                }
                is UmlComment -> {
                    // V0.23.1 — UML note. Not a UmlNamedElement (no name/visibility),
                    // so it needs its own branch here instead of falling into the
                    // UmlNamedElement case below. Sized via UmlCommentLayout so wrapped
                    // body text fits; positioned freely by ELK like any other node.
                    // Its dashed anchor line(s) to annotated elements are separate
                    // UmlCommentLink relationships, handled by the UmlRelationship
                    // branch above like any other edge.
                    nodes.add(
                        LayoutNode(
                            id = NodeId(element.id),
                            intrinsicSize = sizeProvider.sizeOf(elementId = element.id, elementKind = "UmlComment"),
                            hints = HintsReader.read(element.metadata),
                        ),
                    )
                }
                is UmlActivity -> {
                    // UML-0076: the activity is a frame; the renderer draws it after the layout. No layout node.
                }
                is UmlActivityNode -> {
                    // V2.0.46: per-kind intrinsic size for activity nodes.
                    //
                    // Before V2.0.46 these fell through to the generic
                    // `is UmlNamedElement` branch below and got the default
                    // 160×80 box for *every* kind — including the Initial
                    // marker (a 10px filled circle) and the Decision diamond
                    // (a polygon that filled the whole bounds). The result
                    // was an oversized diamond that dominated the canvas and
                    // edges that floated in empty space because the
                    // bounding-box edge is far from the actual visible
                    // shape (diamond polygon, small fixed-radius circle).
                    //
                    // Per-kind defaults are aligned with the hard-coded
                    // radii / heights in `dev.kuml.io.svg.uml.renderUmlActivityNode`:
                    //   - INITIAL / ACTIVITY_FINAL / FLOW_FINAL — small
                    //     square containing the 10/12-px pseudo-marker
                    //     circle plus a little breathing room.
                    //   - DECISION / MERGE — same small square so the
                    //     diamond is **no larger than** the pseudo-nodes
                    //     (Vault feedback from
                    //     [[03 Bereiche/kUML/Beispiele/17 UML Activity – Checkout Flow]]).
                    //   - FORK / JOIN — wide thin horizontal synchronisation
                    //     bar (renderer draws the 8-px-thick rect centred
                    //     vertically inside these bounds).
                    //   - ACTION / OBJECT — regular content-bearing box.
                    //
                    // Follow-up fix: ACTION/OBJECT boxes used to get the
                    // hardcoded ACTIVITY_ACTION_WIDTH × ACTIVITY_ACTION_HEIGHT
                    // (160×60) regardless of label length — long action names
                    // ran past the box edge because `renderUmlActivityNode`
                    // draws a single-line, non-wrapping `<text>`. ACTION/OBJECT
                    // now delegate to `sizeProvider.sizeOf(...)` so a
                    // content-aware provider (see `UmlContentSizeProvider`,
                    // which measures `element.name` analogous to its
                    // classifier-box heuristic) can grow the width to fit the
                    // label. PSEUDO/BAR kinds stay hardcoded — they're shape-
                    // constrained, not text-constrained.
                    //
                    // Caveat: callers that pass the plain `SizeProvider.constant()`
                    // (no activity-aware provider — e.g. `McpRenderPipeline`,
                    // `RenderingTools`, `RenderSmokeCheck`, the asciidoc/markdown
                    // doc pipelines) now get its generic 160×80 default for
                    // ACTION/OBJECT instead of the previous hardcoded 160×60 —
                    // a minor, intentional trade-off for routing all activity
                    // sizing through one seam. The primary render path (CLI,
                    // web, desktop, wasm playground) always passes
                    // `UmlContentSizeProvider`, so it gets accurate content-aware
                    // sizing rather than either fallback.
                    val size =
                        when (element.kind) {
                            UmlActivityNodeKind.INITIAL,
                            UmlActivityNodeKind.ACTIVITY_FINAL,
                            UmlActivityNodeKind.FLOW_FINAL,
                            UmlActivityNodeKind.DECISION,
                            UmlActivityNodeKind.MERGE,
                            -> Size(width = ACTIVITY_PSEUDO_SIZE, height = ACTIVITY_PSEUDO_SIZE)
                            UmlActivityNodeKind.FORK,
                            UmlActivityNodeKind.JOIN,
                            -> Size(width = ACTIVITY_BAR_WIDTH, height = ACTIVITY_BAR_HEIGHT)
                            UmlActivityNodeKind.ACTION,
                            UmlActivityNodeKind.OBJECT,
                            UmlActivityNodeKind.DATA_STORE,
                            UmlActivityNodeKind.CALL_BEHAVIOR,
                            UmlActivityNodeKind.SEND_SIGNAL,
                            UmlActivityNodeKind.ACCEPT_EVENT,
                            UmlActivityNodeKind.ACCEPT_TIME_EVENT,
                            UmlActivityNodeKind.CREATE_OBJECT,
                            UmlActivityNodeKind.DESTROY_OBJECT,
                            UmlActivityNodeKind.READ_SELF,
                            UmlActivityNodeKind.VALUE_SPECIFICATION,
                            UmlActivityNodeKind.RAISE_EXCEPTION,
                            UmlActivityNodeKind.BROADCAST_SIGNAL,
                            UmlActivityNodeKind.READ_VARIABLE,
                            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                            UmlActivityNodeKind.CLEAR_VARIABLE,
                            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                            UmlActivityNodeKind.READ_LINK,
                            UmlActivityNodeKind.CREATE_LINK,
                            UmlActivityNodeKind.DESTROY_LINK,
                            UmlActivityNodeKind.CLEAR_ASSOCIATION,
                            UmlActivityNodeKind.CONDITIONAL_NODE,
                            UmlActivityNodeKind.LOOP_NODE,
                            UmlActivityNodeKind.SEQUENCE_NODE,
                            -> sizeProvider.sizeOf(elementId = element.id, elementKind = "UmlActivityNode")
                            // UML-0076: parameter node; the renderer moves it onto the frame edge after the layout.
                            UmlActivityNodeKind.ACTIVITY_PARAMETER ->
                                Size(
                                    width =
                                        UmlContentSizeProvider.activityParameterWidth(
                                            activityParameterLabel(diagram = diagram, node = element),
                                        ),
                                    height = UmlContentSizeProvider.ACTIVITY_PARAMETER_HEIGHT,
                                )
                        }
                    // UML-0093: a structured node with children is a compound group, not a node.
                    if (element.id !in clusterAnalysis.clusters) {
                        nodes.add(
                            LayoutNode(
                                id = NodeId(element.id),
                                intrinsicSize = size,
                                hints = HintsReader.read(element.metadata),
                                groupId =
                                    if (clusterAnalysis.isEmpty) {
                                        framedGroups[element.id]
                                    } else {
                                        UmlActClusterLayout.containerOf(
                                            analysis = clusterAnalysis,
                                            nodeId = element.id,
                                        ) { framedGroups[it] }
                                    },
                            ),
                        )
                    }
                }
                is UmlNode -> {
                    // Deployment diagram node (node / executionEnvironment / device).
                    // If the node has nested children or artifacts it becomes a LayoutGroup
                    // (compound node) so ELK places children inside its bounds. Without
                    // children/artifacts it stays as a plain flat LayoutNode.
                    addDeploymentNode(
                        node = element,
                        parentGroupId = null,
                        nodes = nodes,
                        groups = groups,
                        sizeProvider = sizeProvider,
                    )
                }
                is dev.kuml.uml.UmlInstanceSpecification ->
                    if (element.deployedInstances.isEmpty()) {
                        nodes.add(
                            LayoutNode(
                                id = NodeId(element.id),
                                intrinsicSize =
                                    sizeProvider.sizeOf(
                                        elementId = element.id,
                                        elementKind = "UmlInstanceSpecification",
                                    ),
                                hints = HintsReader.read(element.metadata),
                            ),
                        )
                    } else {
                        addDeploymentInstance(
                            instance = element,
                            parentGroupId = null,
                            nodes = nodes,
                            groups = groups,
                            sizeProvider = sizeProvider,
                        )
                    }
                is UmlNamedElement -> {
                    // Any other named element (classifier, use case, actor, …).
                    // Use-Case nodes that belong to a subject get the matching groupId so
                    // ELK places them inside the compound/group node (= system boundary box).
                    nodes.add(
                        LayoutNode(
                            id = NodeId(element.id),
                            intrinsicSize =
                                sizeProvider.sizeOf(
                                    elementId = element.id,
                                    elementKind = element::class.simpleName ?: "Unknown",
                                ),
                            hints =
                                HintsReader.read(element.metadata).let {
                                    if (element is dev.kuml.uml.UmlClass ||
                                        element is dev.kuml.uml.UmlInterface ||
                                        element is dev.kuml.uml.UmlDataType ||
                                        element is dev.kuml.uml.UmlEnumeration
                                    ) {
                                        it.copy(bandable = true)
                                    } else {
                                        it
                                    }
                                },
                            groupId = useCaseGroupMap[element.id],
                        ),
                    )
                }
                else -> {
                    // Non-UML or non-named elements: silently ignored
                }
            }
        }

        addNaryAssociations(associations = naryAssociations, nodes = nodes, edges = edges)
        addExceptionHandlerEdges(elements = diagram.elements, nodes = nodes, edges = edges)
        return LayoutGraph(nodes = nodes, edges = edges, groups = groups)
    }

    /**
     * Wave D1: an exception handler is no activity edge, but the layout needs a line from the protected node to the
     * handler body so that the body is placed after the node and the renderers get a route to draw the zigzag on. The
     * edge ID is [UmlExceptionHandlerGeometry.EDGE_ID_PREFIX] + the handler ID. The centre label size reserves room
     * for the exception types and at least [UmlExceptionHandlerGeometry.MIN_SEGMENT] of length. A handler with an end
     * that is no layout node (for example a collapsed structured node) adds nothing.
     */
    private fun addExceptionHandlerEdges(
        elements: List<KumlElement>,
        nodes: List<LayoutNode>,
        edges: MutableList<LayoutEdge>,
    ) {
        val present = nodes.mapTo(HashSet()) { it.id.value }
        for (activity in elements.filterIsInstance<UmlActivity>()) {
            for (h in activity.exceptionHandlers.take(UmlExceptionHandler.MAX_PER_ACTIVITY)) {
                if (h.protectedNodeId !in present || h.handlerBodyId !in present || h.protectedNodeId == h.handlerBodyId) continue
                val labelWidth = UmlExceptionHandlerGeometry.label(h).length * HANDLER_LABEL_CHAR_PX
                edges.add(
                    toEdge(
                        edgeId = UmlExceptionHandlerGeometry.edgeId(h),
                        endpoints = ResolvedEndpoints(sourceNodeId = h.protectedNodeId, targetNodeId = h.handlerBodyId),
                    ).copy(
                        hints = EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE),
                        centerLabel = Size(width = labelWidth, height = UmlExceptionHandlerGeometry.MIN_SEGMENT),
                    ),
                )
            }
        }
    }

    /**
     * UML-0053: an n-ary association becomes one diamond node ([NARY_NODE_SUFFIX]) and one edge per visible end
     * ([NARY_END_EDGE_INFIX] + the end's index in the model). An end whose classifier is no layout node is
     * dropped; fewer than two visible ends register nothing. Binary associations are not touched.
     */
    private fun addNaryAssociations(
        associations: List<UmlAssociation>,
        nodes: MutableList<LayoutNode>,
        edges: MutableList<LayoutEdge>,
    ) {
        if (associations.isEmpty()) return
        val groupOf: Map<String, GroupId?> = nodes.associate { it.id.value to it.groupId }
        for (association in associations) {
            val visible =
                association.ends
                    .withIndex()
                    .filter { it.index < NARY_MAX_ENDS && it.value.typeId in groupOf }
            if (visible.size < 2) continue
            val diamond = naryDiamondSize(visible.size)
            val groups = visible.map { groupOf[it.value.typeId] }.distinct()
            val nodeId = association.id + NARY_NODE_SUFFIX
            nodes.add(
                LayoutNode(
                    id = NodeId(nodeId),
                    intrinsicSize = Size(width = diamond, height = diamond),
                    groupId = groups.singleOrNull(),
                ),
            )
            for ((index, end) in visible) {
                edges.add(
                    toEdge(
                        edgeId = association.id + NARY_END_EDGE_INFIX + index,
                        endpoints = ResolvedEndpoints(sourceNodeId = end.typeId, targetNodeId = nodeId),
                    ),
                )
            }
        }
    }

    /**
     * Registriert einen [UmlNode] (Deployment-Diagramm) als [LayoutNode] oder [LayoutGroup].
     *
     * - Kein Kind + kein Artefakt → flacher [LayoutNode] (Blattknoten im Graph).
     * - Kinder oder Artefakte vorhanden → [LayoutGroup] (Compound-Node); Kinder und
     *   Artefakte werden rekursiv in der Gruppe registriert.
     *
     * @param node       Der zu registrierende Deployment-Knoten.
     * @param parentGroupId  Übergeordnete Gruppe (null = Top-Level).
     * @param nodes      Ausgabeliste für [LayoutNode]-Einträge.
     * @param groups     Ausgabeliste für [LayoutGroup]-Einträge.
     * @param sizeProvider  Liefert die intrinsische Größe per Element.
     */
    private fun addDeploymentNode(
        node: UmlNode,
        parentGroupId: GroupId?,
        nodes: MutableList<LayoutNode>,
        groups: MutableList<LayoutGroup>,
        sizeProvider: SizeProvider,
    ) {
        if (node.children.isEmpty() && node.artifacts.isEmpty()) {
            // Leaf node — plain flat LayoutNode; no compound nesting required.
            nodes.add(
                LayoutNode(
                    id = NodeId(node.id),
                    intrinsicSize = sizeProvider.sizeOf(elementId = node.id, elementKind = "UmlNode"),
                    hints = HintsReader.read(node.metadata),
                    groupId = parentGroupId,
                ),
            )
        } else {
            // Compound node — becomes a LayoutGroup so ELK positions children inside.
            // minSize floors the frame at the node's own title/stereotype width so the
            // centred header (drawn by renderUmlNode across the full frame width) still
            // fits even when the nested children/artifacts alone would lay out narrower —
            // same pattern as the expanded-BpmnSubProcess frame in BpmnLayoutBridge.
            val groupId = GroupId(node.id)
            groups.add(
                LayoutGroup(
                    id = groupId,
                    parent = parentGroupId,
                    padding = DEPLOYMENT_NODE_GROUP_INSETS,
                    layoutAsCompound = true,
                    minSize = sizeProvider.sizeOf(elementId = node.id, elementKind = "UmlNode"),
                ),
            )
            // Nested child UmlNodes — handled recursively (supports arbitrary depth).
            for (child in node.children.filterIsInstance<UmlNode>()) {
                addDeploymentNode(
                    node = child,
                    parentGroupId = groupId,
                    nodes = nodes,
                    groups = groups,
                    sizeProvider = sizeProvider,
                )
            }
            // Artifacts directly inside this node — leaf LayoutNodes in the group.
            for (artifact in node.artifacts) {
                nodes.add(
                    LayoutNode(
                        id = NodeId(artifact.id),
                        intrinsicSize = sizeProvider.sizeOf(elementId = artifact.id, elementKind = "UmlArtifact"),
                        hints = HintsReader.read(artifact.metadata),
                        groupId = groupId,
                    ),
                )
            }
        }
    }

    /**
     * Registers an instance that holds nested instances (UML-0055) as a compound [LayoutGroup], like
     * [addDeploymentNode]; the nested instances are registered inside it, recursively. A nested instance without
     * nested instances of its own is a flat node in the group.
     */
    private fun addDeploymentInstance(
        instance: dev.kuml.uml.UmlInstanceSpecification,
        parentGroupId: GroupId?,
        nodes: MutableList<LayoutNode>,
        groups: MutableList<LayoutGroup>,
        sizeProvider: SizeProvider,
    ) {
        if (instance.deployedInstances.isEmpty()) {
            nodes.add(
                LayoutNode(
                    id = NodeId(instance.id),
                    intrinsicSize = sizeProvider.sizeOf(elementId = instance.id, elementKind = "UmlInstanceSpecification"),
                    hints = HintsReader.read(instance.metadata),
                    groupId = parentGroupId,
                ),
            )
            return
        }
        val groupId = GroupId(instance.id)
        groups.add(
            LayoutGroup(
                id = groupId,
                parent = parentGroupId,
                padding = DEPLOYMENT_NODE_GROUP_INSETS,
                layoutAsCompound = true,
                minSize = sizeProvider.sizeOf(elementId = instance.id, elementKind = "UmlInstanceSpecification"),
            ),
        )
        for (nested in instance.deployedInstances) {
            addDeploymentInstance(
                instance = nested,
                parentGroupId = groupId,
                nodes = nodes,
                groups = groups,
                sizeProvider = sizeProvider,
            )
        }
    }

    /**
     * Registers a [UmlAssociationClass] under its single ID both as a
     * [LayoutNode] (classifier role) and, when it has exactly two [ends], as
     * two [LayoutEdge]s (relationship role): the real association line
     * (same edge ID as the node ID — distinct maps, no collision, see
     * [ASSOCIATION_CLASS_ANCHOR_SUFFIX] KDoc) plus an invisible anchor edge
     * from the association class to its first end, purely so the ELK layout
     * engine has a reason to place the class box near its association line.
     *
     * `ends.size != 2` (never produced by the DSL, but constructible for
     * defensive-handling tests) registers only the node — analogous to how a
     * [dev.kuml.uml.UmlAssociation] with fewer than two ends is skipped
     * entirely by [EndpointResolver.resolve].
     */
    private fun addAssociationClass(
        ac: UmlAssociationClass,
        groupId: GroupId?,
        sizeProvider: SizeProvider,
        nodes: MutableList<LayoutNode>,
        edges: MutableList<LayoutEdge>,
    ) {
        nodes.add(
            LayoutNode(
                id = NodeId(ac.id),
                intrinsicSize = sizeProvider.sizeOf(elementId = ac.id, elementKind = "UmlAssociationClass"),
                hints = HintsReader.read(ac.metadata),
                groupId = groupId,
            ),
        )
        if (ac.ends.size == 2) {
            edges.add(
                toEdge(
                    edgeId = ac.id,
                    endpoints = ResolvedEndpoints(sourceNodeId = ac.ends[0].typeId, targetNodeId = ac.ends[1].typeId),
                ),
            )
            edges.add(
                toEdge(
                    edgeId = ac.id + ASSOCIATION_CLASS_ANCHOR_SUFFIX,
                    endpoints = ResolvedEndpoints(sourceNodeId = ac.id, targetNodeId = ac.ends[0].typeId),
                ),
            )
        }
    }

    /** Estimated size of the centre label block of [rel] (name, stereotype line), or `null` if it draws none. */
    private fun centerLabelSizeOf(rel: UmlRelationship?): Size? {
        val lines =
            when (rel) {
                is UmlAssociation -> listOfNotNull(rel.name)
                is UmlDependency -> listOfNotNull(rel.name)
                is UmlConnector -> listOfNotNull(rel.name)
                is UmlCommunicationPath -> listOfNotNull(rel.name)
                is UmlInclude -> listOf("«include»")
                is UmlExtend -> listOf("«extend»")
                is dev.kuml.uml.UmlTemplateBinding -> rel.labelLines()
                is dev.kuml.uml.UmlSubstitution -> listOf("«substitute»")
                is dev.kuml.uml.UmlManifestation -> listOf(rel.name?.takeIf { it.isNotBlank() }?.let { "«manifest» $it" } ?: "«manifest»")
                is dev.kuml.uml.UmlDeploymentSpecLink -> listOf(dev.kuml.uml.UmlDeploymentSpecification.KEYWORD)
                else -> return null
            }.toMutableList()
        if (rel is dev.kuml.uml.Stereotypable && rel.appliedStereotypes.isNotEmpty()) lines += "«stereotype»"
        if (lines.isEmpty()) return null
        return Size(width = lines.maxOf { it.length } * LABEL_CHAR_PX + LABEL_PAD_PX, height = lines.size * LABEL_LINE_PX)
    }

    /** Side of the n-ary diamond for [visibleEnds] ends (UML-0053): 32 up to four ends, 8 more per end, at most 48. */
    public fun naryDiamondSize(visibleEnds: Int): Float =
        if (visibleEnds <=
            4
        ) {
            NARY_DIAMOND_BASE_PX
        } else {
            minOf(NARY_DIAMOND_MAX_PX, NARY_DIAMOND_BASE_PX + NARY_DIAMOND_STEP_PX * (visibleEnds - 4))
        }

    /** Layout node ID suffix of the diamond of an n-ary association. */
    public const val NARY_NODE_SUFFIX: String = "#nary"

    /** Layout edge ID infix of an end of an n-ary association: `{id}#end{modelIndex}`. */
    public const val NARY_END_EDGE_INFIX: String = "#end"

    /** Ends beyond this count are neither laid out nor drawn (denial-of-service guard for untrusted models). */
    public const val NARY_MAX_ENDS: Int = 32

    private const val NARY_DIAMOND_BASE_PX: Float = 32f
    private const val NARY_DIAMOND_STEP_PX: Float = 8f
    private const val NARY_DIAMOND_MAX_PX: Float = 48f

    private const val LABEL_CHAR_PX: Float = 6.6f
    private const val LABEL_LINE_PX: Float = 15f
    private const val LABEL_PAD_PX: Float = 8f

    /** Layout hints per generalization that belongs to a generalization set (UML-0002). */
    private fun generalizationSetHints(diagram: KumlDiagram): Map<String, EdgeHints> {
        val sets = GeneralizationSets.setsOf(diagram.elements)
        if (sets.isEmpty()) return emptyMap()
        val merge = (diagram.metadata[LayoutMetaKeys.MERGE_EDGES] as? KumlMetaValue.Flag)?.value ?: false
        return GeneralizationSets
            .decidingSetByGeneralization(
                sets = sets,
                generalizations = GeneralizationSets.generalizationsById(diagram.elements),
                diagramMergeEdges = merge,
            ).mapValues { (_, decision) ->
                val (set, shared) = decision
                if (shared) {
                    EdgeHints(bundleKey = "gset:${set.id}", bundleAlways = true)
                } else {
                    EdgeHints(bundleKey = EdgeHints.BUNDLE_NONE)
                }
            }
    }

    /** UML-0014: only generalizations and realizations may share a stem, each kind on its own. */
    private fun bundleKeyOf(relationship: UmlRelationship?): String =
        when (relationship) {
            is UmlGeneralization -> EdgeHints.BUNDLE_GENERALIZATION
            is UmlInterfaceRealization, is dev.kuml.uml.UmlRealization -> EdgeHints.BUNDLE_REALIZATION
            else -> EdgeHints.BUNDLE_NONE
        }

    private fun toEdge(
        edgeId: String,
        endpoints: ResolvedEndpoints,
        relationship: UmlRelationship? = null,
        setHints: Map<String, EdgeHints> = emptyMap(),
    ): LayoutEdge =
        LayoutEdge(
            id = EdgeId(edgeId),
            source =
                EndpointRef(
                    nodeId = NodeId(endpoints.sourceNodeId),
                    portId = endpoints.sourcePortId?.let(::PortId),
                ),
            target =
                EndpointRef(
                    nodeId = NodeId(endpoints.targetNodeId),
                    portId = endpoints.targetPortId?.let(::PortId),
                ),
            hints = setHints[edgeId] ?: EdgeHints(bundleKey = bundleKeyOf(relationship)),
            centerLabel = centerLabelSizeOf(relationship),
        )

    /**
     * Walks the diagram and collects, per component ID, the set of declared port
     * names. Required so [EndpointResolver.resolveWithPorts] can split
     * qualified connector endpoint IDs (`"compId::portName"`) into node + port.
     *
     * Handles components at top level, inside packages (incl. sub-packages),
     * and nested components inside other components.
     */
    private fun collectComponentPorts(diagram: KumlDiagram): Map<String, Set<String>> {
        val result = mutableMapOf<String, Set<String>>()
        for (element in diagram.elements) {
            when (element) {
                is UmlComponent -> collectFromComponent(component = element, out = result)
                is UmlPackage -> collectFromPackage(pkg = element, out = result)
                else -> {} // ignore
            }
        }
        return result
    }

    private fun collectFromPackage(
        pkg: UmlPackage,
        out: MutableMap<String, Set<String>>,
    ) {
        for (member in pkg.members) {
            when (member) {
                is UmlComponent -> collectFromComponent(component = member, out = out)
                is UmlPackage -> collectFromPackage(pkg = member, out = out)
                else -> {}
            }
        }
    }

    private fun collectFromComponent(
        component: UmlComponent,
        out: MutableMap<String, Set<String>>,
    ) {
        out[component.id] = component.ports.map { it.name }.toSet()
        for (nested in component.nestedComponents) {
            collectFromComponent(component = nested, out = out)
        }
    }

    /**
     * Collects the IDs of all components that appear as [UmlComponent.nestedComponents]
     * of another component in [diagram]. These are NOT top-level ELK layout nodes —
     * they are drawn by the SVG renderer inside their parent component's local frame.
     *
     * Used by [toLayoutGraph] to determine which [dev.kuml.uml.UmlConnector] instances
     * are "internal connectors" that must be excluded from the ELK layout graph.
     *
     * Walks the element tree recursively (nested inside nested is also collected).
     */
    private fun collectNestedPartIds(diagram: KumlDiagram): Set<String> {
        val result = mutableSetOf<String>()
        for (element in diagram.elements) {
            if (element is UmlComponent) collectNestedPartsFromComponent(component = element, out = result)
        }
        return result
    }

    private fun collectNestedPartsFromComponent(
        component: UmlComponent,
        out: MutableSet<String>,
    ) {
        for (nested in component.nestedComponents) {
            if (nested.id in out) continue // cycle guard: skip already-visited nodes
            out += nested.id
            collectNestedPartsFromComponent(component = nested, out = out)
        }
    }
}
