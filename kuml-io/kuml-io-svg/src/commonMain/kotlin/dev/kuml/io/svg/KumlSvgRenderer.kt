package dev.kuml.io.svg

import dev.kuml.blueprint.model.BlueprintDiagram
import dev.kuml.blueprint.model.BlueprintModel
import dev.kuml.bpmn.model.BpmnConversation
import dev.kuml.bpmn.model.BpmnModel
import dev.kuml.bpmn.model.BpmnParticipant
import dev.kuml.bpmn.model.BpmnSubProcess
import dev.kuml.bpmn.model.ChoreographyDiagram
import dev.kuml.bpmn.model.ChoreographyEvent
import dev.kuml.bpmn.model.ChoreographyGateway
import dev.kuml.bpmn.model.ChoreographySequenceFlow
import dev.kuml.bpmn.model.ChoreographyTask
import dev.kuml.bpmn.model.CollaborationDiagram
import dev.kuml.bpmn.model.ConversationDiagram
import dev.kuml.bpmn.model.ConversationLink
import dev.kuml.bpmn.model.ConversationNodeElement
import dev.kuml.c4.model.C4Container
import dev.kuml.c4.model.C4Diagram
import dev.kuml.c4.model.C4Model
import dev.kuml.c4.model.C4SoftwareSystem
import dev.kuml.c4.model.ComponentDiagram
import dev.kuml.c4.model.ContainerDiagram
import dev.kuml.c4.model.DeploymentDiagram
import dev.kuml.c4.model.DynamicDiagram
import dev.kuml.c4.model.SystemContextDiagram
import dev.kuml.c4.model.SystemLandscapeDiagram
import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.DiagramType
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.ObjectDiagramConfig
import dev.kuml.core.model.PackageDiagramConfig
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.erm.model.ErmDiagram
import dev.kuml.erm.model.ErmModel
import dev.kuml.erm.model.ErmNotation
import dev.kuml.erm.model.ErmRelationship
import dev.kuml.erm.model.RelationshipKind
import dev.kuml.io.svg.blueprint.renderBlueprintJourney
import dev.kuml.io.svg.bpmn.renderChoreoSequenceFlow
import dev.kuml.io.svg.bpmn.renderChoreographyEvent
import dev.kuml.io.svg.bpmn.renderChoreographyGateway
import dev.kuml.io.svg.bpmn.renderChoreographyTask
import dev.kuml.io.svg.bpmn.renderConversationLink
import dev.kuml.io.svg.bpmn.renderConversationNode
import dev.kuml.io.svg.bpmn.renderConversationParticipant
import dev.kuml.io.svg.c4.c4RelationshipLabel
import dev.kuml.io.svg.c4.renderC4Interaction
import dev.kuml.io.svg.c4.renderC4Relationship
import dev.kuml.io.svg.erm.ConnectorEntitySide
import dev.kuml.io.svg.erm.idef1xDiscriminatorName
import dev.kuml.io.svg.erm.renderChenAttribute
import dev.kuml.io.svg.erm.renderChenConnector
import dev.kuml.io.svg.erm.renderChenEntity
import dev.kuml.io.svg.erm.renderChenRelationshipNode
import dev.kuml.io.svg.erm.renderErmBachmanRelationship
import dev.kuml.io.svg.erm.renderErmEntity
import dev.kuml.io.svg.erm.renderErmIdef1xRelationship
import dev.kuml.io.svg.erm.renderErmMartinRelationship
import dev.kuml.io.svg.erm.renderErmView
import dev.kuml.io.svg.erm.renderIdef1xCategoryCircle
import dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
import dev.kuml.io.svg.sysml2.renderPlacedControlName
import dev.kuml.io.svg.uml.UmlEndpointSide
import dev.kuml.io.svg.uml.renderUmlAssociationClassTether
import dev.kuml.io.svg.uml.umlEndpointFaceBucket
import dev.kuml.layout.EdgeId
import dev.kuml.layout.EdgeRoute
import dev.kuml.layout.GroupId
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.NodeId
import dev.kuml.layout.Point
import dev.kuml.layout.Rect
import dev.kuml.layout.Size
import dev.kuml.layout.arcLengthMidpoint
import dev.kuml.layout.borderIntersectionTowards
import dev.kuml.layout.bridge.SelfLoopPlacement
import dev.kuml.layout.bridge.SelfLoopRouter
import dev.kuml.layout.bridge.SelfLoopSide
import dev.kuml.layout.bridge.Sysml2LayoutBridge
import dev.kuml.layout.bridge.UmlBoundNameView
import dev.kuml.layout.bridge.UmlEmbeddedActionView
import dev.kuml.layout.bridge.UmlTemplateGeometry
import dev.kuml.layout.bridge.bpmn.BpmnLayoutRefinement
import dev.kuml.layout.bridge.erm.ErmChenLayoutBridge
import dev.kuml.layout.bridge.erm.ErmIdef1xLayoutBridge
import dev.kuml.layout.bridge.normalizeActLayout
import dev.kuml.layout.bridge.normalizeSeqLayout
import dev.kuml.layout.bridge.note.AnchorGeometry
import dev.kuml.layout.bridge.note.BpmnNotePlacement
import dev.kuml.layout.bridge.note.ErmNotePlacement
import dev.kuml.layout.bridge.note.NotePlacementConfig
import dev.kuml.layout.bridge.note.ObstacleIndex
import dev.kuml.layout.bridge.note.ObstacleKind
import dev.kuml.layout.bridge.note.Sysml2NoteAnchorExtras
import dev.kuml.layout.bridge.note.Sysml2NotePlacement
import dev.kuml.layout.bridge.note.UmlNotePlacement
import dev.kuml.layout.polylinePoints
import dev.kuml.renderer.theme.core.KumlTheme
import dev.kuml.renderer.theme.core.PlainTheme
import dev.kuml.sysml2.ActDiagram
import dev.kuml.sysml2.ActionDefinition
import dev.kuml.sysml2.ActivityPartitionDefinition
import dev.kuml.sysml2.ActorDefinition
import dev.kuml.sysml2.BdDiagram
import dev.kuml.sysml2.ConstraintDefinition
import dev.kuml.sysml2.IbdDiagram
import dev.kuml.sysml2.LifelineDefinition
import dev.kuml.sysml2.MessageKind
import dev.kuml.sysml2.MessageUsage
import dev.kuml.sysml2.ParDiagram
import dev.kuml.sysml2.PartDefinition
import dev.kuml.sysml2.ReqDiagram
import dev.kuml.sysml2.RequirementDefinition
import dev.kuml.sysml2.SeqDiagram
import dev.kuml.sysml2.StateDefinition
import dev.kuml.sysml2.StmDiagram
import dev.kuml.sysml2.Sysml2Model
import dev.kuml.sysml2.UcDiagram
import dev.kuml.sysml2.UseCaseDefinition
import dev.kuml.sysml2.edge.ActEdgeAdapter
import dev.kuml.sysml2.edge.BddEdgeAdapter
import dev.kuml.sysml2.edge.IbdEdgeAdapter
import dev.kuml.sysml2.edge.ParEdgeAdapter
import dev.kuml.sysml2.edge.ReqEdgeAdapter
import dev.kuml.sysml2.edge.StmEdgeAdapter
import dev.kuml.sysml2.edge.Sysml2EdgeAdapter
import dev.kuml.sysml2.edge.UcEdgeAdapter
import dev.kuml.sysml2.visibleStateIds
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlInteraction
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlNamedElement
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlUseCaseSubject
import dev.kuml.uml.multiplicityLabel
import dev.kuml.uml.operationDetailLines
import kotlin.math.abs

/**
 * Rendert kUML-Diagramme als SVG-String oder -Datei.
 *
 * Der Renderer arbeitet direkt auf [KumlDiagram] / [C4Diagram] + [LayoutResult] und
 * benötigt keinen Compose-Kontext (GraalVM-Native-Image-tauglich).
 *
 * Beispiel:
 * ```kotlin
 * val svg = KumlSvgRenderer.toSvg(diagram, layoutResult, PlainTheme())
 * File("out.svg").writeText(svg)
 * ```
 *
 * @see SvgRenderOptions
 * @see dev.kuml.renderer.theme.core.PlainTheme
 */
public object KumlSvgRenderer {
    /**
     * Rendert ein UML-Diagramm + Layout-Ergebnis als SVG-String.
     *
     * @param diagram das UML-Diagramm mit allen Elementen
     * @param layoutResult berechnete Positionen und Routing-Pfade
     * @param theme visuelles Theme; Standard: [PlainTheme]
     * @param options Renderer-Optionen; Standard: [SvgRenderOptions.DEFAULT]
     * @return wohlgeformter SVG-String
     */
    public fun toSvg(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        // UML-0027: bound-name bindings are drawn as the title of the bound class, not as an arrow; same view as the layout.
        @Suppress("NAME_SHADOWING")
        val diagram = UmlEmbeddedActionView.apply(UmlBoundNameView.apply(diagram))
        // SEQ diagrams have their own renderer-direct path (no edge routing through ELK)
        if (diagram.type == DiagramType.SEQUENCE) {
            return renderUmlSequence(diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
        }
        // Nacharbeit 99: notes with a side hint (ABOVE/BELOW/LEFT/RIGHT) are placed after the layout, like C4 and SysML 2 notes.
        // Without such a note the layout is returned unchanged.
        @Suppress("NAME_SHADOWING")
        val layoutResult =
            UmlNotePlacement
                .place(
                    diagram = diagram,
                    layout = layoutResult,
                    // Nacharbeit 124: multiplicity and role labels at the association ends are obstacles for hinted notes.
                    endLabelRects = umlEndLabelRects(diagram = diagram, theme = theme),
                    // Nacharbeit 131: the drawn centre label (stereotype header, name) is the obstacle, not an estimate.
                    centreLabelRects = umlCentreLabelRects(diagram = diagram, theme = theme),
                ).layout
        // STATE diagrams have their own renderer-direct path (vertex/transition dispatch)
        if (diagram.type == DiagramType.STATE) {
            return renderUmlStateDiagram(diagram = diagram, rawLayoutResult = layoutResult, theme = theme, options = options)
        }
        // BPMN_PROCESS diagrams have a dedicated rendering path with explicit z-order:
        // expanded SubProcess frames (groups) are painted BEFORE their child nodes so the
        // frame background never occludes its contents — identical fix as C4/SysML-2 groups.
        if (diagram.type == DiagramType.BPMN_PROCESS) {
            return renderBpmnProcess(diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
        }
        // V11.x package-diagram fix: build a flat (id → element) lookup that
        // recurses into UmlPackage.members. Without this, classes/interfaces
        // declared inside `packageOf { … }` never reach the dispatcher because
        // they are NOT in `diagram.elements` at the top level — they live as
        // members of their owning UmlPackage. Same recursion as
        // `collectComponentPorts` in UmlLayoutBridge.
        val elementIndex = buildKumlElementIndex(diagram.elements)

        // V11.x edge-endpoint fix: ELK anchors inter-package edges at the
        // compound-node outer boundary (the very top of the tab area). The
        // folder tab is narrower than the package body, so the arrowhead often
        // lands in the empty "notch" between the tab end and the body start —
        // visually the arrow appears to float before reaching the box.
        // Post-processing snaps every package-dependency route to a Direct line
        // that enters/exits at the body rectangle (y = groupOrigin + tabH),
        // which is always full-width and therefore always visually reachable.
        // UML-0004: label plan in drawn coordinates, set only when the canvas had to grow around the labels.
        var fittedLabelPlan: Map<String, Map<String, dev.kuml.layout.bridge.label.PlacedLabel>>? = null
        // UML-0076: the activity frame, set only when the activity diagram holds an activity.
        var activityFramePlans: List<dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry.Plan> = emptyList()
        // UML-0003: template parameter boxes reach past the top and right edges of their class. The extra padding is
        // fixed before the labels are planned, so that planned and drawn coordinates agree.
        val templateNodeIds: List<NodeId> =
            layoutResult.nodes.keys.filter {
                (elementIndex[it.value] as? dev.kuml.uml.UmlTemplateable)?.templateParameters?.isNotEmpty() ==
                    true
            }
        val templatePadding =
            if (templateNodeIds.isEmpty()) options.paddingPx else options.paddingPx + UmlTemplateGeometry.TEMPLATE_OUT
        val fittedLayoutResult: LayoutResult =
            if (diagram.type == DiagramType.PACKAGE) {
                snapPackageEdgesToBodyBoundary(elementIndex = elementIndex, layoutResult = layoutResult)
            } else if (diagram.type == DiagramType.ACTIVITY) {
                val widened =
                    umlActivityWidenForGuardOverhang(
                        layoutResult = layoutResult,
                        elements = diagram.elements,
                        padding = options.paddingPx,
                        theme = theme,
                    )

                // UML-0076: frame and parameter nodes; `null` (no activity) leaves the layout untouched.
                fun fitFrames(input: LayoutResult) =
                    dev.kuml.io.svg.uml.UmlActivityFrame
                        .fitAuto(
                            layout = input,
                            elements = diagram.elements,
                            padding = options.paddingPx,
                            layoutSpec = diagram.layout,
                            expansionSnapFlow =
                                dev.kuml.layout.bridge.UmlLayoutBridge
                                    .expansionFlowOf(diagram),
                        )
                var frameFit = fitFrames(widened)
                // UML-0092: frames side by side get a canvas fitted to the frames, which drops the room for long guards.
                if (frameFit != null && frameFit.plans.size > 1 && frameFit.plans.any { it.lanes.isNotEmpty() }) {
                    frameFit =
                        fitFrames(layoutResult)?.let {
                            umlActivityWidenFramesForGuardOverhang(
                                fit = it,
                                elements = diagram.elements,
                                padding = options.paddingPx,
                                theme = theme,
                            )
                        }
                }
                // Wave 78: guards planned away from their blocked usual spot may reach past the fitted canvas.
                val guardFit =
                    frameFit?.let {
                        umlActivityWidenFramesForGuardOverhang(
                            fit = it,
                            elements = diagram.elements,
                            padding = options.paddingPx,
                            theme = theme,
                            plannedOnly = true,
                        )
                    }
                activityFramePlans = guardFit?.plans.orEmpty()
                guardFit?.layout
                    ?: umlActivityWidenForGuardOverhang(
                        layoutResult = widened,
                        elements = diagram.elements,
                        padding = options.paddingPx,
                        theme = theme,
                        plannedOnly = true,
                    )
            } else if (diagram.type == DiagramType.CLASS || diagram.type == DiagramType.OBJECT) {
                // UML-0013: package frames are drawn here too, so a dependency between two packages
                // has to end on the package body, not in the notch beside the folder tab.
                val routed =
                    if (diagram.type == DiagramType.CLASS) {
                        snapPackageEdgesToBodyBoundary(elementIndex = elementIndex, layoutResult = layoutResult)
                    } else {
                        layoutResult
                    }
                val fit = umlFitEdgeLabels(layoutResult = routed, elements = elementIndex, theme = theme, padding = templatePadding)
                fittedLabelPlan = fit.labelPlan
                fit.layout
            } else {
                layoutResult
            }
        // UML-0003: widen the canvas so that a parameter box on the rightmost class stays inside.
        val templateRight =
            templateNodeIds.maxOfOrNull { id ->
                val bounds = fittedLayoutResult.nodes.getValue(id).bounds
                bounds.origin.x + bounds.size.width + UmlTemplateGeometry.TEMPLATE_OUT
            }
        // UML-0053: the name of an n-ary association starts at the right corner of its diamond and may reach past the canvas.
        val naryNameRight: Float? =
            fittedLayoutResult.nodes.entries
                .mapNotNull { (id, layout) ->
                    val rel =
                        elementIndex[id.value.removeSuffix(dev.kuml.layout.bridge.UmlLayoutBridge.NARY_NODE_SUFFIX)] as? UmlAssociation
                    if (rel == null || !id.value.endsWith(dev.kuml.layout.bridge.UmlLayoutBridge.NARY_NODE_SUFFIX)) {
                        null
                    } else {
                        dev.kuml.io.svg.uml.UmlNaryAssociationSvg
                            .nameRight(rel = rel, diamond = layout.bounds)
                    }
                }.maxOrNull()
        val canvasRight = listOfNotNull(templateRight, naryNameRight).maxOrNull()
        val effectiveLayoutResult: LayoutResult =
            if (canvasRight != null && canvasRight > fittedLayoutResult.canvas.width) {
                fittedLayoutResult.copy(canvas = fittedLayoutResult.canvas.copy(width = canvasRight))
            } else {
                fittedLayoutResult
            }
        // Package groups need name + folder tab; collect them keyed by id so
        // the group loop can decorate each LayoutGroup with the correct shape.
        // UML-0013: every diagram type reserves the tab inset for a package group, so every
        // diagram type draws the name and the tab.
        val packagesById: Map<String, UmlPackage> = collectUmlPackages(diagram.elements)
        val showFolderTabs =
            (diagram.config as? PackageDiagramConfig)?.showFolderTabs ?: true

        // Use-Case subject groups need a name label; collect them so the group
        // loop can draw the system-boundary rect + name text.
        val subjectsById: Map<String, UmlUseCaseSubject> =
            diagram.elements.filterIsInstance<UmlUseCaseSubject>().associateBy { it.id }

        // V2.0.46: Activity-Diagramme bekommen einen Edge-Clipper, der die
        //          Endpunkte jedes Routings auf den tatsächlichen Shape-Rand
        //          des Quell-/Zielknotens snappt (Raute für Decision/Merge,
        //          Kreis mit fixem Radius für Initial/Final/FlowFinal,
        //          Rechteck für Action/Object/Bar). Sonst enden Pfeile an
        //          der ELK-Bounding-Box, die für nicht-rechteckige Shapes
        //          deutlich über den sichtbaren Rand hinausragt — Folge:
        //          schwebende Pfeile (Vault-Feedback aus
        //          [[03 Bereiche/kUML/Beispiele/17 UML Activity – Checkout Flow]]).
        //
        //          Interaction-Overview-Diagramme verwenden dieselben Shapes
        //          (Kreis für Initial/Final, Raute für Decision/Merge,
        //          gerundetes Rechteck für InteractionRef) und denselben
        //          [dev.kuml.uml.UmlActivityEdge]-Kantentyp, also bekommen
        //          sie den Clipper ebenfalls (Vault-Feedback aus
        //          [[03 Bereiche/kUML/Beispiele/22 UML Interaction Overview – Order Process]]:
        //          schwebende Pfeile zwischen `initial`/`final` und den
        //          `ref`-Frames).
        //
        //          Für andere Diagrammtypen bleibt der Index leer und die
        //          unten folgende Edge-Schleife läuft clipping-frei.
        val activityShapeByNodeId: Map<String, dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape> =
            if (diagram.type == DiagramType.ACTIVITY ||
                diagram.type == DiagramType.INTERACTION_OVERVIEW
            ) {
                buildActivityShapeIndex(elements = diagram.elements, layoutResult = effectiveLayoutResult, paddingPx = options.paddingPx)
            } else {
                emptyMap()
            }

        // V2.0.47 — Komponenten-Vertrags-Symbole (Lollipop / Socket) ragen
        // ca. 47 px über die Oberkante der Komponente hinaus (Stub + Kreis +
        // Label-Gap + Labelhöhe). Damit weder Symbol noch Label oberhalb der
        // viewBox abgeschnitten werden, wird `paddingPx` für Komponenten-
        // diagramme, die mindestens einen ungebundenen Vertrag haben, auf
        // mindestens diesen Wert angehoben. Andere Diagrammtypen bleiben
        // unverändert.
        val layoutNodeIdSet: Set<String> =
            effectiveLayoutResult.nodes.keys
                .map { it.value }
                .toSet()

        // V3.x Composite-Structure: collect UmlConnectors whose BOTH endpoint
        // nodeIds (split by "::") are within a given top-level component's
        // subtree. These "internal connectors" are drawn by the SVG renderer
        // inside the parent box — without ELK routing. The map is keyed by the
        // top-level component id. For COMPONENT diagrams and all other types the
        // map remains empty (no internal connectors).
        //
        // Classification: an endpoint id "X::portName" → nodeId "X". If "X" is
        // the parent component id OR is one of its nestedComponents ids, the
        // endpoint belongs to the parent's subtree. A connector qualifies as
        // internal iff BOTH endpoints resolve into the same parent's subtree.
        //
        // Note: the layout bridge already filtered these out from LayoutEdges, so
        // effectiveLayoutResult.edges contains NO entry for them — the ELK edge
        // loop below will never see them. The only renderer for these connectors
        // is the one added to drawComponentBox.
        val internalConnectorsByParentId: Map<String, List<UmlConnector>> =
            if (diagram.type == DiagramType.COMPOSITE_STRUCTURE ||
                diagram.type == DiagramType.COMPONENT
            ) {
                buildInternalConnectorIndex(diagram.elements)
            } else {
                emptyMap()
            }

        // UML-0045: the collaborations by id, to name the uses that a class, interface or component box draws.
        val collaborationsById: Map<String, UmlCollaboration> = collectCollaborationsById(diagram.elements)

        val needsContractPadding =
            diagram.type == DiagramType.COMPONENT &&
                elementIndex.values.any {
                    it is UmlComponent &&
                        dev.kuml.io.svg.uml.UmlComponentContracts.hasUnboundContracts(component = it) { id ->
                            id in layoutNodeIdSet
                        }
                }

        // V2.0.48 — Port-Connector-Routen werden vom [ComponentPortEdgeClipper]
        // erst NACH der Canvas-Größen-Berechnung gebaut und ragen mit ihren
        // seitlichen Stubs bis zu OUTWARD_EXTENT_PX über die Layout-Bounding-Box
        // hinaus. Ohne Korrektur laufen diese Stubs bei den äußersten
        // Komponenten auf bzw. über den Diagrammrahmen (Vault-Beispiel
        // [[35 AUTOSAR Classic – SW-Komponenten]]: linker Stub auf x=2 = Rahmen,
        // rechter Stub jenseits der viewBox). Das Canvas-Padding wird deshalb so
        // weit aufgezogen, dass die Stubs einen Spalt zum Rahmen behalten.
        // FRAME_GAP_PX deckt den 2-px-Rahmen-Inset aus DiagramFrameSvg plus
        // sichtbaren Abstand ab.
        val needsPortStubPadding =
            diagram.type == DiagramType.COMPONENT &&
                elementIndex.values.any {
                    it is UmlConnector &&
                        dev.kuml.io.svg.uml.ComponentPortEdgeClipper
                            .bindsPorts(end1Id = it.end1Id, end2Id = it.end2Id)
                }
        val frameGapPx = 10f
        val requiredPadding =
            maxOf(
                templatePadding,
                if (needsContractPadding) {
                    dev.kuml.io.svg.uml.UmlComponentContracts.TOTAL_UPWARD_EXTENT_PX + 4f
                } else {
                    0f
                },
                if (needsPortStubPadding) {
                    dev.kuml.io.svg.uml.ComponentPortEdgeClipper.OUTWARD_EXTENT_PX + frameGapPx
                } else {
                    0f
                },
            )
        val effectiveOptions =
            if (requiredPadding > options.paddingPx) {
                options.copy(paddingPx = requiredPadding)
            } else {
                options
            }

        val frameTypeLabel =
            when (diagram.type) {
                DiagramType.CLASS -> "class"
                DiagramType.OBJECT -> "object"
                DiagramType.PACKAGE -> "package"
                DiagramType.COMPONENT -> "component"
                DiagramType.COMPOSITE_STRUCTURE -> "composite structure"
                DiagramType.DEPLOYMENT -> "deployment"
                DiagramType.PROFILE -> "profile"
                DiagramType.USE_CASE -> "use case"
                DiagramType.ACTIVITY -> "activity"
                DiagramType.COMMUNICATION -> "communication"
                DiagramType.TIMING -> "timing"
                DiagramType.INTERACTION_OVERVIEW -> "interaction overview"
                DiagramType.BPMN_COLLABORATION -> "collaboration"
                else -> null
            }

        return SvgDocument.render(
            layoutResult = effectiveLayoutResult,
            theme = theme,
            options = effectiveOptions,
            title = diagram.name,
            frameName = diagram.name.takeIf { frameTypeLabel != null },
            frameTypeLabel = frameTypeLabel,
        ) { nodesBuilder, edgesBuilder ->
            val padding = effectiveOptions.paddingPx

            // UML-0076: the activity frame lies below everything else; it has no fill.
            // UML-0077: outer frames first, so an inner frame lies over its outer one.
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlActivityFrame(builder = nodesBuilder, plan = plan, padding = padding)
            }
            // UML-0091: swimlanes of the activity partitions lie over the frame and below the nodes.
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlActivityLanes(builder = nodesBuilder, plan = plan, padding = padding)
            }
            // UML-0093: regions and structured nodes lie over the lanes and below the nodes (nothing without them).
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlActivityRegions(builder = nodesBuilder, plan = plan, padding = padding)
            }
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlStructuredNodes(builder = nodesBuilder, plan = plan, padding = padding)
            }
            // A structured node drawn as a frame is not drawn again as an action.
            val structuredDrawnIds: Set<String> = activityFramePlans.flatMap { p -> p.structured.map { it.id } }.toSet()

            // Groups FIRST — paint backgrounds before children so node boxes
            // appear on top of the group rectangle.
            //
            // Deployment-Diagramme können verschachtelte UmlNode-Groups haben
            // (z.B. EKS Cluster → Pod). Damit der äußere Rahmen hinter dem
            // inneren liegt, werden Groups nach Fläche absteigend sortiert
            // (größte = äußerste zuerst). Für alle anderen Diagrammtypen ist
            // nur eine Verschachtelungsebene möglich — die Sortierung ist
            // dann eine no-op.
            val sortedGroups =
                effectiveLayoutResult.groups.entries.sortedByDescending { (_, gl) ->
                    gl.bounds.size.width * gl.bounds.size.height
                }
            for ((groupId, groupLayout) in sortedGroups) {
                val gx = groupLayout.bounds.origin.x + padding
                val gy = groupLayout.bounds.origin.y + padding
                val gw = groupLayout.bounds.size.width
                val gh = groupLayout.bounds.size.height
                val pkg = packagesById[groupId.value]
                val subject = subjectsById[groupId.value]
                val deployNode = elementIndex[groupId.value] as? UmlNode
                val deployInstance =
                    (elementIndex[groupId.value] as? dev.kuml.uml.UmlInstanceSpecification)?.takeIf { it.deploymentKind != null }
                if (pkg != null && showFolderTabs) {
                    renderPackageGroup(pkg = pkg, gx = gx, gy = gy, gw = gw, gh = gh, theme = theme, nodesBuilder = nodesBuilder)
                } else if (subject != null) {
                    renderSubjectGroup(subject = subject, gx = gx, gy = gy, gw = gw, gh = gh, theme = theme, nodesBuilder = nodesBuilder)
                } else if (deployInstance != null) {
                    // UML-0055: a node instance that holds nested instances is a group; draw its frame like a node's.
                    val nodeLayout =
                        dev.kuml.layout.NodeLayout(
                            bounds =
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = gx, y = gy),
                                    size = dev.kuml.layout.Size(width = gw, height = gh),
                                ),
                        )
                    NodeRendererDispatcher.dispatch(element = deployInstance, layout = nodeLayout, theme = theme, builder = nodesBuilder)
                } else if (deployNode != null) {
                    // Deployment-Diagramm: UmlNode-Gruppe als 3D-Cube-Rahmen rendern.
                    // Gleiche Technik wie renderUmlStateDiagram für den UmlStateMachine-
                    // Rahmen: NodeLayout aus den Group-Bounds konstruieren und durch den
                    // NodeRendererDispatcher schicken (→ renderUmlNode).
                    val nodeLayout =
                        dev.kuml.layout.NodeLayout(
                            bounds =
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = gx, y = gy),
                                    size = dev.kuml.layout.Size(width = gw, height = gh),
                                ),
                        )
                    val routes =
                        effectiveLayoutResult.edges.values.map { route ->
                            route.polylinePoints().map { dev.kuml.layout.Point(x = it.x + padding, y = it.y + padding) }
                        }
                    dev.kuml.io.svg.uml.renderUmlNode(
                        element = deployNode,
                        layout = nodeLayout,
                        theme = theme,
                        builder = nodesBuilder,
                        routes = routes,
                    )
                } else {
                    nodesBuilder.tag(
                        name = "g",
                        attrs =
                            mapOf(
                                "id" to xmlEscapeAttr("system-${groupId.value}"),
                                "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                            ),
                    ) {
                        tag(
                            name = "rect",
                            attrs =
                                mapOf(
                                    "width" to fmt(gw),
                                    "height" to fmt(gh),
                                    "class" to "kuml-system",
                                    "rx" to fmt(theme.borders.cornerRadiusPx),
                                    "ry" to fmt(theme.borders.cornerRadiusPx),
                                ),
                        )
                    }
                }
            }

            // Nodes
            // UML-0010: only class diagrams carry the option; every other diagram type keeps the marks.
            val showVisibility = (diagram.config as? ClassDiagramConfig)?.showVisibility ?: true
            // UML-0016: one resolver per diagram, only when the switch is on; `null` keeps the output unchanged.
            val inherited =
                if ((diagram.config as? ClassDiagramConfig)?.showInheritedMembers == true) {
                    dev.kuml.uml.UmlInheritedMembers
                        .forRoots(diagram.elements)
                } else {
                    null
                }
            // UML-0050: parameter sets and methods under the operations; on unless the class diagram turns it off.
            val operationDetails: dev.kuml.io.svg.uml.OperationDetails =
                if ((diagram.config as? ClassDiagramConfig)?.showOperationDetails == false) {
                    dev.kuml.io.svg.uml.NO_OPERATION_DETAILS
                } else {
                    val behaviorName = dev.kuml.uml.behaviorNameResolver(diagram.elements)
                    val lookup: dev.kuml.io.svg.uml.OperationDetails = { op -> op.operationDetailLines(behaviorName) }
                    lookup
                }
            // UML-0076: the parameters of the activity, by ID, for the parameter nodes.
            val activityParameters: Map<String, dev.kuml.uml.UmlParameter> =
                diagram.elements
                    .filterIsInstance<dev.kuml.uml.UmlActivity>()
                    .take(dev.kuml.uml.UmlActivity.MAX_PER_DIAGRAM)
                    .flatMap { it.parameters.take(dev.kuml.uml.UmlActivity.MAX_PARAMETERS) }
                    .associateBy { it.id }
            // UML-0083: the activities by ID, for the name a call behavior action shows.
            val activitiesById =
                dev.kuml.uml.ActivityFrames
                    .activitiesById(diagram.elements)
            // Wave D7: decider pins of conditional and loop nodes are drawn as diamonds.
            val deciderPinIds =
                dev.kuml.layout.bridge.uml.UmlStructuredControlGeometry
                    .deciderPinIds(diagram.elements.filterIsInstance<dev.kuml.uml.UmlActivityNode>())
            // UML-0033: only object diagrams carry the option; slot types are shown by default.
            val showSlotTypes = (diagram.config as? ObjectDiagramConfig)?.showSlotTypes ?: true
            // UML-0007: slot values that refer to another instance are drawn with its name.
            val instancesById =
                dev.kuml.uml.UmlInstanceValueFormat
                    .instancesById(diagram.elements)
            for ((nodeId, nodeLayout) in effectiveLayoutResult.nodes) {
                val element = elementIndex[nodeId.value]
                if (element != null && nodeId.value !in structuredDrawnIds) {
                    val shifted =
                        nodeLayout.copy(
                            bounds =
                                nodeLayout.bounds.copy(
                                    origin =
                                        nodeLayout.bounds.origin.copy(
                                            x = nodeLayout.bounds.origin.x + padding,
                                            y = nodeLayout.bounds.origin.y + padding,
                                        ),
                                ),
                        )
                    // V3.x Composite-Structure: pass internal connectors for
                    // UmlComponent nodes so they are drawn inside the parent box.
                    val connectors = internalConnectorsByParentId[nodeId.value]
                    if (connectors != null && element is UmlComponent) {
                        dev.kuml.io.svg.uml
                            .renderUmlComponent(
                                element = element,
                                layout = shifted,
                                theme = theme,
                                builder = nodesBuilder,
                                internalConnectors = connectors,
                                showVisibility = showVisibility,
                                collaborations = collaborationsById,
                            )
                    } else if (connectors != null && element is UmlClass) {
                        // UML-0009: connectors between the parts of a class are drawn inside its box.
                        dev.kuml.io.svg.uml
                            .renderUmlClass(
                                element = element,
                                layout = shifted,
                                theme = theme,
                                builder = nodesBuilder,
                                showVisibility = showVisibility,
                                internalConnectors = connectors,
                                collaborations = collaborationsById,
                                inherited = inherited,
                                operationDetails = operationDetails,
                            )
                    } else {
                        NodeRendererDispatcher.dispatch(
                            element = element,
                            layout = shifted,
                            theme = theme,
                            builder = nodesBuilder,
                            showVisibility = showVisibility,
                            instancesById = instancesById,
                            showSlotTypes = showSlotTypes,
                            collaborations = collaborationsById,
                            inherited = inherited,
                            operationDetails = operationDetails,
                            activityParameters = activityParameters,
                            activitiesById = activitiesById,
                            deciderPinIds = deciderPinIds,
                        )
                    }
                }
            }

            // V2.0.47 — Komponenten-Vertrags-Kurznotation. Für jede
            //           UmlComponent, die `provides`/`requires` auf eine
            //           Interface-ID hat, die NICHT als sichtbarer Knoten
            //           existiert, wird ein Lollipop- bzw. Socket-Symbol
            //           über der Komponente gezeichnet (siehe
            //           [UmlComponentContracts]-KDoc).
            if (diagram.type == DiagramType.COMPONENT) {
                for ((nodeId, nodeLayout) in effectiveLayoutResult.nodes) {
                    val element = elementIndex[nodeId.value] as? UmlComponent ?: continue
                    val shifted =
                        nodeLayout.copy(
                            bounds =
                                nodeLayout.bounds.copy(
                                    origin =
                                        nodeLayout.bounds.origin.copy(
                                            x = nodeLayout.bounds.origin.x + padding,
                                            y = nodeLayout.bounds.origin.y + padding,
                                        ),
                                ),
                        )
                    dev.kuml.io.svg.uml.UmlComponentContracts.render(
                        component = element,
                        layout = shifted,
                        isDiagramNode = { id -> id in layoutNodeIdSet },
                        builder = nodesBuilder,
                    )
                }
            }

            // Edges
            // V2.0.47 — `flatElementIndex` muss bei Komponentendiagrammen auch
            // verschachtelte Komponenten kennen, damit der
            // [ComponentPortEdgeClipper] für Connectors zwischen Ports
            // verschachtelter Komponenten die UmlComponent-Instanz findet.
            // Bei allen anderen Diagrammtypen ändert die Rekursion über
            // `buildKumlElementIndex` nichts (Member-Elemente werden eh nicht
            // direkt referenziert).
            val flatElementIndex: Map<String, KumlElement> = elementIndex
            val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id ->
                effectiveLayoutResult.nodes[NodeId(id)]
            }
            // V2.0.47 — Bounds-Lookup für den ComponentPortEdgeClipper.
            //          Liefert die *bereits um Padding verschobene* Bounding-
            //          Box einer Komponente, also exakt die Box die der
            //          NodeRenderer für sie zeichnet. So treffen die
            //          Connector-Endpunkte das Port-Quadrat punktgenau.
            val componentBoundsLookup: (String) -> Rect? = { id ->
                effectiveLayoutResult.nodes[NodeId(id)]?.let { nl ->
                    nl.bounds.copy(
                        origin =
                            nl.bounds.origin.copy(
                                x = nl.bounds.origin.x + padding,
                                y = nl.bounds.origin.y + padding,
                            ),
                    )
                }
            }
            val isComponentDiagram = diagram.type == DiagramType.COMPONENT
            // V2.x — Bounding-Boxen aller sichtbaren Komponenten im Diagramm,
            // für die Hindernis-Erkennung im [ComponentPortEdgeClipper]: eine
            // Port-zu-Port-Kante darf nicht geradlinig durch eine dritte,
            // dazwischenliegende Geschwister-Komponente laufen (Vault-Beispiel
            // [[35 UML Component – Plugin API]]: `kUML Core::theme →
            // PdV Theme Plugin::spi` kreuzte die mittlere
            // `TypeScript Codegen Plugin`-Box).
            val allComponentBounds: List<Rect> =
                if (isComponentDiagram) {
                    flatElementIndex.keys.mapNotNull { componentBoundsLookup(it) }
                } else {
                    emptyList()
                }

            // Fan-out for converging class-/object-diagram endpoint labels
            // (fix/uml-association-label-overlap). Group every label-bearing
            // UmlAssociation/UmlLink end by (nodeId, borderFace) — quantizing
            // the tangent to a coarse N/S/E/W face keeps ends that dock on
            // genuinely different sides of a large node from being stacked
            // together — then assign each sibling a deterministic 0-based
            // index sorted by (edgeId, side). Consumed below so role/
            // multiplicity labels that converge on the same face of the same
            // node fan apart along their own edge tails instead of piling
            // into unreadable overlapping text — same pattern already
            // applied to ERM/Chen cardinality labels via
            // `chenCardinalityStackIndex` in [renderErmChen].
            val umlEndpointStackIndex: Map<Pair<String, UmlEndpointSide>, Int> =
                umlEndpointStackIndices(edges = effectiveLayoutResult.edges, elements = flatElementIndex)

            // PAL 2B-b — name / stereotype / multiplicity / role of associations are placed by the shared
            // LabelPlacer (cost model over nodes, other labels and foreign edges) instead of fixed offsets.
            // Nacharbeit 129 — one self-loop side decision per layout, read by the label plan, the edge loop and the tether.
            val selfLoopPlan = SelfLoopRouter.planAll(layout = effectiveLayoutResult, elementLookup = { id -> flatElementIndex[id] })
            val associationLabelPlan: Map<String, Map<String, dev.kuml.layout.bridge.label.PlacedLabel>> =
                if (isComponentDiagram) {
                    emptyMap()
                } else {
                    fittedLabelPlan ?: dev.kuml.io.svg.uml.UmlAssociationLabelPlan
                        .planFor(
                            layout = effectiveLayoutResult,
                            elements = flatElementIndex,
                            theme = theme,
                            padding = padding,
                            selfLoopPlan = selfLoopPlan,
                        )
                }

            // UML-0001/0002: generalization sets of class diagrams (empty for every other diagram).
            val generalizationSets =
                dev.kuml.uml.GeneralizationSets
                    .setsOf(diagram.elements)
            val hasGeneralizationLabel =
                flatElementIndex.values.any {
                    it is dev.kuml.uml.UmlGeneralization &&
                        dev.kuml.uml.GeneralizationSets
                            .memberLabel(it) != null
                }
            val generalizationSetPlan: dev.kuml.io.svg.uml.UmlGeneralizationSetSvg.SetRenderPlan? =
                generalizationSets
                    .takeIf { diagram.type == DiagramType.CLASS && (it.isNotEmpty() || hasGeneralizationLabel) }
                    ?.let { sets ->
                        dev.kuml.io.svg.uml.UmlGeneralizationSetSvg.plan(
                            sets = sets,
                            elements = flatElementIndex,
                            routes =
                                effectiveLayoutResult.edges.entries.associate { (id, route) ->
                                    id.value to shiftRoute(route = route, dx = padding)
                                },
                            diagramMergeEdges =
                                (diagram.metadata[LayoutMetaKeys.MERGE_EDGES] as? KumlMetaValue.Flag)?.value ?: false,
                        )
                    }
            val suppressedArrowheads: Set<String> =
                generalizationSetPlan?.let {
                    dev.kuml.io.svg.uml.UmlGeneralizationSetSvg
                        .suppressedArrowheads(it)
                } ?: emptySet()

            // UML-0075: pin bindings of activity edges need the nodes and their shifted bounds; built only when needed.
            val pinBoundActivityNodes: Map<String, dev.kuml.uml.UmlActivityNode> =
                if (diagram.type == DiagramType.ACTIVITY &&
                    flatElementIndex.values.any {
                        it is dev.kuml.uml.UmlActivityEdge && (it.sourcePinId != null || it.targetPinId != null)
                    }
                ) {
                    flatElementIndex.values.filterIsInstance<dev.kuml.uml.UmlActivityNode>().associateBy { it.id }
                } else {
                    emptyMap()
                }
            val pinBoundActivityBounds: Map<String, dev.kuml.layout.Rect> =
                if (pinBoundActivityNodes.isEmpty()) {
                    emptyMap()
                } else {
                    effectiveLayoutResult.nodes
                        .filterKeys { it.value in pinBoundActivityNodes }
                        .entries
                        .associate { (id, nl) ->
                            id.value to
                                nl.bounds.copy(
                                    origin = nl.bounds.origin.copy(x = nl.bounds.origin.x + padding, y = nl.bounds.origin.y + padding),
                                )
                        }
                }
            for ((edgeId, route) in effectiveLayoutResult.edges) {
                val element = flatElementIndex[edgeId.value]
                if (element != null) {
                    // V2.x — Self-Loops bekommen eine vergrößerte C-Loop-Route,
                    // statt der von ELK gelieferten 10-px-U-Form, damit Self-FKs
                    // (z.B. `UserPosts.parent → UserPosts`) sichtbar bleiben.
                    val routed =
                        SelfLoopRouter.adjust(
                            element = element,
                            originalRoute = route,
                            nodeLookup = nodeLookup,
                            plan = selfLoopPlan,
                            edgeId = edgeId.value,
                        )
                    val shiftedRoute = shiftRoute(route = routed, dx = padding)
                    // V2.0.46: für Activity-Diagramme die Endpunkte auf den
                    //          tatsächlichen Shape-Rand des Quell-/Zielknotens
                    //          snappen (siehe `activityShapeByNodeId`-KDoc).
                    //          Für andere Diagrammtypen ist die Map leer, also
                    //          ist diese Schleife dann eine reine no-op.
                    val activityClippedRoute =
                        if (activityShapeByNodeId.isNotEmpty() && element is dev.kuml.uml.UmlActivityEdge) {
                            dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.clip(
                                route = shiftedRoute,
                                sourceShape = activityShapeByNodeId[element.sourceId],
                                targetShape = activityShapeByNodeId[element.targetId],
                            )
                        } else {
                            shiftedRoute
                        }
                    // V2.0.47: Connector-Endpunkte in Komponentendiagrammen
                    //          auf die tatsächlichen Port-Quadrate snappen
                    //          (siehe [ComponentPortEdgeClipper]-KDoc). ELK
                    //          kennt keine Port-Geometrie und routet sonst an
                    //          irgendeine Stelle der Komponentenkante. Self-
                    //          Loops im Komponentendiagramm bleiben der vom
                    //          SelfLoopRouter erzeugten C-Loop-Geometrie
                    //          überlassen.
                    val pinBoundRoute =
                        if (element is dev.kuml.uml.UmlActivityEdge && pinBoundActivityNodes.isNotEmpty()) {
                            dev.kuml.io.svg.uml.UmlActivityPinBinding.apply(
                                route = activityClippedRoute,
                                edge = element,
                                nodes = pinBoundActivityNodes,
                                boundsById = pinBoundActivityBounds,
                            )
                        } else {
                            activityClippedRoute
                        }
                    val clippedRoute =
                        if (isComponentDiagram &&
                            element is UmlConnector &&
                            element.end1Id != element.end2Id
                        ) {
                            dev.kuml.io.svg.uml.ComponentPortEdgeClipper.clip(
                                route = pinBoundRoute,
                                end1Id = element.end1Id,
                                end2Id = element.end2Id,
                                componentLookup = { id -> flatElementIndex[id] as? UmlComponent },
                                boundsLookup = componentBoundsLookup,
                                siblingBounds = allComponentBounds,
                            )
                        } else {
                            pinBoundRoute
                        }
                    val srcStackIdx = umlEndpointStackIndex[edgeId.value to UmlEndpointSide.SOURCE] ?: 0
                    val tgtStackIdx = umlEndpointStackIndex[edgeId.value to UmlEndpointSide.TARGET] ?: 0
                    EdgeRendererDispatcher.dispatch(
                        relationship = element,
                        route = clippedRoute,
                        theme = theme,
                        builder = edgesBuilder,
                        sourceStackIndex = srcStackIdx,
                        targetStackIndex = tgtStackIdx,
                        placedLabels = associationLabelPlan[edgeId.value],
                        suppressArrowhead = edgeId.value in suppressedArrowheads,
                    )
                }
            }

            // Tether pass — runs AFTER every edge above so the dashed line from
            // each UmlAssociationClass box to its association line is drawn on
            // top of that line, not underneath it. Iterates flatElementIndex
            // (not diagram.elements directly) so association classes nested
            // inside packageOf { ... } are found too — diagram.elements only
            // holds top-level elements, same reasoning as buildKumlElementIndex's
            // own KDoc. Sorted by id for a stable SVG output order across renders
            // (flatElementIndex is a plain Map, whose iteration order is not
            // itself a documented contract).
            for (element in flatElementIndex.values.filterIsInstance<UmlAssociationClass>().sortedBy { it.id }) {
                val rawRoute = effectiveLayoutResult.edges[EdgeId(element.id)] ?: continue
                val box = effectiveLayoutResult.nodes[NodeId(element.id)] ?: continue
                // Self-association classes (both ends on the same classifier) need the
                // same widened C-loop route the edge-drawing loop above applies via
                // SelfLoopRouter.adjust — without it the tether points at ELK's raw,
                // cramped self-loop route instead of the actually-rendered C-loop.
                val route =
                    SelfLoopRouter.adjust(
                        element = element,
                        originalRoute = rawRoute,
                        nodeLookup = nodeLookup,
                        plan = selfLoopPlan,
                        edgeId = element.id,
                    )
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                val shiftedBounds =
                    box.bounds.copy(
                        origin =
                            box.bounds.origin.copy(
                                x = box.bounds.origin.x + padding,
                                y = box.bounds.origin.y + padding,
                            ),
                    )
                val mid = shiftedRoute.arcLengthMidpoint()
                val anchor = shiftedBounds.borderIntersectionTowards(from = mid)
                renderUmlAssociationClassTether(from = mid, to = anchor, builder = edgesBuilder)
            }

            // UML-0053: n-ary associations (diamond + one line per end), after all edges so the filled diamond
            // covers foreign lines running underneath it. Sorted by id for a stable output order.
            drawNaryAssociations(
                layout = effectiveLayoutResult,
                elements = flatElementIndex,
                padding = padding,
                stackIndices = umlEndpointStackIndex,
                theme = theme,
                builder = edgesBuilder,
            )

            if (generalizationSetPlan != null) {
                dev.kuml.io.svg.uml.UmlGeneralizationSetSvg.render(
                    plan = generalizationSetPlan,
                    nodeRects =
                        effectiveLayoutResult.nodes.values.map { nl ->
                            nl.bounds.copy(
                                origin =
                                    nl.bounds.origin.copy(
                                        x = nl.bounds.origin.x + padding,
                                        y = nl.bounds.origin.y + padding,
                                    ),
                            )
                        },
                    placedLabelRects = associationLabelPlan.values.flatMap { labels -> labels.values.map { it.rect } },
                    canvas =
                        Rect(
                            origin = dev.kuml.layout.Point(x = 0f, y = 0f),
                            size =
                                dev.kuml.layout.Size(
                                    width = effectiveLayoutResult.canvas.width + 2 * padding,
                                    height = effectiveLayoutResult.canvas.height + 2 * padding,
                                ),
                        ),
                    theme = theme,
                    builder = edgesBuilder,
                )
            }

            // Wave D1: exception handlers (zigzag lines) after the edges, before the bolts of interrupting edges.
            if (diagram.type == DiagramType.ACTIVITY) {
                dev.kuml.io.svg.uml.renderUmlExceptionHandlers(
                    builder = edgesBuilder,
                    drawings =
                        collectExceptionHandlerDrawings(
                            elements = flatElementIndex.values,
                            layout = effectiveLayoutResult,
                            shapes = activityShapeByNodeId,
                            padding = padding,
                        ),
                )
            }
            // UML-0091: lane names after every edge, so that no line runs over a name.
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlActivityLaneHeaders(builder = edgesBuilder, plan = plan, padding = padding)
            }
            // UML-0093: bolts over the edges, then the names of regions and the headers of structured nodes. The cells of
            // expansion nodes come last of all, over frames and edges.
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlInterruptBolts(builder = edgesBuilder, plan = plan, padding = padding)
            }
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlActivityClusterHeaders(builder = edgesBuilder, plan = plan, padding = padding)
            }
            for (plan in activityFramePlans) {
                dev.kuml.io.svg.uml
                    .renderUmlExpansionNodes(builder = edgesBuilder, plan = plan, padding = padding)
                dev.kuml.io.svg.uml
                    .renderUmlControlDetails(builder = edgesBuilder, plan = plan, padding = padding)
            }
        }
    }

    /**
     * Rendert ein C4-Diagramm + Layout-Ergebnis als SVG-String.
     *
     * @param diagram das C4-Diagramm
     * @param model das übergeordnete C4-Modell für Element-Lookup
     * @param layoutResult berechnete Positionen und Routing-Pfade
     * @param theme visuelles Theme; Standard: [PlainTheme]
     * @param options Renderer-Optionen; Standard: [SvgRenderOptions.DEFAULT]
     * @return wohlgeformter SVG-String
     */
    public fun toSvg(
        diagram: C4Diagram,
        model: C4Model,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        // PAL wave E2 (16b): a C4 canvas keeps at least 24 px between the content (notes included) and the viewBox edge.
        @Suppress("NAME_SHADOWING")
        val options =
            if (options.paddingPx < C4_CANVAS_PADDING_PX) options.copy(paddingPx = C4_CANVAS_PADDING_PX) else options
        val c4TypeLabel =
            when (diagram) {
                is SystemContextDiagram -> "system context"
                is ContainerDiagram -> "container"
                is ComponentDiagram -> "component"
                is DeploymentDiagram -> "deployment"
                is DynamicDiagram -> "dynamic"
                is SystemLandscapeDiagram -> "system landscape"
            }

        // Notes (P-COM-04): placed after the layout, drawn below with their dotted anchor lines.
        val notesPlaced =
            dev.kuml.layout.bridge.note.C4NotePlacement
                .place(model = model, diagram = diagram, layout = layoutResult)
                .layout
        // PAL wave 2G-b: relationship labels are planned (wrapped, placed, opposite edges pushed apart) before the
        // canvas is fixed; the canvas then grows with the labels.
        val c4Fits = c4FitLabels(model = model, layoutResult = notesPlaced, theme = theme)

        @Suppress("NAME_SHADOWING")
        val layoutResult = c4Fits.first
        val c4Plan = c4Fits.second
        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = c4TypeLabel,
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            val elementIndex = model.elements.associateBy { it.id }
            val relationshipIndex = model.relationships.associateBy { it.id }

            // Groups FIRST — paint backgrounds before children so node boxes
            // appear on top of the group rectangle.
            for ((groupId, groupLayout) in layoutResult.groups) {
                val gx = groupLayout.bounds.origin.x + padding
                val gy = groupLayout.bounds.origin.y + padding
                val gw = groupLayout.bounds.size.width
                val gh = groupLayout.bounds.size.height
                // Resolve the anchor element so we can render its name label
                // in the 36px top-inset that C4LayoutBridge.C4_BOUNDARY_INSETS reserves.
                val anchorElement = elementIndex[groupId.value]
                nodesBuilder.tag(
                    name = "g",
                    attrs =
                        mapOf(
                            "id" to xmlEscapeAttr("system-${groupId.value}"),
                            "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                        ),
                ) {
                    tag(
                        name = "rect",
                        attrs =
                            mapOf(
                                "width" to fmt(gw),
                                "height" to fmt(gh),
                                "class" to "kuml-system",
                                "rx" to fmt(theme.borders.cornerRadiusPx),
                                "ry" to fmt(theme.borders.cornerRadiusPx),
                            ),
                    )
                    // Render boundary label inside the top inset area.
                    // ContainerDiagram anchor = C4SoftwareSystem → "[Software System]" + name
                    // ComponentDiagram anchor = C4Container → "[Container: <technology>]" + name
                    when (anchorElement) {
                        is C4Container -> {
                            tag(
                                name = "text",
                                attrs =
                                    mapOf(
                                        "class" to "kuml-stereotype",
                                        "x" to fmt(gw / 2f),
                                        "y" to "14",
                                        "text-anchor" to "middle",
                                    ),
                            ) {
                                text(
                                    dev.kuml.c4.model
                                        .c4TypeTag(anchorElement),
                                )
                            }
                            tag(
                                name = "text",
                                attrs =
                                    mapOf(
                                        "class" to "kuml-title",
                                        "x" to fmt(gw / 2f),
                                        "y" to "30",
                                        "text-anchor" to "middle",
                                    ),
                            ) { text(anchorElement.name) }
                        }
                        is C4SoftwareSystem -> {
                            tag(
                                name = "text",
                                attrs =
                                    mapOf(
                                        "class" to "kuml-stereotype",
                                        "x" to fmt(gw / 2f),
                                        "y" to "14",
                                        "text-anchor" to "middle",
                                    ),
                            ) {
                                text(
                                    dev.kuml.c4.model
                                        .c4TypeTag(anchorElement),
                                )
                            }
                            tag(
                                name = "text",
                                attrs =
                                    mapOf(
                                        "class" to "kuml-title",
                                        "x" to fmt(gw / 2f),
                                        "y" to "30",
                                        "text-anchor" to "middle",
                                    ),
                            ) { text(anchorElement.name) }
                        }
                        else -> Unit // Unknown anchor type — boundary rect only, no label
                    }
                }
            }

            // Nodes
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val element = elementIndex[nodeId.value]
                if (element != null) {
                    val shifted =
                        nodeLayout.copy(
                            bounds =
                                nodeLayout.bounds.copy(
                                    origin =
                                        nodeLayout.bounds.origin.copy(
                                            x = nodeLayout.bounds.origin.x + padding,
                                            y = nodeLayout.bounds.origin.y + padding,
                                        ),
                                ),
                        )
                    NodeRendererDispatcher.dispatch(element = element, layout = shifted, theme = theme, builder = nodesBuilder)
                }
            }

            for (note in model.notes) {
                val nl = layoutResult.nodes[NodeId(note.id)] ?: continue
                val shifted =
                    nl.copy(
                        bounds =
                            nl.bounds.copy(
                                origin =
                                    nl.bounds.origin.copy(
                                        x = nl.bounds.origin.x + padding,
                                        y =
                                            nl.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                renderNote(
                    id = note.id,
                    body = note.body,
                    layout = shifted,
                    frame = dev.kuml.layout.bridge.NoteFrameStyle.DOG_EAR,
                    frameClasses = "kuml-comment kuml-c4-note",
                    builder = nodesBuilder,
                    kind = note.kind,
                )
            }
            for (link in model.noteLinks) {
                val route = layoutResult.edges[EdgeId(link.id)] ?: continue
                renderNoteAnchor(route = shiftRoute(route = route, dx = padding), style = NoteAnchorStyle.DASHED, builder = edgesBuilder)
            }

            // Edges
            //
            // Für reguläre C4-Diagramme (SystemContext, Container, Component,
            // Landscape, Deployment) sind die Layout-Edges per Relationship-ID
            // adressiert; [renderC4Relationship] rendert eine durchgezogene
            // Linie + Label.
            //
            // Für ein [DynamicDiagram] emittiert die [C4LayoutBridge] zusätzlich
            // pro [dev.kuml.c4.model.C4Interaction] eine Edge mit der
            // Interaction-ID — diese ID existiert nicht im `relationshipIndex`,
            // also löst der Fallback unten auf den interaction-Index auf und
            // dispatcht in [renderC4Interaction] (durchgezogen für request,
            // gestrichelt für response, Label mit Sequenznummer-Prefix).
            //
            // V11.x — Label-Überlappungserkennung: wenn zwei C4-Relationship-
            // Labels nach [EdgeLabelGeometry.midAnchor] räumlich zu nah
            // beieinander landen (x-Abstand < 40 px, y-Abstand < 120 px),
            // werden sie senkrecht gestaffelt (±LABEL_STAGGER_PX). Tritt
            // typischerweise auf, wenn zwei Kanten dasselbe Element als
            // Source/Target haben und ELK sie durch denselben vertikalen
            // Korridor routet — z.B. Customer→InternetBanking und
            // InternetBanking→EmailService im C4-Container-Beispiel.
            val interactionIndex: Map<String, dev.kuml.c4.model.C4Interaction> =
                if (diagram is DynamicDiagram) {
                    diagram.interactions.associateBy { it.id }
                } else {
                    emptyMap()
                }

            // Pre-compute all shifted routes so the stagger-detection and the
            // rendering pass both use the same (already-padded) coordinates.
            val shiftedEdgeRoutes: Map<EdgeId, EdgeRoute> =
                layoutResult.edges.mapValues { (id, route) -> shiftRoute(route = c4Plan.routes[id.value] ?: route, dx = padding) }

            for ((edgeId, shiftedRoute) in shiftedEdgeRoutes) {
                val rel = relationshipIndex[edgeId.value]
                if (rel != null) {
                    val placedRect =
                        c4Plan.placed[edgeId.value]?.rect?.let {
                            it.copy(origin = it.origin.copy(x = it.origin.x + padding, y = it.origin.y + padding))
                        }
                    renderC4Relationship(
                        rel = rel,
                        route = shiftedRoute,
                        theme = theme,
                        builder = edgesBuilder,
                        plannedLines = c4Plan.lines[edgeId.value],
                        plannedRect = placedRect,
                        lineHeightPx = c4Plan.lineHeightPx,
                        fontSizePx = c4Plan.fontSizePx,
                    )
                    continue
                }
                val interaction = interactionIndex[edgeId.value]
                if (interaction != null) {
                    renderC4Interaction(interaction = interaction, route = shiftedRoute, theme = theme, builder = edgesBuilder)
                }
            }
        }
    }

    /**
     * Nacharbeit 39: the notes of a UML sequence diagram are placed after the layout, against the scene the draw functions
     * produce, by [dev.kuml.layout.bridge.note.SeqNotePlacer]. Comment nodes and links an older layout may still carry
     * are dropped first, so the lifelines never depend on notes.
     */
    internal fun placeUmlSeqNotes(
        diagram: KumlDiagram,
        interaction: UmlInteraction,
        rawLayout: LayoutResult,
        labelBackdropFill: String = "white",
        measure: dev.kuml.layout.bridge.note.NoteMeasure = dev.kuml.layout.bridge.note.DefaultNoteMeasure,
    ): dev.kuml.layout.bridge.note.NotePlacementResult {
        val comments = diagram.elements.filterIsInstance<dev.kuml.uml.UmlComment>()
        val links = diagram.elements.filterIsInstance<dev.kuml.uml.UmlCommentLink>()
        val noteIds = comments.map { dev.kuml.layout.NodeId(it.id) }.toSet()
        val linkIds = links.map { dev.kuml.layout.EdgeId(it.id) }.toSet()
        val base =
            rawLayout.copy(
                nodes = rawLayout.nodes.filterKeys { it !in noteIds },
                edges = rawLayout.edges.filterKeys { it !in linkIds },
            )
        val empty =
            dev.kuml.layout.bridge.note
                .NotePlacementResult(layout = base, unresolved = emptyList(), truncated = emptyList())
        if (comments.isEmpty() || base.nodes.isEmpty()) return empty
        val scene = SeqNoteScenes.uml(interaction = interaction, layout = base, labelBackdropFill = labelBackdropFill)
        val inputs =
            comments.map { c ->
                dev.kuml.layout.bridge.note.NotePlacementInput(
                    noteId = c.id,
                    body = c.body,
                    kind = c.kind,
                    placement = c.placement,
                    pin = c.pin,
                    anchors =
                        links
                            .filter { it.commentId == c.id }
                            .map {
                                dev.kuml.layout.bridge.note
                                    .NoteAnchorRef(linkId = it.id, targetId = it.annotatedElementId)
                            },
                )
            }
        val placed =
            dev.kuml.layout.bridge.note.SeqNotePlacer
                .place(layout = base, notes = inputs, scene = scene, measure = measure)
        // Nacharbeit 102: the placer evaluates the placement hint itself; its misses become KUML-NOTE-W004 (and W008 for a pin).
        dev.kuml.layout.bridge.note.NotePlacementMissCollector
            .report(placed.findings)
        return placed
    }

    private fun renderUmlSequence(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val interaction =
            diagram.elements.filterIsInstance<UmlInteraction>().firstOrNull()
                ?: return SvgDocument.render(
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                    title = diagram.name,
                ) { _, _ -> } // fallback

        @Suppress("NAME_SHADOWING")
        val layoutResult =
            placeUmlSeqNotes(
                diagram = diagram,
                interaction = interaction,
                rawLayout = layoutResult,
                labelBackdropFill = theme.colors.effectiveNodeFill.toHex(),
            ).layout

        val visibleIds = interaction.lifelines.map { it.id }.toSet()

        // V3.0.x: Wenn das Interaktion Combined Fragments enthält, ragt der
        // Fragment-Rahmen FRAGMENT_PADDING (24 px) links und rechts über die
        // äußersten Lifelines hinaus. Das Default-Canvas-Padding (16 px)
        // reicht dafür nicht — die rechte Frame-Kante wäre außerhalb der
        // SVG-`viewBox` und würde geclippt (Symptom: ALT-Box rechts
        // abgeschnitten). Heben wir das effektive Padding deshalb auf mindestens
        // `FRAGMENT_PADDING + 16` an, sobald Fragments im Spiel sind. Die Formel
        // ergibt sich aus: canvasGap = paddingPx − FRAGMENT_PADDING_H. Mit +4 war
        // der sichtbare Abstand zwischen Frame-Rand und Diagramm-Rand nur 4 px —
        // der Frame berührte optisch den Rand. Mit +16 bleibt ein komfortabler
        // 16-px-Puffer auf jeder Seite.
        val effectiveOptions =
            options.copy(
                paddingPx =
                    dev.kuml.io.svg.uml.umlSeqEffectivePaddingPx(
                        hasFragments = interaction.fragments.isNotEmpty(),
                        paddingPx = options.paddingPx,
                    ),
            )

        // V3.x — self-call labels overflowing the right frame edge. renderUmlSelfCall
        // (UmlSequenceSvg) draws a self-message's label unconstrained — no maxWidth clamp,
        // unlike a normal cross-lifeline message, which is compressed to fit between its two
        // lifeline columns. A long self-call label on the rightmost lifeline (e.g.
        // "docker compose up -d --remove-orphans") can therefore extend past
        // `layoutResult.canvas.width`, exactly where the outer diagram frame's right edge
        // sits — the label gets visually clipped by the SVG viewBox. Grow the canvas (not the
        // lifeline's own header box — see umlSelfCallRightExtent KDoc for why that would
        // distort it disproportionately) to the widest such extent, same "grow the canvas for
        // chrome" philosophy as the fragment-padding bump above.
        val selfCallRightExtent =
            interaction.messages
                .filter { it.fromLifelineId == it.toLifelineId }
                .mapNotNull { msg ->
                    val lifelineLayout = layoutResult.nodes[dev.kuml.layout.NodeId(msg.fromLifelineId)] ?: return@mapNotNull null
                    val cx = lifelineLayout.bounds.origin.x + lifelineLayout.bounds.size.width / 2f
                    dev.kuml.io.svg.uml
                        .umlSelfCallRightExtent(cx = cx, label = msg.label)
                }.maxOrNull() ?: 0f
        val effectiveLayoutResult =
            if (selfCallRightExtent > layoutResult.canvas.width) {
                layoutResult.copy(canvas = layoutResult.canvas.copy(width = selfCallRightExtent))
            } else {
                layoutResult
            }

        return SvgDocument.render(
            layoutResult = effectiveLayoutResult,
            theme = theme,
            options = effectiveOptions,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "sequence",
        ) { nodesBuilder, edgesBuilder ->
            val padding = effectiveOptions.paddingPx
            val shiftedLayouts = mutableMapOf<dev.kuml.layout.NodeId, dev.kuml.layout.NodeLayout>()

            // 1. Pre-compute shifted lifeline layouts WITHOUT emitting SVG.
            //    We need them already when the fragments are rendered so the
            //    fragment frame spans the correct X-range, but the lifeline
            //    heads + dashed time axes must be painted AFTER the fragment
            //    background — otherwise the alt/opt/loop frame (in <g id="edges">,
            //    or — previously — even in nodesBuilder after the lifelines)
            //    overpaints the dashed verticals inside the frame. Classic
            //    z-order bug; same family as the C4-groups-before-nodes fix.
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                if (interaction.lifelines.find { it.id == nodeId.value } == null) continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                shiftedLayouts[nodeId] = shifted
            }

            // 2. Render combined fragments FIRST into the nodes layer, so they
            //    sit BEHIND the lifeline dashed verticals (and behind everything
            //    in <g id="edges"> — execution specs, messages, …). The fragment
            //    frame already uses fill="none", so only the operator-tag pentagon
            //    in the top-left corner paints opaque, and that corner sits
            //    OUTSIDE the leftmost lifeline's centre-line (frame starts at
            //    minLifelineX - FRAGMENT_PADDING).
            //
            // Label backdrop: ALL message/guard label background rects use ONE
            // uniform colour — the theme's effective node fill (the lifeline
            // header "Kästchen" colour), not the raw canvas background. Reason:
            // the fragment frame rect (BREAK's "#eef6ff" or LOOP/ALT/OPT/PAR's
            // "none") also carries class="kuml-class", and the generated CSS rule
            // `.kuml-class { fill: ... }` (SvgDocument.kt) has higher specificity
            // than the presentation attribute, so it ALWAYS wins — every fragment
            // interior actually renders as effectiveNodeFill, never canvas white
            // or "#eef6ff". Matching labels against the fill attribute (as before)
            // therefore matched a colour that never visually appears, producing
            // mismatched blue/white label chips. Matching effectiveNodeFill makes
            // in-fragment label chips blend invisibly with their true backdrop,
            // and out-of-fragment chips subtly match the lifeline header boxes.
            val labelBackdropFill = theme.colors.effectiveNodeFill.toHex()
            val visibleLifelineLayouts =
                interaction.lifelines
                    .mapNotNull { shiftedLayouts[dev.kuml.layout.NodeId(it.id)] }
            val fragmentRenderResult =
                dev.kuml.io.svg.uml.renderUmlCombinedFragments(
                    fragments = interaction.fragments,
                    interaction = interaction,
                    visibleLifelineLayouts = visibleLifelineLayouts,
                    builder = nodesBuilder,
                    labelBackdropFill = labelBackdropFill,
                )

            // 3. NOW render the lifeline heads + dashed time axes on top of the
            //    fragment background. The dashed verticals stay visible inside
            //    every alt/opt/loop frame.
            val umlHeadShowKeyword =
                interaction.lifelines.none {
                    dev.kuml.layout.bridge
                        .seqHeadLines(name = it.name)
                        .size > 1
                }
            for ((nodeId, shifted) in shiftedLayouts) {
                val lifeline = interaction.lifelines.find { it.id == nodeId.value } ?: continue
                dev.kuml.io.svg.uml.renderUmlLifelineHead(
                    element = lifeline,
                    layout = shifted,
                    theme = theme,
                    builder = nodesBuilder,
                    showKeyword = umlHeadShowKeyword,
                )
            }

            // 3b. Guard labels (`[k ≤ 3]`, `[kompiliert]` …) paint AFTER the lifelines,
            //     still into the nodes layer — otherwise a lifeline's dashed vertical
            //     would paint over the guard's own background rect + text (the guard
            //     sits inside the fragment, not just on its border). See
            //     renderUmlCombinedFragments doc comment.
            dev.kuml.io.svg.uml
                .renderUmlGuardLabels(guards = fragmentRenderResult.guardLabels, builder = nodesBuilder, tabs = fragmentRenderResult.tabs)

            // 4. Render messages directly into the edges layer — they paint
            //    last (after the entire nodes layer), so arrows always sit on
            //    top of frames and lifelines.
            dev.kuml.io.svg.uml.renderUmlSeqMessages(
                messages = interaction.messages,
                visibleLifelineIds = visibleIds,
                nodeLayouts = shiftedLayouts,
                builder = edgesBuilder,
                operandFirstSeqs =
                    dev.kuml.io.svg.uml.umlOperandFirstSeqs(
                        fragments = interaction.fragments,
                        msgById = interaction.messages.associateBy { it.id },
                    ),
                labelBackdropFill = labelBackdropFill,
            )

            // 5. V0.23.1 — UML Comments. Sequence diagrams route lifelines
            //    through UmlLayoutBridge → ELK like any other diagram type, so
            //    UmlComment elements placed in diagram.elements already have a
            //    computed position in layoutResult.nodes. UmlCommentLink edges
            //    likewise already have a computed route in layoutResult.edges
            //    (EndpointResolver handles UmlCommentLink like any other
            //    relationship). Only the comment box + dashed anchor line need
            //    a render call here — everything else came for free from the
            //    generic layout pipeline.
            val commentsById = diagram.elements.filterIsInstance<dev.kuml.uml.UmlComment>().associateBy { it.id }
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val comment = commentsById[nodeId.value] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = comment, layout = shifted, theme = theme, builder = nodesBuilder)
            }
            val commentLinks = diagram.elements.filterIsInstance<dev.kuml.uml.UmlCommentLink>()
            for (link in commentLinks) {
                val route = layoutResult.edges[dev.kuml.layout.EdgeId(link.id)] ?: continue
                EdgeRendererDispatcher.dispatch(
                    relationship = link,
                    route = shiftRoute(route = route, dx = padding),
                    theme = theme,
                    builder = edgesBuilder,
                )
            }
        }
    }

    /** UML-0004: minimum distance of a planned edge label from the visible edge of a class or object diagram. */
    private const val UML_LABEL_MARGIN_PX: Float = 8f

    /** Minimum canvas padding of C4 diagrams (PAL wave E2, 16b). */
    private const val C4_CANVAS_PADDING_PX: Float = 24f

    /**
     * Clearance kept between a state-machine transition label's estimated
     * background rect and the SM frame's own border. Used by
     * [umlStmWidenForLabelOverhang] to size how much wider the frame must
     * grow — a few px beyond the frame's 1.5px stroke so a widened frame
     * still shows clearly visible breathing room, not just touches the
     * label.
     */
    private const val STM_LABEL_FRAME_CLEARANCE_PX: Float = 6f

    // Character width and one-line limit used to estimate edge-label rectangles for the note placement.
    private const val SYSML2_LABEL_CHAR_PX: Float = 7.2f

    /** Estimated width per character of an activity action name (bold title font). */
    private const val ACT_TITLE_CHAR_PX: Float = 8.6f

    // STM label placement: hard top/left limit (below the frame title) and canvas clearance right/bottom.
    private const val STM_LABEL_FRAME_LEFT_PX: Float = 8f
    private const val STM_LABEL_FRAME_TOP_PX: Float = 20f

    /** Nacharbeit 43: a transition label without a free spot is wrapped at this fraction of the normal width and planned again. */
    private const val STM_NARROW_WRAP_FACTOR: Float = 0.6f
    private const val STM_LABEL_CANVAS_CLEARANCE_PX: Float = 12f

    /** Builds a UML state-machine transition's "trigger [guard] / effect" label text. */
    private fun umlStmTransitionLabel(transition: dev.kuml.uml.UmlTransition): String =
        buildList {
            if (transition.trigger != null) add(transition.trigger)
            // Guard is stored as-is from DSL (may already include "[...]" brackets)
            if (transition.guard != null) add(transition.guard)
            if (transition.effect != null) add("/ ${transition.effect}")
        }.joinToString(" ")

    /**
     * Resolves the (x, y) a transition's label would render at *absent* any
     * cluster override — i.e. the point [umlStmComputeLabelStackAssignments]'s
     * clustering pass measures overlap from, and what
     * [umlStmTransitionLabelAnchor] falls back to for an unclustered
     * (`index == 0`) label.
     *
     * V3.x — Back-edge label repositioning: in a top-to-bottom STM the
     * longest segment of a back-edge (e.g. Yellow→Red) is the long vertical
     * run on the left side of the diagram. Its midpoint sits at the y-level
     * of an intermediate state and far to the left, which causes the label
     * to overlap that state. Instead we anchor the label at 8 % of the arc
     * length from the source — this lands in the short upward stub that
     * exits the source state, which is always in the whitespace BELOW the
     * nearest intermediate node and ABOVE the source state.
     *
     * Bug fix: this back-edge anchor used to be applied *after* clustering,
     * bypassing it entirely — so several back-edges converging on the same
     * target state (e.g. multiple "E-Mail sent successful" transitions into
     * one state) each landed at their own 8 %-arc point with no collision
     * check between them, even when those points ended up only a few px
     * apart. Computing the effective anchor here, *before*
     * [umlStmComputeLabelStackAssignments] runs its clustering pass, lets
     * that pass see back-edges' true rendered positions and stagger them
     * like any other overlapping label group.
     */
    private fun umlStmEffectiveAnchor(
        shiftedRoute: dev.kuml.layout.EdgeRoute,
        label: String,
    ): Pair<Float, Float> {
        val isBackEdge = label.isNotEmpty() && shiftedRoute.source.y > shiftedRoute.target.y + 5f
        return if (isBackEdge) {
            val a = EdgeLabelGeometry.anchorAt(route = shiftedRoute, fraction = 0.08f)
            a.x to a.y
        } else {
            dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
                .labelAnchor(shiftedRoute)
        }
    }

    /**
     * Pre-computes per-transition label stacking (see
     * [dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.computeLabelStackAssignmentsFromAnchors])
     * from [layoutResult]'s edges, already shifted into the same *shifted*
     * (padding-applied) coordinate space [umlStmTransitionLabelAnchor] and the
     * render loop use — computing it from the raw, unshifted route would
     * offset every overridden sibling by `padding` px relative to its
     * correctly-shifted stackIndex-0 neighbour.
     *
     * Feeds each edge's *effective* anchor ([umlStmEffectiveAnchor] — the
     * back-edge 8%-arc point where applicable) into clustering, not the
     * route's raw natural midpoint, so back-edges that converge on the same
     * target get detected as overlapping and staggered (see
     * [umlStmEffectiveAnchor]'s KDoc for the bug this fixes).
     */
    private fun umlStmComputeLabelStackAssignments(
        layoutResult: LayoutResult,
        transitionIndex: Map<String, dev.kuml.uml.UmlTransition>,
        padding: Float,
    ): Map<dev.kuml.layout.EdgeId, dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.LabelStackAssignment> =
        dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.computeLabelStackAssignmentsFromAnchors(
            layoutResult.edges.entries.map { (edgeId, route) ->
                val transition = transitionIndex[edgeId.value]
                val labelText = transition?.let { umlStmTransitionLabel(it).ifEmpty { null } }
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                val anchor = umlStmEffectiveAnchor(shiftedRoute = shiftedRoute, label = labelText ?: "")
                dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
                    .LabelAnchorInput(edgeId = edgeId, anchor = anchor, labelText = labelText)
            },
        )

    /**
     * Resolves the (x, y) a single transition's label renders at — same
     * priority order as [dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.render]'s
     * own `overrideLabelAnchor ?: labelAnchor(route)` fallback, factored out
     * so [umlStmWidenForLabelOverhang]'s pre-pass and the actual render loop
     * agree on exactly where every label will land.
     *
     * Priority: the cluster's shared-baseline override (present for every
     * sibling after a cluster's first member — see
     * [dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.computeLabelStackAssignmentsFromAnchors])
     * wins; without one, falls back to this edge's own [umlStmEffectiveAnchor].
     */
    private fun umlStmTransitionLabelAnchor(
        shiftedRoute: dev.kuml.layout.EdgeRoute,
        label: String,
        assignment: dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer.LabelStackAssignment?,
    ): Pair<Float, Float> = assignment?.anchorOverride ?: umlStmEffectiveAnchor(shiftedRoute = shiftedRoute, label = label)

    /**
     * Widens the state-machine frame (and, if needed, the overall canvas) so
     * every transition label's estimated background rect fits inside the
     * frame's own drawn border, instead of repositioning labels away from
     * their natural, edge-aligned anchor.
     *
     * Bug fix: a transition can get routed through a narrow corridor close
     * to the SM frame border — e.g. a state → final-state edge ELK routes
     * around the outside of intermediate states. A label centred on that
     * corridor can be wider than the corridor itself, so its background rect
     * crosses the frame's drawn border. The earlier fix clamped the label's
     * x-coordinate inward to keep it inside the existing frame — but that
     * visually disconnects the label from the line it annotates. Growing the
     * frame (and canvas) instead keeps every label exactly where its route
     * geometry puts it; only the frame's own width changes.
     *
     * Only the SM frame's bounds and canvas width grow — vertices, edges and
     * comments keep their positions *relative to each other* by shifting
     * right by [leftOverhang] wherever the frame gained room on the left;
     * the frame itself grows on both sides to enclose them (see inline
     * comments below for the exact math). Returns [layoutResult] unchanged
     * when no label overflows (the overwhelmingly common case), so unrelated
     * diagrams render byte-for-byte identical to before this fix.
     */
    private fun umlStmWidenForLabelOverhang(
        layoutResult: LayoutResult,
        sm: UmlStateMachine,
        transitionIndex: Map<String, dev.kuml.uml.UmlTransition>,
        padding: Float,
    ): LayoutResult {
        val smGroupId = dev.kuml.layout.GroupId(sm.id)
        val smGroupLayout = layoutResult.groups[smGroupId] ?: return layoutResult
        val smFrameLeft = smGroupLayout.bounds.origin.x + padding
        val smFrameRight = smFrameLeft + smGroupLayout.bounds.size.width

        val preAssignments =
            umlStmComputeLabelStackAssignments(layoutResult = layoutResult, transitionIndex = transitionIndex, padding = padding)
        var leftOverhang = 0f
        var rightOverhang = 0f
        for ((edgeId, route) in layoutResult.edges) {
            val transition = transitionIndex[edgeId.value] ?: continue
            val label = umlStmTransitionLabel(transition)
            if (label.isEmpty()) continue
            val shiftedRoute = shiftRoute(route = route, dx = padding)
            val (mx, _) = umlStmTransitionLabelAnchor(shiftedRoute = shiftedRoute, label = label, assignment = preAssignments[edgeId])
            val halfWidth =
                dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
                    .estimateLabelHalfWidth(label)
            leftOverhang = maxOf(leftOverhang, (smFrameLeft + STM_LABEL_FRAME_CLEARANCE_PX) - (mx - halfWidth))
            rightOverhang = maxOf(rightOverhang, (mx + halfWidth) - (smFrameRight - STM_LABEL_FRAME_CLEARANCE_PX))
        }
        if (leftOverhang <= 0f && rightOverhang <= 0f) return layoutResult

        // Shift every node/edge/nested-group by leftOverhang so nothing lands
        // at a negative x once the frame's left edge grows outward by the
        // same amount — the frame itself is handled separately below and
        // must NOT receive this shift, or its left edge would move together
        // with its contents and end up right back where it started.
        val shiftedNodes =
            layoutResult.nodes.mapValues { (_, nodeLayout) ->
                nodeLayout.copy(
                    bounds =
                        nodeLayout.bounds.copy(
                            origin = nodeLayout.bounds.origin.copy(x = nodeLayout.bounds.origin.x + leftOverhang),
                        ),
                    ports = nodeLayout.ports.mapValues { (_, p) -> p.copy(x = p.x + leftOverhang) },
                )
            }
        val shiftedEdges =
            layoutResult.edges.mapValues { (_, route) -> shiftRoute(route = route, dx = leftOverhang, dy = 0f) }
        val shiftedGroups =
            layoutResult.groups.mapValues { (groupId, groupLayout) ->
                if (groupId == smGroupId) {
                    // The frame's own left edge stays put; only its width grows —
                    // by leftOverhang (to keep enclosing the now-shifted content)
                    // plus rightOverhang (the original right-side label overflow).
                    groupLayout.copy(
                        bounds =
                            groupLayout.bounds.copy(
                                size =
                                    groupLayout.bounds.size.copy(
                                        width = groupLayout.bounds.size.width + leftOverhang + rightOverhang,
                                    ),
                            ),
                    )
                } else {
                    groupLayout.copy(
                        bounds =
                            groupLayout.bounds.copy(
                                origin = groupLayout.bounds.origin.copy(x = groupLayout.bounds.origin.x + leftOverhang),
                            ),
                    )
                }
            }
        return layoutResult.copy(
            canvas = layoutResult.canvas.copy(width = layoutResult.canvas.width + leftOverhang + rightOverhang),
            nodes = shiftedNodes,
            edges = shiftedEdges,
            groups = shiftedGroups,
        )
    }

    /**
     * Widens a plain UML ACTIVITY diagram's canvas so every activity edge's
     * `[guard]` label fits inside the diagram's outer frame instead of
     * running past its left/right border (Vault feedback: a long guard like
     * `[has BackupDelegateFunction AND OrdinaryDelegateFunction for this
     * BackupDelegateFunction]` overflowed the frame on a decision edge).
     *
     * Unlike [umlStmWidenForLabelOverhang] (which grows a dedicated
     * state-machine frame GROUP), plain UML activity diagrams draw their
     * frame the generic way — [SvgDocument.render]'s `renderDiagramFrame`
     * spans the canvas directly (`canvasW - 2 * `[DIAGRAM_FRAME_INSET_PX]`,
     * see that function). So there's no separate frame rect to resize here:
     * growing [layoutResult]'s canvas width (and shifting every node/edge/
     * group right by the overflow found on the left) is enough —
     * `SvgDocument.render` then draws a wider frame that automatically
     * reaches the new canvas edges.
     *
     * Returns [layoutResult] unchanged when no guard overflows (the
     * overwhelming majority of activity diagrams), so unrelated diagrams
     * render byte-for-byte identical to before this fix.
     */
    private fun umlActivityWidenForGuardOverhang(
        layoutResult: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        theme: KumlTheme,
        plannedOnly: Boolean = false,
    ): LayoutResult {
        val (left, right) =
            umlActivityGuardOverhang(
                layoutResult = layoutResult,
                elements = elements,
                padding = padding,
                theme = theme,
                plannedOnly = plannedOnly,
            )
        if (left <= 0f && right <= 0f) return layoutResult
        return sysml2ShiftLayoutX(layoutResult = layoutResult, dx = left, growW = left + right)
    }

    /** [umlActivityWidenForGuardOverhang] on fitted frames (UML-0092): the frame plans move with the layout. */
    private fun umlActivityWidenFramesForGuardOverhang(
        fit: dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry.FitGrouped,
        elements: List<KumlElement>,
        padding: Float,
        theme: KumlTheme,
        plannedOnly: Boolean = false,
    ): dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry.FitGrouped {
        val (left, right) =
            umlActivityGuardOverhang(
                layoutResult = fit.layout,
                elements = elements,
                padding = padding,
                theme = theme,
                plannedOnly = plannedOnly,
            )
        if (left <= 0f && right <= 0f) return fit
        return dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry.FitGrouped(
            layout = sysml2ShiftLayoutX(layoutResult = fit.layout, dx = left, growW = left + right),
            plans =
                fit.plans.map {
                    dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
                        .shiftPlan(plan = it, dx = left, dy = 0f)
                },
        )
    }

    /** How far the guard labels reach past the left and the right side of the diagram frame. */
    private fun umlActivityGuardOverhang(
        layoutResult: LayoutResult,
        elements: List<KumlElement>,
        padding: Float,
        theme: KumlTheme,
        plannedOnly: Boolean = false,
    ): Pair<Float, Float> {
        val edgeIndex = elements.filterIsInstance<dev.kuml.uml.UmlActivityEdge>().associateBy { it.id }
        if (edgeIndex.isEmpty()) return 0f to 0f
        // Wave 78: a guard whose usual spot is blocked is planned elsewhere; its planned rectangle counts, not the usual spot.
        val planned =
            dev.kuml.io.svg.uml.UmlAssociationLabelPlan
                .planFor(layout = layoutResult, elements = buildKumlElementIndex(elements), theme = theme, padding = padding)

        val canvasW = layoutResult.canvas.width + 2 * padding
        val frameLeft = DIAGRAM_FRAME_INSET_PX
        val frameRight = canvasW - DIAGRAM_FRAME_INSET_PX

        var leftOverhang = 0f
        var rightOverhang = 0f
        for ((edgeId, route) in layoutResult.edges) {
            val edge = edgeIndex[edgeId.value] ?: continue
            val guard = edge.guard ?: continue
            val label = "[$guard]"
            val spot = planned[edgeId.value]?.get(dev.kuml.io.svg.uml.UmlLabelKeys.CENTER)?.rect
            if (spot != null) {
                leftOverhang = maxOf(leftOverhang, (frameLeft + STM_LABEL_FRAME_CLEARANCE_PX) - spot.origin.x)
                rightOverhang = maxOf(rightOverhang, (spot.origin.x + spot.size.width) - (frameRight - STM_LABEL_FRAME_CLEARANCE_PX))
                continue
            }
            if (plannedOnly) continue
            val (mx, _) =
                dev.kuml.io.svg.uml
                    .routeLabelMid(shiftRoute(route = route, dx = padding))
            val halfWidth =
                dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
                    .estimateLabelHalfWidth(label)
            leftOverhang = maxOf(leftOverhang, (frameLeft + STM_LABEL_FRAME_CLEARANCE_PX) - (mx - halfWidth))
            rightOverhang = maxOf(rightOverhang, (mx + halfWidth) - (frameRight - STM_LABEL_FRAME_CLEARANCE_PX))
        }
        return leftOverhang to rightOverhang
    }

    /** Shifts every node, edge and group by [dx] and grows the canvas width by [growW]. */
    private fun sysml2ShiftLayoutX(
        layoutResult: LayoutResult,
        dx: Float,
        growW: Float,
    ): LayoutResult {
        val leftOverhang = dx
        // Shift every node/edge/group by leftOverhang so nothing lands at a
        // negative x once the canvas grows on the left — the frame itself
        // needs no separate shift, it's redrawn from canvasW at render time.
        val shiftedNodes =
            layoutResult.nodes.mapValues { (_, nodeLayout) ->
                nodeLayout.copy(
                    bounds =
                        nodeLayout.bounds.copy(
                            origin = nodeLayout.bounds.origin.copy(x = nodeLayout.bounds.origin.x + leftOverhang),
                        ),
                    ports = nodeLayout.ports.mapValues { (_, p) -> p.copy(x = p.x + leftOverhang) },
                )
            }
        val shiftedEdges =
            layoutResult.edges.mapValues { (_, route) -> shiftRoute(route = route, dx = leftOverhang, dy = 0f) }
        val shiftedGroups =
            layoutResult.groups.mapValues { (_, groupLayout) ->
                groupLayout.copy(
                    bounds =
                        groupLayout.bounds.copy(
                            origin = groupLayout.bounds.origin.copy(x = groupLayout.bounds.origin.x + leftOverhang),
                        ),
                )
            }
        return layoutResult.copy(
            canvas = layoutResult.canvas.copy(width = layoutResult.canvas.width + growW),
            nodes = shiftedNodes,
            edges = shiftedEdges,
            groups = shiftedGroups,
        )
    }

    /**
     * Widens a pure SysML 2 diagram's canvas (BDD/IBD/UC/REQ/STM/ACT/PAR, all
     * routed through [renderSysml2Synthetic]) so every edge's stereotype/label
     * fits inside the diagram's outer frame instead of running past its
     * left/right border.
     *
     * Bug fix: [umlStmWidenForLabelOverhang] and [umlActivityWidenForGuardOverhang]
     * already give this safety net to classic UML STATE and ACTIVITY diagrams,
     * but every pure-SysML2 diagram kind shares [renderSysml2Synthetic] instead
     * and never got an equivalent pass — a long `trigger [guard] / effect`
     * transition label or a long `«stereotype»` on a BDD/REQ/PAR edge could run
     * straight past the frame with nothing to stop it (found live: the
     * Conference Room Lifecycle STM's `endRoom [moderator or global
     * BOARD/ADMIN]` transition label).
     *
     * Modeled on [umlActivityWidenForGuardOverhang]: pure SysML2 diagrams draw
     * their frame the generic way too ([SvgDocument.render]'s
     * `renderDiagramFrame` spans the canvas directly), so growing the canvas
     * width (and shifting overflow-side content) is enough — no dedicated
     * frame GROUP to resize, unlike the state-machine case.
     *
     * Returns [layoutResult] unchanged when no label overflows (the
     * overwhelming majority of diagrams), so unrelated diagrams render
     * byte-for-byte identical to before this fix.
     */
    private fun sysml2WidenForLabelOverhang(
        layoutResult: LayoutResult,
        sysml2EdgeAdapter: Sysml2EdgeAdapter,
        padding: Float,
        planned: Map<String, dev.kuml.layout.bridge.label.PlacedLabel> = emptyMap(),
        portsAreLocal: Boolean = false,
    ): Pair<LayoutResult, Float> {
        val canvasW = layoutResult.canvas.width + 2 * padding
        val frameLeft = DIAGRAM_FRAME_INSET_PX
        val frameRight = canvasW - DIAGRAM_FRAME_INSET_PX

        var leftOverhang = 0f
        var rightOverhang = 0f
        for ((edgeId, route) in layoutResult.edges) {
            val plannedRect = planned[edgeId.value]?.rect
            if (plannedRect != null) {
                // A planned label has a known rectangle: measure it directly instead of estimating from the line.
                leftOverhang = maxOf(leftOverhang, (frameLeft + STM_LABEL_FRAME_CLEARANCE_PX) - (plannedRect.origin.x + padding))
                rightOverhang =
                    maxOf(
                        rightOverhang,
                        (plannedRect.origin.x + plannedRect.size.width + padding) - (frameRight - STM_LABEL_FRAME_CLEARANCE_PX),
                    )
                continue
            }
            val meta = sysml2EdgeAdapter.metadataFor(edgeId.value) ?: continue
            val label = widestLabelText(meta) ?: continue
            val shiftedRoute = shiftRoute(route = route, dx = padding)
            val (mx, _) = Sysml2EdgeRenderer.labelAnchor(shiftedRoute)
            val halfWidth = Sysml2EdgeRenderer.estimateLabelHalfWidth(label)
            leftOverhang = maxOf(leftOverhang, (frameLeft + STM_LABEL_FRAME_CLEARANCE_PX) - (mx - halfWidth))
            rightOverhang = maxOf(rightOverhang, (mx + halfWidth) - (frameRight - STM_LABEL_FRAME_CLEARANCE_PX))
        }
        if (leftOverhang <= 0f && rightOverhang <= 0f) return layoutResult to 0f

        // Shift every node/edge/group by leftOverhang so nothing lands at a
        // negative x once the canvas grows on the left — the frame itself
        // needs no separate shift, it's redrawn from canvasW at render time.
        val shiftedNodes =
            layoutResult.nodes.mapValues { (_, nodeLayout) ->
                nodeLayout.copy(
                    bounds =
                        nodeLayout.bounds.copy(
                            origin = nodeLayout.bounds.origin.copy(x = nodeLayout.bounds.origin.x + leftOverhang),
                        ),
                    ports =
                        if (portsAreLocal) {
                            nodeLayout.ports
                        } else {
                            nodeLayout.ports.mapValues { (_, p) ->
                                p.copy(x = p.x + leftOverhang)
                            }
                        },
                )
            }
        val shiftedEdges =
            layoutResult.edges.mapValues { (_, route) -> shiftRoute(route = route, dx = leftOverhang, dy = 0f) }
        val shiftedGroups =
            layoutResult.groups.mapValues { (_, groupLayout) ->
                groupLayout.copy(
                    bounds =
                        groupLayout.bounds.copy(
                            origin = groupLayout.bounds.origin.copy(x = groupLayout.bounds.origin.x + leftOverhang),
                        ),
                )
            }
        return layoutResult.copy(
            canvas = layoutResult.canvas.copy(width = layoutResult.canvas.width + leftOverhang + rightOverhang),
            nodes = shiftedNodes,
            edges = shiftedEdges,
            groups = shiftedGroups,
        ) to leftOverhang
    }

    /**
     * Wraps and places the transition labels of a state machine (PAL wave 2D-a): the lines come from
     * [dev.kuml.io.svg.sysml2.edge.StmLabelPlacer.wrap], the positions from
     * [dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan.planStmLabels]. [routes] are the final drawn routes in
     * canvas coordinates; edges without a label take part as obstacles only. [onFinalPlan] receives the plan that is finally
     * used (after the narrower-wrap retry), before the lines are chosen; it is not called when no edge has a label.
     */
    internal fun planStmBlocks(
        routes: Map<String, dev.kuml.layout.EdgeRoute>,
        layoutEdgeIds: List<String>,
        obstacles: List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode>,
        adapter: Sysml2EdgeAdapter,
        maxWidthPx: Float,
        report: dev.kuml.layout.bridge.label.StmUnresolvedReport? = null,
        onFinalPlan: ((dev.kuml.layout.bridge.label.Sysml2LabelPlanResult) -> Unit)? = null,
        edgeGapGate: Boolean = false,
    ): Map<String, dev.kuml.io.svg.sysml2.edge.StmLabelBlock> {
        val parts = HashMap<String, List<dev.kuml.sysml2.edge.EdgeLabelPart>>()
        val fullText = HashMap<String, String>()
        for (id in layoutEdgeIds.sorted()) {
            val p = adapter.metadataFor(id)?.labelParts.orEmpty()
            if (p.isEmpty()) continue
            parts[id] = p
            fullText[id] = p.joinToString(" ") { it.text }
        }
        if (parts.isEmpty()) return emptyMap()

        fun wrapAt(
            id: String,
            width: Float,
        ): List<dev.kuml.io.svg.sysml2.edge.StmLabelLine> =
            dev.kuml.io.svg.sysml2.edge.StmLabelPlacer
                .wrap(parts = parts.getValue(id), maxWidthPx = width)
        val simple =
            obstacles
                .filter { it.kind == dev.kuml.io.svg.sysml2.edge.StmObstacleKind.Simple }
                .associate { it.id to it.rect }
        val composites =
            obstacles
                .filter { it.kind == dev.kuml.io.svg.sysml2.edge.StmObstacleKind.Composite }
                .map {
                    dev.kuml.layout.bridge.label.StmCompositeObstacle(
                        id = it.id,
                        frame = it.rect,
                        headerBottom = it.headerBottom ?: it.rect.origin.y,
                        dividers = it.dividers,
                        regionNameRects = it.regionNameRects,
                    )
                }

        // PAL Welle L: narrower wraps of a label (widest first, each strictly narrower than the one before and no taller than its
        // longest line segment), offered to the planner for the labels that find no free position at their normal wrap.
        fun variantsOf(
            id: String,
            lines: List<dev.kuml.io.svg.sysml2.edge.StmLabelLine>,
            width: Float,
        ): List<List<dev.kuml.io.svg.sysml2.edge.StmLabelLine>> {
            val pts =
                routes[id]
                    ?.let {
                        dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                            .stmPolylineOf(it)
                    }.orEmpty()
            var longest = 0f
            for (i in 0 until pts.size - 1) {
                longest = maxOf(longest, kotlin.math.hypot(pts[i + 1].x - pts[i].x, pts[i + 1].y - pts[i].y))
            }
            return dev.kuml.layout.bridge.label.StmLabelWrap.variantWraps(
                parts = parts.getValue(id),
                maxWidthPx = width,
                normalBoxWidth =
                    dev.kuml.io.svg.sysml2.edge.StmLabelPlacer
                        .boxSize(lines)
                        .width,
                longestSegmentPx = longest,
            )
        }

        // A plan together with the exact narrower wraps it was offered: `variantChosen` indexes into these lists, so the lines drawn
        // for a chosen variant always come from the very run that produced the plan.
        class Planned(
            val plan: dev.kuml.layout.bridge.label.Sysml2LabelPlanResult,
            val variants: Map<String, List<List<dev.kuml.io.svg.sysml2.edge.StmLabelLine>>>,
        )

        fun planWith(
            wrapped: Map<String, List<dev.kuml.io.svg.sysml2.edge.StmLabelLine>>,
            widths: Map<String, Float>,
        ): Planned {
            val offered = wrapped.mapValues { (id, lines) -> variantsOf(id = id, lines = lines, width = widths.getValue(id)) }
            val result =
                dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan.planStmLabels(
                    edges = routes,
                    nodes = simple,
                    composites = composites,
                    labels =
                        wrapped.entries.sortedBy { it.key }.map { (id, lines) ->
                            dev.kuml.layout.bridge.label.StmLabelSpec(
                                id = id,
                                lines = lines.map { it.text },
                                size =
                                    dev.kuml.io.svg.sysml2.edge.StmLabelPlacer
                                        .boxSize(lines),
                                variants =
                                    offered.getValue(id).map { v ->
                                        dev.kuml.layout.bridge.label.StmLabelVariant(
                                            lines = v.map { it.text },
                                            size =
                                                dev.kuml.io.svg.sysml2.edge.StmLabelPlacer
                                                    .boxSize(v),
                                        )
                                    },
                            )
                        },
                    frameTop = STM_LABEL_FRAME_TOP_PX,
                    reportUnresolved = false,
                    edgeGapGate = edgeGapGate,
                )
            return Planned(plan = result, variants = offered)
        }

        var wrapped: Map<String, List<dev.kuml.io.svg.sysml2.edge.StmLabelLine>> =
            parts.keys.sorted().associateWith { wrapAt(id = it, width = maxWidthPx) }
        var widths: Map<String, Float> = parts.keys.associateWith { maxWidthPx }
        var planned = planWith(wrapped, widths)
        var plan = planned.plan
        // Nacharbeit 43: a label that has no free spot (it crosses its own line or a foreign line) is wrapped narrower and the
        // plan is repeated; the repeat is kept only when it leaves fewer such labels, so a crowded diagram never gets worse.
        val crowded = plan.labels.filter { !it.value.clean }.keys
        if (crowded.isNotEmpty()) {
            val narrower =
                wrapped.mapValues { (id, lines) ->
                    if (id !in crowded) lines else wrapAt(id = id, width = maxWidthPx * STM_NARROW_WRAP_FACTOR)
                }
            if (narrower != wrapped) {
                val narrowerWidths = widths.mapValues { (id, w) -> if (id !in crowded) w else maxWidthPx * STM_NARROW_WRAP_FACTOR }
                val retry = planWith(narrower, narrowerWidths)
                if (retry.plan.labels.count { !it.value.clean } < crowded.size) {
                    wrapped = narrower
                    widths = narrowerWidths
                    planned = retry
                    plan = retry.plan
                }
            }
        }
        // PAL Welle N: W013 once per label and render, for the plan that is finally used.
        report?.report(plan)
        // PAL Welle O: the plan that is finally used, for the jog slide (it plans without a report and compares the results).
        onFinalPlan?.invoke(plan)
        // The labels the planner put back in a narrower wrap are drawn in exactly that wrap.
        if (plan.variantChosen.isNotEmpty()) {
            wrapped =
                wrapped.mapValues { (id, lines) ->
                    val vi = plan.variantChosen[id] ?: return@mapValues lines
                    planned.variants[id]?.getOrNull(vi) ?: lines
                }
        }
        val out = LinkedHashMap<String, dev.kuml.io.svg.sysml2.edge.StmLabelBlock>()
        for ((id, placed) in plan.labels) {
            val lines = wrapped[id] ?: continue
            val r = placed.rect
            val pts =
                routes[id]
                    ?.let {
                        dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                            .stmPolylineOf(it)
                    }.orEmpty()
            val cx = r.origin.x + r.size.width / 2f
            val anchor =
                if (placed.segment in 0 until pts.size - 1) {
                    val a = pts[placed.segment]
                    val b = pts[placed.segment + 1]
                    if (kotlin.math.abs(b.y - a.y) >= kotlin.math.abs(b.x - a.x) && lines.isNotEmpty()) {
                        if (cx >= a.x) dev.kuml.io.svg.sysml2.edge.StmLabelAnchor.Left else dev.kuml.io.svg.sysml2.edge.StmLabelAnchor.Right
                    } else {
                        dev.kuml.io.svg.sysml2.edge.StmLabelAnchor.Center
                    }
                } else {
                    dev.kuml.io.svg.sysml2.edge.StmLabelAnchor.Center
                }
            out[id] =
                dev.kuml.io.svg.sysml2.edge.StmLabelBlock(
                    lines = lines,
                    fullText = fullText.getValue(id),
                    cx = cx,
                    cy = r.origin.y + r.size.height / 2f,
                    w = r.size.width,
                    h = r.size.height,
                    anchor = anchor,
                    labelId = id,
                )
        }
        return out
    }

    /** Edge routes shifted by [padding] and passed through [routeTransform] — shared by label placement and drawing. */
    internal fun sysml2ShiftedRoutes(
        layoutResult: LayoutResult,
        padding: Float,
        routeTransform: (
            (Map<String, dev.kuml.layout.EdgeRoute>, Map<String, dev.kuml.layout.Rect>) -> Map<String, dev.kuml.layout.EdgeRoute>
        )?,
    ): Map<String, dev.kuml.layout.EdgeRoute> =
        layoutResult.edges
            .mapKeys { it.key.value }
            .mapValues { shiftRoute(route = it.value, dx = padding) }
            .let { base ->
                routeTransform?.invoke(
                    base,
                    // Nodes and group frames (composite states) by id, shifted by the padding.
                    layoutResult.groups.entries.associate {
                        it.key.value to
                            dev.kuml.layout.Rect(
                                origin =
                                    dev.kuml.layout.Point(
                                        x = it.value.bounds.origin.x + padding,
                                        y = it.value.bounds.origin.y + padding,
                                    ),
                                size = it.value.bounds.size,
                            )
                    } +
                        layoutResult.nodes.entries.associate {
                            it.key.value to
                                dev.kuml.layout.Rect(
                                    origin =
                                        dev.kuml.layout.Point(
                                            x = it.value.bounds.origin.x + padding,
                                            y = it.value.bounds.origin.y + padding,
                                        ),
                                    size = it.value.bounds.size,
                                )
                        },
                ) ?: base
            }

    /** Explicit option wins; the theme token only fills in the DEFAULT. */
    private fun resolveHighlightStroke(
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String =
        if (options.highlightStrokeColor == SvgRenderOptions.DEFAULT_HIGHLIGHT_STROKE_COLOR) {
            theme.colors.activeStateStroke?.toHex() ?: SvgRenderOptions.DEFAULT_HIGHLIGHT_STROKE_COLOR
        } else {
            options.highlightStrokeColor
        }

    /**
     * Emits one hidden overlay path per id in [SvgRenderOptions.preparedHighlightEdgeIds]
     * (`id="highlight-edge-<id>"`) so the desktop simulation can show the selected transition by a
     * DOM patch. Must be called with the already widened [LayoutResult] and the same padding the
     * edges were drawn with. A no-op when the option is empty, so static output stays unchanged.
     */
    private fun emitHighlightEdges(
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
        padding: Float,
        builder: SvgBuilder,
    ) {
        if (options.preparedHighlightEdgeIds.isEmpty()) return
        val stroke = resolveHighlightStroke(theme = theme, options = options)
        for ((edgeId, route) in layoutResult.edges) {
            if (edgeId.value !in options.preparedHighlightEdgeIds) continue
            val (tagName, pathAttrs) = EdgePathBuilder.build(shiftRoute(route = route, dx = padding))
            val attrs =
                pathAttrs +
                    mapOf(
                        // SvgBuilder.tag escapes attribute values itself; escaping here too would double-escape and
                        // make getElementById miss ids containing special characters.
                        "id" to "highlight-edge-${edgeId.value}",
                        "class" to "kuml-highlight-edge",
                        "stroke" to stroke,
                        "stroke-width" to "4",
                        "stroke-opacity" to "0.85",
                        "stroke-linecap" to "round",
                        "fill" to "none",
                        "visibility" to "hidden",
                        "pointer-events" to "none",
                    )
            builder.tag(name = tagName, attrs = attrs)
        }
    }

    /**
     * Emittiert Highlight-Ringe für [SvgRenderOptions.highlightVertexIds] (sichtbar) und
     * [SvgRenderOptions.preparedHighlightVertexIds] (`visibility="hidden"`, für Live-DOM-Patching
     * durch die kUML-Desktop-Simulation — siehe `dev.kuml.desktop.preview.SimulationHighlightPatcher`).
     *
     * Muss mit dem BEREITS verbreiterten [LayoutResult] aufgerufen werden — beide Aufrufer
     * ([renderUmlStateDiagram], [renderSysml2Synthetic]) verbreitern vorher
     * (`umlStmWidenForLabelOverhang` / `sysml2WidenForLabelOverhang`), und die Ring-Geometrie
     * muss auf denselben Koordinaten liegen wie die der gerenderten Knoten.
     *
     * Ist eine Vertex-ID in beiden Mengen, gewinnt [SvgRenderOptions.highlightVertexIds]
     * (sichtbar) — es wird nie mehr als ein `<rect>` pro Vertex emittiert.
     */
    private fun emitHighlightRings(
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
        padding: Float,
        builder: SvgBuilder,
    ) {
        if (options.highlightVertexIds.isEmpty() && options.preparedHighlightVertexIds.isEmpty()) return

        val stroke = resolveHighlightStroke(theme = theme, options = options)

        for ((nodeId, nodeLayout) in layoutResult.nodes) {
            val visible = nodeId.value in options.highlightVertexIds
            val prepared = nodeId.value in options.preparedHighlightVertexIds
            if (!visible && !prepared) continue

            val gx = nodeLayout.bounds.origin.x + padding - options.highlightRingOffsetPx
            val gy = nodeLayout.bounds.origin.y + padding - options.highlightRingOffsetPx
            val gw = nodeLayout.bounds.size.width + 2 * options.highlightRingOffsetPx
            val gh = nodeLayout.bounds.size.height + 2 * options.highlightRingOffsetPx

            val attrs =
                mutableMapOf(
                    "id" to xmlEscapeAttr("highlight-ring-${nodeId.value}"),
                    "class" to "kuml-highlight-ring kuml-active-state",
                    "x" to fmt(gx),
                    "y" to fmt(gy),
                    "width" to fmt(gw),
                    "height" to fmt(gh),
                    "fill" to "none",
                    "stroke" to stroke,
                    "stroke-width" to fmt(options.highlightStrokeWidthPx),
                    "rx" to "4",
                    "ry" to "4",
                )
            if (!visible && prepared) attrs["visibility"] = "hidden"

            builder.tag(name = "rect", attrs = attrs)
        }
    }

    /**
     * Rendert ein UML STATE-Diagramm als SVG.
     *
     * Flat-layout: der [UmlStateMachine]-Rahmen wird als LayoutGroup gerendert,
     * alle Vertices (States, Pseudostates, FinalStates) und Transitionen
     * als Nodes + Edges. Dieser Pfad wird aufgerufen wenn
     * [DiagramType.STATE] erkannt wird, bevor der generische UML-Pfad greift.
     */
    private fun renderUmlStateDiagram(
        diagram: KumlDiagram,
        rawLayoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val sm =
            diagram.elements.filterIsInstance<UmlStateMachine>().firstOrNull()
                ?: return SvgDocument.render(
                    layoutResult = rawLayoutResult,
                    theme = theme,
                    options = options,
                    title = diagram.name,
                ) { _, _ -> } // fallback

        // Flatten all vertices (including substates) into a lookup map
        val vertexIndex = mutableMapOf<String, dev.kuml.uml.UmlVertex>()

        fun collectVertices(vertices: List<dev.kuml.uml.UmlVertex>) {
            for (v in vertices) {
                vertexIndex[v.id] = v
                if (v is dev.kuml.uml.UmlState && v.substates.isNotEmpty()) collectVertices(v.substates)
            }
        }
        collectVertices(sm.vertices)

        // Transition lookup by ID
        val transitionIndex = sm.transitions.associateBy { it.id }

        // Widen the frame (and canvas) BEFORE computing anything padding-relative
        // below, so every subsequent step already sees the final geometry — see
        // umlStmWidenForLabelOverhang KDoc for why widening beats clamping here.
        val layoutResult =
            umlStmWidenForLabelOverhang(
                layoutResult = rawLayoutResult,
                sm = sm,
                transitionIndex = transitionIndex,
                padding = options.paddingPx,
            )

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // 1. Render state machine frame (group background) and composite state frames.
            // Composite states surface as LayoutGroups (nested inside the SM group) so
            // ELK can position their substates correctly. We draw them here, in z-order
            // BEFORE the individual vertex nodes so that substate boxes appear on top.
            // Mirrors SvgDocument.render's own canvasH formula exactly (same
            // inputs: content height, padding, watermark) — canvasH itself
            // isn't threaded into this populate callback, so it's recomputed
            // here rather than duplicated as a separate magic number.
            val watermarkBand = if (options.watermark) SvgDocument.WATERMARK_BAND_PX else 0f
            val canvasH = layoutResult.canvas.height + 2 * padding + watermarkBand
            for ((groupId, groupLayout) in layoutResult.groups) {
                val gx = groupLayout.bounds.origin.x + padding
                val gy = groupLayout.bounds.origin.y + padding
                val gw = groupLayout.bounds.size.width
                val isSmFrame = groupId.value == sm.id
                // The SM outer frame is the ONLY visible "diagram frame" for a
                // plain UML state diagram — SvgDocument.render's generic
                // renderDiagramFrame is never used here (frameName/frameTypeLabel
                // aren't passed for DiagramType.STATE). When the watermark is on,
                // stretch its bottom edge all the way down to canvasH (same edge
                // clearance renderDiagramFrame itself uses), instead of stopping
                // at the un-grown content height — otherwise the watermark
                // (positioned near the true canvas bottom) lands below this
                // frame's bottom edge instead of inside it.
                val gh =
                    if (isSmFrame && options.watermark) {
                        canvasH - DIAGRAM_FRAME_INSET_PX - gy
                    } else {
                        groupLayout.bounds.size.height
                    }
                val groupNodeLayout =
                    dev.kuml.layout.NodeLayout(
                        bounds =
                            dev.kuml.layout.Rect(
                                origin = dev.kuml.layout.Point(x = gx, y = gy),
                                size = dev.kuml.layout.Size(width = gw, height = gh),
                            ),
                    )
                if (isSmFrame) {
                    // State machine outer frame
                    NodeRendererDispatcher.dispatch(element = sm, layout = groupNodeLayout, theme = theme, builder = nodesBuilder)
                } else {
                    // Composite state frame — look up the vertex by group ID
                    val compositeVertex = vertexIndex[groupId.value]
                    if (compositeVertex != null) {
                        NodeRendererDispatcher.dispatch(
                            element = compositeVertex,
                            layout = groupNodeLayout,
                            theme = theme,
                            builder = nodesBuilder,
                        )
                    }
                }
            }

            // 2. Render vertices (states, pseudostates, final states)
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val vertex = vertexIndex[nodeId.value] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = vertex, layout = shifted, theme = theme, builder = nodesBuilder)
            }

            // V2.0.43 / V3.x: highlight ring overlay — injected AFTER vertices, BEFORE transitions
            emitHighlightRings(layoutResult = layoutResult, theme = theme, options = options, padding = padding, builder = nodesBuilder)

            // 3. Render transitions with labels
            // V11.x — Stack-Indizes für parallele Edges vorberechnen, damit
            // benachbarte Transition-Labels einander nicht überschreiben.
            // V2.x — Label-Text wird mitgegeben, damit das Clustering
            // Bounding-Box-Overlap statt reiner Euklid-Distanz nutzt
            // (siehe KDoc auf Sysml2EdgeRenderer.computeLabelStackIndices).
            // Fix: computeLabelStackAssignments (not just the plain index) —
            // siblings after the first need an explicit shared-baseline
            // anchor override, see its KDoc for why the plain stack index
            // alone under-separates labels whose natural anchors already
            // differ (e.g. converging transitions with different route shapes).
            // The frame was already widened for label overhang above (see
            // umlStmWidenForLabelOverhang), so this recomputes assignments on
            // the final, already-widened geometry — cluster membership is
            // translation-invariant, so this agrees with the pre-pass.
            val stmStackAssignments =
                umlStmComputeLabelStackAssignments(layoutResult = layoutResult, transitionIndex = transitionIndex, padding = padding)
            for ((edgeId, route) in layoutResult.edges) {
                val transition = transitionIndex[edgeId.value] ?: continue
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                val label = umlStmTransitionLabel(transition)

                val meta =
                    dev.kuml.sysml2.edge.Sysml2EdgeMetadata(
                        stereotype = null,
                        label = label.ifEmpty { null },
                        dashArray = null,
                        arrowHead = dev.kuml.sysml2.edge.Sysml2ArrowHead.OpenAngle,
                    )

                val assignment = stmStackAssignments[edgeId]
                val anchor = umlStmTransitionLabelAnchor(shiftedRoute = shiftedRoute, label = label, assignment = assignment)

                dev.kuml.io.svg.sysml2.edge.Sysml2EdgeRenderer
                    .render(
                        id = edgeId.value,
                        route = shiftedRoute,
                        metadata = meta,
                        theme = theme,
                        builder = edgesBuilder,
                        labelStackIndex = assignment?.index ?: 0,
                        overrideLabelAnchor = anchor,
                    )
            }

            emitHighlightEdges(layoutResult = layoutResult, theme = theme, options = options, padding = padding, builder = edgesBuilder)

            // 4. V0.23.1 — UML Comments. Same rationale as in renderUmlSequence:
            //    UmlLayoutBridge lays out UmlComment nodes and UmlCommentLink
            //    edges for STATE diagrams exactly like it does for CLASS
            //    diagrams — this loop just needs to render what ELK already
            //    positioned.
            val commentsById = diagram.elements.filterIsInstance<dev.kuml.uml.UmlComment>().associateBy { it.id }
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val comment = commentsById[nodeId.value] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = comment, layout = shifted, theme = theme, builder = nodesBuilder)
            }
            val commentLinks = diagram.elements.filterIsInstance<dev.kuml.uml.UmlCommentLink>()
            for (link in commentLinks) {
                val route = layoutResult.edges[dev.kuml.layout.EdgeId(link.id)] ?: continue
                EdgeRendererDispatcher.dispatch(
                    relationship = link,
                    route = shiftRoute(route = route, dx = padding),
                    theme = theme,
                    builder = edgesBuilder,
                )
            }
        }
    }

    /**
     * All SysML 2 comments and their anchor links of [model], to be appended to a
     * synthetic diagram hull. Nodes and edges that the layout did not place are
     * never drawn (the render loops iterate the layout result), so visibility is
     * decided once, by the layout bridge, and not duplicated here.
     */
    private fun sysml2NoteElements(model: Sysml2Model): List<dev.kuml.core.model.KumlElement> =
        model.comments.filter { c -> model.definitions.none { it.id == c.id } && model.usages.none { it.id == c.id } } +
            model.commentLinks

    /**
     * Renders a synthetic SysML 2 [KumlDiagram] hull with an adapter-driven
     * edge dispatch (V2.0.13).
     *
     * Nodes follow the same shifted-bounds + [NodeRendererDispatcher.dispatch]
     * path as [toSvg]. Edges, however, run through a three-way fallback:
     *
     *  1. If the synthetic hull has a `KumlElement` for the edge id, the
     *     legacy [EdgeRendererDispatcher.dispatch] path renders it — keeps
     *     the BDD KermlSpecialization / UML / C4 edges working unchanged.
     *  2. Otherwise, the [Sysml2EdgeAdapter] is asked for metadata. If
     *     present, [Sysml2EdgeRenderer.render] draws the line + dash +
     *     arrow head + stereotype / label.
     *  3. Otherwise, the plain solid line fallback used to be the V2.0.7—12
     *     default behaviour — kept here for safety so unknown edges still
     *     surface visually.
     */
    private fun renderSysml2Synthetic(
        synthetic: KumlDiagram,
        rawLayoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
        sysml2EdgeAdapter: Sysml2EdgeAdapter,
        typeLabel: String,
        sysml2Context: dev.kuml.io.svg.sysml2.Sysml2NodeContext? = null,
        beforeNodes: ((SvgBuilder, LayoutResult, Float) -> Unit)? = null,
        afterNodes: ((SvgBuilder, LayoutResult, Float) -> Unit)? = null,
        afterEdges: ((SvgBuilder, LayoutResult, Float, List<List<dev.kuml.layout.Point>>) -> Unit)? = null,
        leashLabels: Boolean = false,
        placeLabelsOnLine: Boolean = false,
        edgeLabelAnchor: ((EdgeId, EdgeRoute, String?) -> Pair<Float, Float>?)? = null,
        edgeBackdropFill: String? = null,
        wrapStmLabels: Boolean = false,
        stmObstacles: ((LayoutResult, Float) -> List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode>)? = null,
        stmLabelMaxWidthPx: Float = dev.kuml.io.svg.sysml2.edge.StmLabelPlacer.DEFAULT_MAX_WIDTH_PX,
        deferredNodeIds: Set<String> = emptySet(),
        routeTransform: (
            (Map<String, dev.kuml.layout.EdgeRoute>, Map<String, dev.kuml.layout.Rect>) -> Map<String, dev.kuml.layout.EdgeRoute>
        )? = null,
        plannedEdgeLabels: Map<String, dev.kuml.layout.bridge.label.PlacedLabel> = emptyMap(),
        viewBox: dev.kuml.layout.Rect? = null,
        fitViewBox: Boolean = false,
        suppressLabelEdgeIds: Set<String> = emptySet(),
        labelFrameStrips: Boolean = false,
        reqLabelPolicy: Boolean = false,
    ): String {
        // Widen the frame (and canvas) BEFORE computing anything padding-relative
        // below, so every subsequent step already sees the final geometry — see
        // sysml2WidenForLabelOverhang KDoc for why widening beats clamping here.
        //
        // STM: labels are placed first, on the unwidened geometry, then the canvas grows right and
        // down to fit them; if a label had to overflow the left edge the whole diagram shifts right.
        var stmBlocks: Map<String, dev.kuml.io.svg.sysml2.edge.StmLabelBlock> = emptyMap()
        var stmObstacleList: List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode> = emptyList()
        val layoutResult: LayoutResult
        var labelShiftX = 0f
        if (wrapStmLabels) {
            val padding = options.paddingPx
            val routes = sysml2ShiftedRoutes(layoutResult = rawLayoutResult, padding = padding, routeTransform = routeTransform)
            stmObstacleList = stmObstacles?.invoke(rawLayoutResult, padding).orEmpty()
            val canvasW = rawLayoutResult.canvas.width + 2 * padding
            val canvasH = rawLayoutResult.canvas.height + 2 * padding
            stmBlocks =
                planStmBlocks(
                    routes = routes,
                    layoutEdgeIds = rawLayoutResult.edges.keys.map { it.value },
                    obstacles = stmObstacleList,
                    adapter = sysml2EdgeAdapter,
                    maxWidthPx = stmLabelMaxWidthPx,
                    report =
                        dev.kuml.layout.bridge.label
                            .StmUnresolvedReport(),
                    edgeGapGate = true,
                )
            val minX0 = stmBlocks.values.minOfOrNull { it.cx - it.w / 2f } ?: STM_LABEL_FRAME_LEFT_PX
            val dx = maxOf(0f, STM_LABEL_FRAME_LEFT_PX - minX0)
            if (dx > 0f) {
                stmBlocks = stmBlocks.mapValues { (_, b) -> b.copy(cx = b.cx + dx) }
                stmObstacleList =
                    stmObstacleList.map {
                        it.copy(rect = it.rect.copy(origin = it.rect.origin.copy(x = it.rect.origin.x + dx)))
                    }
            }
            val maxX = stmBlocks.values.maxOfOrNull { it.cx + it.w / 2f } ?: 0f
            val maxY = stmBlocks.values.maxOfOrNull { it.cy + it.h / 2f } ?: 0f
            val growW = maxOf(0f, maxX + STM_LABEL_CANVAS_CLEARANCE_PX - (canvasW + dx - DIAGRAM_FRAME_INSET_PX))
            val growH = maxOf(0f, maxY + STM_LABEL_CANVAS_CLEARANCE_PX - (canvasH - DIAGRAM_FRAME_INSET_PX))
            val shiftedLayout =
                if (dx > 0f) sysml2ShiftLayoutX(layoutResult = rawLayoutResult, dx = dx, growW = dx) else rawLayoutResult
            layoutResult =
                if (growW > 0f || growH > 0f) {
                    shiftedLayout.copy(
                        canvas =
                            shiftedLayout.canvas.copy(
                                width = shiftedLayout.canvas.width + growW,
                                height =
                                    shiftedLayout.canvas.height + growH,
                            ),
                    )
                } else {
                    shiftedLayout
                }
        } else {
            val widened =
                sysml2WidenForLabelOverhang(
                    layoutResult = rawLayoutResult,
                    sysml2EdgeAdapter = sysml2EdgeAdapter,
                    padding = options.paddingPx,
                    planned = plannedEdgeLabels,
                    // IBD port positions are node-local: moving the node moves them along (PAL 2C-b1).
                    portsAreLocal = typeLabel == "ibd",
                )
            layoutResult = widened.first
            // Planned labels move with the layout when it was shifted to make room on the left.
            labelShiftX = widened.second
        }
        val drawnLabels =
            plannedEdgeLabels.mapValues { (_, l) ->
                l.copy(
                    rect =
                        l.rect.copy(
                            origin =
                                dev.kuml.layout.Point(
                                    x = l.rect.origin.x + labelShiftX + options.paddingPx,
                                    y = l.rect.origin.y + options.paddingPx,
                                ),
                        ),
                )
            }
        // PAL 2C-b1: an explicit view box (IBD: labels outside the layout canvas) replaces the canvas; the origin may be negative.
        val watermarkBandPx = if (options.watermark) SvgDocument.WATERMARK_BAND_PX else 0f
        val docLayout =
            if (viewBox == null) {
                layoutResult
            } else {
                layoutResult.copy(
                    canvas =
                        dev.kuml.layout.Size(
                            width = viewBox.size.width - 2 * options.paddingPx,
                            // The view box includes the watermark band; SvgDocument adds it again.
                            height = viewBox.size.height - 2 * options.paddingPx - watermarkBandPx,
                        ),
                )
            }
        val firstPass =
            SvgDocument.render(
                layoutResult = docLayout,
                theme = theme,
                options = options,
                title = synthetic.name,
                frameName = synthetic.name,
                frameTypeLabel = typeLabel,
                viewOrigin = viewBox?.origin ?: dev.kuml.layout.Point(x = 0f, y = 0f),
            ) { nodesBuilder, edgesBuilder ->
                val padding = options.paddingPx

                // Welle B — IBD owner frame sits behind all nodes.
                beforeNodes?.invoke(nodesBuilder, layoutResult, padding)

                // Nodes — same logic as the UML/C4 path.
                for ((nodeId, nodeLayout) in layoutResult.nodes) {
                    if (nodeId.value in deferredNodeIds) continue
                    val element = synthetic.elements.find { it.id == nodeId.value }
                    if (element != null) {
                        val shifted =
                            nodeLayout.copy(
                                bounds =
                                    nodeLayout.bounds.copy(
                                        origin =
                                            nodeLayout.bounds.origin.copy(
                                                x = nodeLayout.bounds.origin.x + padding,
                                                y = nodeLayout.bounds.origin.y + padding,
                                            ),
                                    ),
                            )
                        NodeRendererDispatcher.dispatch(
                            element = element,
                            layout = shifted,
                            theme = theme,
                            builder = nodesBuilder,
                            sysml2Context = sysml2Context,
                        )
                    }
                }
                afterNodes?.invoke(nodesBuilder, layoutResult, padding)

                // V3.x — highlight ring overlay (see emitHighlightRings KDoc). Injected AFTER
                // nodes, BEFORE edges, same z-order as the UML STATE path above — extends the
                // Behaviour-Widget highlight mechanism to SysML-2 STM (previously UML-only).
                emitHighlightRings(layoutResult = layoutResult, theme = theme, options = options, padding = padding, builder = nodesBuilder)

                // Edges — adapter-aware three-way fallback.
                val elementIndex = synthetic.elements.associateBy { it.id }
                // V11.x — Stack-Indizes für parallele Edges vorberechnen (siehe
                // Sysml2EdgeRenderer.computeLabelStackIndices). Greift z.B. bei
                // «derive» + «containment» zwischen zwei Requirements im
                // req-traceability-Sample.
                // V2.x — Bbox-Overlap-Clustering: Label-Text aus der Adapter-
                // Metadata wird mitgegeben. Liefert der Adapter Stereotype +
                // Plain-Label parallel, wählen wir das längere der beiden für
                // die Clustering-Heuristik (sichere Seite).
                val syntheticStackIndices =
                    Sysml2EdgeRenderer.computeLabelStackIndices(
                        layoutResult.edges.entries.map { (edgeId, route) ->
                            val meta = sysml2EdgeAdapter.metadataFor(edgeId.value)
                            val labelText = widestLabelText(meta)
                            Triple(edgeId, route, labelText)
                        },
                    )
                val shiftedRoutes = sysml2ShiftedRoutes(layoutResult = layoutResult, padding = padding, routeTransform = routeTransform)
                val pendingLabels = ArrayList<Sysml2EdgeRenderer.PendingEdgeLabel>()
                for ((edgeId, _) in layoutResult.edges) {
                    val shiftedRoute = shiftedRoutes.getValue(edgeId.value)
                    val element = elementIndex[edgeId.value]
                    if (element != null) {
                        EdgeRendererDispatcher.dispatch(
                            relationship = element,
                            route = shiftedRoute,
                            theme = theme,
                            builder = edgesBuilder,
                            anchorDot = sysml2Context?.let { !isPortLink(model = it.model, element = element) } ?: true,
                        )
                    } else {
                        val meta = sysml2EdgeAdapter.metadataFor(edgeId.value)
                        if (meta != null) {
                            Sysml2EdgeRenderer.render(
                                suppressLabels = stmBlocks.containsKey(edgeId.value) || placeLabelsOnLine,
                                id = edgeId.value,
                                route = shiftedRoute,
                                metadata = meta,
                                theme = theme,
                                builder = edgesBuilder,
                                labelStackIndex = syntheticStackIndices[edgeId] ?: 0,
                                overrideLabelAnchor = edgeLabelAnchor?.invoke(edgeId, shiftedRoute, widestLabelText(meta)),
                                backdropFill = edgeBackdropFill,
                                leashLabels = leashLabels,
                                plannedLabel = drawnLabels[edgeId.value],
                            )
                            if (placeLabelsOnLine && edgeId.value !in suppressLabelEdgeIds) {
                                Sysml2EdgeRenderer.pendingLabelOf(id = edgeId.value, metadata = meta)?.let { pendingLabels += it }
                            }
                        } else {
                            // V2.0.7–12 fallback: plain solid line. Reached only if
                            // the adapter doesn't claim the edge, which should not
                            // happen for the five SysML-2 diagram kinds the
                            // adapters cover — kept for safety.
                            edgesBuilder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr(edgeId.value))) {
                                val (tagName, attrs) = EdgePathBuilder.build(shiftedRoute)
                                tag(name = tagName, attrs = attrs + mapOf("class" to "kuml-edge"))
                            }
                        }
                    }
                }
                // Wave C2b: REQ / UC labels sit centred on their own line, placed once all edges are known.
                if (placeLabelsOnLine) {
                    val groupRects =
                        layoutResult.groups.values.map {
                            dev.kuml.layout.Rect(
                                origin = dev.kuml.layout.Point(x = it.bounds.origin.x + padding, y = it.bounds.origin.y + padding),
                                size = it.bounds.size,
                            )
                        }
                    val nodeRects =
                        layoutResult.nodes.values.map {
                            dev.kuml.layout.Rect(
                                origin = dev.kuml.layout.Point(x = it.bounds.origin.x + padding, y = it.bounds.origin.y + padding),
                                size = it.bounds.size,
                            )
                        }
                    val nodeFillHex = theme.colors.effectiveNodeFill.toHex()
                    val paperHex = edgeBackdropFill ?: theme.colors.background.toHex()
                    // Wave 2E-a: a label never sits on a group frame - its four border strips (+-6 px) and the tab are obstacles.
                    val frameObstacles = if (labelFrameStrips) groupRects.flatMap { frameStrips(it) } else emptyList()
                    Sysml2EdgeRenderer.emitLabelsOnLine(
                        pending = pendingLabels,
                        allRoutes = shiftedRoutes,
                        obstacles = nodeRects,
                        hardObstacles = frameObstacles,
                        preferSourceEnd = reqLabelPolicy,
                        backdropFor = { r ->
                            val cx = r.origin.x + r.size.width / 2f
                            val cy = r.origin.y + r.size.height / 2f
                            val inGroup =
                                groupRects.any {
                                    cx in it.origin.x..(it.origin.x + it.size.width) && cy in it.origin.y..(it.origin.y + it.size.height)
                                }
                            if (inGroup) nodeFillHex else paperHex
                        },
                        builder = edgesBuilder,
                    )
                }
                // STM labels come after ALL edges so no later edge line runs over a label; the backdrop is
                // opaque and matches the container the label sits in (composite fill or diagram paper).
                if (stmBlocks.isNotEmpty()) {
                    val composites = stmObstacleList.filter { it.kind == dev.kuml.io.svg.sysml2.edge.StmObstacleKind.Composite }
                    val nodeFill = theme.colors.effectiveNodeFill.toHex()
                    val fills =
                        stmBlocks.mapValues { (_, b) ->
                            val inside =
                                composites.any {
                                    b.cx in it.rect.origin.x..(it.rect.origin.x + it.rect.size.width) &&
                                        b.cy in it.rect.origin.y..(it.rect.origin.y + it.rect.size.height)
                                }
                            if (inside) nodeFill else (edgeBackdropFill ?: theme.colors.background.toHex())
                        }
                    Sysml2EdgeRenderer.emitStmLabels(
                        blocks = stmBlocks,
                        fills = fills,
                        defaultFill = edgeBackdropFill ?: theme.colors.background.toHex(),
                        builder = edgesBuilder,
                    )
                }
                // Deferred (pseudo-state) nodes paint after edges and labels so dot, diamond and bar sit on the arrow tips.
                for ((nodeId, nodeLayout) in layoutResult.nodes) {
                    if (nodeId.value !in deferredNodeIds) continue
                    val element = synthetic.elements.find { it.id == nodeId.value } ?: continue
                    val shifted =
                        nodeLayout.copy(
                            bounds =
                                nodeLayout.bounds.copy(
                                    origin =
                                        nodeLayout.bounds.origin.copy(
                                            x = nodeLayout.bounds.origin.x + padding,
                                            y =
                                                nodeLayout.bounds.origin.y + padding,
                                        ),
                                ),
                        )
                    NodeRendererDispatcher.dispatch(
                        element = element,
                        layout = shifted,
                        theme = theme,
                        builder = edgesBuilder,
                        sysml2Context = sysml2Context,
                    )
                }
                // Wave C2: overlay painted after every edge and deferred node (frame tabs and titles).
                afterEdges?.invoke(edgesBuilder, layoutResult, padding, shiftedRoutes.values.map { Sysml2EdgeRenderer.polylinePoints(it) })
                emitHighlightEdges(layoutResult = layoutResult, theme = theme, options = options, padding = padding, builder = edgesBuilder)
            }
        if (!fitViewBox || viewBox != null) return firstPass
        // PAL 2C-b1: labels outside the canvas grow the view box (second pass, same deterministic geometry).
        val fitted =
            IbdViewBox.fit(
                svg = firstPass,
                layout = layoutResult,
                padding = options.paddingPx,
                watermarkBand = watermarkBandPx,
            ) ?: return firstPass
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult = rawLayoutResult,
            theme = theme,
            options = options,
            sysml2EdgeAdapter = sysml2EdgeAdapter,
            typeLabel = typeLabel,
            sysml2Context = sysml2Context,
            beforeNodes = beforeNodes,
            afterNodes = afterNodes,
            afterEdges = afterEdges,
            leashLabels = leashLabels,
            placeLabelsOnLine = placeLabelsOnLine,
            edgeLabelAnchor = edgeLabelAnchor,
            edgeBackdropFill = edgeBackdropFill,
            wrapStmLabels = wrapStmLabels,
            stmObstacles = stmObstacles,
            stmLabelMaxWidthPx = stmLabelMaxWidthPx,
            deferredNodeIds = deferredNodeIds,
            routeTransform = routeTransform,
            plannedEdgeLabels = plannedEdgeLabels,
            viewBox = fitted,
            fitViewBox = false,
        )
    }

    private class BddPlan(
        val synthetic: KumlDiagram,
        val adapter: BddEdgeAdapter,
        val noted: dev.kuml.layout.bridge.note.NotePlacementResult,
        val finalLabels: Map<String, dev.kuml.layout.bridge.label.PlacedLabel>,
    )

    private fun bddPlan(
        model: Sysml2Model,
        diagram: BdDiagram,
        layoutResult: LayoutResult,
    ): BddPlan {
        val visible = diagram.elementIds.toSet()
        val elements = model.definitions.filter { it.id in visible }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = elements + sysml2NoteElements(model),
            )
        val bddAdapter = BddEdgeAdapter(model = model, diagram = diagram)
        // PAL 2B-c: labels are planned first, the notes then avoid the rectangles the labels are really drawn at.
        val bddLabels = planSysml2EdgeLabels(layout = layoutResult, adapter = bddAdapter, edgeGapGate = true)
        val bddNoted =
            placeSysml2NotesResult(
                model = model,
                diagram = diagram,
                layout = layoutResult,
                adapter = bddAdapter,
                placedLabels = bddLabels,
                strictNotes = structuralStrictNotePolicy(direction = diagram.layout?.direction),
            )
        // Second pass: with the notes in place, the labels move away from them (and from their anchor lines).
        val bddFinalLabels =
            if (model.comments.isEmpty()) {
                bddLabels
            } else {
                planSysml2EdgeLabels(
                    layout = bddNoted.layout,
                    adapter = bddAdapter,
                    edgeGapGate = true,
                )
            }
        return BddPlan(synthetic = synthetic, adapter = bddAdapter, noted = bddNoted, finalLabels = bddFinalLabels)
    }

    /**
     * Nacharbeit 83: the final canvas of a SysML 2 block definition diagram (label overhang included), i.e. what
     * [toSvg] draws, with [paddingPx] on both sides. The CLI uses it to report `layout.aspectRatio` against the real
     * image.
     */
    public fun bddFinalCanvas(
        model: Sysml2Model,
        diagram: BdDiagram,
        layoutResult: LayoutResult,
        paddingPx: Float,
    ): ActFinalCanvas {
        val plan = bddPlan(model = model, diagram = diagram, layoutResult = layoutResult)
        val widened =
            sysml2WidenForLabelOverhang(
                layoutResult = plan.noted.layout,
                sysml2EdgeAdapter = plan.adapter,
                padding = paddingPx,
                planned = plan.finalLabels,
            ).first
        return ActFinalCanvas(
            width = widened.canvas.width + 2 * paddingPx,
            height = widened.canvas.height + 2 * paddingPx,
            hasNotes = sysml2NoteElements(model).isNotEmpty(),
        )
    }

    /**
     * Rendert ein SysML-2-BDD als SVG (V2.0.4).
     *
     * Wickelt das BDD in ein synthetisches [KumlDiagram] mit den sichtbaren
     * SysML-2-Definitionen als `elements`. Der [NodeRendererDispatcher] hat
     * seit V2.0.4 einen Branch für [dev.kuml.sysml2.Sysml2Definition] und
     * rendert die Vier-Sektions-BDD-Box ohne weitere Pipeline-Eingriffe.
     *
     * Der `DiagramType` der Hülle ist [DiagramType.CLASS] — visuell trägt die
     * BDD genau das Layout-Profil eines UML-Klassen-Diagramms (Boxen mit
     * Compartments + Generalisations als Edges), und ein eigener
     * `DiagramType.SYSML2_BDD`-Eintrag ist erst sinnvoll, wenn der Renderer
     * sich darauf konkret anders verhält.
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: BdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val plan = bddPlan(model = model, diagram = diagram, layoutResult = layoutResult)
        val synthetic = plan.synthetic
        val bddAdapter = plan.adapter
        val bddNoted = plan.noted
        val bddFinalLabels = plan.finalLabels
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult = bddNoted.layout,
            plannedEdgeLabels = bddFinalLabels,
            theme = theme,
            options = options,
            sysml2EdgeAdapter = bddAdapter,
            typeLabel = "bdd",
            sysml2Context =
                dev.kuml.io.svg.sysml2.Sysml2NodeContext(
                    model = model,
                    bdd =
                        dev.kuml.sysml2.projection
                            .sysml2BddProjection(model = model, diagram = diagram),
                ),
        )
    }

    /**
     * Rendert ein SysML-2-IBD als SVG (V2.0.6).
     *
     * Wickelt das IBD in ein synthetisches [KumlDiagram] mit den sichtbaren
     * Part-Usages (gemäß `diagram.elementIds` bzw. — wenn leer — *allen*
     * Part-Usages des Owners) als `elements`. Der [NodeRendererDispatcher] hat
     * seit V2.0.6 einen Branch für [dev.kuml.sysml2.Sysml2Usage] und rendert
     * die zweizeilige IBD-Box ohne weitere Pipeline-Eingriffe.
     *
     * Auswahllogik der sichtbaren Part-Usages:
     *  - Bridge-Sicht: alle `KermlFeature`s des Owners, deren `typeId` auf eine
     *    [PartDefinition] zeigt. Hier rekonstruieren wir dieselbe Auswahl auf
     *    Usage-Ebene, indem wir `model.usages.filterIsInstance<PartUsage>()`
     *    auf "owner-eigen" filtern (`qualifiedName` beginnt mit `"<ownerId>::"`)
     *    und optional auf `diagram.elementIds` weiter eingrenzen.
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
        relayout: ((Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult)? = null,
    ): String {
        if (relayout == null || dev.kuml.layout.bridge.IbdNoteRoomProbe.disabled) {
            return renderIbd(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
        }
        return renderIbdGated(
            model = model,
            diagram = diagram,
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            relayout = relayout,
        )
    }

    /** One finished IBD render run with what it reported to the collectors (PAL Welle Y4 gate). */
    internal class IbdRun(
        val svg: String,
        val misses: List<dev.kuml.layout.bridge.note.PlacementHintMiss>,
        val undrawn: List<dev.kuml.layout.bridge.note.UndrawnNote>,
        /** What the run wrote to the audit recorders; replayed only when the run is kept. */
        val recorded: dev.kuml.layout.bridge.IbdRenderRecorders.Captured<*>? = null,
    ) {
        /** Note hints that were missed (W004); the port label findings (W001, W002) carry a code and are counted apart. */
        val noteMisses: Int get() = misses.count { it.code == null }

        fun portFindings(code: String): Int = misses.count { it.code == code }

        private val viewBoxSize: Pair<Double, Double>
            get() {
                val box =
                    Regex("""<svg\b[^>]*?viewBox="([^"]+)"""")
                        .find(svg)
                        ?.groupValues
                        ?.get(1)
                        ?.trim()
                        ?.split(Regex("\\s+"))
                return (box?.getOrNull(2)?.toDoubleOrNull() ?: 0.0) to (box?.getOrNull(3)?.toDoubleOrNull() ?: 0.0)
            }

        val area: Double get() = viewBoxSize.let { it.first * it.second }

        /** Width of the drawing (PAL Welle Y14: a note room at a connector must make the drawing narrower, not wider). */
        val width: Double get() = viewBoxSize.first
    }

    private fun renderIbdScoped(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): IbdRun {
        val captured =
            dev.kuml.layout.bridge.IbdRenderRecorders.capture {
                dev.kuml.layout.bridge.note.NotePlacementMissCollector.collecting {
                    dev.kuml.layout.bridge.note.NoteUndrawnCollector.collecting {
                        renderIbd(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
                    }
                }
            }
        val (inner, misses) = captured.value
        return IbdRun(
            svg = inner.first,
            misses = misses,
            undrawn = inner.second,
            recorded = captured,
        )
    }

    private fun replay(run: IbdRun): String {
        run.recorded?.let {
            dev.kuml.layout.bridge.IbdRenderRecorders
                .replay(it)
        }
        dev.kuml.layout.bridge.note.NotePlacementMissCollector
            .report(run.misses)
        dev.kuml.layout.bridge.note.NoteUndrawnCollector
            .report(run.undrawn)
        return run.svg
    }

    /**
     * PAL Welle Y4 gate: the diagram is rendered as before (run A). Only when an `ABOVE` / `BELOW` note that qualifies for
     * note room missed its hint there, the layout is made a second time with room reserved for those notes (run B). B is
     * kept only when it is strictly better: fewer note hint misses, a drawing that is not larger, and no more port label
     * findings or undrawn notes. Otherwise A is returned word for word. Only the findings of the kept run are reported.
     */
    private fun renderIbdGated(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
        relayout: (Map<dev.kuml.layout.NodeId, dev.kuml.layout.NoteRoom>) -> LayoutResult,
    ): String {
        val partNotes = Sysml2LayoutBridge.ibdNoteRoomNoteIds(model = model, diagram = diagram)
        // PAL Welle Y14: notes on a connector between two top-level parts reserve room at both end parts.
        val connectorNotes = Sysml2LayoutBridge.ibdConnectorNoteRoomNoteIds(model = model, diagram = diagram, layoutResult = layoutResult)
        val eligible = partNotes + connectorNotes
        if (eligible.isEmpty()) {
            return renderIbd(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
        }
        val a = renderIbdScoped(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)
        val missed =
            a.misses
                .filter { it.code == null && it.noteId in eligible }
                .map { it.noteId }
                .toSet()
        if (missed.isEmpty()) return replay(a)
        val rooms =
            Sysml2LayoutBridge.ibdNoteRooms(model = model, diagram = diagram, onlyNoteIds = missed, connectorLayout = layoutResult)
        if (rooms.isEmpty()) return replay(a)
        val b =
            renderIbdScoped(model = model, diagram = diagram, layoutResult = relayout(rooms), theme = theme, options = options)
        val reason = ibdGateVerdict(a = a, b = b, connectorRoom = missed.any { it in connectorNotes })
        val forced = dev.kuml.layout.bridge.IbdNoteRoomProbe.forced
        val takeB = reason == null || forced
        dev.kuml.layout.bridge.IbdNoteRoomProbe.record(
            dev.kuml.layout.bridge.IbdNoteRoomProbe.Decision(
                diagram = diagram.name,
                reservedNoteIds = missed.toList().sorted(),
                missesA = a.noteMisses,
                missesB = b.noteMisses,
                areaA = a.area,
                areaB = b.area,
                takenB = takeB,
                reason =
                    if (reason == null) {
                        "B is better"
                    } else if (forced) {
                        "forced ($reason)"
                    } else {
                        reason
                    },
            ),
        )
        return replay(if (takeB) b else a)
    }

    /**
     * Why the second IBD layout (B) must not replace the first (A), or `null` when B is strictly better: it has fewer note hint
     * misses, its drawing is not larger, and it has no more port label findings and no note A drew that B leaves out.
     * PAL Welle Y14: when the room was reserved for a note on a connector ([connectorRoom]), the hint of that note is often still
     * missed in B (it lands on the other side of the line), but the room takes it out of the side strip: then a drawing that
     * is narrower with the same number of misses counts as the strict gain.
     */
    internal fun ibdGateVerdict(
        a: IbdRun,
        b: IbdRun,
        connectorRoom: Boolean = false,
    ): String? {
        val hintMiss = dev.kuml.layout.bridge.note.PlacementHintMiss.PORT_LABEL_HINT_NOT_HONOURED
        val noSpace = dev.kuml.layout.bridge.note.PlacementHintMiss.PORT_LABEL_NO_FREE_POSITION
        val undrawnA = a.undrawn.map { it.noteId to it.anchorId }.toSet()
        return when {
            b.noteMisses >= a.noteMisses && !(connectorRoom && b.noteMisses == a.noteMisses && b.width < a.width - 0.01) ->
                "no fewer note misses (${a.noteMisses} -> ${b.noteMisses})"
            b.area > a.area + 0.01 -> "larger drawing (${a.area} -> ${b.area})"
            b.portFindings(hintMiss) > a.portFindings(hintMiss) -> "more port label hint misses"
            b.portFindings(noSpace) > a.portFindings(noSpace) -> "more port labels without a free position"
            !undrawnA.containsAll(b.undrawn.map { it.noteId to it.anchorId }) -> "more undrawn notes"
            else -> null
        }
    }

    private fun renderIbd(
        model: Sysml2Model,
        diagram: IbdDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val visible = visiblePartUsageElements(model = model, diagram = diagram)
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = visible + sysml2NoteElements(model),
            )
        // Welle B: frame + owner ports first (they move nodes), then port positions on the part boxes.
        // PAL 2C-b2b: the nested part frames (box in box) are laid into the part boxes before that.
        val nested = Sysml2LayoutBridge.addIbdNestedFrames(model = model, diagram = diagram, layoutResult = layoutResult)
        val framed = Sysml2LayoutBridge.addIbdOwnerFrame(model = model, diagram = diagram, layoutResult = nested)
        val projection =
            dev.kuml.sysml2.projection
                .sysml2IbdProjection(model = model, diagram = diagram)
        // With a frame the bridge already stored the (border-snapped) part-port positions; legacy IBDs derive them from the edges.
        val enrichedLayout =
            if (projection.showFrame) {
                framed
            } else {
                Sysml2LayoutBridge.enrichIbdPortPositions(model = model, diagram = diagram, layoutResult = framed)
            }
        val ibdAdapter = IbdEdgeAdapter(model = model, diagram = diagram)

        // Drawn port squares and the owner-port labels are obstacles; part-port labels are planned with the edge labels (PAL 2C-b2b).
        fun portObstacles(
            layout: LayoutResult,
            extras: Map<String, dev.kuml.layout.bridge.note.AnchorGeometry>,
            portLabelRects: Collection<dev.kuml.layout.Rect>,
        ): (ObstacleIndex) -> Unit =
            { o ->
                Sysml2NoteAnchorExtras.ibdPortObstacles(obstacles = o, extras = extras, layout = layout, portLabelRects = portLabelRects)
                if (projection.showFrame) {
                    for (l in Sysml2LayoutBridge.ibdLabelRects(model = model, diagram = diagram, layout = layout)) {
                        if (l.kind == Sysml2LayoutBridge.IbdLabelKind.OwnerPort) {
                            o.addRect(kind = dev.kuml.layout.bridge.note.ObstacleKind.PORT_LABEL, r = l.rect)
                        }
                    }
                }
            }

        fun planLabels(
            layout: LayoutResult,
            extras: Map<String, dev.kuml.layout.bridge.note.AnchorGeometry>,
        ): Map<String, dev.kuml.layout.bridge.label.PlacedLabel> =
            planSysml2EdgeLabels(
                layout = layout,
                adapter = ibdAdapter,
                configure = portObstacles(layout = layout, extras = extras, portLabelRects = emptyList()),
                portLabels = Sysml2LayoutBridge.ibdPortLabelSpecs(model = model, diagram = diagram, layout = layout),
                titleRects = Sysml2LayoutBridge.ibdTitleObstacles(model = model, layout = layout),
                // PAL Welle B: the connector label block keeps 6 px from every bend of its line.
                costs =
                    dev.kuml.layout.bridge.label
                        .LabelCostModel(
                            lineClearance = 2f,
                            knickClearance = IBD_LABEL_KNICK_CLEARANCE_PX,
                            // PAL Welle S: a port label that still touches a part, pin, title, label or line gets the bounded repair search.
                            portRepair = dev.kuml.layout.bridge.label.PortLabelAudit.repairEnabled,
                        ),
            )

        fun portRectsOf(plan: Map<String, dev.kuml.layout.bridge.label.PlacedLabel>): List<dev.kuml.layout.Rect> =
            plan.entries
                .filter { it.key.startsWith("port:") }
                .sortedBy { it.key }
                .map { it.value.rect }
        val ibdExtras = Sysml2NoteAnchorExtras.ibd(model = model, diagram = diagram, layout = enrichedLayout)
        // PAL 2B-c: connector and port labels are planned first, the notes then avoid the rectangles they are really drawn at.
        val ibdLabels = planLabels(layout = enrichedLayout, extras = ibdExtras)
        val notedResult =
            placeSysml2NotesResult(
                model = model,
                diagram = diagram,
                layout = enrichedLayout,
                adapter = ibdAdapter,
                extras = ibdExtras,
                localPorts = true,
                configure = portObstacles(layout = enrichedLayout, extras = ibdExtras, portLabelRects = portRectsOf(ibdLabels)),
                placedLabels = ibdLabels,
                strictNotes =
                    structuralStrictNotePolicy(
                        direction = diagram.layout?.direction,
                        layout = enrichedLayout,
                        laneGroupPrefixes = listOf("frame:"),
                    ),
            )
        val notedLayout = notedResult.layout
        // Second pass: with the notes in place, the labels move away from them (and from their anchor lines).
        val ibdFinalLabels =
            if (model.comments.isEmpty()) {
                ibdLabels
            } else {
                planLabels(
                    layout = notedLayout,
                    extras = Sysml2NoteAnchorExtras.ibd(model = model, diagram = diagram, layout = notedLayout),
                )
            }
        // Part-port label rectangles local to their part box, as the node renderer draws them.
        val portLabelsLocal = LinkedHashMap<String, dev.kuml.layout.Rect>()
        val portSpecs = Sysml2LayoutBridge.ibdPortLabelSpecs(model = model, diagram = diagram, layout = notedLayout)
        // PAL Welle B: a `labelAt` hint the planner could not honour falls back to Auto and is reported (KUML-IBD-W001).
        dev.kuml.layout.bridge.note.NotePlacementMissCollector.report(
            portSpecs
                .filter { it.preferredTangent != 0 && ibdFinalLabels[it.id]?.hintMissed == true }
                .map { spec ->
                    val wanted = if (spec.preferredTangent < 0) "Before" else "After"
                    dev.kuml.layout.bridge.note.PlacementHintMiss(
                        noteId = "port:${spec.ownerId}",
                        wanted = dev.kuml.core.model.note.NotePlacement.NEAR,
                        placed = dev.kuml.core.model.note.NotePlacement.NEAR,
                        sourceLine = spec.hintLine,
                        code = dev.kuml.layout.bridge.note.PlacementHintMiss.PORT_LABEL_HINT_NOT_HONOURED,
                        customMessage = "port label hint not honoured: ${spec.ownerId}, wanted labelAt = $wanted, fell back to Auto",
                    )
                },
        )
        // PAL Welle S: a port label that still touches something after the repair search is reported (KUML-IBD-W002); the SVG is unchanged.
        dev.kuml.layout.bridge.note.NotePlacementMissCollector.report(
            portSpecs
                .filter { (ibdFinalLabels[it.id]?.violations ?: 0) > 0 }
                .map { spec ->
                    val placed = ibdFinalLabels.getValue(spec.id)
                    val by = if (placed.blockers.isEmpty()) "" else ", touching ${placed.blockers.joinToString("; ")}"
                    val budget = if (placed.repairBudgetShort) " (repair search skipped: work budget exhausted)" else ""
                    dev.kuml.layout.bridge.note.PlacementHintMiss(
                        noteId = "port-label:${spec.ownerId}",
                        wanted = dev.kuml.core.model.note.NotePlacement.NEAR,
                        placed = dev.kuml.core.model.note.NotePlacement.NEAR,
                        sourceLine = spec.hintLine,
                        code = dev.kuml.layout.bridge.note.PlacementHintMiss.PORT_LABEL_NO_FREE_POSITION,
                        customMessage =
                            "port label without a free position: ${spec.ownerId}, ${placed.violations} collision(s) left$by$budget",
                    )
                },
        )
        for (spec in portSpecs) {
            val placed = ibdFinalLabels[spec.id] ?: continue
            val origin = notedLayout.nodes[dev.kuml.layout.NodeId(spec.parentId ?: continue)]?.bounds?.origin ?: continue
            portLabelsLocal[spec.ownerId] =
                dev.kuml.layout.Rect(
                    origin = dev.kuml.layout.Point(x = placed.rect.origin.x - origin.x, y = placed.rect.origin.y - origin.y),
                    size = placed.rect.size,
                )
        }
        val context =
            dev.kuml.io.svg.sysml2.Sysml2NodeContext(
                model = model,
                ibdShowAttributes = diagram.showAttributes,
                ibdFrames = notedLayout.ibdNestedFrames,
                ibdPortLabels = portLabelsLocal,
            )
        val connectorAvoid =
            if (projection.showFrame) {
                Sysml2LayoutBridge.ibdAvoidRects(
                    model = model,
                    diagram = diagram,
                    layout = notedLayout,
                )
            } else {
                emptyList()
            }
        val ownerName = model.definitions.firstOrNull { it.id == diagram.ownerId }?.name ?: diagram.ownerId
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult = notedLayout,
            plannedEdgeLabels = ibdFinalLabels,
            theme = theme,
            options = options,
            sysml2EdgeAdapter = ibdAdapter,
            typeLabel = "ibd",
            fitViewBox = true,
            sysml2Context = context,
            edgeBackdropFill = if (projection.showFrame) theme.colors.background.toHex() else null,
            edgeLabelAnchor =
                if (projection.showFrame) {
                    { _, route, label ->
                        dev.kuml.io.svg.sysml2.ibdConnectorLabelAnchor(
                            route = route,
                            labelText = label,
                            avoid = connectorAvoid,
                            padding = options.paddingPx,
                        )
                    }
                } else {
                    null
                },
            beforeNodes =
                if (projection.showFrame) {
                    { b, lr, pad ->
                        dev.kuml.io.svg.sysml2.renderIbdFrame(
                            builder = b,
                            group = lr.groups[Sysml2LayoutBridge.ibdFrameGroupId(diagram.ownerId)],
                            ownerId = diagram.ownerId,
                            ownerName = ownerName,
                            padding = pad,
                        )
                    }
                } else {
                    null
                },
            afterNodes =
                if (projection.showFrame) {
                    { b, lr, pad ->
                        dev.kuml.io.svg.sysml2.renderIbdOwnerPorts(
                            builder = b,
                            layout = lr,
                            ports = projection.boundaryPorts,
                            context = context,
                            ownerId = diagram.ownerId,
                            padding = pad,
                        )
                    }
                } else {
                    null
                },
        )
    }

    private class UcPlan(
        val elements: List<dev.kuml.sysml2.Sysml2Definition>,
        val synthetic: KumlDiagram,
        val adapter: UcEdgeAdapter,
        val noted: dev.kuml.layout.bridge.note.NotePlacementResult,
        val finalLabels: Map<String, dev.kuml.layout.bridge.label.PlacedLabel>,
    )

    private fun ucPlan(
        model: Sysml2Model,
        diagram: UcDiagram,
        layoutResult: LayoutResult,
    ): UcPlan {
        // Wave 2E-b (P-UC-01): subject members are diagram members even if not listed in elementIds.
        val visible = (diagram.elementIds + diagram.subjects.flatMap { it.useCaseIds }).toSet()
        val elements =
            model.definitions
                .filter { it.id in visible }
                .filter { it is ActorDefinition || it is UseCaseDefinition }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = elements + sysml2NoteElements(model),
            )
        // Wave 2E-b: the edge labels are planned by the shared label placer (like the BDD): labels, notes, labels.
        val ucAdapter = UcEdgeAdapter(diagram)
        val ucLabels = planSysml2EdgeLabels(layout = layoutResult, adapter = ucAdapter, keepInsideFrames = true)
        val ucNoted =
            placeSysml2NotesResult(
                model = model,
                diagram = diagram,
                layout = layoutResult,
                adapter = ucAdapter,
                placedLabels = ucLabels,
                // A use case is an ellipse: note lines end on its outline, not on the bounding box.
                extras =
                    dev.kuml.layout.bridge.note.Sysml2NoteAnchorExtras.useCaseEllipses(
                        layout = layoutResult,
                        ids = elements.filterIsInstance<UseCaseDefinition>().map { it.id },
                    ),
                // Every layout group of a use case diagram is a subject frame: a note lies fully inside or fully outside it.
                strictNotes =
                    structuralStrictNotePolicy(
                        direction = null,
                        layout = layoutResult,
                        laneGroupPrefixes = listOf(""),
                        flow = dev.kuml.layout.bridge.note.FlowAxis.NONE,
                    ),
            )
        val ucFinalLabels =
            if (model.comments.isEmpty()) {
                ucLabels
            } else {
                planSysml2EdgeLabels(layout = ucNoted.layout, adapter = ucAdapter, keepInsideFrames = true)
            }
        return UcPlan(
            elements = elements,
            synthetic = synthetic,
            adapter = ucAdapter,
            noted = ucNoted,
            finalLabels = ucFinalLabels,
        )
    }

    /**
     * Nacharbeit 74: the final canvas of a SysML 2 use case diagram (label overhang included), i.e. what [toSvg] draws,
     * with [paddingPx] on both sides. The CLI uses it to report `layout.aspectRatio` against the real image.
     */
    public fun ucFinalCanvas(
        model: Sysml2Model,
        diagram: UcDiagram,
        layoutResult: LayoutResult,
        paddingPx: Float,
    ): ActFinalCanvas {
        val plan = ucPlan(model = model, diagram = diagram, layoutResult = layoutResult)
        val widened =
            sysml2WidenForLabelOverhang(
                layoutResult = plan.noted.layout,
                sysml2EdgeAdapter = plan.adapter,
                padding = paddingPx,
                planned = plan.finalLabels,
            ).first
        return ActFinalCanvas(
            width = widened.canvas.width + 2 * paddingPx,
            height = widened.canvas.height + 2 * paddingPx,
            hasNotes = sysml2NoteElements(model).isNotEmpty(),
        )
    }

    /**
     * Rendert ein SysML-2 UC-Diagramm als SVG (V2.0.7).
     *
     * Wickelt das UC in ein synthetisches [KumlDiagram] mit den sichtbaren
     * [ActorDefinition]s + [UseCaseDefinition]s als `elements`. Der
     * [NodeRendererDispatcher] hat seit V2.0.7 einen Branch in
     * [dev.kuml.io.svg.sysml2.renderSysml2Definition], der ActorDefinition als
     * Strichmännchen und UseCaseDefinition als Ellipse rendert.
     *
     * **Edge-Styling**: der V2.0.7-MVP rendert alle drei UC-Edge-Kinds
     * (Association, `«include»`, `«extend»`) als dieselbe einfache solide
     * Linie. Die synthetische `KumlDiagram`-Hülle enthält keine
     * `UmlRelationship`-Elemente für UC-Edges, deshalb fällt der
     * [EdgeRendererDispatcher] auf den Plain-Edge-Pfad zurück — das ist gut
     * genug für die V2.0.7-Wave. Gestricheltes `«include»`/`«extend»`-
     * Styling und Stereotyp-Labels sind V2.x-Polish (siehe
     * [[kUML V2.0]]-Roadmap).
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: UcDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val plan = ucPlan(model = model, diagram = diagram, layoutResult = layoutResult)
        val elements = plan.elements
        val synthetic = plan.synthetic
        val ucAdapter = plan.adapter
        val ucNoted = plan.noted
        val ucFinalLabels = plan.finalLabels
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult = ucNoted.layout,
            plannedEdgeLabels = ucFinalLabels,
            theme = theme,
            options = options,
            sysml2EdgeAdapter = ucAdapter,
            typeLabel = "use case",
            sysml2Context =
                dev.kuml.io.svg.sysml2.Sysml2NodeContext(
                    model = model,
                    ucExtensionPoints =
                        dev.kuml.layout.bridge.Sysml2LayoutBridge
                            .ucExtensionPoints(diagram),
                ),
            // Wave C1: system-boundary frames are compound groups; paint them behind the nodes.
            beforeNodes = { builder, lr, padding ->
                dev.kuml.io.svg.sysml2.renderUcSubjectFrames(
                    diagram = diagram,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                )
            },
            afterEdges = { builder, lr, padding, edgePolylines ->
                dev.kuml.io.svg.sysml2.renderUcSubjectTitles(
                    diagram = diagram,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                    edges = edgePolylines,
                )
            },
        )
    }

    /**
     * Rendert ein SysML-2 REQ-Diagramm als SVG (V2.0.8).
     *
     * Wickelt das REQ in ein synthetisches [KumlDiagram] mit den sichtbaren
     * [RequirementDefinition]s, [PartDefinition]s, [UseCaseDefinition]s und
     * [ActorDefinition]s als `elements`. Der [NodeRendererDispatcher] hat
     * seit V2.0.8 einen Branch in
     * [dev.kuml.io.svg.sysml2.renderSysml2Definition], der
     * [RequirementDefinition] als dreikompartimentige `«requirement»`-Box
     * rendert; Parts/UseCases/Actors behalten ihre BDD-/UC-Renderpfade.
     *
     * **Edge-Styling**: der V2.0.8-MVP rendert alle vier REQ-Edge-Kinds
     * (Satisfy, Verify, Derive, Contains) als dieselbe einfache solide
     * Linie. Die synthetische `KumlDiagram`-Hülle enthält keine
     * `UmlRelationship`-Elemente für REQ-Edges, deshalb fällt der
     * [EdgeRendererDispatcher] auf den Plain-Edge-Pfad zurück — das ist gut
     * genug für die V2.0.8-Wave. Gestricheltes `«satisfy»` / `«verify»` /
     * `«deriveReqt»`-Styling und Stereotyp-Labels sind V2.x-Polish (siehe
     * [[kUML V2.0]]-Roadmap).
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: ReqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val visible = diagram.elementIds.toSet()
        val elements =
            model.definitions
                .filter { it.id in visible }
                .filter {
                    it is RequirementDefinition ||
                        it is dev.kuml.sysml2.TestCaseDefinition ||
                        it is PartDefinition ||
                        it is UseCaseDefinition ||
                        it is ActorDefinition
                }
        // Wave 2E-a: the card shows `subject: <Name>`; resolve subjectRef exactly like the layout bridge did for the size.
        val resolvedElements =
            elements.map { el ->
                if (el is RequirementDefinition) {
                    dev.kuml.layout.bridge.Sysml2ReqCard.withResolvedSubject(
                        req = el,
                    ) { ref -> model.definitions.firstOrNull { it.id == ref }?.name }
                } else {
                    el
                }
            }
        // One «satisfy» label per source: the satisfy edge with the smallest id carries it, its siblings stay unlabelled.
        // Only satisfy edges the layout bridge actually draws (both ends visible) take part in the grouping.
        val drawnIds = elements.map { it.id }.toSet()
        val satisfyLabelSuppressed =
            diagram.satisfies
                .filter { it.sourceId in drawnIds && it.requirementId in drawnIds }
                .groupBy { it.sourceId }
                .values
                .flatMap { edges -> edges.map { it.id }.sorted().drop(1) }
                .toSet()
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = resolvedElements + sysml2NoteElements(model),
            )
        return renderSysml2Synthetic(
            synthetic = synthetic,
            suppressLabelEdgeIds = satisfyLabelSuppressed,
            labelFrameStrips = true,
            reqLabelPolicy = true,
            rawLayoutResult =
                placeSysml2Notes(
                    model = model,
                    diagram = diagram,
                    layout = layoutResult,
                    adapter = ReqEdgeAdapter(diagram),
                    placedLabels =
                        onLineLabelPlan(
                            model = model,
                            layout = layoutResult,
                            adapter = ReqEdgeAdapter(diagram),
                            suppressLabelEdgeIds = satisfyLabelSuppressed,
                            labelFrameStrips = true,
                            reqLabelPolicy = true,
                        ),
                ),
            theme = theme,
            options = options,
            sysml2EdgeAdapter = ReqEdgeAdapter(diagram),
            typeLabel = "requirement",
            // Wave C1: requirement groups are compound groups; paint them behind the nodes.
            beforeNodes = { builder, lr, padding ->
                dev.kuml.io.svg.sysml2.renderRequirementGroupFrames(
                    diagram = diagram,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                )
            },
            afterEdges = { builder, lr, padding, edgePolylines ->
                dev.kuml.io.svg.sysml2.renderRequirementGroupTabs(
                    diagram = diagram,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                    edges = edgePolylines,
                )
            },
            placeLabelsOnLine = true,
        )
    }

    /**
     * Renders a SysML 2 package diagram (wave 2I-a): nested unfilled frames with name tabs, `import` / `satisfy` arrows
     * (dashed, open head, labelled `«import»` / `«import» *` / `«import» **` / `«satisfy»`), definition / view /
     * viewpoint cards and collapsed package cards. The frames come first (behind everything), the tabs and the
     * `import X` text lines after the edges.
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: dev.kuml.sysml2.Sysml2PackageDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val plan =
            dev.kuml.layout.bridge.Sysml2PackageLayout
                .plan(model = model, diagram = diagram)
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = plan.cards.map { it.card } + sysml2NoteElements(model),
            )
        val adapter =
            dev.kuml.sysml2.edge
                .PackageEdgeAdapter(model)
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult =
                placeSysml2Notes(
                    model = model,
                    diagram = diagram,
                    layout = layoutResult,
                    adapter = adapter,
                    placedLabels =
                        onLineLabelPlan(
                            model = model,
                            layout = layoutResult,
                            adapter = adapter,
                            labelFrameStrips = true,
                            reqLabelPolicy = false,
                        ),
                ),
            theme = theme,
            options = options,
            sysml2EdgeAdapter = adapter,
            typeLabel = "package",
            beforeNodes = { builder, lr, padding ->
                dev.kuml.io.svg.sysml2
                    .renderPackageFrames(plan = plan, layoutResult = lr, paddingPx = padding, builder = builder)
            },
            afterEdges = { builder, lr, padding, edgePolylines ->
                dev.kuml.io.svg.sysml2.renderPackageTabs(
                    plan = plan,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                    edges = edgePolylines,
                )
            },
            placeLabelsOnLine = true,
            labelFrameStrips = true,
        )
    }

    /**
     * Rendert ein SysML-2 STM-Diagramm als SVG (V2.0.9).
     *
     * Wickelt das STM in ein synthetisches [KumlDiagram] mit den sichtbaren
     * [StateDefinition]s als `elements`. Der [NodeRendererDispatcher] hat
     * seit V2.0.9 einen Branch in
     * [dev.kuml.io.svg.sysml2.renderSysml2Definition], der
     * [StateDefinition] je nach `isInitial`/`isFinal`-Flags als gefüllten
     * Kreis (Initial), Donut (Final) oder abgerundetes Rechteck (regulär,
     * mit optionalen `entry/exit/do`-Action-Zeilen) rendert.
     *
     * **Edge-Styling**: der V2.0.9-MVP rendert Transitionen als dieselbe
     * einfache solide Linie. Die synthetische `KumlDiagram`-Hülle enthält
     * keine `UmlRelationship`-Elemente für TransitionUsages, deshalb fällt
     * der [EdgeRendererDispatcher] auf den Plain-Edge-Pfad zurück — das ist
     * gut genug für die V2.0.9-Wave. Der `trigger [guard] / effect`-Label
     * und gestricheltes Styling sind V2.x-Polish (siehe
     * [[kUML V2.0]]-Roadmap).
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: StmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        // Wave A1: also the descendants/ancestors of included composite states.
        val visible = diagram.visibleStateIds(model)
        val elements =
            model.definitions
                .filter { it.id in visible }
                .filter { it is StateDefinition }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = elements + sysml2NoteElements(model),
            )
        // `layout { labelMaxWidth }` (wave 2D-a); out-of-range values were reported by the layout runner, here they are clamped.
        val labelMaxWidthPx =
            diagram.layout
                ?.labelMaxWidth
                ?.coerceIn(
                    dev.kuml.core.model.layout.LayoutLimits.LABEL_MAX_WIDTH_MIN,
                    dev.kuml.core.model.layout.LayoutLimits.LABEL_MAX_WIDTH_MAX,
                )?.toFloat() ?: dev.kuml.io.svg.sysml2.edge.StmLabelPlacer.DEFAULT_MAX_WIDTH_PX
        val stmTransform = stmRouteTransform(model = model, visible = visible)
        val stmObstaclesOf: (LayoutResult, Float) -> List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode> = { lr, padding ->
            dev.kuml.io.svg.sysml2
                .stmObstacleNodes(model = model, visibleIds = visible, layoutResult = lr, paddingPx = padding)
        }
        val stmLayoutRaw = Sysml2LayoutBridge.withoutStmOrderEdges(layoutResult)
        // PAL Welle O: labels without a free position get a longer straight own segment by sliding the jog of their route.
        val stmLayoutNoNotes =
            stmJogSlideLayout(
                model = model,
                visible = visible,
                layout = stmLayoutRaw,
                adapter = StmEdgeAdapter(model = model, diagram = diagram),
                padding = options.paddingPx,
                obstacles = stmObstaclesOf,
                routeTransform = stmTransform,
                maxWidthPx = labelMaxWidthPx,
            )
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult =
                placeSysml2Notes(
                    model = model,
                    diagram = diagram,
                    layout = stmLayoutNoNotes,
                    adapter = StmEdgeAdapter(model = model, diagram = diagram),
                    placedLabels =
                        stmLabelPlan(
                            model = model,
                            layout = stmLayoutNoNotes,
                            adapter = StmEdgeAdapter(model = model, diagram = diagram),
                            padding = options.paddingPx,
                            obstacles = stmObstaclesOf,
                            routeTransform = stmTransform,
                            maxWidthPx = labelMaxWidthPx,
                        ),
                    stmLabelMaxWidthPx = labelMaxWidthPx,
                    noteMaxWidth = dev.kuml.layout.bridge.NoteLayout.STM_MAX_W,
                    strictNotes =
                        dev.kuml.layout.bridge.note
                            .StrictNotePolicy(widthFactor = STM_NOTE_WIDTH_FACTOR, anchorLabelClearance = STM_ANCHOR_LABEL_CLEARANCE),
                ),
            theme = theme,
            options = options,
            sysml2EdgeAdapter = StmEdgeAdapter(model = model, diagram = diagram),
            typeLabel = "state machine",
            edgeBackdropFill = theme.colors.background.toHex(),
            wrapStmLabels = true,
            stmLabelMaxWidthPx = labelMaxWidthPx,
            stmObstacles = stmObstaclesOf,
            routeTransform = stmTransform,
            deferredNodeIds =
                model.definitions
                    .filterIsInstance<StateDefinition>()
                    .filter {
                        it.id in visible &&
                            it.effectiveKind in
                            setOf(
                                dev.kuml.sysml2.StateKind.Choice,
                                dev.kuml.sysml2.StateKind.Junction,
                                dev.kuml.sysml2.StateKind.Fork,
                                dev.kuml.sysml2.StateKind.Join,
                            )
                    }.map { it.id }
                    .toSet(),
            // Composite frames are compound groups in the layout; paint them before the nodes.
            beforeNodes = { builder, lr, padding ->
                dev.kuml.io.svg.sysml2.renderCompositeStateFrames(
                    model = model,
                    visibleIds = visible,
                    layoutResult = lr,
                    paddingPx = padding,
                    builder = builder,
                )
            },
        )
    }

    /**
     * The final canvas of an activity diagram: swimlane columns, note columns and label overhang included, i.e. what
     * [toSvg] draws, with [paddingPx] on both sides. The CLI uses it to report `layout.aspectRatio` against the real
     * image instead of the engine's pre-post-pass canvas (Nacharbeit 71).
     */
    public fun actFinalCanvas(
        model: Sysml2Model,
        diagram: ActDiagram,
        layoutResult: LayoutResult,
        paddingPx: Float,
    ): ActFinalCanvas {
        val final =
            actFinalLayout(
                model = model,
                diagram = diagram,
                layoutResult = layoutResult,
                adapter = ActEdgeAdapter(model = model, diagram = diagram),
                padding = paddingPx,
            )
        return ActFinalCanvas(
            width = final.canvas.width + 2 * paddingPx,
            height = final.canvas.height + 2 * paddingPx,
            hasNotes = sysml2NoteElements(model).isNotEmpty(),
        )
    }

    /**
     * Nacharbeit 133: activity notes still avoid an estimated label rectangle. The drawn labels come from
     * `Sysml2DiagramLabelPlan.planActLabels`, which needs the pin-anchored and clipped final routes, the shifted bounds, pin,
     * title and lane rectangles and the widened canvas, all of which exist only after the note placement; a pre-plan would build
     * the whole activity draw pipeline twice. See the CHANGELOG entry "Not fixed".
     */
    private fun actFinalLayout(
        model: Sysml2Model,
        diagram: ActDiagram,
        layoutResult: LayoutResult,
        adapter: Sysml2EdgeAdapter,
        padding: Float,
    ): LayoutResult =
        sysml2WidenForLabelOverhang(
            // Wave 2F: swimlane columns, region clearance and orthogonal re-routing come first.
            layoutResult =
                Sysml2LayoutBridge.normalizeActLayout(model = model, diagram = diagram, layoutResult = layoutResult).let { normalized ->
                    placeSysml2Notes(
                        model = model,
                        diagram = diagram,
                        layout = normalized,
                        adapter = adapter,
                        // Nacharbeit 29: the strict rules (clearance, lanes, pin labels) apply to activity notes too.
                        strictNotes = actStrictNotePolicy(model = model, layout = normalized),
                        configure = actNoteObstacles(model = model, layout = normalized),
                    )
                },
            sysml2EdgeAdapter = adapter,
            padding = padding,
        ).first

    /**
     * Rendert ein SysML-2 ACT-Diagramm als SVG (V2.0.10).
     *
     * Wickelt das ACT in ein synthetisches [KumlDiagram] mit den sichtbaren
     * [ActionDefinition]s als `elements`. Der [NodeRendererDispatcher] hat
     * seit V2.0.10 einen Branch in
     * [dev.kuml.io.svg.sysml2.renderSysml2Definition], der
     * [ActionDefinition] je nach [dev.kuml.sysml2.ActivityNodeKind] rendert:
     * abgerundetes Rechteck (Action), gefüllter Kreis (Initial), Donut
     * (Final), Kreis mit X (FlowFinal), Raute (Decision / Merge) oder
     * Synchronisations-Bar (Fork / Join).
     *
     * **Edge-Styling**: der V2.0.10-MVP rendert Control Flows und Object
     * Flows als dieselbe einfache solide Linie. Die synthetische
     * `KumlDiagram`-Hülle enthält keine `UmlRelationship`-Elemente für
     * `ControlFlowUsage` / `ObjectFlowUsage`, deshalb fällt der
     * [EdgeRendererDispatcher] auf den Plain-Edge-Pfad zurück — das ist gut
     * genug für die V2.0.10-Wave. Der `[guard]`-Label (Control Flow) und
     * `[ObjectType]`-Label (Object Flow) sind V2.x-Polish (siehe
     * [[kUML V2.0]]-Roadmap).
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: ActDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val visible = diagram.elementIds.toSet()
        // V2.0.16: Include both ActionDefinitions and ActivityPartitionDefinitions
        //          in the synthetic-elements list for cross-reference, but
        //          only ActionDefinitions render as Layout-Nodes. Partitions
        //          surface as LayoutGroups via the bridge; the renderer
        //          iterates layoutResult.groups and draws each lane before
        //          the node loop so action boxes sit on top of their lane.
        val elements =
            model.definitions
                .filter { it.id in visible }
                .filter { it is ActionDefinition }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = elements + sysml2NoteElements(model),
            )
        // V2.0.16: Partitions are looked up from the full model (not the
        //          diagram-visible filter) so a partition that is referenced
        //          only via `actionDef(partition = …)` — not explicitly
        //          listed in the diagram — still surfaces. The bridge
        //          auto-picks-up the partition via `groupId` on the action
        //          node; the renderer just matches the group id to a
        //          partition definition here.
        val partitionsById: Map<String, ActivityPartitionDefinition> =
            model.definitions
                .filterIsInstance<ActivityPartitionDefinition>()
                .associateBy { it.id }
        val adapter = ActEdgeAdapter(model = model, diagram = diagram)

        // Widen the frame (and canvas) BEFORE the shape index / SvgDocument.render
        // below, so every subsequent step already sees the final geometry — see
        // sysml2WidenForLabelOverhang KDoc. Shadows the `layoutResult` parameter
        // for the rest of this function.
        @Suppress("NAME_SHADOWING")
        val layoutResult =
            actFinalLayout(model = model, diagram = diagram, layoutResult = layoutResult, adapter = adapter, padding = options.paddingPx)

        // V2.0.46: Index der Activity-Knoten-Formen für den Edge-Clipper.
        //          ELK liefert Edge-Endpunkte auf dem Rand der achsparallelen
        //          Bounding-Box; für Raute (Decision/Merge) und Kreis
        //          (Initial/Final/FlowFinal) sitzt der Endpunkt dadurch
        //          sichtbar **außerhalb** des gezeichneten Shapes. Wir bauen
        //          einmal pro Render-Lauf einen Index, der pro ActionDefinition
        //          die geometrische Form (Rectangle / Circle / Diamond) und
        //          die ELK-Bounds mit appliziertem Padding-Shift (wie
        //          [shiftRoute] beim Routen) enthält. Im Edge-Loop wird die
        //          geshiftete Route dann pro Endpunkt an den jeweiligen
        //          Shape-Rand gesnappt — siehe
        //          [dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper].
        val actionKindById: Map<String, dev.kuml.sysml2.ActivityNodeKind> =
            model.definitions
                .filterIsInstance<ActionDefinition>()
                .associate { it.id to it.kind }
        val shapeByNodeId: Map<String, dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape> =
            buildMap {
                for ((nodeId, nodeLayout) in layoutResult.nodes) {
                    val kind = actionKindById[nodeId.value] ?: continue
                    val shiftedBounds =
                        nodeLayout.bounds.copy(
                            origin =
                                nodeLayout.bounds.origin.copy(
                                    x = nodeLayout.bounds.origin.x + options.paddingPx,
                                    y = nodeLayout.bounds.origin.y + options.paddingPx,
                                ),
                        )
                    val shape: dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape =
                        when (kind) {
                            dev.kuml.sysml2.ActivityNodeKind.Decision,
                            dev.kuml.sysml2.ActivityNodeKind.Merge,
                            ->
                                dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Diamond(
                                    bounds = shiftedBounds,
                                )
                            dev.kuml.sysml2.ActivityNodeKind.Initial,
                            dev.kuml.sysml2.ActivityNodeKind.Final,
                            dev.kuml.sysml2.ActivityNodeKind.FlowFinal,
                            -> {
                                // SysML-2-Pseudo-Knoten: der gezeichnete
                                // Außenradius ist 0.45 * min(halfW, halfH)
                                // (Final/FlowFinal) bzw. 0.40 (Initial). Wir
                                // docken an 0.45 — die 5 %-Differenz beim
                                // Initial-Knoten ist visuell unauffällig und
                                // lässt Pfeile knapp vor (nicht in) der
                                // gefüllten Scheibe enden.
                                val r =
                                    minOf(
                                        shiftedBounds.size.width,
                                        shiftedBounds.size.height,
                                    ) / 2f * SYSML2_PSEUDO_RADIUS_FACTOR
                                dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                    bounds = shiftedBounds,
                                    radiusPx = r,
                                )
                            }
                            dev.kuml.sysml2.ActivityNodeKind.Action,
                            dev.kuml.sysml2.ActivityNodeKind.Fork,
                            dev.kuml.sysml2.ActivityNodeKind.Join,
                            dev.kuml.sysml2.ActivityNodeKind.SendSignal,
                            dev.kuml.sysml2.ActivityNodeKind.AcceptEvent,
                            dev.kuml.sysml2.ActivityNodeKind.AcceptTimeEvent,
                            dev.kuml.sysml2.ActivityNodeKind.CallBehavior,
                            ->
                                dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Rectangle(
                                    bounds = shiftedBounds,
                                )
                        }
                    put(nodeId.value, shape)
                }
            }
        // V2.0.46: Index `edgeId -> (sourceNodeId, targetNodeId)` für ACT-
        //          Edges. Quelle sind ControlFlowUsage + ObjectFlowUsage aus
        //          dem Modell — identische Auswahl wie in [ActEdgeAdapter],
        //          damit jeder Edge, der im Render-Loop einen Adapter-Treffer
        //          hat, auch hier seine Endpunkte findet. Edges ohne Eintrag
        //          (theoretisch nicht möglich, defensiv für künftige
        //          Edge-Quellen wie Pin-zu-Pin-Routen) durchlaufen den
        //          Render-Loop dann clipping-frei.
        val endpointsByEdgeId: Map<String, Pair<String, String>> =
            buildMap {
                for (flow in model.usages.filterIsInstance<dev.kuml.sysml2.ControlFlowUsage>()) {
                    put(flow.id, flow.sourceNodeId to flow.targetNodeId)
                }
                for (flow in model.usages.filterIsInstance<dev.kuml.sysml2.ObjectFlowUsage>()) {
                    put(flow.id, flow.sourceNodeId to flow.targetNodeId)
                }
                // Wave C2: exception handlers run from the protected to the handler node.
                for (h in model.usages.filterIsInstance<dev.kuml.sysml2.ExceptionHandlerUsage>()) {
                    put(h.id, h.protectedNodeId to h.handlerNodeId)
                }
            }
        // Wave C2: absolute (padding-shifted) node bounds, action definitions by id, pin-anchored flows.
        val actionById: Map<String, ActionDefinition> =
            model.definitions.filterIsInstance<ActionDefinition>().associateBy { it.id }
        val shiftedBoundsById: Map<String, dev.kuml.layout.Rect> =
            layoutResult.nodes.entries.associate { (nodeId, nl) ->
                nodeId.value to
                    nl.bounds.copy(
                        origin =
                            nl.bounds.origin.copy(
                                x = nl.bounds.origin.x + options.paddingPx,
                                y = nl.bounds.origin.y + options.paddingPx,
                            ),
                    )
            }
        val objectFlowsById = model.usages.filterIsInstance<dev.kuml.sysml2.ObjectFlowUsage>().associateBy { it.id }
        val handlersById = model.usages.filterIsInstance<dev.kuml.sysml2.ExceptionHandlerUsage>().associateBy { it.id }
        val regionFrames =
            dev.kuml.io.svg.sysml2.computeRegionFrames(
                regions = model.definitions.filterIsInstance<dev.kuml.sysml2.InterruptibleRegionDefinition>(),
                actions = elements.filterIsInstance<ActionDefinition>(),
                nodeBounds = shiftedBoundsById,
            )

        val laneHeaderHeight: Float =
            layoutResult.groups.entries.maxOfOrNull { (gid, gl) ->
                val p = partitionsById[gid.value]
                if (p ==
                    null
                ) {
                    0f
                } else {
                    dev.kuml.layout.bridge.ActTextWrap
                        .laneHeaderHeight(title = p.name, laneWidthPx = gl.bounds.size.width)
                }
            } ?: dev.kuml.io.svg.sysml2.PARTITION_HEADER_HEIGHT
        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "activity",
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // 1. V2.0.16: render swimlane outlines + header bars FIRST so
            //    action nodes and edges layer on top.
            for ((groupId, groupLayout) in layoutResult.groups) {
                val partition = partitionsById[groupId.value] ?: continue
                dev.kuml.io.svg.sysml2
                    .renderActivityPartitionGroup(
                        partition = partition,
                        groupLayout = groupLayout,
                        paddingPx = padding,
                        builder = nodesBuilder,
                        headerHeight = laneHeaderHeight,
                    )
            }
            // Wave C2: interruptible-region frames sit above the lanes, below the nodes.
            dev.kuml.io.svg.sysml2
                .renderRegionFrames(frames = regionFrames, builder = nodesBuilder)

            // 2. Standard node loop (action boxes + pins, pseudo nodes,
            //    diamonds, bars) — identical logic to renderSysml2Synthetic.
            val controlNameRects = ArrayList<dev.kuml.layout.Rect>()
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val element = synthetic.elements.find { it.id == nodeId.value }
                if (element != null) {
                    val shifted =
                        nodeLayout.copy(
                            bounds =
                                nodeLayout.bounds.copy(
                                    origin =
                                        nodeLayout.bounds.origin.copy(
                                            x = nodeLayout.bounds.origin.x + padding,
                                            y = nodeLayout.bounds.origin.y + padding,
                                        ),
                                ),
                        )
                    val controlKind = (element as? ActionDefinition)?.kind
                    val namedControl =
                        element is ActionDefinition &&
                            element.showName &&
                            element.name.isNotBlank() &&
                            (
                                controlKind == dev.kuml.sysml2.ActivityNodeKind.Decision ||
                                    controlKind == dev.kuml.sysml2.ActivityNodeKind.Merge ||
                                    controlKind == dev.kuml.sysml2.ActivityNodeKind.Fork ||
                                    controlKind == dev.kuml.sysml2.ActivityNodeKind.Join
                            )
                    if (namedControl && element is ActionDefinition) {
                        // Nacharbeit 69: the name sits on the first side that no edge crosses, not always right / left.
                        NodeRendererDispatcher.dispatch(
                            element = element.copy(showName = false),
                            layout = shifted,
                            theme = theme,
                            builder = nodesBuilder,
                        )
                        val shownName =
                            dev.kuml.io.svg.sysml2
                                .controlNodeDisplayName(element.name)
                        val isBar =
                            controlKind == dev.kuml.sysml2.ActivityNodeKind.Fork || controlKind == dev.kuml.sysml2.ActivityNodeKind.Join
                        val placed =
                            dev.kuml.layout.bridge.ActControlNamePlacement.place(
                                node = shifted.bounds,
                                charCount = shownName.length,
                                routes =
                                    layoutResult.edges.entries
                                        .sortedBy { it.key.value }
                                        .map { (_, r) ->
                                            dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                                                .polylineOf(shiftRoute(route = r, dx = padding))
                                        },
                                order =
                                    if (isBar) {
                                        dev.kuml.layout.bridge.ActControlNamePlacement.BAR_ORDER
                                    } else {
                                        dev.kuml.layout.bridge.ActControlNamePlacement.DIAMOND_ORDER
                                    },
                            )
                        nodesBuilder.renderPlacedControlName(name = element.name, x = placed.x, y = placed.y, anchor = placed.anchor)
                        controlNameRects += placed.rect
                    } else {
                        NodeRendererDispatcher.dispatch(element = element, layout = shifted, theme = theme, builder = nodesBuilder)
                    }
                }
            }

            // 3. Edges — adapter-aware three-way fallback (identical to
            //    renderSysml2Synthetic).
            //
            //    V2.0.46: vor dem eigentlichen Render-Aufruf wird die Route
            //    durch den [Sysml2ActivityEdgeClipper] geschickt. Der snappt
            //    `route.source` / `route.target` auf den Rand der tatsächlichen
            //    Knoten-Form (Raute für Decision/Merge, Kreis für Initial/
            //    Final/FlowFinal). Ohne diesen Schritt enden Pfeile an der
            //    Bounding-Box des Knotens — bei Rauten und Kreisen sichtbar
            //    daneben (siehe KDoc auf [Sysml2ActivityEdgeClipper]).
            val elementIndex = synthetic.elements.associateBy { it.id }
            // V11.x — Stack-Indizes für parallele Edges vorberechnen.
            // V2.x — Bbox-Overlap-Clustering mit Label-Text aus dem ACT-Adapter.
            val actStackIndices =
                Sysml2EdgeRenderer.computeLabelStackIndices(
                    layoutResult.edges.entries.map { (edgeId, route) ->
                        val meta = adapter.metadataFor(edgeId.value)
                        Triple(edgeId, route, widestLabelText(meta))
                    },
                )
            // Wave C2b: edge ends meeting a fork / join bar are spread evenly along it.
            val barAnchors: Map<Pair<String, Boolean>, Float> =
                buildMap {
                    val shifted = layoutResult.edges.entries.associate { (id, r) -> id.value to shiftRoute(route = r, dx = padding) }
                    for ((nodeId, kind) in actionKindById) {
                        if (kind != dev.kuml.sysml2.ActivityNodeKind.Fork && kind != dev.kuml.sysml2.ActivityNodeKind.Join) continue
                        val bar = shiftedBoundsById[nodeId] ?: continue
                        val arriving = ArrayList<dev.kuml.io.svg.sysml2.BarAttachment>()
                        val leaving = ArrayList<dev.kuml.io.svg.sysml2.BarAttachment>()
                        for ((eid, ends) in endpointsByEdgeId) {
                            val r = shifted[eid] ?: continue
                            val wps =
                                when (r) {
                                    is dev.kuml.layout.EdgeRoute.OrthogonalRounded -> r.waypoints
                                    is dev.kuml.layout.EdgeRoute.TreeRounded -> r.waypoints
                                    else -> emptyList()
                                }
                            if (ends.second == nodeId) {
                                arriving +=
                                    dev.kuml.io.svg.sysml2
                                        .BarAttachment(edgeId = eid, atTarget = true, neighborX = (wps.lastOrNull() ?: r.source).x)
                            }
                            if (ends.first == nodeId) {
                                leaving +=
                                    dev.kuml.io.svg.sysml2
                                        .BarAttachment(edgeId = eid, atTarget = false, neighborX = (wps.firstOrNull() ?: r.target).x)
                            }
                        }
                        putAll(
                            dev.kuml.io.svg.sysml2.Sysml2ForkJoinAnchors
                                .distribute(bar = bar, arriving = arriving, leaving = leaving),
                        )
                    }
                }
            val pendingActLabels = ArrayList<Sysml2EdgeRenderer.PendingEdgeLabel>()
            val glyphRects = ArrayList<dev.kuml.layout.Rect>()

            // Wave 2F: frame of the region the source of an interrupting flow sits in (glyph anchor).
            fun interruptRegionOf(edgeId: String): dev.kuml.layout.Rect? {
                val src = endpointsByEdgeId[edgeId]?.first ?: return null
                val rid = actionById[src]?.interruptibleRegionId ?: return null
                return regionFrames.firstOrNull { it.region.id == rid }?.rect
            }
            val finalRoutes = LinkedHashMap<String, dev.kuml.layout.EdgeRoute>()
            val polylinesForFrames = ArrayList<List<dev.kuml.layout.Point>>()
            for ((edgeId, route) in layoutResult.edges) {
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                val endpoints = endpointsByEdgeId[edgeId.value]
                var boundaryRoute =
                    if (endpoints != null) {
                        dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.clip(
                            route = shiftedRoute,
                            sourceShape = shapeByNodeId[endpoints.first],
                            targetShape = shapeByNodeId[endpoints.second],
                        )
                    } else {
                        shiftedRoute
                    }
                for (atTarget in listOf(false, true)) {
                    barAnchors[edgeId.value to atTarget]?.let {
                        boundaryRoute =
                            dev.kuml.io.svg.sysml2.Sysml2ForkJoinAnchors
                                .moveEnd(route = boundaryRoute, atTarget = atTarget, x = it)
                    }
                }
                // Wave C2b: plain ends keep clear of pin squares (and their labels) on the same box side.
                if (endpoints != null) {
                    for (atTarget in listOf(false, true)) {
                        val nodeId = if (atTarget) endpoints.second else endpoints.first
                        val def = actionById[nodeId] ?: continue
                        val b = shiftedBoundsById[nodeId] ?: continue
                        if (def.pins.isEmpty()) continue
                        boundaryRoute =
                            dev.kuml.io.svg.sysml2.Sysml2ForkJoinAnchors.clearOfPins(
                                route = boundaryRoute,
                                atTarget = atTarget,
                                bounds = b,
                                pins =
                                    dev.kuml.io.svg.sysml2
                                        .pinCenters(def = def, bounds = b),
                            )
                    }
                }
                // Wave C2: pin-to-pin object flows and handler pins end at the pin square instead of the box edge.
                var pinSource: dev.kuml.layout.bridge.port.PortAttachment? = null
                var pinTarget: dev.kuml.layout.bridge.port.PortAttachment? = null
                objectFlowsById[edgeId.value]?.let { f ->
                    val sb = shiftedBoundsById[f.sourceNodeId]
                    val tb = shiftedBoundsById[f.targetNodeId]
                    val sd = actionById[f.sourceNodeId]
                    val td = actionById[f.targetNodeId]
                    val sp = f.sourcePin
                    val tp = f.targetPin
                    if (sp != null && sb != null && sd != null) {
                        dev.kuml.io.svg.sysml2
                            .actionPinAttachment(def = sd, bounds = sb, pinName = sp, direction = dev.kuml.sysml2.PinDirection.Output)
                            ?.let { pinSource = it }
                    }
                    if (tp != null && tb != null && td != null) {
                        dev.kuml.io.svg.sysml2
                            .actionPinAttachment(def = td, bounds = tb, pinName = tp, direction = dev.kuml.sysml2.PinDirection.Input)
                            ?.let { pinTarget = it }
                    }
                }
                handlersById[edgeId.value]?.let { h ->
                    val hp = h.handlerPin
                    val hb = shiftedBoundsById[h.handlerNodeId]
                    val hd = actionById[h.handlerNodeId]
                    if (hp != null && hb != null && hd != null) {
                        dev.kuml.io.svg.sysml2
                            .actionPinAttachment(def = hd, bounds = hb, pinName = hp, direction = dev.kuml.sysml2.PinDirection.Input)
                            ?.let { pinTarget = it }
                    }
                }
                val anchoredRoute =
                    routeWithEndpoints(
                        route = boundaryRoute,
                        source = pinSource?.let(dev.kuml.layout.bridge.port.PortEdgeClamp::borderPoint),
                        target = pinTarget?.let(dev.kuml.layout.bridge.port.PortEdgeClamp::borderPoint),
                    )
                // Wave C2b: pin edges run axis parallel with a perpendicular stub at the pin.
                val clippedRoute =
                    if (pinSource != null || pinTarget != null) {
                        dev.kuml.io.svg.sysml2.Sysml2PinRouting.orthogonalize(
                            route = anchoredRoute,
                            source = pinSource,
                            target = pinTarget,
                            obstacles =
                                shiftedBoundsById
                                    .filterKeys { it != endpoints?.first && it != endpoints?.second }
                                    .entries
                                    .sortedBy { it.key }
                                    .map { it.value },
                        )
                    } else {
                        anchoredRoute
                    }
                finalRoutes[edgeId.value] = clippedRoute
                polylinesForFrames += Sysml2EdgeRenderer.polylinePoints(clippedRoute)
                val element = elementIndex[edgeId.value]
                if (element != null) {
                    EdgeRendererDispatcher.dispatch(relationship = element, route = clippedRoute, theme = theme, builder = edgesBuilder)
                } else {
                    val meta = adapter.metadataFor(edgeId.value)
                    if (meta != null) {
                        Sysml2EdgeRenderer.render(
                            id = edgeId.value,
                            route = clippedRoute,
                            metadata = meta,
                            theme = theme,
                            builder = edgesBuilder,
                            labelStackIndex = actStackIndices[edgeId] ?: 0,
                            suppressLabels = true,
                            interruptRegion = interruptRegionOf(edgeId.value),
                        )
                        Sysml2EdgeRenderer.pendingLabelOf(id = edgeId.value, metadata = meta)?.let { pendingActLabels += it }
                        if (meta.lightning) {
                            val anchor =
                                Sysml2EdgeRenderer.interruptGlyphAnchor(
                                    route = clippedRoute,
                                    region = interruptRegionOf(edgeId.value),
                                )
                            if (anchor != null) glyphRects += Sysml2EdgeRenderer.glyphRect(at = anchor.first, dir = anchor.second)
                        }
                        // Wave C2: an exception handler without a named pin gets a small pin square at its arrival point.
                        handlersById[edgeId.value]?.let { h ->
                            if (h.handlerPin == null) {
                                edgesBuilder.tag(
                                    name = "rect",
                                    attrs =
                                        mapOf(
                                            "x" to fmt3(clippedRoute.target.x - 5f),
                                            "y" to fmt3(clippedRoute.target.y - 5f),
                                            "width" to "10",
                                            "height" to "10",
                                            "rx" to "2",
                                            "ry" to "2",
                                            "class" to "kuml-class kuml-act-handler-pin",
                                            "fill-opacity" to "1",
                                        ),
                                )
                            }
                        }
                    } else {
                        edgesBuilder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr(edgeId.value))) {
                            val (tagName, attrs) = EdgePathBuilder.build(clippedRoute)
                            tag(name = tagName, attrs = attrs + mapOf("class" to "kuml-edge"))
                        }
                    }
                }
            }

            // 4a. Wave C2b: edge labels centred on their own line, placed once all routes are final.
            run {
                val groupRects =
                    layoutResult.groups.values.map {
                        dev.kuml.layout.Rect(
                            origin = dev.kuml.layout.Point(x = it.bounds.origin.x + padding, y = it.bounds.origin.y + padding),
                            size = it.bounds.size,
                        )
                    }
                val nodeFillHex = theme.colors.effectiveNodeFill.toHex()
                val paperHex = theme.colors.background.toHex()
                // PAL 2C-b2b: pin labels and edge labels are planned together over the final routes and drawn with a halo.
                val dockedPins = HashSet<String>()
                for (f in objectFlowsById.values) {
                    f.sourcePin?.let { name ->
                        actionById[f.sourceNodeId]
                            ?.pins
                            ?.firstOrNull { it.name == name && it.direction == dev.kuml.sysml2.PinDirection.Output }
                            ?.let {
                                dockedPins +=
                                    dev.kuml.io.svg.sysml2
                                        .actionPinLabelId(actionId = f.sourceNodeId, pin = it)
                            }
                    }
                    f.targetPin?.let { name ->
                        actionById[f.targetNodeId]
                            ?.pins
                            ?.firstOrNull { it.name == name && it.direction == dev.kuml.sysml2.PinDirection.Input }
                            ?.let {
                                dockedPins +=
                                    dev.kuml.io.svg.sysml2
                                        .actionPinLabelId(actionId = f.targetNodeId, pin = it)
                            }
                    }
                }
                for (h in handlersById.values) {
                    val name = h.handlerPin ?: continue
                    actionById[h.handlerNodeId]
                        ?.pins
                        ?.firstOrNull { it.name == name && it.direction == dev.kuml.sysml2.PinDirection.Input }
                        ?.let {
                            dockedPins +=
                                dev.kuml.io.svg.sysml2
                                    .actionPinLabelId(actionId = h.handlerNodeId, pin = it)
                        }
                }
                val pinSpecs =
                    actionById.values.flatMap { d ->
                        shiftedBoundsById[d.id]
                            ?.let {
                                dev.kuml.io.svg.sysml2
                                    .actionPinLabelSpecs(def = d, bounds = it, dockedPins = dockedPins)
                            }.orEmpty()
                    }
                val pendingLines = pendingActLabels.associate { it.id to Sysml2EdgeRenderer.actLabelLines(it) }
                val titleRects =
                    actionById.values.mapNotNull { d ->
                        if (d.kind != dev.kuml.sysml2.ActivityNodeKind.Action) return@mapNotNull null
                        val b = shiftedBoundsById[d.id] ?: return@mapNotNull null
                        // Nacharbeit 69: the name may span several lines (wrapped / forced breaks).
                        val nameLines =
                            dev.kuml.layout.bridge.ActTextWrap
                                .actionNameLines(d.name)
                        val w = nameLines.maxOf { it.length } * ACT_TITLE_CHAR_PX + 8f
                        val hTitle = maxOf(22f, nameLines.size * 16f + 6f)
                        dev.kuml.layout.Rect(
                            origin =
                                dev.kuml.layout.Point(
                                    x = b.origin.x + (b.size.width - w) / 2f,
                                    y =
                                        b.origin.y + b.size.height / 2f - hTitle / 2f,
                                ),
                            size = dev.kuml.layout.Size(width = w, height = hTitle),
                        )
                    }
                val plan =
                    dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan.planActLabels(
                        pins = pinSpecs,
                        edges = finalRoutes,
                        nodes = shiftedBoundsById,
                        arrowTips =
                            finalRoutes.values.map {
                                dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                                    .tipOf(it)
                            },
                        edgeLabels =
                            pendingActLabels.mapNotNull { p ->
                                pendingLines[p.id]?.takeIf { it.isNotEmpty() }?.let {
                                    dev.kuml.layout.bridge.label
                                        .EdgeLabelSpec(id = p.id, lines = it.map { l -> l.text })
                                }
                            },
                        titleRects = titleRects + controlNameRects,
                        glyphRects = glyphRects,
                        canvasBounds =
                            dev.kuml.layout.Rect(
                                origin = dev.kuml.layout.Point(x = 0f, y = 0f),
                                size =
                                    dev.kuml.layout.Size(
                                        width = layoutResult.canvas.width + 2 * padding,
                                        height = layoutResult.canvas.height + 2 * padding,
                                    ),
                            ),
                        laneBorders = groupRects,
                        laneHeaders =
                            groupRects.map {
                                dev.kuml.layout.Rect(
                                    origin = it.origin,
                                    size = dev.kuml.layout.Size(width = it.size.width, height = laneHeaderHeight),
                                )
                            },
                    )

                fun backdropOf(r: dev.kuml.layout.Rect): String {
                    val cx = r.origin.x + r.size.width / 2f
                    val cy = r.origin.y + r.size.height / 2f
                    val inGroup =
                        groupRects.any {
                            cx in it.origin.x..(it.origin.x + it.size.width) && cy in it.origin.y..(it.origin.y + it.size.height)
                        }
                    return if (inGroup) nodeFillHex else paperHex
                }
                edgesBuilder.tag(name = "g", attrs = mapOf("class" to "kuml-edge-labels")) {
                    for (spec in pinSpecs.sortedBy { it.id }) {
                        val placed = plan.labels[spec.id] ?: continue
                        Sysml2EdgeRenderer.emitHaloLabelGroup(
                            id = spec.id,
                            rect = placed.rect,
                            lines = plan.lines.getValue(spec.id).map { Sysml2EdgeRenderer.DrawnLabelLine(text = it, css = "kuml-body") },
                            backdrop = backdropOf(placed.rect),
                            groupClass = "kuml-label kuml-pin-label-group",
                            builder = this,
                        )
                    }
                    for (p in pendingActLabels.sortedBy { it.id }) {
                        val placed = plan.labels[p.id] ?: continue
                        Sysml2EdgeRenderer.emitHaloLabelGroup(
                            id = p.id,
                            rect = placed.rect,
                            lines = pendingLines.getValue(p.id),
                            backdrop = backdropOf(placed.rect),
                            groupClass = "kuml-label kuml-edge-label",
                            builder = this,
                        )
                    }
                }
            }
            // 4b. Wave C2: lane names and region names are painted after every edge.
            for ((groupId, groupLayout) in layoutResult.groups) {
                val partition = partitionsById[groupId.value] ?: continue
                dev.kuml.io.svg.sysml2.renderActivityPartitionHeader(
                    partition = partition,
                    groupLayout = groupLayout,
                    paddingPx = padding,
                    builder = edgesBuilder,
                    edges = polylinesForFrames,
                    headerHeight = laneHeaderHeight,
                )
            }
            dev.kuml.io.svg.sysml2
                .renderRegionLabels(frames = regionFrames, builder = edgesBuilder)
        }
    }

    /** Wave C2 — [route] with its source and / or target point replaced (pin anchoring); other points stay. */
    private fun routeWithEndpoints(
        route: dev.kuml.layout.EdgeRoute,
        source: dev.kuml.layout.Point?,
        target: dev.kuml.layout.Point?,
    ): dev.kuml.layout.EdgeRoute {
        if (source == null && target == null) return route
        val s = source ?: route.source
        val t = target ?: route.target
        return when (route) {
            is dev.kuml.layout.EdgeRoute.Direct -> route.copy(source = s, target = t)
            is dev.kuml.layout.EdgeRoute.OrthogonalRounded -> route.copy(source = s, target = t)
            is dev.kuml.layout.EdgeRoute.TreeRounded -> route.copy(source = s, target = t)
            is dev.kuml.layout.EdgeRoute.Bezier -> route.copy(source = s, target = t)
        }
    }

    /**
     * Rendert ein SysML-2 SEQ-Diagramm als SVG (V2.0.11).
     *
     * **Architektur-Divergenz** gegenüber den anderen sechs SysML-2-Diagramm-
     * Overloads: SEQ verarbeitet Nachrichten **direkt im Renderer**, nicht
     * über den [EdgeRendererDispatcher]. Die [dev.kuml.layout.bridge.Sysml2LayoutBridge]
     * (SEQ-Overload) emittiert nur Lifelines als Layout-Knoten — keine Edges —
     * weil ELKs hierarchisches Layout für Sequence-Diagramme strukturell
     * ungeeignet ist (Lifelines = feste X-Spuren, Messages = horizontale
     * Pfeile an seqNo-indizierten Y-Positionen). Siehe ausführliche
     * Begründung in [SeqDiagram] und [dev.kuml.io.svg.sysml2.renderLifelineHead].
     *
     * **Render-Pipeline** (V2.0.11):
     *  1. Synthetische [KumlDiagram]-Hülle mit den sichtbaren
     *     [LifelineDefinition]s als `elements` — Standard-Knoten-Loop
     *     rendert sie via [dev.kuml.io.svg.sysml2.renderLifelineHead]
     *     (Kopf-Box + vertikale gestrichelte Zeit-Achse).
     *  2. **Nach** dem Knoten-Loop: direkter Aufruf von
     *     [dev.kuml.io.svg.sysml2.renderSysml2SeqMessages] mit allen
     *     [MessageUsage]s aus `model.usages` — der Renderer filtert auf
     *     sichtbare Endpunkte, sortiert nach seqNo und zeichnet jede
     *     Nachricht als horizontalen Pfeil zwischen den Lifeline-
     *     Mittelpunkten.
     *
     * Diese SVG-Methode unterscheidet sich strukturell von den anderen
     * SysML-2-Overloads — sie kann nicht einfach `toSvg(synthetic, ...)`
     * delegieren, weil sie nach dem `populate`-Callback der `SvgDocument.render`
     * noch die Nachrichten in den Edges-Builder injizieren muss. Daher die
     * direkte Verwendung von `SvgDocument.render` mit eigenem `populate`.
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String =
        renderSysml2Seq(
            model = model,
            diagram = diagram,
            layoutResult =
                placeSeqNotes(
                    model = model,
                    diagram = diagram,
                    layout = Sysml2LayoutBridge.normalizeSeqLayout(model = model, diagram = diagram, layoutResult = layoutResult),
                ),
            theme = theme,
            options = options,
        )

    private fun renderSysml2Seq(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val visibleIds = diagram.elementIds.toSet()
        val visibleLifelines: List<LifelineDefinition> =
            diagram.elementIds.mapNotNull { id ->
                model.definitions.firstOrNull { it.id == id } as? LifelineDefinition
            }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = visibleLifelines,
            )
        val messages = model.usages.filterIsInstance<MessageUsage>()
        // V3.0.x: Per-Lifeline Create-Offset — Lifelines, die als Target einer
        // `MessageKind.Create`-Nachricht auftreten, werden mid-sequence "geboren".
        // Der MVP-Renderer (V2.0.15) zeichnete deren Kopf-Box weiterhin am
        // oberen Kanten-Rand, sodass die Create-Pfeilspitze bei
        // `(tgtBoxLeft, srcHeadBottom + (seqNo + 1) * ROW)` IM LEEREN RAUM
        // unter der Kopf-Box landete. Mit V3.0.x verschieben wir die Kopf-Box
        // dieser Targets nach unten um `(createSeqNo + 1) * ROW`, sodass die
        // Pfeilspitze exakt auf die untere Ecke der (jetzt tiefer liegenden)
        // Kopf-Box trifft. Der Offset wird unten an `renderLifelineHead`
        // weitergereicht; die `bounds.origin.y` der LayoutNode bleibt für alle
        // Lifelines konstant (= padding), damit die Y-Referenz der Messages
        // (`srcLayout.bounds.origin.y + HEAD_HEIGHT`) gleichmäßig bleibt.
        // V2.0.15: Combined Fragments + Execution Specs — auch renderer-direkt
        // (analog zu Messages, keine LayoutGraph-Edges). Werden vor den
        // Messages gezeichnet, damit Message-Pfeile visuell über
        // Aktivierungs-Bars / Frames liegen.
        val fragments = model.usages.filterIsInstance<dev.kuml.sysml2.CombinedFragmentUsage>()
        val execSpecs =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.ExecutionSpecificationUsage>()
                .filter { it.lifelineId in visibleIds }
        // Fragment-Header-Bänder: jeder Operand reserviert vertikalen Freiraum
        // über seiner ersten Nachricht (Guard-Sichtbarkeit). Der kumulative
        // Offset wird an ALLE seqNo→Y-Konsumenten durchgereicht (Messages,
        // Execution Specs, Fragment-Frames UND den Create-Kopf-Offset), damit
        // Pfeile, Aktivierungs-Bars und Rahmen synchron bleiben.
        // C3: ref frames, duration constraints and time observations on visible lifelines.
        val interactionUses =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.InteractionUseUsage>()
                .filter { u -> u.lifelineIds.any { it in visibleIds } }
        val durationConstraints =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.DurationConstraintUsage>()
                .filter { it.lifelineId in visibleIds }
        val timeObservations =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.TimeObservationUsage>()
                .filter { it.lifelineId in visibleIds }
        val fragmentTree =
            dev.kuml.io.svg.sysml2
                .SeqFragmentTree(fragments)
        val rows =
            dev.kuml.io.svg.sysml2.SeqRowOffsets
                .of(fragments = fragments, refs = interactionUses, messages = messages)
        val createOffsetById: Map<String, Float> =
            messages
                .asSequence()
                .filter { it.kind == MessageKind.Create && it.targetLifelineId in visibleIds }
                .associate {
                    it.targetLifelineId to
                        (it.seqNo + 1) *
                        dev.kuml.io.svg.sysml2.SYSML2_SEQ_MESSAGE_ROW_HEIGHT +
                        rows.offsetAt(it.seqNo)
                }

        // V3.0.x: Wenn Fragments existieren, ragt der Frame FRAGMENT_PADDING
        // links und rechts über die äußersten Lifelines hinaus. Das Default-
        // Canvas-Padding (16 px) reicht nicht — die rechte Frame-Kante würde
        // geclippt (ALT-Box rechts abgeschnitten). Effektives Padding auf
        // mindestens `FRAGMENT_PADDING + 4` heben, sobald Fragments im Spiel
        // sind. Wirkt sowohl im Lifeline-Shift als auch in der Canvas-Größe.
        // Wave 2F: the extra room for frames and guards is added in x only (the content moves right, the canvas widens),
        // so the top and bottom margins stay at the normal padding instead of growing with the guard text.
        val effectiveOptions = options
        val fragmentLeftExtra: Float =
            if (fragments.isNotEmpty()) {
                val maxFragmentLeftPad = fragments.maxOf { fragmentTree.rootLeftPad(it.id) }
                val leftmostBoxX = layoutResult.nodes.values.minOfOrNull { it.bounds.origin.x } ?: 0f
                // frame left = box left - leftPad; it must stay >= 4 - padding
                maxOf(0f, maxFragmentLeftPad + 4f - options.paddingPx - leftmostBoxX)
            } else {
                0f
            }

        @Suppress("NAME_SHADOWING")
        val layoutResult =
            if (fragmentLeftExtra <= 0f && fragments.isEmpty()) {
                layoutResult
            } else {
                layoutResult.copy(
                    nodes =
                        layoutResult.nodes.mapValues { (_, n) ->
                            n.copy(bounds = n.bounds.copy(origin = n.bounds.origin.copy(x = n.bounds.origin.x + fragmentLeftExtra)))
                        },
                    edges =
                        layoutResult.edges.mapValues { (_, r) ->
                            val dx = fragmentLeftExtra

                            fun p(pt: dev.kuml.layout.Point) = pt.copy(x = pt.x + dx)
                            when (r) {
                                is dev.kuml.layout.EdgeRoute.Direct -> r.copy(source = p(r.source), target = p(r.target))
                                is dev.kuml.layout.EdgeRoute.OrthogonalRounded ->
                                    r.copy(source = p(r.source), target = p(r.target), waypoints = r.waypoints.map(::p))
                                is dev.kuml.layout.EdgeRoute.TreeRounded ->
                                    r.copy(source = p(r.source), target = p(r.target), waypoints = r.waypoints.map(::p))
                                is dev.kuml.layout.EdgeRoute.Bezier ->
                                    r.copy(source = p(r.source), target = p(r.target), controlPoints = r.controlPoints.map(::p))
                            }
                        },
                    // right: a frame reaches 24 px (+ 10 px per nesting level) beyond the last lifeline box
                    canvas =
                        layoutResult.canvas.copy(
                            width =
                                layoutResult.canvas.width + fragmentLeftExtra +
                                    if (fragments.isEmpty()) 0f else 24f + 10f * fragments.maxOf { fragmentTree.heightOfRoot(it.id) },
                        ),
                )
            }

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = effectiveOptions,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "sequence",
        ) { nodesBuilder, edgesBuilder ->
            val padding = effectiveOptions.paddingPx

            // 1. Geshiftete Lifeline-Layouts pre-computen, OHNE noch SVG zu
            //    emittieren. Die Layouts braucht der Fragment-Renderer (für die
            //    Frame-X-Spanne) bereits in Schritt 2; die Lifeline-Köpfe + die
            //    vertikale gestrichelte Zeit-Achse werden aber erst nach den
            //    Fragments gemalt — sonst überpinselt der Fragment-Rahmen die
            //    Lifeline-Verticals innerhalb der alt/opt/loop-Box. V3.0.11
            //    z-order-Fix (gleiche Bug-Familie wie der C4-Groups-Loop-Fix).
            val shiftedLayouts = mutableMapOf<NodeId, dev.kuml.layout.NodeLayout>()
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                if (synthetic.elements.find { it.id == nodeId.value } == null) continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                shiftedLayouts[nodeId] = shifted
            }

            // 2. V3.0.11: Combined Fragments ZUERST in den nodes-Layer rendern,
            //    damit der dashed Frame UNTER den Lifeline-Verticals liegt. Der
            //    Frame hat ohnehin fill="none"; nur das Operator-Tag-Pentagon in
            //    der oberen-linken Ecke ist opak, und das sitzt außerhalb der
            //    Mittellinie der linkesten Lifeline (frame startet bei
            //    minLifelineX - FRAGMENT_PADDING).
            val visibleLifelineLayouts: List<dev.kuml.layout.NodeLayout> =
                visibleLifelines.mapNotNull { shiftedLayouts[NodeId(it.id)] }
            // C3: outer frames first — the frame rect's CSS class paints a white fill, so a child drawn
            // before its parent would be painted over.
            // Wave 2F: how far content in a row reaches below the row line (self loop, ref frame).
            val rowReach = HashMap<Int, Float>()
            for (m in messages) {
                if (m.sourceLifelineId == m.targetLifelineId && m.kind != MessageKind.Found && m.kind != MessageKind.Lost) {
                    rowReach[m.seqNo] = maxOf(rowReach[m.seqNo] ?: 0f, dev.kuml.io.svg.sysml2.SYSML2_SELF_CALL_HEIGHT)
                }
            }
            for (u in interactionUses) {
                rowReach[u.seqNo] = maxOf(rowReach[u.seqNo] ?: 0f, dev.kuml.io.svg.sysml2.SYSML2_REF_HEIGHT / 2f)
            }
            val usagesForCoverage: List<dev.kuml.sysml2.Sysml2Usage> = model.usages
            val seqAxisXOf: (
                String,
            ) -> Float? = { id -> shiftedLayouts[NodeId(id)]?.let { it.bounds.origin.x + it.bounds.size.width / 2f } }
            val selfLabelEnds =
                dev.kuml.io.svg.sysml2
                    .selfLabelEnds(messages = messages, axisXOf = seqAxisXOf) +
                    dev.kuml.io.svg.sysml2.durationLabelEnds(
                        durations = durationConstraints,
                        hasBarOf = { dc ->
                            dev.kuml.io.svg.sysml2
                                .durationHasBar(dc = dc, execSpecs = execSpecs)
                        },
                        axisXOf = seqAxisXOf,
                    )
            val fragmentFrames =
                dev.kuml.io.svg.sysml2
                    .SeqFragmentFrames()
            for (fragment in fragments.sortedBy { fragmentTree.places[it.id]?.depth ?: 0 }) {
                val coveredIds =
                    dev.kuml.io.svg.sysml2
                        .coveredLifelines(fragment = fragment, usages = usagesForCoverage, tree = fragmentTree)
                dev.kuml.io.svg.sysml2.renderCombinedFragment(
                    fragment = fragment,
                    visibleLifelineLayouts = visibleLifelineLayouts,
                    builder = nodesBuilder,
                    rows = rows,
                    tree = fragmentTree,
                    coveredLayouts = coveredIds.mapNotNull { shiftedLayouts[NodeId(it)] },
                    rowReach = rowReach,
                    frames = fragmentFrames,
                    selfLabelEnds = selfLabelEnds,
                )
            }

            // 3. Lifeline-Köpfe + dashed Zeit-Achsen auf die Fragments draufmalen.
            //    Dadurch bleibt die gestrichelte Vertikale jeder Lifeline auch
            //    innerhalb jedes alt/opt/loop-Frames sichtbar.
            //
            //    V3.0.x: Statt über `NodeRendererDispatcher.dispatch` wird
            //    `renderLifelineHead` HIER direkt aufgerufen, damit der
            //    SEQ-spezifische `createOffsetY` durchgereicht werden kann.
            //    Andere Diagrammtypen (BDD/IBD/STM/UC) verwenden weiterhin den
            //    Dispatcher-Pfad; dort gibt es keine Create-Nachrichten und
            //    damit auch keinen Offset.
            val headShowKeyword =
                shiftedLayouts.keys.none { id ->
                    (synthetic.elements.find { it.id == id.value } as? LifelineDefinition)
                        ?.let {
                            dev.kuml.layout.bridge
                                .seqHeadLines(name = it.name)
                                .size > 1
                        } == true
                }
            for ((nodeId, shifted) in shiftedLayouts) {
                val element =
                    synthetic.elements.find { it.id == nodeId.value } as? LifelineDefinition
                        ?: continue
                dev.kuml.io.svg.sysml2.renderLifelineHead(
                    element = element,
                    layout = shifted,
                    theme = theme,
                    builder = nodesBuilder,
                    createOffsetY = createOffsetById[nodeId.value] ?: 0f,
                    showKeyword = headShowKeyword,
                )
            }

            // 3b. PAL Welle D2 (12c): operator tabs, fragment names and guards paint AFTER the lifelines (still in the
            //     nodes layer), so no lifeline axis runs through their opaque backgrounds.
            for (fragment in fragments.sortedBy { fragmentTree.places[it.id]?.depth ?: 0 }) {
                val coveredIds =
                    dev.kuml.io.svg.sysml2
                        .coveredLifelines(fragment = fragment, usages = usagesForCoverage, tree = fragmentTree)
                dev.kuml.io.svg.sysml2.renderCombinedFragment(
                    fragment = fragment,
                    visibleLifelineLayouts = visibleLifelineLayouts,
                    builder = nodesBuilder,
                    rows = rows,
                    tree = fragmentTree,
                    coveredLayouts = coveredIds.mapNotNull { shiftedLayouts[NodeId(it)] },
                    rowReach = rowReach,
                    overlay = true,
                    frames = fragmentFrames,
                )
            }

            // 4. V2.0.15: Execution Specs in den edges-Layer — die Aktivierungs-Bar
            //    liegt nach diesem Reordering ÜBER der Lifeline-Vertikale (gut so:
            //    eine aktive Lifeline soll als Bar erkennbar bleiben) und UNTER
            //    den Message-Pfeilen.
            for (es in execSpecs) {
                val lifelineLayout = shiftedLayouts[NodeId(es.lifelineId)] ?: continue
                dev.kuml.io.svg.sysml2
                    .renderExecutionSpec(
                        execSpec = es,
                        lifelineLayout = lifelineLayout,
                        builder = edgesBuilder,
                        rows = rows,
                    )
            }

            // 4b. C3: ref frames (opaque, drawn above the lifeline axes), duration constraints and
            //     time observations — renderer-direct like messages and execution bars.
            for (use in interactionUses) {
                dev.kuml.io.svg.sysml2.renderInteractionUse(
                    use = use,
                    nodeLayouts = shiftedLayouts,
                    rows = rows,
                    builder = edgesBuilder,
                )
            }
            for (dc in durationConstraints) {
                val lifelineLayout = shiftedLayouts[NodeId(dc.lifelineId)] ?: continue
                val hasBar =
                    dev.kuml.io.svg.sysml2
                        .durationHasBar(dc = dc, execSpecs = execSpecs)
                dev.kuml.io.svg.sysml2.renderDurationConstraint(
                    constraint = dc,
                    lifelineLayout = lifelineLayout,
                    hasActivationBar = hasBar,
                    rows = rows,
                    builder = edgesBuilder,
                )
            }
            for (to in timeObservations) {
                val lifelineLayout = shiftedLayouts[NodeId(to.lifelineId)] ?: continue
                dev.kuml.io.svg.sysml2.renderTimeObservation(
                    observation = to,
                    lifelineLayout = lifelineLayout,
                    rows = rows,
                    builder = edgesBuilder,
                    belowLine =
                        dev.kuml.io.svg.sysml2
                            .timeObservationSharesRow(observation = to, messages = messages),
                    labelLeft =
                        run {
                            val leftmost = shiftedLayouts.values.minOf { it.bounds.origin.x }
                            val cx = lifelineLayout.bounds.origin.x + lifelineLayout.bounds.size.width / 2f
                            // a message in the same row that runs to the left of this lifeline blocks the left side
                            val leftBlocked =
                                messages.any { m ->
                                    m.seqNo == to.seqNo &&
                                        (m.sourceLifelineId == to.lifelineId || m.targetLifelineId == to.lifelineId) &&
                                        m.sourceLifelineId != m.targetLifelineId &&
                                        listOf(m.sourceLifelineId, m.targetLifelineId).filter { it != to.lifelineId }.any { other ->
                                            val o = shiftedLayouts[NodeId(other)]
                                            o != null && o.bounds.origin.x + o.bounds.size.width / 2f < cx
                                        }
                                }
                            lifelineLayout.bounds.origin.x > leftmost + 1f && !leftBlocked
                        },
                )
            }

            // 5. Direkt-Render der Nachrichten — siehe Architektur-Divergenz
            //    oben. Die geshifteten Layouts werden an den Sequence-Renderer
            //    durchgereicht, damit X-/Y-Berechnungen mit dem Padding
            //    konsistent bleiben. Nachrichten kommen ZULETZT, damit
            //    Pfeile visuell über Frames + Aktivierungs-Bars liegen.
            dev.kuml.io.svg.sysml2.renderSysml2SeqMessages(
                messages = messages,
                visibleLifelineIds = visibleIds,
                nodeLayouts = shiftedLayouts,
                builder = edgesBuilder,
                rows = rows,
                execSpecs = execSpecs,
            )

            // 6. Notes + anchor links, placed by Sysml2NotePlacement (see placeSeqNotes).
            for (comment in model.comments) {
                val nodeLayout = layoutResult.nodes[NodeId(comment.id)] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = comment, layout = shifted, theme = theme, builder = nodesBuilder)
            }
            for (link in model.commentLinks) {
                val route = layoutResult.edges[dev.kuml.layout.EdgeId(link.id)] ?: continue
                EdgeRendererDispatcher.dispatch(
                    relationship = link,
                    route = shiftRoute(route = route, dx = padding),
                    theme = theme,
                    builder = edgesBuilder,
                    anchorDot = !isPortTarget(model = model, targetId = link.link.targetId),
                )
            }
        }
    }

    private fun isPortLink(
        model: Sysml2Model,
        element: dev.kuml.core.model.KumlElement,
    ): Boolean = element is dev.kuml.sysml2.Sysml2CommentLink && isPortTarget(model = model, targetId = element.link.targetId)

    /** True if [targetId] names a port usage (by id, qualified name, or a path ending in a port's name). */
    private fun isPortTarget(
        model: Sysml2Model,
        targetId: String,
    ): Boolean {
        val ports = model.usages.filterIsInstance<dev.kuml.sysml2.PortUsage>()
        return ports.any { it.id == targetId || it.qualifiedName == targetId } ||
            (targetId.contains("::") && ports.any { targetId.endsWith("::${it.name}") || targetId == it.name })
    }

    /**
     * The STM route post-processing (pseudostate and endpoint spread) the renderer applies to the shifted routes; shared with
     * the note placement so notes see the drawn routes, and with tests.
     */
    internal fun stmRouteTransform(
        model: Sysml2Model,
        visible: Set<String>,
    ): (Map<String, dev.kuml.layout.EdgeRoute>, Map<String, dev.kuml.layout.Rect>) -> Map<String, dev.kuml.layout.EdgeRoute> =
        { routes, rects ->
            val ends =
                model.usages.filterIsInstance<dev.kuml.sysml2.TransitionUsage>().map {
                    Triple(it.id, it.sourceStateId, it.targetStateId)
                }

            fun ids(kind: dev.kuml.sysml2.StateKind) =
                model.definitions
                    .filterIsInstance<StateDefinition>()
                    .filter { it.id in visible && it.effectiveKind == kind }
                    .mapNotNull { d -> rects[d.id]?.let { d.id to it } }
                    .toMap()
            val pseudoSpread =
                dev.kuml.io.svg.sysml2.edge.StmPseudostateEndpoints.spread(
                    routes = routes,
                    ends = ends,
                    circles = ids(dev.kuml.sysml2.StateKind.Junction),
                    diamonds = ids(dev.kuml.sysml2.StateKind.Choice),
                )
            val pseudoIds =
                model.definitions
                    .filterIsInstance<StateDefinition>()
                    .filter { it.id in visible && it.isPseudo }
                    .map { it.id }
                    .toSet()
            dev.kuml.io.svg.sysml2.edge.StmEndpointSpread.spread(
                routes = pseudoSpread,
                ends = ends,
                boxes = rects.filterKeys { it !in pseudoIds },
            )
        }

    /**
     * State machines: emergency brake for ring and strip candidates (PAL wave 2D-b, Nacharbeit 26: 1.25 became 2.0). It is
     * not a placement rule: the note columns beside the content are exempt, and the effective budget never drops below
     * `content + 2 * (24 + maxNoteWidth)`, the worst case of two full columns.
     */
    internal const val STM_NOTE_WIDTH_FACTOR: Float = 2.0f

    /** PAL wave K: the attach point of a note anchor line on a transition keeps this distance from every transition label. */
    internal const val STM_ANCHOR_LABEL_CLEARANCE: Float = 20f

    /** State machines: clearance in px between a note and edges, states and other notes (Nacharbeit 25). */
    internal const val STM_NOTE_EDGE_CLEARANCE: Float = 16f

    /**
     * Nacharbeit 133 (REQ, PKG): the label rectangles [renderSysml2Synthetic] draws on their own line, planned on the
     * layout [layout] without notes and returned in layout coordinates (no padding), so the note placer avoids the label as
     * drawn instead of an estimate at the polyline midpoint. Empty without notes: note-free diagrams are not touched.
     * The final label may still move because the notes and their anchor lines are obstacles of the drawn run.
     */
    internal fun onLineLabelPlan(
        model: Sysml2Model,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter,
        suppressLabelEdgeIds: Set<String> = emptySet(),
        labelFrameStrips: Boolean,
        reqLabelPolicy: Boolean,
    ): Map<String, dev.kuml.layout.bridge.label.PlacedLabel> {
        if (sysml2NoteElements(model).isEmpty()) return emptyMap()
        val routes = sysml2ShiftedRoutes(layoutResult = layout, padding = 0f, routeTransform = null)
        val pending = ArrayList<Sysml2EdgeRenderer.PendingEdgeLabel>()
        for (edgeId in layout.edges.keys) {
            if (edgeId.value in suppressLabelEdgeIds) continue
            val meta = adapter.metadataFor(edgeId.value) ?: continue
            Sysml2EdgeRenderer.pendingLabelOf(id = edgeId.value, metadata = meta)?.let { pending += it }
        }
        if (pending.isEmpty()) return emptyMap()
        val nodeRects = layout.nodes.values.map { it.bounds }
        val hardObstacles = if (labelFrameStrips) layout.groups.values.flatMap { frameStrips(it.bounds) } else emptyList()
        val rects =
            Sysml2EdgeRenderer.planLabelsOnLine(
                pending = pending,
                allRoutes = routes,
                obstacles = nodeRects,
                hardObstacles = hardObstacles,
                preferSourceEnd = reqLabelPolicy,
            )
        return rects.mapValues { (_, r) ->
            dev.kuml.layout.bridge.label
                .PlacedLabel(rect = r, onLine = true)
        }
    }

    /**
     * PAL Welle O and R: moves the jog of transitions whose label has no free position (see [dev.kuml.layout.bridge.label.StmJogSlide])
     * and, when that is not enough, a long segment sideways (see [dev.kuml.layout.bridge.label.StmLateralSlide]).
     * Plans the labels on the drawn routes; for every unresolved label (at most `StmJogSlide.MAX_EDGES`, sorted by id) it tries the
     * two fixed jog positions in order, then the lateral shifts in order, and takes the first one that passes the geometry gate, leaves every other route unchanged
     * after the route transform, gives this label a clean position, and makes no other label worse. The slide is applied to the raw
     * layout route (same delta, the padding is a pure translation), so the label plan, the note placement, W013 and the drawing all
     * see the same route; no second layout run is needed. Returns [layout] itself (`===`) when nothing is taken, so diagrams
     * without trouble stay byte-identical. The note-free plan decides: a label that only fails because of a note is not slid.
     */
    internal fun stmJogSlideLayout(
        model: Sysml2Model,
        visible: Set<String>,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter,
        padding: Float,
        obstacles: (LayoutResult, Float) -> List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode>,
        routeTransform: (
            (Map<String, dev.kuml.layout.EdgeRoute>, Map<String, dev.kuml.layout.Rect>) -> Map<String, dev.kuml.layout.EdgeRoute>
        )?,
        maxWidthPx: Float,
    ): LayoutResult {
        val edgeIds = layout.edges.keys.map { it.value }
        val obstacleList = obstacles(layout, padding)
        val nodes =
            obstacleList
                .filter { it.kind == dev.kuml.io.svg.sysml2.edge.StmObstacleKind.Simple }
                .associate { it.id to it.rect }
        val frames =
            obstacleList
                .filter { it.kind == dev.kuml.io.svg.sysml2.edge.StmObstacleKind.Composite }
                .map { it.rect }
        val ends =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.TransitionUsage>()
                .filter { it.id in edgeIds }
                .associate { it.id to (it.sourceStateId to it.targetStateId) }

        fun planOf(routes: Map<String, dev.kuml.layout.EdgeRoute>): dev.kuml.layout.bridge.label.Sysml2LabelPlanResult? {
            var plan: dev.kuml.layout.bridge.label.Sysml2LabelPlanResult? = null
            planStmBlocks(
                routes = routes,
                layoutEdgeIds = edgeIds,
                obstacles = obstacleList,
                adapter = adapter,
                maxWidthPx = maxWidthPx,
                onFinalPlan = { plan = it },
            )
            return plan
        }

        fun cleanIds(p: dev.kuml.layout.bridge.label.Sysml2LabelPlanResult): Set<String> = p.labels.filter { it.value.clean }.keys

        fun sameRoute(
            a: dev.kuml.layout.EdgeRoute?,
            b: dev.kuml.layout.EdgeRoute,
        ): Boolean {
            if (a == null || a::class != b::class) return false
            val pa =
                dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                    .stmPolylineOf(a)
            val pb =
                dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan
                    .stmPolylineOf(b)
            return pa.size == pb.size &&
                pa.indices.all {
                    kotlin.math.abs(pa[it].x - pb[it].x) <= STM_SLIDE_MATCH_EPS &&
                        kotlin.math.abs(pa[it].y - pb[it].y) <= STM_SLIDE_MATCH_EPS
                }
        }
        var current = sysml2ShiftedRoutes(layoutResult = layout, padding = padding, routeTransform = routeTransform)
        var currentPlan = planOf(current) ?: return layout
        if (currentPlan.unresolved.isEmpty()) return layout
        var work = layout

        // Takes one candidate when the label plan accepts it; [moveRaw] transfers the same move to the raw layout route.
        fun tryTake(
            id: String,
            candidate: dev.kuml.layout.EdgeRoute,
            moveRaw: (dev.kuml.layout.EdgeRoute) -> dev.kuml.layout.EdgeRoute?,
        ): Boolean {
            val edgeId = dev.kuml.layout.EdgeId(id)
            val raw = work.edges[edgeId] ?: return false
            val moved = moveRaw(raw) ?: return false
            val trial = work.copy(edges = work.edges.toMutableMap().also { it[edgeId] = moved })
            val trialRoutes = sysml2ShiftedRoutes(layoutResult = trial, padding = padding, routeTransform = routeTransform)
            // The route transform (endpoint spread) must land exactly on the candidate and must not touch any other route.
            if (!sameRoute(trialRoutes[id], candidate)) return false
            if (trialRoutes.filterKeys { it != id } != current.filterKeys { it != id }) return false
            val trialPlan = planOf(trialRoutes) ?: return false
            if (id in trialPlan.unresolved || trialPlan.labels[id]?.clean != true) return false
            if (!(currentPlan.unresolved.toSet() - id).containsAll(trialPlan.unresolved)) return false
            if (!cleanIds(trialPlan).containsAll(cleanIds(currentPlan) + id)) return false
            work = trial
            current = trialRoutes
            currentPlan = trialPlan
            return true
        }

        // Tries the jog positions (Welle O), then the lateral shifts (Welle R) of one unresolved label; true when one was taken.
        fun slideOne(id: String): Boolean {
            val route = current[id] ?: return false
            for (candidate in dev.kuml.layout.bridge.label.StmJogSlide
                .candidates(route)) {
                if (!dev.kuml.layout.bridge.label.StmJogSlide
                        .acceptsGeometry(id = id, candidate = candidate, routes = current, ends = ends, nodes = nodes, frames = frames)
                ) {
                    continue
                }
                val delta =
                    dev.kuml.layout.bridge.label.StmJogSlide
                        .delta(current = route, candidate = candidate) ?: continue
                if (tryTake(id, candidate) { raw ->
                        dev.kuml.layout.bridge.label.StmJogSlide
                            .shiftRaw(raw = raw, delta = delta)
                    }
                ) {
                    return true
                }
            }
            for (candidate in dev.kuml.layout.bridge.label.StmLateralSlide
                .candidates(route)) {
                if (!dev.kuml.layout.bridge.label.StmLateralSlide
                        .acceptsGeometry(id = id, candidate = candidate, routes = current, ends = ends, nodes = nodes, frames = frames)
                ) {
                    continue
                }
                val slide =
                    dev.kuml.layout.bridge.label.StmLateralSlide
                        .delta(current = route, candidate = candidate) ?: continue
                if (tryTake(id, candidate) { raw ->
                        dev.kuml.layout.bridge.label.StmLateralSlide
                            .shiftRaw(raw = raw, slide = slide)
                    }
                ) {
                    return true
                }
            }
            return false
        }

        // Labels block each other: a label that stays unresolved while its neighbour is still unresolved gets another try once the
        // neighbour has moved. The passes stop as soon as one changes nothing; the edge budget counts over all passes.
        val tried = HashSet<String>()
        var changed = true
        var pass = 0
        while (changed && pass < STM_SLIDE_MAX_PASSES) {
            changed = false
            pass++
            for (id in currentPlan.unresolved.sorted()) {
                if (id !in tried && tried.size >= dev.kuml.layout.bridge.label.StmJogSlide.MAX_EDGES) continue
                tried += id
                if (id in currentPlan.unresolved && slideOne(id)) changed = true
            }
        }
        return work
    }

    /** PAL Welle O: tolerance (px) when the route transform's result is compared with the slid candidate. */
    private const val STM_SLIDE_MATCH_EPS: Float = 0.01f

    /** PAL Welle O: most passes over the unresolved labels (a slide can free the neighbour that blocked another label). */
    private const val STM_SLIDE_MAX_PASSES: Int = 3

    /**
     * Nacharbeit 133 (STM): the wrapped label blocks as [renderSysml2Synthetic] plans them on the layout [layout] without
     * notes, as rectangles in layout coordinates. Runs with the real [padding] (the plan has an absolute top frame) and
     * subtracts it again. Empty without notes.
     */
    internal fun stmLabelPlan(
        model: Sysml2Model,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter,
        padding: Float,
        obstacles: (LayoutResult, Float) -> List<dev.kuml.io.svg.sysml2.edge.StmObstacleNode>,
        routeTransform: (
            (Map<String, dev.kuml.layout.EdgeRoute>, Map<String, dev.kuml.layout.Rect>) -> Map<String, dev.kuml.layout.EdgeRoute>
        )?,
        maxWidthPx: Float,
    ): Map<String, dev.kuml.layout.bridge.label.PlacedLabel> {
        if (sysml2NoteElements(model).isEmpty()) return emptyMap()
        val routes = sysml2ShiftedRoutes(layoutResult = layout, padding = padding, routeTransform = routeTransform)
        // PAL Welle X1: no edge-gap gate here. The notes are placed against the original label plan; a plan gated here moved the
        // notes and left a transition label of the final drawing without a free spot (Doc 55).
        val blocks =
            planStmBlocks(
                routes = routes,
                layoutEdgeIds = layout.edges.keys.map { it.value },
                obstacles = obstacles(layout, padding),
                adapter = adapter,
                maxWidthPx = maxWidthPx,
            )
        return blocks.mapValues { (_, b) ->
            dev.kuml.layout.bridge.label.PlacedLabel(
                rect =
                    dev.kuml.layout.Rect(
                        origin = dev.kuml.layout.Point(x = b.cx - b.w / 2f - padding, y = b.cy - b.h / 2f - padding),
                        size = dev.kuml.layout.Size(width = b.w, height = b.h),
                    ),
                onLine = false,
            )
        }
    }

    /**
     * Places the notes of [diagram] after the layout (see [Sysml2NotePlacement]); the result carries the notes as
     * nodes and their anchor lines as edges, so every following render step treats them like any other element.
     * Label rectangles of [adapter]'s edges are estimated and avoided.
     */
    internal fun placeSysml2Notes(
        model: Sysml2Model,
        diagram: dev.kuml.sysml2.Sysml2Diagram,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter? = null,
        extras: Map<String, AnchorGeometry> = emptyMap(),
        localPorts: Boolean = false,
        configure: (ObstacleIndex) -> Unit = {},
        placedLabels: Map<String, dev.kuml.layout.bridge.label.PlacedLabel> = emptyMap(),
        stmLabelMaxWidthPx: Float = dev.kuml.io.svg.sysml2.edge.StmLabelPlacer.DEFAULT_MAX_WIDTH_PX,
        noteMaxWidth: Float? = null,
        noteWidthFactor: Float? = null,
        strictNotes: dev.kuml.layout.bridge.note.StrictNotePolicy? = null,
    ): LayoutResult =
        placeSysml2NotesResult(
            model = model,
            diagram = diagram,
            layout = layout,
            adapter = adapter,
            extras = extras,
            localPorts = localPorts,
            configure = configure,
            placedLabels = placedLabels,
            stmLabelMaxWidthPx = stmLabelMaxWidthPx,
            noteMaxWidth = noteMaxWidth,
            noteWidthFactor = noteWidthFactor,
            strictNotes = strictNotes,
        ).layout

    /**
     * The placer configuration of a note run. [strictNotes] switches on the strict rules (clearance, strip fallback,
     * lanes); the legacy [noteWidthFactor] stands for the state-machine defaults of that policy. Without either, the
     * legacy soft cost model of every other diagram type applies, unchanged.
     */
    private fun noteConfig(
        localPorts: Boolean,
        noteWidthFactor: Float?,
        strictNotes: dev.kuml.layout.bridge.note.StrictNotePolicy?,
    ): NotePlacementConfig {
        val base = NotePlacementConfig(localPorts = localPorts)
        val policy =
            strictNotes
                ?: noteWidthFactor?.let {
                    dev.kuml.layout.bridge.note
                        .StrictNotePolicy(widthFactor = it)
                }
                ?: return base
        return policy.toConfig(base)
    }

    /**
     * The strict note rules of an activity diagram (Nacharbeit 29): the state-machine defaults plus the swimlanes of
     * [layout] (final coordinates), hard clearance to labels and titles, and notes placed in the order of their anchors' height.
     */
    internal fun actStrictNotePolicy(
        model: Sysml2Model,
        layout: LayoutResult,
    ): dev.kuml.layout.bridge.note.StrictNotePolicy {
        val partitionIds =
            model.definitions
                .filterIsInstance<ActivityPartitionDefinition>()
                .map { it.id }
                .toSet()
        val lanes =
            layout.groups
                .filterKeys { it.value in partitionIds }
                .map { (id, g) ->
                    dev.kuml.layout.bridge.note
                        .LaneRect(id = id.value, rect = g.bounds)
                }
        return dev.kuml.layout.bridge.note.StrictNotePolicy(
            lanes = lanes,
            hardLabelsAndTitles = true,
            sortByAnchorY = true,
        )
    }

    /**
     * The strict note rules of the structural SysML 2 diagrams (Nacharbeit 38: BDD, IBD, use case): the state-machine
     * defaults plus hard clearance to labels and titles, the flow-axis preference of [direction] and, where the diagram
     * has them, the frames in [layout] whose group id starts with one of [laneGroupPrefixes] as lanes (a note lies fully
     * inside or fully outside a frame).
     */
    internal fun structuralStrictNotePolicy(
        direction: dev.kuml.core.model.layout.LayoutFlow?,
        layout: LayoutResult? = null,
        laneGroupPrefixes: List<String> = emptyList(),
        flow: dev.kuml.layout.bridge.note.FlowAxis? = null,
    ): dev.kuml.layout.bridge.note.StrictNotePolicy {
        val flowAxis =
            flow ?: when (direction) {
                null -> dev.kuml.layout.bridge.note.FlowAxis.VERTICAL
                dev.kuml.core.model.layout.LayoutFlow.Right,
                dev.kuml.core.model.layout.LayoutFlow.Left,
                -> dev.kuml.layout.bridge.note.FlowAxis.HORIZONTAL
                else -> dev.kuml.layout.bridge.note.FlowAxis.VERTICAL
            }
        val lanes =
            layout
                ?.groups
                .orEmpty()
                .filterKeys { id -> laneGroupPrefixes.any { id.value.startsWith(it) } }
                .map { (id, g) ->
                    dev.kuml.layout.bridge.note
                        .LaneRect(id = id.value, rect = g.bounds)
                }
        return dev.kuml.layout.bridge.note.StrictNotePolicy(
            lanes = lanes,
            hardLabelsAndTitles = true,
            sortByAnchorY = false,
            flow = flowAxis,
            anchorNearPenalty = STRUCTURAL_NEAR_PENALTY,
            hardAnchorLines = true,
        )
    }

    private const val STRUCTURAL_NEAR_PENALTY: Float = 300f

    /**
     * Adds the estimated pin-label zones of an activity diagram to the note obstacles (Nacharbeit 29). The pin labels are
     * planned after the notes, so the notes cannot see their final place; the zone covers the label on the pin's outward
     * side and the neighbouring positions it may be moved to (the pin's height or width in both directions), plus 4 px.
     * It is an estimate: the drawn label can still land elsewhere.
     */
    internal fun actNoteObstacles(
        model: Sysml2Model,
        layout: LayoutResult,
    ): (ObstacleIndex) -> Unit =
        { index ->
            val margin = 4f
            for (def in model.definitions.filterIsInstance<ActionDefinition>()) {
                val bounds = layout.nodes[NodeId(def.id)]?.bounds ?: continue
                for (spec in dev.kuml.io.svg.sysml2
                    .actionPinLabelSpecs(def = def, bounds = bounds, dockedPins = emptySet())) {
                    val label =
                        dev.kuml.layout.bridge.label.Sysml2LabelSizing
                            .sizeOf(
                                dev.kuml.layout.bridge.label.Sysml2LabelSizing
                                    .wrapPortLabel(text = spec.text),
                            )
                    val pin = spec.pinRect
                    val w = label.width + 2f * margin
                    val h = label.height + 2f * margin
                    val cx = pin.origin.x + pin.size.width / 2f
                    val cy = pin.origin.y + pin.size.height / 2f
                    val zone =
                        when (spec.side) {
                            dev.kuml.layout.bridge.label.LabelSide.WEST ->
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = pin.origin.x - w, y = cy - h),
                                    size = dev.kuml.layout.Size(width = w, height = 2f * h),
                                )
                            dev.kuml.layout.bridge.label.LabelSide.EAST ->
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = pin.origin.x + pin.size.width, y = cy - h),
                                    size = dev.kuml.layout.Size(width = w, height = 2f * h),
                                )
                            dev.kuml.layout.bridge.label.LabelSide.NORTH ->
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = cx - w, y = pin.origin.y - h),
                                    size = dev.kuml.layout.Size(width = 2f * w, height = h),
                                )
                            else ->
                                dev.kuml.layout.Rect(
                                    origin = dev.kuml.layout.Point(x = cx - w, y = pin.origin.y + pin.size.height),
                                    size = dev.kuml.layout.Size(width = 2f * w, height = h),
                                )
                        }
                    index.addRect(kind = ObstacleKind.PORT_LABEL, r = zone, ownerId = def.id)
                }
            }
        }

    /** Like [placeSysml2Notes], but keeps the shift the layout got so positions planned beforehand can follow it. */
    internal fun placeSysml2NotesResult(
        model: Sysml2Model,
        diagram: dev.kuml.sysml2.Sysml2Diagram,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter? = null,
        extras: Map<String, AnchorGeometry> = emptyMap(),
        localPorts: Boolean = false,
        configure: (ObstacleIndex) -> Unit = {},
        placedLabels: Map<String, dev.kuml.layout.bridge.label.PlacedLabel> = emptyMap(),
        stmLabelMaxWidthPx: Float = dev.kuml.io.svg.sysml2.edge.StmLabelPlacer.DEFAULT_MAX_WIDTH_PX,
        noteMaxWidth: Float? = null,
        noteWidthFactor: Float? = null,
        measure: dev.kuml.layout.bridge.note.NoteMeasure? = null,
        strictNotes: dev.kuml.layout.bridge.note.StrictNotePolicy? = null,
    ): dev.kuml.layout.bridge.note.NotePlacementResult =
        Sysml2NotePlacement
            .place(
                model = model,
                diagram = diagram,
                layout = layout,
                extras = extras,
                edgeLabels = { id ->
                    val md = adapter?.metadataFor(id)
                    if (md == null) {
                        emptyList()
                    } else if (md.labelParts.isNotEmpty()) {
                        sysml2EdgeLabelLines(parts = md.labelParts, maxWidthPx = stmLabelMaxWidthPx)
                    } else {
                        listOfNotNull(md.label?.takeIf { it.isNotEmpty() }, md.endLabel?.takeIf { it.isNotEmpty() })
                    }
                },
                configure = configure,
                config = noteConfig(localPorts = localPorts, noteWidthFactor = noteWidthFactor, strictNotes = strictNotes),
                placedLabels = placedLabels.mapValues { it.value.rect },
                measure =
                    measure
                        ?: if (noteMaxWidth == null) {
                            dev.kuml.layout.bridge.note.DefaultNoteMeasure
                        } else {
                            dev.kuml.layout.bridge.note
                                .WidthLimitedNoteMeasure(noteMaxWidth)
                        },
            )

    /** PAL Welle B: minimum distance of an IBD connector label block to a bend of its line (px). */
    internal const val IBD_LABEL_KNICK_CLEARANCE_PX: Float = 6f

    /**
     * Plans the edge labels of an IBD / BDD [layout] (PAL wave 2B-c): sizes come from the lines the renderer will draw,
     * the placement from [dev.kuml.layout.bridge.label.Sysml2EdgeLabelPlan]. Layout coordinates, before notes.
     */
    internal fun planSysml2EdgeLabels(
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter,
        configure: (ObstacleIndex) -> Unit = {},
        portLabels: List<dev.kuml.layout.bridge.label.PortLabelSpec> = emptyList(),
        titleRects: List<dev.kuml.layout.Rect> = emptyList(),
        keepInsideFrames: Boolean = false,
        costs: dev.kuml.layout.bridge.label.LabelCostModel =
            dev.kuml.layout.bridge.label
                .LabelCostModel(lineClearance = 2f),
        edgeGapGate: Boolean = false,
    ): Map<String, dev.kuml.layout.bridge.label.PlacedLabel> {
        val sizes = LinkedHashMap<String, dev.kuml.layout.Size>()
        for (edgeId in layout.edges.keys) {
            val md = adapter.metadataFor(edgeId.value) ?: continue
            val lines = Sysml2EdgeRenderer.drawnLabelLines(md)
            if (lines.isEmpty()) continue
            sizes[edgeId.value] =
                dev.kuml.layout.bridge.label.Sysml2LabelSizing
                    .sizeOf(lines.map { it.text })
        }
        if (edgeGapGate) {
            // PAL Welle X1: block definition diagrams keep their labels 6 to 16 px from the own edge where that costs nothing else.
            return dev.kuml.layout.bridge.label.Sysml2EdgeLabelPlan
                .computeGated(layout = layout, labelSizes = sizes, configure = configure, keepInsideFrames = keepInsideFrames)
        }
        return dev.kuml.layout.bridge.label.Sysml2EdgeLabelPlan
            .compute(
                layout = layout,
                labelSizes = sizes,
                configure = configure,
                portLabels = portLabels,
                titleRects = titleRects,
                keepInsideFrames = keepInsideFrames,
                costs = costs,
            )
    }

    /** The lines an edge label is drawn in: wrapped by the state-machine rule at [maxWidthPx], nothing is cut. */
    private fun sysml2EdgeLabelLines(
        parts: List<dev.kuml.sysml2.edge.EdgeLabelPart>,
        maxWidthPx: Float,
    ): List<String> =
        dev.kuml.io.svg.sysml2.edge.StmLabelPlacer
            .wrap(parts = parts, maxWidthPx = maxWidthPx)
            .map { it.text }

    /**
     * Sequence diagrams are laid out without edges (messages are drawn by the renderer). Nacharbeit 39: the notes are
     * placed by [SeqNotePlacer] against the scene the draw functions really produce (activation bars, fragment frames,
     * tags, guards, operand separators, `ref` frames, message paths and labels, stems); a note keeps 16 px from all of
     * them and from other notes. A participant is anchored on its stem, a message by a corridor below its line.
     */
    internal fun placeSeqNotes(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layout: LayoutResult,
    ): LayoutResult = placeSeqNotesResult(model = model, diagram = diagram, layout = layout).layout

    /** Like [placeSeqNotes] with the placement report (degraded notes, crossings, undrawn notes = `KUML-NOTE-W002`). */
    internal fun placeSeqNotesResult(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layout: LayoutResult,
        measure: dev.kuml.layout.bridge.note.NoteMeasure = dev.kuml.layout.bridge.note.DefaultNoteMeasure,
    ): dev.kuml.layout.bridge.note.NotePlacementResult =
        Sysml2NotePlacement.withUndrawn(
            model = model,
            diagram = diagram,
            placed = placeSeqNotesUnchecked(model = model, diagram = diagram, layout = layout, measure = measure),
        )

    private fun placeSeqNotesUnchecked(
        model: Sysml2Model,
        diagram: SeqDiagram,
        layout: LayoutResult,
        measure: dev.kuml.layout.bridge.note.NoteMeasure,
    ): dev.kuml.layout.bridge.note.NotePlacementResult {
        val empty =
            dev.kuml.layout.bridge.note
                .NotePlacementResult(layout = layout, unresolved = emptyList(), truncated = emptyList())
        if (model.comments.isEmpty() || layout.nodes.isEmpty()) return empty
        val scene = SeqNoteScenes.sysml2(model = model, diagram = diagram, layout = layout)
        val taken =
            layout.nodes.keys
                .map { it.value }
                .toSet()
        val visible =
            model.notesVisibleIn(
                diagram = diagram,
                isAnchorVisible = { it in scene.stems || it in scene.messages },
            )
        val inputs =
            visible.comments
                .filter { it.id !in taken }
                .map { c ->
                    dev.kuml.layout.bridge.note.NotePlacementInput(
                        noteId = c.id,
                        body = c.note.body,
                        kind = c.note.kind,
                        placement = c.note.placement,
                        pin = c.note.pin,
                        anchors =
                            model.commentLinks
                                .filter { it.link.noteId == c.id }
                                .map {
                                    dev.kuml.layout.bridge.note
                                        .NoteAnchorRef(linkId = it.id, targetId = it.link.targetId)
                                },
                    )
                }
        if (inputs.isEmpty()) return empty
        val placed =
            dev.kuml.layout.bridge.note.SeqNotePlacer
                .place(layout = layout, notes = inputs, scene = scene, measure = measure)
        if (placed.findings.isEmpty()) return placed
        // Nacharbeit 102: the placer evaluates the placement hint itself; its misses become KUML-NOTE-W004 (and W008 for a pin).
        val lines = model.comments.associate { it.id to it.note.sourceLine }
        val hintMisses = placed.hintNotHonoured.map { it.copy(sourceLine = lines[it.noteId]) }
        val pinFindings = placed.pinFindings.map { it.copy(sourceLine = lines[it.noteId]) }
        dev.kuml.layout.bridge.note.NotePlacementMissCollector
            .report(hintMisses + pinFindings)
        return placed.copy(hintNotHonoured = hintMisses, pinFindings = pinFindings)
    }

    /**
     * Rendert ein SysML-2 PAR-Diagramm als SVG (V2.0.12) — die schließende
     * achte Welle der SysML-2-Diagramm-Typ-Serie.
     *
     * Wickelt das PAR in ein synthetisches [KumlDiagram] mit den sichtbaren
     * [ConstraintDefinition]s und [PartDefinition]s als `elements`. Der
     * [NodeRendererDispatcher] hat seit V2.0.12 einen Branch in
     * [dev.kuml.io.svg.sysml2.renderSysml2Definition], der
     * [ConstraintDefinition] als dreikompartimentige `«constraint»`-Box mit
     * Expression-Body und Parameter-Pin-Liste rendert; PartDefinitions
     * behalten ihren BDD-Renderpfad.
     *
     * **Edge-Styling**: der V2.0.12-MVP rendert Bindings als dieselbe einfache
     * solide Linie. Die synthetische `KumlDiagram`-Hülle enthält keine
     * `UmlRelationship`-Elemente für [dev.kuml.sysml2.BindingConnectorUsage],
     * deshalb fällt der [EdgeRendererDispatcher] auf den Plain-Edge-Pfad
     * zurück — das ist gut genug für die V2.0.12-Wave. Parameter-Pin-Endpunkt-
     * Anchoring (Bindings docken direkt am Pin statt am Box-Mittelpunkt an)
     * ist V2.x-Polish (siehe [[kUML V2.0]]-Roadmap).
     */
    public fun toSvg(
        model: Sysml2Model,
        diagram: ParDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val visible = diagram.elementIds.toSet()
        val elements =
            model.definitions
                .filter { it.id in visible }
                .filter { it is ConstraintDefinition || it is PartDefinition }
        val synthetic =
            KumlDiagram(
                name = diagram.name,
                type = DiagramType.CLASS,
                elements = elements + sysml2NoteElements(model),
            )
        val adapter = ParEdgeAdapter(model = model, diagram = diagram)
        // C4: nested constraint boxes and the bindings inside one composite are placed here (idempotent).
        val enriched = Sysml2LayoutBridge.parEnrich(model = model, diagram = diagram, layoutResult = layoutResult)
        val plan = planParLabels(model = model, diagram = diagram, layout = enriched, adapter = adapter)
        // PAL 2C-b3: binding labels are planned first; the notes then avoid the rectangles the labels are really drawn at.
        val notedLayout =
            placeSysml2NotesResult(
                model = model,
                diagram = diagram,
                layout = enriched,
                adapter = adapter,
                configure = parObstacles(model = model, diagram = diagram, layout = enriched),
                placedLabels = plan.labels,
            ).layout
        // Second pass: with the notes in place, the labels move away from them (and from their anchor lines).
        val finalPlan =
            if (model.comments.isEmpty()) plan else planParLabels(model = model, diagram = diagram, layout = notedLayout, adapter = adapter)
        return renderSysml2Synthetic(
            synthetic = synthetic,
            rawLayoutResult = notedLayout,
            plannedEdgeLabels = finalPlan.labels,
            theme = theme,
            options = options,
            sysml2EdgeAdapter = adapter,
            sysml2Context =
                dev.kuml.io.svg.sysml2
                    .Sysml2NodeContext(model = model),
            edgeBackdropFill = theme.colors.background.toHex(),
            typeLabel = "parametric",
        )
    }

    /**
     * The binding-label plan of a parametric diagram (PAL wave 2C-b3), without rendering: placed rectangles plus the
     * `clean` flag per label. The CLI and the desktop use it to report `KUML-LAYOUT-W005` for labels without a free spot.
     * [layoutResult] is the raw engine result; the nested constraint boxes are added here (idempotent).
     */
    public fun parLabelPlan(
        model: Sysml2Model,
        diagram: ParDiagram,
        layoutResult: LayoutResult,
    ): dev.kuml.layout.bridge.label.Sysml2LabelPlanResult {
        val adapter = ParEdgeAdapter(model = model, diagram = diagram)
        val enriched = Sysml2LayoutBridge.parEnrich(model = model, diagram = diagram, layoutResult = layoutResult)
        val plan = planParLabels(model = model, diagram = diagram, layout = enriched, adapter = adapter)
        if (model.comments.isEmpty()) return plan
        val noted =
            placeSysml2NotesResult(
                model = model,
                diagram = diagram,
                layout = enriched,
                adapter = adapter,
                configure = parObstacles(model = model, diagram = diagram, layout = enriched),
                placedLabels = plan.labels,
            ).layout
        return planParLabels(model = model, diagram = diagram, layout = noted, adapter = adapter)
    }

    private fun parObstacles(
        model: Sysml2Model,
        diagram: ParDiagram,
        layout: LayoutResult,
    ): (ObstacleIndex) -> Unit =
        { o ->
            for (r in Sysml2LayoutBridge.parPinRects(model = model, diagram = diagram, layout = layout)) {
                o.addRect(kind = dev.kuml.layout.bridge.note.ObstacleKind.PORT, r = r)
            }
        }

    private fun planParLabels(
        model: Sysml2Model,
        diagram: ParDiagram,
        layout: LayoutResult,
        adapter: Sysml2EdgeAdapter,
    ): dev.kuml.layout.bridge.label.Sysml2LabelPlanResult {
        val sizes = LinkedHashMap<String, dev.kuml.layout.Size>()
        for (edgeId in layout.edges.keys) {
            val md = adapter.metadataFor(edgeId.value) ?: continue
            val lines = Sysml2EdgeRenderer.drawnLabelLines(md)
            if (lines.isEmpty()) continue
            sizes[edgeId.value] =
                dev.kuml.layout.bridge.label.Sysml2LabelSizing
                    .sizeOf(lines.map { it.text })
        }
        return dev.kuml.layout.bridge.label.Sysml2DiagramLabelPlan.planParLabels(
            layout = layout,
            edgeLabelSizes = sizes,
            pinRects = Sysml2LayoutBridge.parPinRects(model = model, diagram = diagram, layout = layout),
            textRects = Sysml2LayoutBridge.parTextRects(model = model, diagram = diagram, layout = layout),
        )
    }

    /**
     * Rendert ein Blueprint / Journey-Map-Diagramm als SVG-String (V3.1.24).
     *
     * Blueprint-Diagramme durchlaufen **keine** ELK-Pipeline — das Layout ist
     * deterministisch tabellarisch (Phasen = Spalten, Layer = Zeilen). Der
     * interne Renderer [dev.kuml.io.svg.blueprint.renderBlueprintJourney] baut
     * den SVG-String direkt aus dem [BlueprintModel] und dem [BlueprintDiagram].
     *
     * @param model das Blueprint-Modell mit Phasen, Steps, Touchpoints, Connections
     * @param diagram das konkrete Diagramm-View (JourneyDiagram oder BlueprintDiagramFull)
     * @return wohlgeformter SVG-String
     */
    public fun toSvg(
        model: BlueprintModel,
        diagram: BlueprintDiagram,
        theme: KumlTheme = PlainTheme(),
    ): String = renderBlueprintJourney(model = model, diagram = diagram, theme = theme)

    /**
     * Rendert ein ERM-Diagramm (V3.4.2) als SVG.
     *
     * ERM entities are laid out via ELK (structurally identical to UML class
     * boxes — see [dev.kuml.layout.bridge.erm.ErmLayoutBridge]'s KDoc), so
     * this overload takes an already-computed [LayoutResult] just like the
     * SysML-2 / BPMN overloads, rather than doing geometry-driven layout like
     * the Blueprint overload above.
     *
     * [notation] defaults to `diagram.notation` but callers (the CLI's
     * `--notation` flag) may override it. [ErmNotation.MARTIN] (crow's-foot),
     * [ErmNotation.BACHMAN] (arrow + circle), [ErmNotation.CHEN]
     * (entity/attribute/relationship as separate box/oval/diamond shapes),
     * and [ErmNotation.IDEF1X] (rounded dependent-entity corners, identifying/
     * non-identifying line styles, and category discriminator circles) are
     * all implemented as of V3.4.5.
     *
     * Note that [ErmNotation.CHEN] and [ErmNotation.IDEF1X] do **not** go
     * through the shared [renderErm] body used by Martin/Bachman — Chen's
     * [LayoutResult] comes from a structurally different graph
     * (`ErmChenLayoutBridge`'s expanded attribute/relationship nodes) and
     * IDEF1X's comes from `ErmIdef1xLayoutBridge` (real entity/view/
     * relationship ids plus synthetic category-circle nodes) — so each has
     * its own render body, [renderErmChen] and [renderErmIdef1x]
     * respectively.
     */
    public fun toSvg(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
        notation: ErmNotation = diagram.notation,
    ): String {
        // Nacharbeit 100: notes with a side hint are placed after the layout; others stay where ELK put them.
        @Suppress("NAME_SHADOWING")
        val layoutResult =
            ErmNotePlacement
                .place(
                    model = model,
                    layout = layoutResult,
                    resolveTarget =
                        if (notation == ErmNotation.CHEN) ErmNotePlacement.chenTarget(layout = layoutResult) else { id -> id },
                    // Nacharbeit 124: roles and cardinality glyphs at the relationship ends are obstacles for hinted notes
                    // (Martin, Bachman, IDEF1X; Chen draws cardinalities at the middle node and has no end labels).
                    endLabelRects =
                        if (notation == ErmNotation.CHEN) {
                            { _ -> emptyMap() }
                        } else {
                            { l -> ermEndLabelRects(layoutResult = l, relationshipsById = model.relationships.associateBy { it.id }) }
                        },
                    // Nacharbeit 131: the drawn relationship name (Martin, Bachman, IDEF1X); Chen's name sits in a node.
                    centreLabelRects =
                        if (notation == ErmNotation.CHEN) {
                            { _ -> emptyMap() }
                        } else {
                            { l -> ermCentreLabelRects(layoutResult = l, relationshipsById = model.relationships.associateBy { it.id }) }
                        },
                ).layout
                .let { placed ->
                    // Nacharbeit 127: the right-hand self-loop must fit inside the canvas (Chen has no self-loop edges).
                    if (notation == ErmNotation.CHEN) {
                        placed
                    } else {
                        widenCanvasForSelfLoops(layoutResult = placed, relationshipsById = model.relationships.associateBy { it.id })
                    }
                }
        return when (notation) {
            ErmNotation.MARTIN ->
                renderErmMartin(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                )
            ErmNotation.BACHMAN ->
                renderErmBachman(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                )
            ErmNotation.CHEN ->
                renderErmChen(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                )
            ErmNotation.IDEF1X ->
                renderErmIdef1x(
                    model = model,
                    diagram = diagram,
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                )
        }
    }

    private fun renderErmMartin(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String =
        renderErm(
            model = model,
            diagram = diagram,
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            frameTypeLabel = "erm/martin",
            renderRelationship = ::renderErmMartinRelationship,
        )

    /** [toSvg] path for [ErmNotation.BACHMAN] (V3.4.3) — shares layout, entity/view rendering, and label stacking with [renderErmMartin]; only the edge-glyph renderer differs. */
    private fun renderErmBachman(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String =
        renderErm(
            model = model,
            diagram = diagram,
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            frameTypeLabel = "erm/bachman",
            renderRelationship = ::renderErmBachmanRelationship,
        )

    /**
     * Draws the notes and note links of an ERM model. Done in one pass for all
     * four notations because the notation-specific node/edge loops only know
     * their own element kinds; note ids are plain (never prefixed), so they
     * are looked up directly in the layout result.
     */
    private fun renderErmNotes(
        model: ErmModel,
        layoutResult: LayoutResult,
        padding: Float,
        theme: KumlTheme,
        nodesBuilder: SvgBuilder,
        edgesBuilder: SvgBuilder,
    ) {
        for (note in model.notes) {
            val nodeLayout = layoutResult.nodes[NodeId(note.id)] ?: continue
            val shifted =
                nodeLayout.copy(
                    bounds =
                        nodeLayout.bounds.copy(
                            origin =
                                nodeLayout.bounds.origin.copy(
                                    x = nodeLayout.bounds.origin.x + padding,
                                    y = nodeLayout.bounds.origin.y + padding,
                                ),
                        ),
                )
            NodeRendererDispatcher.dispatch(element = note, layout = shifted, theme = theme, builder = nodesBuilder)
        }
        for (link in model.noteLinks) {
            val route = layoutResult.edges[dev.kuml.layout.EdgeId(link.id)] ?: continue
            EdgeRendererDispatcher.dispatch(
                relationship = link,
                route = shiftRoute(route = route, dx = padding),
                theme = theme,
                builder = edgesBuilder,
            )
        }
    }

    /**
     * Nacharbeit 127 — the right-hand self-loop of [SelfLoopRouter] (and its role/name labels) reaches further right than the
     * layout engine reserved: ELK sizes the canvas for its own ~10 px U-shape, so for an entity at the right edge the loop was
     * clipped by the frame. Widens the canvas (layout coordinates, before padding) to hold the loops and their planned labels;
     * a diagram without a self-reference is returned unchanged.
     */
    private fun widenCanvasForSelfLoops(
        layoutResult: LayoutResult,
        relationshipsById: Map<String, ErmRelationship>,
    ): LayoutResult {
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = relationshipsById::get)
        if (selfLoopPlan.isEmpty()) return layoutResult
        val selfLoopIds = selfLoopPlan.keys
        var right = layoutResult.canvas.width
        var left = 0f
        // Nacharbeit 132: loops above/below the entity (and their labels) may leave the canvas vertically.
        var top = 0f
        var bottom = layoutResult.canvas.height
        for (placement in selfLoopPlan.values) {
            for (p in placement.route.waypoints) {
                right = maxOf(right, p.x)
                if (placement.side == SelfLoopSide.LEFT) left = minOf(left, p.x)
                if (placement.side == SelfLoopSide.TOP) top = minOf(top, p.y)
                if (placement.side == SelfLoopSide.BOTTOM) bottom = maxOf(bottom, p.y)
            }
        }
        val plan =
            ermLabelPlan(layoutResult = layoutResult, relationshipsById = relationshipsById, padding = 0f, selfLoopPlan = selfLoopPlan)
        for ((edgeId, byKey) in plan) {
            if (edgeId !in selfLoopIds) continue
            val side = selfLoopPlan[edgeId]?.side
            for (placed in byKey.values) {
                right = maxOf(right, placed.rect.origin.x + placed.rect.size.width)
                if (side == SelfLoopSide.LEFT) left = minOf(left, placed.rect.origin.x)
                if (side == SelfLoopSide.TOP) top = minOf(top, placed.rect.origin.y)
                if (side == SelfLoopSide.BOTTOM) bottom = maxOf(bottom, placed.rect.origin.y + placed.rect.size.height)
            }
        }
        return growCanvasToFit(layout = layoutResult, left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * Nacharbeit 132 — grows [layout]'s canvas to the given extents (self-loops and, for UML, planned edge labels). Extents beyond the left or
     * top edge are brought back into the coordinate space by shifting everything once (Nacharbeit 129); extents beyond the
     * right or bottom edge only enlarge the canvas. With no extent outside the canvas, [layout] is returned unchanged.
     */
    private fun growCanvasToFit(
        layout: LayoutResult,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): LayoutResult {
        val widened =
            if (right <= layout.canvas.width && bottom <= layout.canvas.height) {
                layout
            } else {
                layout.copy(
                    canvas = layout.canvas.copy(width = maxOf(right, layout.canvas.width), height = maxOf(bottom, layout.canvas.height)),
                )
            }
        // Nacharbeit 129: a loop or label on the left side must stay inside the canvas too — shift everything right, once, before
        // anything is planned or drawn. Only when a loop or a label actually leaves the coordinate space.
        if (left >= 0f && top >= 0f) return widened
        return shiftLayout(
            layout = widened,
            dx =
                if (left <
                    0f
                ) {
                    kotlin.math.ceil(-left)
                } else {
                    0f
                },
            dy = if (top < 0f) kotlin.math.ceil(-top) else 0f,
        )
    }

    /** UML-0053: draws every n-ary association whose diamond node and at least two end edges are in [layout]. */
    private fun drawNaryAssociations(
        layout: LayoutResult,
        elements: Map<String, KumlElement>,
        padding: Float,
        stackIndices: Map<Pair<String, UmlEndpointSide>, Int>,
        theme: KumlTheme,
        builder: SvgBuilder,
    ) {
        for (rel in elements.values
            .filterIsInstance<UmlAssociation>()
            .filter { it.ends.size >= 3 }
            .sortedBy { it.id }) {
            val node = layout.nodes[NodeId(rel.id + dev.kuml.layout.bridge.UmlLayoutBridge.NARY_NODE_SUFFIX)] ?: continue
            val diamond =
                node.bounds.copy(
                    origin = node.bounds.origin.copy(x = node.bounds.origin.x + padding, y = node.bounds.origin.y + padding),
                )
            val routes =
                rel.ends.indices.mapNotNull { index ->
                    val edgeId = rel.id + dev.kuml.layout.bridge.UmlLayoutBridge.NARY_END_EDGE_INFIX + index
                    layout.edges[EdgeId(edgeId)]?.let { index to shiftRoute(route = it, dx = padding) }
                }
            dev.kuml.io.svg.uml.UmlNaryAssociationSvg.render(
                rel = rel,
                diamond = diamond,
                endRoutes = routes,
                stackIndexOf = { index ->
                    stackIndices[(rel.id + dev.kuml.layout.bridge.UmlLayoutBridge.NARY_END_EDGE_INFIX + index) to UmlEndpointSide.SOURCE]
                        ?: 0
                },
                theme = theme,
                builder = builder,
            )
        }
    }

    /**
     * Fan-out index per label-bearing association / link end: ends docking on the same face of the same node get consecutive
     * 0-based indices. Read by the edge loop and by [umlFitEdgeLabels], so both see the same label positions.
     */
    private fun umlEndpointStackIndices(
        edges: Map<dev.kuml.layout.EdgeId, EdgeRoute>,
        elements: Map<String, KumlElement>,
    ): Map<Pair<String, UmlEndpointSide>, Int> {
        val buckets = mutableMapOf<Pair<String, String>, MutableList<Pair<String, UmlEndpointSide>>>()
        for ((edgeId, route) in edges) {
            // UML-0053: an end of an n-ary association fans out like the source end of a binary association.
            dev.kuml.io.svg.uml.UmlNaryAssociationSvg
                .endOf(edgeId = edgeId.value, elements = elements)
                ?.let { (association, index) ->
                    val end = association.ends[index]
                    if (end.role != null || end.multiplicityLabel() != null) {
                        val face = umlEndpointFaceBucket(EdgeLabelGeometry.sourceSegmentTangent(route))
                        buckets
                            .getOrPut(end.typeId to face) { mutableListOf() }
                            .add(edgeId.value to UmlEndpointSide.SOURCE)
                    }
                }
            when (val el = elements[edgeId.value]) {
                is UmlAssociation -> {
                    if (el.ends.size >= 2) {
                        val sourceEnd = el.ends[0]
                        val targetEnd = el.ends[1]
                        if (sourceEnd.role != null || sourceEnd.multiplicityLabel() != null) {
                            val face = umlEndpointFaceBucket(EdgeLabelGeometry.sourceSegmentTangent(route))
                            buckets
                                .getOrPut(sourceEnd.typeId to face) { mutableListOf() }
                                .add(edgeId.value to UmlEndpointSide.SOURCE)
                        }
                        if (targetEnd.role != null || targetEnd.multiplicityLabel() != null) {
                            val face = umlEndpointFaceBucket(EdgeLabelGeometry.targetSegmentTangent(route))
                            buckets
                                .getOrPut(targetEnd.typeId to face) { mutableListOf() }
                                .add(edgeId.value to UmlEndpointSide.TARGET)
                        }
                    }
                }
                is UmlAssociationClass -> {
                    // Mirrors the UmlAssociation branch above — an association
                    // class's ends carry the exact same role/multiplicity labels
                    // and must fan out identically against converging neighbours.
                    if (el.ends.size >= 2) {
                        val sourceEnd = el.ends[0]
                        val targetEnd = el.ends[1]
                        if (sourceEnd.role != null || sourceEnd.multiplicityLabel() != null) {
                            val face = umlEndpointFaceBucket(EdgeLabelGeometry.sourceSegmentTangent(route))
                            buckets
                                .getOrPut(sourceEnd.typeId to face) { mutableListOf() }
                                .add(edgeId.value to UmlEndpointSide.SOURCE)
                        }
                        if (targetEnd.role != null || targetEnd.multiplicityLabel() != null) {
                            val face = umlEndpointFaceBucket(EdgeLabelGeometry.targetSegmentTangent(route))
                            buckets
                                .getOrPut(targetEnd.typeId to face) { mutableListOf() }
                                .add(edgeId.value to UmlEndpointSide.TARGET)
                        }
                    }
                }
                is UmlLink -> {
                    if (el.sourceRoleName != null) {
                        val face = umlEndpointFaceBucket(EdgeLabelGeometry.sourceSegmentTangent(route))
                        buckets
                            .getOrPut(el.sourceInstanceId to face) { mutableListOf() }
                            .add(edgeId.value to UmlEndpointSide.SOURCE)
                    }
                    if (el.targetRoleName != null) {
                        val face = umlEndpointFaceBucket(EdgeLabelGeometry.targetSegmentTangent(route))
                        buckets
                            .getOrPut(el.targetInstanceId to face) { mutableListOf() }
                            .add(edgeId.value to UmlEndpointSide.TARGET)
                    }
                }
                else -> {}
            }
        }
        return buckets.values
            .flatMap { siblings ->
                siblings
                    .sortedWith(compareBy({ it.first }, { it.second.name }))
                    .mapIndexed { index, key -> key to index }
            }.toMap()
    }

    /** Result of [umlFitEdgeLabels]: the layout to draw and, if the canvas grew around labels, their plan in drawn coordinates. */
    private class UmlLabelFit(
        val layout: LayoutResult,
        val labelPlan: Map<String, Map<String, dev.kuml.layout.bridge.label.PlacedLabel>>?,
    )

    /**
     * Fits the canvas of a UML class or object diagram around its self-loops and planned edge labels. Neither is known to the
     * layout engine, so both can reach past the frame.
     *
     * - Nacharbeit 132: a self-loop above or below its class extends the canvas to its waypoints and labels
     *   ([umlWidenForVerticalSelfLoops]).
     * - UML-0004: every planned label (name, stereotype, multiplicity, role) that comes closer than
     *   [UML_LABEL_MARGIN_PX] to the visible edge of the drawing (canvas plus [padding]) extends the canvas. Labels are never
     *   wrapped or shortened. A diagram without such a label is returned as before.
     *
     * The label planner breaks ties between equally good positions by coordinate arithmetic, so planning again after a shift may
     * pick another side. The plan the canvas was fitted to is therefore moved along and returned for drawing.
     */
    private fun umlFitEdgeLabels(
        layoutResult: LayoutResult,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
        padding: Float,
    ): UmlLabelFit {
        val base = umlWidenForVerticalSelfLoops(layoutResult = layoutResult, elements = elements, theme = theme)
        val plan =
            dev.kuml.io.svg.uml.UmlAssociationLabelPlan
                .planFor(layout = base, elements = elements, theme = theme, padding = padding)
        // Extents in layout coordinates (before canvas padding); the plan is in drawn coordinates.
        var left = 0f
        var top = 0f
        var right = base.canvas.width
        var bottom = base.canvas.height
        val labelRects =
            plan.values.flatMap { byKey -> byKey.values.map { it.rect } } +
                umlLinkLabelRects(layout = base, elements = elements, padding = padding)
        for (rect in labelRects) {
            left = minOf(left, rect.origin.x - UML_LABEL_MARGIN_PX)
            top = minOf(top, rect.origin.y - UML_LABEL_MARGIN_PX)
            right = maxOf(right, rect.origin.x + rect.size.width + UML_LABEL_MARGIN_PX - 2 * padding)
            bottom = maxOf(bottom, rect.origin.y + rect.size.height + UML_LABEL_MARGIN_PX - 2 * padding)
        }
        if (left >= 0f && top >= 0f && right <= base.canvas.width && bottom <= base.canvas.height) {
            return UmlLabelFit(layout = base, labelPlan = null)
        }
        val dx = if (left < 0f) kotlin.math.ceil(-left) else 0f
        val dy = if (top < 0f) kotlin.math.ceil(-top) else 0f
        val moved =
            plan.mapValues { (_, byKey) ->
                byKey.mapValues { (_, placed) ->
                    val origin = placed.rect.origin
                    placed.copy(
                        rect = placed.rect.copy(origin = dev.kuml.layout.Point(x = origin.x + dx, y = origin.y + dy)),
                    )
                }
            }
        return UmlLabelFit(
            layout = growCanvasToFit(layout = base, left = left, top = top, right = right, bottom = bottom),
            labelPlan = moved,
        )
    }

    /**
     * UML-0004: estimated rectangles, in drawn coordinates, of the role names of object diagram links. The label planner does
     * not place them; they sit at the fixed positions [dev.kuml.io.svg.uml.umlLinkRoleLabels] that the link renderer draws.
     */
    private fun umlLinkLabelRects(
        layout: LayoutResult,
        elements: Map<String, KumlElement>,
        padding: Float,
    ): List<dev.kuml.layout.Rect> {
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layout, elementLookup = elements::get)
        val stackIndices = umlEndpointStackIndices(edges = layout.edges, elements = elements)
        return layout.edges.flatMap { (edgeId, route) ->
            val link = elements[edgeId.value] as? dev.kuml.uml.UmlLink ?: return@flatMap emptyList()
            val routed =
                SelfLoopRouter.adjust(
                    element = link,
                    originalRoute = route,
                    nodeLookup = { id -> layout.nodes[NodeId(id)] },
                    plan = selfLoopPlan,
                    edgeId = edgeId.value,
                )
            dev.kuml.io.svg.uml
                .umlLinkRoleLabels(
                    rel = link,
                    route = shiftRoute(route = routed, dx = padding),
                    sourceStackIndex = stackIndices[edgeId.value to UmlEndpointSide.SOURCE] ?: 0,
                    targetStackIndex = stackIndices[edgeId.value to UmlEndpointSide.TARGET] ?: 0,
                ).map { it.estimatedRect() }
        }
    }

    /**
     * Nacharbeit 132 — UML counterpart of [widenCanvasForSelfLoops]. Only acts when a self-loop sits above or below its class
     * (right and left loops keep their previous behaviour), so every diagram without such a loop is returned unchanged.
     */
    private fun umlWidenForVerticalSelfLoops(
        layoutResult: LayoutResult,
        elements: Map<String, KumlElement>,
        theme: KumlTheme,
    ): LayoutResult {
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = elements::get)
        val vertical = selfLoopPlan.filterValues { it.side == SelfLoopSide.TOP || it.side == SelfLoopSide.BOTTOM }
        if (vertical.isEmpty()) return layoutResult
        var top = 0f
        var bottom = layoutResult.canvas.height
        for (placement in vertical.values) {
            for (p in placement.route.waypoints) {
                if (placement.side == SelfLoopSide.TOP) top = minOf(top, p.y) else bottom = maxOf(bottom, p.y)
            }
        }
        val plan =
            dev.kuml.io.svg.uml.UmlAssociationLabelPlan.planFor(
                layout = layoutResult,
                elements = elements,
                theme = theme,
                padding = 0f,
                selfLoopPlan = selfLoopPlan,
            )
        for ((edgeId, byKey) in plan) {
            val side = vertical[edgeId]?.side ?: continue
            for (placed in byKey.values) {
                if (side == SelfLoopSide.TOP) {
                    top = minOf(top, placed.rect.origin.y)
                } else {
                    bottom = maxOf(bottom, placed.rect.origin.y + placed.rect.size.height)
                }
            }
        }
        return growCanvasToFit(layout = layoutResult, left = 0f, top = top, right = layoutResult.canvas.width, bottom = bottom)
    }

    /** Shifts every coordinate of [layout] by [dx] to the right and [dy] down and grows the canvas by the same amounts (Nacharbeit 129, 132). */
    private fun shiftLayout(
        layout: LayoutResult,
        dx: Float,
        dy: Float = 0f,
    ): LayoutResult {
        fun dev.kuml.layout.Point.sh() = dev.kuml.layout.Point(x = x + dx, y = y + dy)

        fun dev.kuml.layout.Rect.sh() = copy(origin = origin.sh())
        return layout.copy(
            canvas = layout.canvas.copy(width = layout.canvas.width + dx, height = layout.canvas.height + dy),
            nodes =
                layout.nodes.mapValues { (_, n) ->
                    n.copy(
                        bounds = n.bounds.sh(),
                        ports = n.ports.mapValues { it.value.sh() },
                        labels = n.labels.mapValues { it.value.sh() },
                    )
                },
            edges = layout.edges.mapValues { (_, r) -> shiftRoute(route = r, dx = dx, dy = dy) },
            groups = layout.groups.mapValues { (_, g) -> g.copy(bounds = g.bounds.sh()) },
        )
    }

    /**
     * Label plan of the Martin / Bachman / IDEF1X edges (PAL wave 2B-c), in drawn coordinates: routes after the
     * self-loop adjustment and the canvas padding, nodes shifted the same way. One plan per diagram.
     */
    private fun ermLabelPlan(
        layoutResult: LayoutResult,
        relationshipsById: Map<String, ErmRelationship>,
        padding: Float,
        selfLoopPlan: Map<String, SelfLoopPlacement> =
            SelfLoopRouter.planAll(
                layout = layoutResult,
                elementLookup = relationshipsById::get,
            ),
    ): Map<String, Map<String, dev.kuml.layout.bridge.label.PlacedLabel>> {
        val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id -> layoutResult.nodes[NodeId(id)] }
        val routes = LinkedHashMap<String, EdgeRoute>()
        val labels = LinkedHashMap<String, dev.kuml.layout.bridge.label.ErmEdgeLabelSpec>()
        for ((edgeId, route) in layoutResult.edges) {
            val rel = relationshipsById[edgeId.value]
            val routed =
                if (rel != null) {
                    SelfLoopRouter.adjust(
                        element = rel,
                        originalRoute = route,
                        nodeLookup = nodeLookup,
                        plan = selfLoopPlan,
                        edgeId = edgeId.value,
                    )
                } else {
                    route
                }
            routes[edgeId.value] = shiftRoute(route = routed, dx = padding)
            if (rel != null) {
                labels[edgeId.value] =
                    dev.kuml.layout.bridge.label
                        .ErmEdgeLabelSpec(name = rel.name, sourceRole = rel.sourceRole, targetRole = rel.targetRole)
            }
        }
        val nodes =
            layoutResult.nodes.entries.associate { (id, nl) ->
                id.value to
                    nl.bounds.copy(origin = nl.bounds.origin.copy(x = nl.bounds.origin.x + padding, y = nl.bounds.origin.y + padding))
            }
        // Nacharbeit 132: the pocket between the legs of a loop above or below an entity is not a label position.
        val pockets =
            selfLoopPlan.values.mapNotNull { SelfLoopRouter.verticalInterior(it) }.map {
                it.copy(origin = dev.kuml.layout.Point(x = it.origin.x + padding, y = it.origin.y + padding))
            }
        return dev.kuml.layout.bridge.label.ErmEdgeLabelPlan
            .compute(routes = routes, nodes = nodes, labels = labels, fixedObstacles = pockets)
    }

    /**
     * The planned multiplicity and role label rectangles of a UML [diagram] by edge id, layout coordinates (Nacharbeit 124),
     * as a callback for [UmlNotePlacement.place]: same plan and same coordinates (no padding) the placer measures against.
     */
    internal fun umlEndLabelRects(
        diagram: KumlDiagram,
        theme: KumlTheme,
    ): (LayoutResult) -> Map<String, List<dev.kuml.layout.Rect>> =
        { l ->
            dev.kuml.io.svg.uml.UmlAssociationLabelPlan
                .planFor(diagram = diagram, layout = l, theme = theme)
                .mapValues { (_, byKey) ->
                    byKey.filterKeys { it != dev.kuml.io.svg.uml.UmlLabelKeys.CENTER }.values.map { it.rect }
                }.filterValues { it.isNotEmpty() }
        }

    /**
     * The planned centre label rectangle (stereotype header, name) of a UML [diagram] by edge id, layout coordinates
     * (Nacharbeit 131), as a callback for [UmlNotePlacement.place]. A planned edge without centre label maps to `null`;
     * edges the renderer does not plan (component diagrams draw no association label plan) are absent.
     */
    internal fun umlCentreLabelRects(
        diagram: KumlDiagram,
        theme: KumlTheme,
    ): (LayoutResult) -> Map<String, dev.kuml.layout.Rect?> =
        if (diagram.type == DiagramType.COMPONENT) {
            { _ -> emptyMap() }
        } else {
            { l ->
                dev.kuml.io.svg.uml.UmlAssociationLabelPlan
                    .planFor(diagram = diagram, layout = l, theme = theme)
                    .mapValues { (_, byKey) -> byKey[dev.kuml.io.svg.uml.UmlLabelKeys.CENTER]?.rect }
            }
        }

    /**
     * The planned name label rectangle of every ERM relationship edge (Martin, Bachman, IDEF1X) by relationship id, layout
     * coordinates without canvas padding (Nacharbeit 131). A planned edge without name maps to `null`.
     */
    internal fun ermCentreLabelRects(
        layoutResult: LayoutResult,
        relationshipsById: Map<String, ErmRelationship>,
    ): Map<String, dev.kuml.layout.Rect?> {
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = relationshipsById::get)
        return ermLabelPlan(layoutResult = layoutResult, relationshipsById = relationshipsById, padding = 0f, selfLoopPlan = selfLoopPlan)
            .mapValues { (_, byKey) -> byKey[dev.kuml.layout.bridge.label.ErmLabelKeys.CENTER]?.rect }
    }

    /**
     * The rectangles of the labels at the relationship ends in layout coordinates (no canvas padding), by relationship id
     * (Nacharbeit 124): the planned role labels, and the box of the cardinality glyph at each end. The glyph box is taken
     * straight from [dev.kuml.layout.bridge.label.ErmEdgeLabelPlan.glyphRect] because the plan does not return glyphs (and returns
     * nothing at all for a relationship without name or role). Note links have no relationship and yield nothing.
     */
    internal fun ermEndLabelRects(
        layoutResult: LayoutResult,
        relationshipsById: Map<String, ErmRelationship>,
    ): Map<String, List<dev.kuml.layout.Rect>> {
        val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id -> layoutResult.nodes[NodeId(id)] }
        val out = LinkedHashMap<String, MutableList<dev.kuml.layout.Rect>>()
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = relationshipsById::get)
        for ((edgeId, route) in layoutResult.edges) {
            val rel = relationshipsById[edgeId.value] ?: continue
            val routed =
                SelfLoopRouter.adjust(
                    element = rel,
                    originalRoute = route,
                    nodeLookup = nodeLookup,
                    plan = selfLoopPlan,
                    edgeId = edgeId.value,
                )
            val srcDir =
                dev.kuml.io.svg.EdgeLabelGeometry
                    .sourceSegmentTangent(routed)
            val tgtInto =
                dev.kuml.io.svg.EdgeLabelGeometry
                    .targetSegmentTangent(routed)
            val list = out.getOrPut(edgeId.value) { ArrayList() }
            list +=
                dev.kuml.layout.bridge.label.ErmEdgeLabelPlan
                    .glyphRect(anchor = routed.source, dir = srcDir)
            list +=
                dev.kuml.layout.bridge.label.ErmEdgeLabelPlan
                    .glyphRect(anchor = routed.target, dir = -tgtInto.first to -tgtInto.second)
        }
        val plan =
            ermLabelPlan(layoutResult = layoutResult, relationshipsById = relationshipsById, padding = 0f, selfLoopPlan = selfLoopPlan)
        for ((edgeId, byKey) in plan) {
            val list = out.getOrPut(edgeId) { ArrayList() }
            byKey.filterKeys { it != dev.kuml.layout.bridge.label.ErmLabelKeys.CENTER }.values.forEach { list += it.rect }
        }
        return out
    }

    /**
     * Geometry the ERM label plan works on, exactly as [toSvg] draws it (for geometry tests and tooling): drawn route
     * polylines, drawn node rectangles and the planned label rectangles per relationship id and label key.
     */
    public data class ErmLabelGeometry(
        val routes: Map<String, List<dev.kuml.layout.Point>>,
        val nodes: Map<String, dev.kuml.layout.Rect>,
        val labels: Map<String, Map<String, dev.kuml.layout.bridge.label.PlacedLabel>>,
    )

    /** The label geometry [toSvg] uses for a Martin / Bachman / IDEF1X diagram of [model] laid out as [layoutResult]. */
    public fun ermLabelGeometry(
        model: ErmModel,
        layoutResult: LayoutResult,
        paddingPx: Float = SvgRenderOptions.DEFAULT.paddingPx,
    ): ErmLabelGeometry {
        val rels = model.relationships.associateBy { it.id }
        val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id -> layoutResult.nodes[NodeId(id)] }
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = rels::get)
        val routes =
            layoutResult.edges.entries.associate { (id, route) ->
                val rel = rels[id.value]
                val routed =
                    if (rel !=
                        null
                    ) {
                        SelfLoopRouter.adjust(
                            element = rel,
                            originalRoute = route,
                            nodeLookup = nodeLookup,
                            plan = selfLoopPlan,
                            edgeId = id.value,
                        )
                    } else {
                        route
                    }
                id.value to
                    shiftRoute(route = routed, dx = paddingPx).let {
                        when (it) {
                            is EdgeRoute.Direct -> listOf(it.source, it.target)
                            is EdgeRoute.OrthogonalRounded -> listOf(it.source) + it.waypoints + listOf(it.target)
                            is EdgeRoute.TreeRounded -> listOf(it.source) + it.waypoints + listOf(it.target)
                            is EdgeRoute.Bezier -> listOf(it.source, it.target)
                        }
                    }
            }
        val nodes =
            layoutResult.nodes.entries.associate { (id, nl) ->
                id.value to
                    nl.bounds.copy(origin = nl.bounds.origin.copy(x = nl.bounds.origin.x + paddingPx, y = nl.bounds.origin.y + paddingPx))
            }
        return ErmLabelGeometry(
            routes = routes,
            nodes = nodes,
            labels =
                ermLabelPlan(
                    layoutResult = layoutResult,
                    relationshipsById = rels,
                    padding = paddingPx,
                    selfLoopPlan = selfLoopPlan,
                ),
        )
    }

    /**
     * Shared ERM render body for [renderErmMartin] and [renderErmBachman] —
     * entity/view boxes, layout shifting, and relationship-label stacking are
     * notation-neutral (see [KumlSvgRenderer.toSvg]'s KDoc); only the
     * cardinality-glyph edge renderer, passed as [renderRelationship], varies
     * per notation.
     */
    private fun renderErm(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
        frameTypeLabel: String,
        renderRelationship: (
            ErmRelationship,
            EdgeRoute,
            KumlTheme,
            SvgBuilder,
            Int,
            Map<String, dev.kuml.layout.bridge.label.PlacedLabel>?,
        ) -> Unit,
    ): String {
        val entitiesById = model.entities.associateBy { it.id }
        val viewsById = model.views.associateBy { it.id }
        val relationshipsById = model.relationships.associateBy { it.id }
        val padding = options.paddingPx

        // V3.4.2 — reuse Sysml2EdgeRenderer's clustering helper so two
        // relationships between the same pair of entities stack their name
        // labels instead of overlapping (mirrors the STM/ACT render paths).
        val stackIndices =
            Sysml2EdgeRenderer.computeLabelStackIndices(
                layoutResult.edges.entries.map { (edgeId, route) ->
                    Triple(edgeId, route, relationshipsById[edgeId.value]?.name)
                },
            )

        // Nacharbeit 129 — one self-loop side decision for this (already widened/shifted) layout, shared by labels and edges.
        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = relationshipsById::get)
        val labelPlan =
            ermLabelPlan(layoutResult = layoutResult, relationshipsById = relationshipsById, padding = padding, selfLoopPlan = selfLoopPlan)
        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = frameTypeLabel,
        ) { nodesBuilder, edgesBuilder ->
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                val entity = entitiesById[nodeId.value]
                if (entity != null) {
                    renderErmEntity(entity = entity, layout = shifted, diagram = diagram, theme = theme, b = nodesBuilder)
                    continue
                }
                val view = viewsById[nodeId.value]
                if (view != null) {
                    renderErmView(view = view, layout = shifted, theme = theme, b = nodesBuilder)
                }
            }

            val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id ->
                layoutResult.nodes[NodeId(id)]
            }
            for ((edgeId, route) in layoutResult.edges) {
                val rel = relationshipsById[edgeId.value] ?: continue
                // V3.4.x — self-references (e.g. `Category "subcategory of"
                // Category`) get the same wide C-loop treatment as UML/C4 self-
                // loops instead of ELK's cramped raw route (see SelfLoopRouter's
                // KDoc on the ErmRelationship branch).
                val routed =
                    SelfLoopRouter.adjust(
                        element = rel,
                        originalRoute = route,
                        nodeLookup = nodeLookup,
                        plan = selfLoopPlan,
                        edgeId = edgeId.value,
                    )
                val shiftedRoute = shiftRoute(route = routed, dx = padding)
                renderRelationship(
                    rel,
                    shiftedRoute,
                    theme,
                    edgesBuilder,
                    stackIndices[edgeId] ?: 0,
                    labelPlan[edgeId.value],
                )
            }
            renderErmNotes(
                model = model,
                layoutResult = layoutResult,
                padding = padding,
                theme = theme,
                nodesBuilder = nodesBuilder,
                edgesBuilder = edgesBuilder,
            )
        }
    }

    /**
     * [toSvg] path for [ErmNotation.CHEN] (V3.4.4).
     *
     * Chen expands attributes and relationships into their own nodes (see
     * [ErmChenLayoutBridge]'s KDoc) — so, unlike [renderErmMartin] /
     * [renderErmBachman], this body cannot reuse [renderErm]: every
     * [LayoutResult] node/edge here carries one of [ErmChenLayoutBridge]'s
     * synthetic id prefixes. This function dispatches strictly on those
     * prefixes — never by looking the stripped id up across
     * entity/attribute/relationship/view maps and trusting whichever lookup
     * happens to succeed first, since those are independent id spaces that
     * could otherwise collide (see this wave's plan, "bekannte
     * Stolperfallen" #1).
     *
     * V3.4.x — deliberately NOT wired to [SelfLoopRouter], unlike
     * [renderErm] (Martin/Bachman) / [renderErmIdef1x]. Chen notation expands
     * every [dev.kuml.erm.model.ErmRelationship] into its own diamond
     * [LayoutNode] (see [ErmChenLayoutBridge]'s KDoc above), so a
     * self-reference like `Category "subcategory of" Category` becomes two
     * ordinary entity-to-diamond edges (`REL_EDGE_SRC`/`REL_EDGE_TGT`,
     * rendered by [renderChenConnector]) — `source == target` on the same
     * node never occurs in the Chen layout graph. It therefore can't hit the
     * cramped-U self-loop pathology [SelfLoopRouter] exists to fix, and there
     * is no self-loop geometry for it to adjust. Confirmed visually against
     * the Chen-notation projection of vault example 39 ("ERM Martin –
     * E-Commerce Schema", `Category.parent_id` "subcategory of").
     */
    private fun renderErmChen(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val entitiesById = model.entities.associateBy { it.id }
        val attrsById = model.entities.flatMap { it.attributes }.associateBy { it.id }
        val relsById = model.relationships.associateBy { it.id }
        val viewsById = model.views.associateBy { it.id }
        val padding = options.paddingPx

        // Padding-shifted entity bounds, keyed by entity id — used as the
        // belt-and-suspenders title-clearance guard in renderChenConnector
        // (see its KDoc). Computed up front so it's available in the edge
        // loop below without re-deriving the node shift there.
        val chenEntityBoundsById: Map<String, Rect> =
            layoutResult.nodes.entries
                .filter { it.key.value.startsWith(ErmChenLayoutBridge.ENTITY_PREFIX) }
                .associate { (nodeId, nodeLayout) ->
                    val entityId = nodeId.value.removePrefix(ErmChenLayoutBridge.ENTITY_PREFIX)
                    entityId to
                        nodeLayout.bounds.copy(
                            origin =
                                nodeLayout.bounds.origin.copy(
                                    x = nodeLayout.bounds.origin.x + padding,
                                    y = nodeLayout.bounds.origin.y + padding,
                                ),
                        )
                }

        // Per-hub fan-out: deterministically (by relationship id) assign each
        // diamond<->entity cardinality label a 0-based stack index among the
        // siblings sharing the same (entity, side) endpoint, so labels
        // converging on a hub entity (e.g. several FKs into one table) fan
        // apart along the edge instead of piling into the same spot — see
        // renderChenConnector's KDoc.
        val chenCardinalityStackIndex: Map<String, Int> =
            run {
                val perEndpoint = mutableMapOf<Pair<String, ConnectorEntitySide>, MutableList<String>>()
                for (edgeId in layoutResult.edges.keys) {
                    val id = edgeId.value
                    when {
                        id.startsWith(ErmChenLayoutBridge.REL_EDGE_SRC_PREFIX) -> {
                            val rel = relsById[id.removePrefix(ErmChenLayoutBridge.REL_EDGE_SRC_PREFIX)] ?: continue
                            perEndpoint.getOrPut(rel.sourceEntityId to ConnectorEntitySide.SOURCE) { mutableListOf() }.add(id)
                        }
                        id.startsWith(ErmChenLayoutBridge.REL_EDGE_TGT_PREFIX) -> {
                            val rel = relsById[id.removePrefix(ErmChenLayoutBridge.REL_EDGE_TGT_PREFIX)] ?: continue
                            perEndpoint.getOrPut(rel.targetEntityId to ConnectorEntitySide.TARGET) { mutableListOf() }.add(id)
                        }
                    }
                }
                perEndpoint.values
                    .flatMap { edgeIds -> edgeIds.sorted().mapIndexed { index, id -> id to index } }
                    .toMap()
            }

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "erm/chen",
        ) { nodesBuilder, edgesBuilder ->
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                val id = nodeId.value
                when {
                    id.startsWith(ErmChenLayoutBridge.ENTITY_PREFIX) -> {
                        val entity = entitiesById[id.removePrefix(ErmChenLayoutBridge.ENTITY_PREFIX)] ?: continue
                        renderChenEntity(entity = entity, layout = shifted, theme = theme, b = nodesBuilder)
                    }
                    id.startsWith(ErmChenLayoutBridge.ATTR_PREFIX) -> {
                        val attr = attrsById[id.removePrefix(ErmChenLayoutBridge.ATTR_PREFIX)] ?: continue
                        renderChenAttribute(attr = attr, layout = shifted, b = nodesBuilder)
                    }
                    id.startsWith(ErmChenLayoutBridge.REL_PREFIX) -> {
                        val rel = relsById[id.removePrefix(ErmChenLayoutBridge.REL_PREFIX)] ?: continue
                        renderChenRelationshipNode(rel = rel, layout = shifted, b = nodesBuilder)
                    }
                    id.startsWith(ErmChenLayoutBridge.VIEW_PREFIX) -> {
                        val view = viewsById[id.removePrefix(ErmChenLayoutBridge.VIEW_PREFIX)] ?: continue
                        renderErmView(view = view, layout = shifted, theme = theme, b = nodesBuilder)
                    }
                }
            }

            for ((edgeId, route) in layoutResult.edges) {
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                val id = edgeId.value
                when {
                    id.startsWith(ErmChenLayoutBridge.ATTR_EDGE_PREFIX) ->
                        renderChenConnector(id = id, route = shiftedRoute, cardinality = null, b = edgesBuilder)
                    id.startsWith(ErmChenLayoutBridge.REL_EDGE_SRC_PREFIX) -> {
                        val rel = relsById[id.removePrefix(ErmChenLayoutBridge.REL_EDGE_SRC_PREFIX)] ?: continue
                        // ErmChenLayoutBridge points this edge sourceEntity -> diamond,
                        // so the entity sits at the route's source, not its target.
                        renderChenConnector(
                            id = id,
                            route = shiftedRoute,
                            cardinality = rel.sourceCardinality,
                            b = edgesBuilder,
                            entitySide = ConnectorEntitySide.SOURCE,
                            stackIndex = chenCardinalityStackIndex[id] ?: 0,
                            entityBounds = chenEntityBoundsById[rel.sourceEntityId],
                        )
                    }
                    id.startsWith(ErmChenLayoutBridge.REL_EDGE_TGT_PREFIX) -> {
                        val rel = relsById[id.removePrefix(ErmChenLayoutBridge.REL_EDGE_TGT_PREFIX)] ?: continue
                        renderChenConnector(
                            id = id,
                            route = shiftedRoute,
                            cardinality = rel.targetCardinality,
                            b = edgesBuilder,
                            entitySide = ConnectorEntitySide.TARGET,
                            stackIndex = chenCardinalityStackIndex[id] ?: 0,
                            entityBounds = chenEntityBoundsById[rel.targetEntityId],
                        )
                    }
                }
            }
            renderErmNotes(
                model = model,
                layoutResult = layoutResult,
                padding = padding,
                theme = theme,
                nodesBuilder = nodesBuilder,
                edgesBuilder = edgesBuilder,
            )
        }
    }

    /** Corner radius applied to dependent-entity boxes in [renderErmIdef1x] (V3.4.5). */
    private const val IDEF1X_CORNER_RADIUS: Float = 8f

    /**
     * [toSvg] path for [ErmNotation.IDEF1X] (V3.4.5).
     *
     * Unlike [renderErmChen], entities/views/relationships here keep their
     * **real** model ids (see [ErmIdef1xLayoutBridge]'s KDoc) — only the
     * category discriminator circle is a synthetic [ErmIdef1xLayoutBridge]
     * node, dispatched on its `CATEGORY_*` id prefixes. This function cannot
     * reuse the shared [renderErm] body used by Martin/Bachman because it
     * additionally needs (a) the per-entity rounded-corner radius for
     * dependent entities and (b) the category-circle node/edge kinds that
     * body knows nothing about.
     *
     * A dependent entity — rendered with rounded corners — is one that is
     * `weak`, the target of an [RelationshipKind.IDENTIFYING] relationship,
     * or a subtype in any [dev.kuml.erm.model.ErmCategory].
     */
    private fun renderErmIdef1x(
        model: ErmModel,
        diagram: ErmDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val entitiesById = model.entities.associateBy { it.id }
        val viewsById = model.views.associateBy { it.id }
        val relationshipsById = model.relationships.associateBy { it.id }
        val categoriesById = model.categories.associateBy { it.id }
        val padding = options.paddingPx

        val dependentEntityIds: Set<String> =
            model.entities
                .filter { it.weak }
                .map { it.id }
                .toSet() +
                model.relationships
                    .filter { it.kind == RelationshipKind.IDENTIFYING }
                    .map { it.targetEntityId }
                    .toSet() +
                model.categories.flatMap { it.subtypeEntityIds }.toSet()

        // Label stacking only considers real relationship edges — category
        // connector edges carry no name label and would otherwise skew the
        // stack indices of relationships sharing an entity pair (mirrors the
        // Chen-bridge id-prefix-filtering guard documented on this class).
        val relationshipRoutes =
            layoutResult.edges.entries.filter { (edgeId, _) -> relationshipsById.containsKey(edgeId.value) }
        val stackIndices =
            Sysml2EdgeRenderer.computeLabelStackIndices(
                relationshipRoutes.map { (edgeId, route) -> Triple(edgeId, route, relationshipsById[edgeId.value]?.name) },
            )

        val selfLoopPlan = SelfLoopRouter.planAll(layout = layoutResult, elementLookup = relationshipsById::get)
        val idefLabelPlan =
            ermLabelPlan(layoutResult = layoutResult, relationshipsById = relationshipsById, padding = padding, selfLoopPlan = selfLoopPlan)
        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "erm/idef1x",
        ) { nodesBuilder, edgesBuilder ->
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                val id = nodeId.value
                if (id.startsWith(ErmIdef1xLayoutBridge.CATEGORY_NODE_PREFIX)) {
                    val category = categoriesById[id.removePrefix(ErmIdef1xLayoutBridge.CATEGORY_NODE_PREFIX)] ?: continue
                    val supertype = entitiesById[category.supertypeEntityId]
                    val discriminatorName = idef1xDiscriminatorName(category = category, supertype = supertype)
                    renderIdef1xCategoryCircle(
                        category = category,
                        layout = shifted,
                        theme = theme,
                        b = nodesBuilder,
                        discriminatorName = discriminatorName,
                    )
                    continue
                }
                val entity = entitiesById[id]
                if (entity != null) {
                    val cornerRadius = if (id in dependentEntityIds) IDEF1X_CORNER_RADIUS else 0f
                    renderErmEntity(
                        entity = entity,
                        layout = shifted,
                        diagram = diagram,
                        theme = theme,
                        b = nodesBuilder,
                        cornerRadius = cornerRadius,
                    )
                    continue
                }
                val view = viewsById[id]
                if (view != null) {
                    renderErmView(view = view, layout = shifted, theme = theme, b = nodesBuilder)
                }
            }

            val nodeLookup: (String) -> dev.kuml.layout.NodeLayout? = { id ->
                layoutResult.nodes[NodeId(id)]
            }
            for ((edgeId, route) in layoutResult.edges) {
                val id = edgeId.value
                when {
                    id.startsWith(ErmIdef1xLayoutBridge.CATEGORY_EDGE_SUP_PREFIX) ||
                        id.startsWith(ErmIdef1xLayoutBridge.CATEGORY_EDGE_SUB_PREFIX) -> {
                        val shiftedRoute = shiftRoute(route = route, dx = padding)
                        edgesBuilder.tag(name = "g", attrs = mapOf("id" to xmlEscapeAttr(id))) {
                            val (tagName, attrs) = EdgePathBuilder.build(shiftedRoute)
                            tag(name = tagName, attrs = attrs + mapOf("class" to "kuml-edge"))
                        }
                    }
                    else -> {
                        val rel = relationshipsById[id] ?: continue
                        // V3.4.x — see the matching self-loop wiring in [renderErm].
                        val routed =
                            SelfLoopRouter.adjust(
                                element = rel,
                                originalRoute = route,
                                nodeLookup = nodeLookup,
                                plan = selfLoopPlan,
                                edgeId = id,
                            )
                        val shiftedRoute = shiftRoute(route = routed, dx = padding)
                        renderErmIdef1xRelationship(
                            rel = rel,
                            route = shiftedRoute,
                            theme = theme,
                            b = edgesBuilder,
                            labelStackIndex =
                                stackIndices[edgeId] ?: 0,
                            labelPlan = idefLabelPlan[id],
                        )
                    }
                }
            }
            renderErmNotes(
                model = model,
                layoutResult = layoutResult,
                padding = padding,
                theme = theme,
                nodesBuilder = nodesBuilder,
                edgesBuilder = edgesBuilder,
            )
        }
    }

    /**
     * Berechnet die Liste der sichtbaren Part-Usages für ein IBD. Spiegelt die
     * Auswahllogik der [dev.kuml.layout.bridge.Sysml2LayoutBridge].
     *
     * Owner-eigene Part-Usages: in `model.usages` per `qualifiedName`-Präfix
     * gefiltert. Wenn `diagram.elementIds` gesetzt ist, wird auf diese
     * Teilmenge weiter eingegrenzt.
     */
    private fun visiblePartUsageElements(
        model: Sysml2Model,
        diagram: IbdDiagram,
    ): List<dev.kuml.sysml2.PartUsage> {
        val ownerPrefix = "${diagram.ownerId}::"
        val ownerPartUsages =
            model.usages
                .filterIsInstance<dev.kuml.sysml2.PartUsage>()
                .filter { it.id.startsWith(ownerPrefix) }
        val filter: Set<String>? = diagram.elementIds.takeIf { it.isNotEmpty() }?.toSet()
        return if (filter == null) ownerPartUsages else ownerPartUsages.filter { it.id in filter }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Post-processes inter-package dependency routes so they (a) land on the
     * **body** rectangle of the target package — not on the narrow folder-tab
     * top — and (b) **never cross an intermediate package** that sits between
     * client and supplier.
     *
     * Root cause of (a): ELK anchors inter-compound edges at the compound node's
     * outer boundary, which is the very top of the tab area (y = groupOrigin.y).
     * The folder tab is narrower than the body — so the arrowhead's X position is
     * often outside the tab, landing in the empty "notch" between tab end and
     * body start. Visually the arrow appears to float before touching the box.
     *
     * Root cause of (b): the previous fix replaced every route with a single
     * straight [EdgeRoute.Direct] from client body to supplier body. In a
     * vertical stack (e.g. `payment` → `shop` → `shared`) the long
     * `payment → shared` edge then runs as a diagonal straight through the
     * `shop` box in the middle.
     *
     * Fix: anchor both ends on the package **body** boundary as before, but if
     * the straight segment would cross any other package body, detour it around
     * that obstacle band with an orthogonal route through the side (vertical
     * stack) or top/bottom (horizontal row) gutter.
     */
    private fun snapPackageEdgesToBodyBoundary(
        elementIndex: Map<String, dev.kuml.core.model.KumlElement>,
        layoutResult: LayoutResult,
    ): LayoutResult {
        val fixedEdges = linkedMapOf<EdgeId, EdgeRoute>()
        fixedEdges.putAll(layoutResult.edges)

        val packageBounds: List<Pair<GroupId, Rect>> =
            layoutResult.groups.map { (id, group) -> id to group.bounds }

        for ((edgeId, _) in layoutResult.edges) {
            val dep = elementIndex[edgeId.value] as? UmlDependency ?: continue
            val clientId = GroupId(dep.clientId)
            val supplierId = GroupId(dep.supplierId)
            val clientGroup = layoutResult.groups[clientId] ?: continue
            val supplierGroup = layoutResult.groups[supplierId] ?: continue

            val endpoints = packageBodyEndpoints(client = clientGroup.bounds, supplier = supplierGroup.bounds)

            // Obstacles = every other package body. Skip the two endpoints and
            // any package that *contains* an endpoint (a nesting parent), which
            // a child→outside edge would legitimately pass through.
            val crossed =
                packageBounds
                    .asSequence()
                    .filter { (id, _) -> id != clientId && id != supplierId }
                    .map { it.second }
                    .filterNot { rectContains(r = it, p = endpoints.source) || rectContains(r = it, p = endpoints.target) }
                    .filter { segmentIntersectsRect(p0 = endpoints.source, p1 = endpoints.target, r = it) }
                    .toList()

            fixedEdges[edgeId] =
                if (crossed.isEmpty()) {
                    EdgeRoute.Direct(source = endpoints.source, target = endpoints.target)
                } else {
                    routeAroundPackages(ep = endpoints, obstacles = crossed, canvas = layoutResult.canvas)
                }
        }
        return layoutResult.copy(edges = fixedEdges)
    }

    /** Endpoints of a package-dependency route on the two package **body** boundaries. */
    private data class PackageEndpoints(
        val source: Point,
        val target: Point,
        /** `true` when the connection is vertical-dominant (stack), `false` for a horizontal row. */
        val vertical: Boolean,
    )

    /**
     * Computes the [PackageEndpoints] on the **body boundaries** of two package
     * groups. When the connection is vertical (most common), the source exits at
     * the body bottom and the target is entered at the body top
     * (`y = groupOrigin.y + PACKAGE_TAB_HEIGHT`). Horizontal connections use the
     * full body-left/right edges without tab adjustment.
     */
    private fun packageBodyEndpoints(
        client: Rect,
        supplier: Rect,
    ): PackageEndpoints {
        val clientCx = client.origin.x + client.size.width / 2f
        val clientBodyTop = client.origin.y + PACKAGE_TAB_HEIGHT
        val clientBodyBottom = client.origin.y + client.size.height
        val clientBodyCy = (clientBodyTop + clientBodyBottom) / 2f

        val supplierCx = supplier.origin.x + supplier.size.width / 2f
        val supplierBodyTop = supplier.origin.y + PACKAGE_TAB_HEIGHT
        val supplierBodyBottom = supplier.origin.y + supplier.size.height
        val supplierBodyCy = (supplierBodyTop + supplierBodyBottom) / 2f

        val dx = supplierCx - clientCx
        val dy = supplierBodyCy - clientBodyCy

        return if (kotlin.math.abs(dy) >= kotlin.math.abs(dx)) {
            if (dy > 0f) {
                // supplier is below client
                PackageEndpoints(
                    source = Point(x = clientCx, y = clientBodyBottom),
                    target = Point(x = supplierCx, y = supplierBodyTop),
                    vertical = true,
                )
            } else {
                // supplier is above client
                PackageEndpoints(
                    source = Point(x = clientCx, y = clientBodyTop),
                    target = Point(x = supplierCx, y = supplierBodyBottom),
                    vertical = true,
                )
            }
        } else {
            if (dx > 0f) {
                // supplier is to the right
                PackageEndpoints(
                    source = Point(x = client.origin.x + client.size.width, y = clientBodyCy),
                    target = Point(x = supplier.origin.x, y = supplierBodyCy),
                    vertical = false,
                )
            } else {
                // supplier is to the left
                PackageEndpoints(
                    source = Point(x = client.origin.x, y = clientBodyCy),
                    target = Point(x = supplier.origin.x + supplier.size.width, y = supplierBodyCy),
                    vertical = false,
                )
            }
        }
    }

    /**
     * Builds an orthogonal [EdgeRoute.OrthogonalRounded] that leaves the source
     * body boundary, detours through a gutter past the [obstacles] band and
     * re-enters the target body boundary — so it never crosses an intervening
     * package. The gutter side is chosen on whichever flank of the obstacle band
     * stays inside the [canvas] and is closest to the source/target centre line.
     */
    private fun routeAroundPackages(
        ep: PackageEndpoints,
        obstacles: List<Rect>,
        canvas: Size,
    ): EdgeRoute {
        val gutter = PACKAGE_OBSTACLE_GUTTER
        val margin = PACKAGE_OBSTACLE_MARGIN
        val obsLeft = obstacles.minOf { it.origin.x }
        val obsRight = obstacles.maxOf { it.origin.x + it.size.width }
        val obsTop = obstacles.minOf { it.origin.y }
        val obsBottom = obstacles.maxOf { it.origin.y + it.size.height }

        val waypoints: List<Point> =
            if (ep.vertical) {
                val center = (ep.source.x + ep.target.x) / 2f
                val leftX = obsLeft - gutter
                val rightX = obsRight + gutter
                val leftOk = leftX >= margin
                val rightOk = rightX <= canvas.width - margin
                val corridorX =
                    when {
                        leftOk && rightOk -> if (kotlin.math.abs(leftX - center) <= kotlin.math.abs(rightX - center)) leftX else rightX
                        leftOk -> leftX
                        rightOk -> rightX
                        else ->
                            if (kotlin.math.abs(leftX - center) <= kotlin.math.abs(rightX - center)) {
                                leftX.coerceAtLeast(margin)
                            } else {
                                rightX.coerceAtMost(canvas.width - margin)
                            }
                    }
                val downward = ep.target.y >= ep.source.y
                val edgeNearSource = if (downward) obsTop else obsBottom
                val edgeNearTarget = if (downward) obsBottom else obsTop
                val yA = (ep.source.y + edgeNearSource) / 2f
                val yB = (ep.target.y + edgeNearTarget) / 2f
                listOf(
                    Point(x = ep.source.x, y = yA),
                    Point(x = corridorX, y = yA),
                    Point(x = corridorX, y = yB),
                    Point(x = ep.target.x, y = yB),
                )
            } else {
                val center = (ep.source.y + ep.target.y) / 2f
                val topY = obsTop - gutter
                val bottomY = obsBottom + gutter
                val topOk = topY >= margin
                val bottomOk = bottomY <= canvas.height - margin
                val corridorY =
                    when {
                        topOk && bottomOk -> if (kotlin.math.abs(topY - center) <= kotlin.math.abs(bottomY - center)) topY else bottomY
                        topOk -> topY
                        bottomOk -> bottomY
                        else ->
                            if (kotlin.math.abs(topY - center) <= kotlin.math.abs(bottomY - center)) {
                                topY.coerceAtLeast(margin)
                            } else {
                                bottomY.coerceAtMost(canvas.height - margin)
                            }
                    }
                val rightward = ep.target.x >= ep.source.x
                val edgeNearSource = if (rightward) obsLeft else obsRight
                val edgeNearTarget = if (rightward) obsRight else obsLeft
                val xA = (ep.source.x + edgeNearSource) / 2f
                val xB = (ep.target.x + edgeNearTarget) / 2f
                listOf(
                    Point(x = xA, y = ep.source.y),
                    Point(x = xA, y = corridorY),
                    Point(x = xB, y = corridorY),
                    Point(x = xB, y = ep.target.y),
                )
            }

        // cornerRadiusPx = 0f: the edge renderer applies its own rounding (Spec Z4),
        // mirroring the ELK ResultMapper convention.
        return EdgeRoute.OrthogonalRounded(
            source = ep.source,
            target = ep.target,
            waypoints = waypoints,
            cornerRadiusPx = 0f,
        )
    }

    /** `true` when [p] lies inside (or on the border of) the axis-aligned [r]. */
    private fun rectContains(
        r: Rect,
        p: Point,
    ): Boolean =
        p.x >= r.origin.x &&
            p.x <= r.origin.x + r.size.width &&
            p.y >= r.origin.y &&
            p.y <= r.origin.y + r.size.height

    /**
     * Liang–Barsky segment/AABB clip test: `true` when the segment `p0→p1`
     * intersects the interior of the axis-aligned rectangle [r].
     */
    private fun segmentIntersectsRect(
        p0: Point,
        p1: Point,
        r: Rect,
    ): Boolean {
        val xMin = r.origin.x
        val yMin = r.origin.y
        val xMax = r.origin.x + r.size.width
        val yMax = r.origin.y + r.size.height
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        var t0 = 0f
        var t1 = 1f
        val edges =
            arrayOf(
                -dx to (p0.x - xMin),
                dx to (xMax - p0.x),
                -dy to (p0.y - yMin),
                dy to (yMax - p0.y),
            )
        for ((p, q) in edges) {
            if (p == 0f) {
                if (q < 0f) return false // parallel and outside this slab
            } else {
                val t = q / p
                if (p < 0f) {
                    if (t > t1) return false
                    if (t > t0) t0 = t
                } else {
                    if (t < t0) return false
                    if (t < t1) t1 = t
                }
            }
        }
        return t0 < t1
    }

    /** Abstand des Umweg-Korridors zur Hindernis-Paketbande, wenn eine
     *  Paket-Abhängigkeit ein dazwischenliegendes Paket umrouten muss. */
    private const val PACKAGE_OBSTACLE_GUTTER: Float = 24f

    /** Mindestabstand des Umweg-Korridors zum Canvas-Rand, damit die Kante
     *  nicht aus dem Diagramm-Rahmen herausläuft. */
    private const val PACKAGE_OBSTACLE_MARGIN: Float = 8f

    /** Höhe der Folder-Tab-Lasche eines UML-Pakets. Muss mit dem Top-Padding
     *  in `UmlLayoutBridge.PACKAGE_GROUP_INSETS` zusammenpassen (18 px Tab +
     *  10 px Atemluft = 28 px Top-Insets). */
    private const val PACKAGE_TAB_HEIGHT: Float = 18f

    /** Höhe der vertikalen Aussparung unter der Lasche, bevor die
     *  Tab-Linie das obere Pakets-Rechteck schneidet. */
    private const val PACKAGE_TAB_GAP: Float = 0f

    /** Approximation der Textbreite pro Zeichen für den Folder-Tab-Namen
     *  (12 px Schriftgröße, system-ui). Für die Tab-Breite ausreichend
     *  großzügig, damit auch breite Buchstaben passen. */
    private const val PACKAGE_TAB_CHAR_WIDTH: Float = 7.5f

    /** Mindestbreite des Folder-Tabs, damit auch sehr kurze Paketnamen
     *  (z. B. `ui`) eine sichtbare Lasche bekommen. */
    private const val PACKAGE_TAB_MIN_WIDTH: Float = 56f

    /**
     * Renders a single UML package shape (folder tab + main rectangle) at the
     * given layout origin. Tab sits flush with the package's top-left corner,
     * carries the package name, and the main body extends from `(0, tabH)` to
     * `(gw, gh)`. The layout bridge reserves `PACKAGE_GROUP_INSETS.top` px so
     * that contained classifiers do not overlap the tab area.
     */
    private fun renderPackageGroup(
        pkg: UmlPackage,
        gx: Float,
        gy: Float,
        gw: Float,
        gh: Float,
        @Suppress("UNUSED_PARAMETER") theme: dev.kuml.renderer.theme.core.KumlTheme,
        nodesBuilder: SvgBuilder,
    ) {
        val tabH = PACKAGE_TAB_HEIGHT
        val tabW =
            (pkg.name.length * PACKAGE_TAB_CHAR_WIDTH + 16f)
                .coerceAtLeast(PACKAGE_TAB_MIN_WIDTH)
                .coerceAtMost(gw - 4f)
        nodesBuilder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to xmlEscapeAttr("package-${pkg.id}"),
                    "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                ),
        ) {
            // Tab (top-left)
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "x" to "0",
                        "y" to "0",
                        "width" to fmt(tabW),
                        "height" to fmt(tabH),
                        "class" to "kuml-system",
                    ),
            )
            // Main body — sits flush below the tab on its left side and
            // extends the full group width on its right. Top edge stops at
            // tabH on the left half, drops down on the tab's right edge,
            // then runs across to the right side.
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "x" to "0",
                        "y" to fmt(tabH + PACKAGE_TAB_GAP),
                        "width" to fmt(gw),
                        "height" to fmt(gh - tabH - PACKAGE_TAB_GAP),
                        "class" to "kuml-system",
                    ),
            )
            // Package name centered in the tab
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-title",
                        "x" to fmt(tabW / 2f),
                        "y" to fmt(tabH - 5f),
                        "text-anchor" to "middle",
                    ),
            ) { text(pkg.name) }
        }
    }

    /**
     * Renders a UML Use-Case subject (system boundary) as an SVG rectangle with
     * the subject name as a label in the top-left corner.
     *
     * The top-padding reserved by [dev.kuml.layout.bridge.UmlLayoutBridge.USE_CASE_SUBJECT_INSETS]
     * (28 px) gives exactly enough room for the name text (baseline at y = 18)
     * plus 10 px breathing space before the first contained use-case ellipse.
     */
    private fun renderSubjectGroup(
        subject: UmlUseCaseSubject,
        gx: Float,
        gy: Float,
        gw: Float,
        gh: Float,
        theme: dev.kuml.renderer.theme.core.KumlTheme,
        nodesBuilder: SvgBuilder,
    ) {
        nodesBuilder.tag(
            name = "g",
            attrs =
                mapOf(
                    "id" to xmlEscapeAttr("subject-${subject.id}"),
                    "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                ),
        ) {
            tag(
                name = "rect",
                attrs =
                    mapOf(
                        "width" to fmt(gw),
                        "height" to fmt(gh),
                        "class" to "kuml-system",
                        "rx" to fmt(theme.borders.cornerRadiusPx),
                        "ry" to fmt(theme.borders.cornerRadiusPx),
                    ),
            )
            // Subject name in the top-left corner, inside the top-padding area
            tag(
                name = "text",
                attrs =
                    mapOf(
                        "class" to "kuml-title",
                        "x" to "8",
                        "y" to "18",
                        "text-anchor" to "start",
                    ),
            ) { text(subject.name) }
        }
    }

    /**
     * Builds a flat `id → KumlElement` map by walking each diagram element
     * recursively into `UmlPackage.members`. Without this, the renderer's
     * dispatcher would miss every classifier declared inside `packageOf { … }`
     * because such members are NOT in `KumlDiagram.elements`.
     */
    internal fun buildKumlElementIndex(elements: List<KumlElement>): Map<String, KumlElement> {
        val out = mutableMapOf<String, KumlElement>()

        fun visit(element: KumlElement) {
            out[element.id] = element
            if (element is UmlPackage) {
                element.members.forEach { visit(it) }
            }
            if (element is UmlComponent) {
                // V2.0.47 — nested components werden ebenfalls in den Index
                // aufgenommen. Damit findet der ComponentPortEdgeClipper
                // auch Connectors zwischen Ports von verschachtelten
                // Komponenten (analog zur Rekursion in
                // UmlLayoutBridge.collectComponentPorts).
                element.nestedComponents.forEach { visit(it) }
            }
            if (element is dev.kuml.uml.UmlInstanceSpecification) {
                // UML-0055: instances nested in a node instance are not in diagram.elements.
                element.deployedInstances.forEach { visit(it) }
            }
            if (element is UmlNode) {
                // Deployment: verschachtelte Kind-Nodes und Artefakte in den Index
                // aufnehmen, damit der Renderer sie in der LayoutResult.nodes-Schleife
                // findet. Ohne diese Rekursion bleiben children/artifacts unsichtbar,
                // weil sie nicht direkt in diagram.elements auftauchen.
                element.children.forEach { visit(it) }
                element.artifacts.forEach { visit(it) }
            }
        }
        elements.forEach { visit(it) }
        return out
    }

    /** Same recursion as [buildKumlElementIndex], but narrowed to packages —
     *  used to look up the originating UmlPackage for each LayoutGroup so the
     *  renderer can draw the folder tab + name. */
    private fun collectUmlPackages(elements: List<KumlElement>): Map<String, UmlPackage> {
        val out = mutableMapOf<String, UmlPackage>()

        fun visit(element: KumlElement) {
            if (element is UmlPackage) {
                out[element.id] = element
                element.members.filterIsInstance<UmlNamedElement>().forEach { member -> visit(member) }
            }
        }
        elements.forEach { visit(it) }
        return out
    }

    /**
     * V2.0.46 — Baut den Activity-Shape-Index für den
     * [dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper] aus den Diagramm-
     * Elementen plus dem (bereits effektiven) Layout-Result. Pro
     * [dev.kuml.uml.UmlActivityNode] bzw.
     * [dev.kuml.uml.UmlInteractionOverviewFrame] wird die geometrische Form
     * (Rectangle / Circle / Diamond) und die Bounding-Box mit appliziertem
     * Padding-Shift (`+ paddingPx`, gleiche Verschiebung wie [shiftRoute])
     * ermittelt.
     *
     * Activity-Kind → Form-Mapping spiegelt die SVG-Routine
     * `dev.kuml.io.svg.uml.renderUmlActivityNode`:
     *  - DECISION / MERGE → Raute (bounds-füllendes Polygon)
     *  - INITIAL / ACTIVITY_FINAL / FLOW_FINAL → Kreis mit dem **fixen**
     *    Radius der jeweiligen Renderer-Konstante (10 px für Initial /
     *    Flow-Final, 12 px für Activity-Final — siehe `UmlV11Svg.kt`).
     *    Wir übergeben die Renderer-Konstanten 1:1 an den Clipper, damit
     *    Pfeile genau am sichtbaren Kreisrand enden.
     *  - ACTION / OBJECT / FORK / JOIN → Rechteck (ELK liefert ohnehin
     *    schon korrekte Endpunkte, der Snap ist idempotent).
     *
     * Interaction-Overview-Kind → Form-Mapping spiegelt
     * `dev.kuml.io.svg.uml.renderUmlInteractionOverviewFrame`:
     *  - DECISION / MERGE → Raute
     *  - INITIAL → Kreis mit Radius 10 px (`r="10"`)
     *  - FINAL → Kreis mit Außenradius 12 px (`r="12"`)
     *  - INTERACTION_REF → gerundetes Rechteck (Bounding-Box ≈ Shape, der
     *    Clipper ist hier idempotent, aber wir tragen den Knoten ein damit
     *    die kombinierten Kanten ref ↔ initial/final beidseitig clipped
     *    werden — gerade Source bzw. Target an einem Kreis braucht den
     *    Snap).
     */
    private fun buildActivityShapeIndex(
        elements: List<dev.kuml.core.model.KumlElement>,
        layoutResult: LayoutResult,
        paddingPx: Float,
    ): Map<String, dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape> {
        val activityKindById: Map<String, dev.kuml.uml.UmlActivityNodeKind> =
            elements
                .filterIsInstance<dev.kuml.uml.UmlActivityNode>()
                .associate { it.id to it.kind }
        val interactionFrameKindById: Map<String, dev.kuml.uml.UmlInteractionFrameKind> =
            elements
                .filterIsInstance<dev.kuml.uml.UmlInteractionOverviewFrame>()
                .associate { it.id to it.kind }
        if (activityKindById.isEmpty() && interactionFrameKindById.isEmpty()) return emptyMap()
        return buildMap {
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shiftedBounds =
                    nodeLayout.bounds.copy(
                        origin =
                            nodeLayout.bounds.origin.copy(
                                x = nodeLayout.bounds.origin.x + paddingPx,
                                y = nodeLayout.bounds.origin.y + paddingPx,
                            ),
                    )
                val shape: dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape? =
                    when {
                        activityKindById.containsKey(nodeId.value) ->
                            when (activityKindById.getValue(nodeId.value)) {
                                dev.kuml.uml.UmlActivityNodeKind.DECISION,
                                dev.kuml.uml.UmlActivityNodeKind.MERGE,
                                ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Diamond(
                                        bounds = shiftedBounds,
                                    )
                                dev.kuml.uml.UmlActivityNodeKind.INITIAL ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                        bounds = shiftedBounds,
                                        radiusPx = UML_ACTIVITY_INITIAL_RADIUS_PX,
                                    )
                                dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_FINAL ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                        bounds = shiftedBounds,
                                        radiusPx = UML_ACTIVITY_FINAL_OUTER_RADIUS_PX,
                                    )
                                dev.kuml.uml.UmlActivityNodeKind.FLOW_FINAL ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                        bounds = shiftedBounds,
                                        radiusPx = UML_ACTIVITY_FLOWFINAL_RADIUS_PX,
                                    )
                                dev.kuml.uml.UmlActivityNodeKind.ACTION,
                                dev.kuml.uml.UmlActivityNodeKind.CALL_BEHAVIOR,
                                // Wave 79: top and bottom of the signal shapes and the hourglass box are straight.
                                dev.kuml.uml.UmlActivityNodeKind.SEND_SIGNAL,
                                dev.kuml.uml.UmlActivityNodeKind.ACCEPT_EVENT,
                                dev.kuml.uml.UmlActivityNodeKind.ACCEPT_TIME_EVENT,
                                dev.kuml.uml.UmlActivityNodeKind.CREATE_OBJECT,
                                dev.kuml.uml.UmlActivityNodeKind.DESTROY_OBJECT,
                                dev.kuml.uml.UmlActivityNodeKind.READ_SELF,
                                dev.kuml.uml.UmlActivityNodeKind.VALUE_SPECIFICATION,
                                dev.kuml.uml.UmlActivityNodeKind.RAISE_EXCEPTION,
                                dev.kuml.uml.UmlActivityNodeKind.BROADCAST_SIGNAL,
                                dev.kuml.uml.UmlActivityNodeKind.READ_VARIABLE,
                                dev.kuml.uml.UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                                dev.kuml.uml.UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                                dev.kuml.uml.UmlActivityNodeKind.CLEAR_VARIABLE,
                                dev.kuml.uml.UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                                dev.kuml.uml.UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                                dev.kuml.uml.UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                                dev.kuml.uml.UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                                dev.kuml.uml.UmlActivityNodeKind.READ_LINK,
                                dev.kuml.uml.UmlActivityNodeKind.CREATE_LINK,
                                dev.kuml.uml.UmlActivityNodeKind.DESTROY_LINK,
                                dev.kuml.uml.UmlActivityNodeKind.CLEAR_ASSOCIATION,
                                dev.kuml.uml.UmlActivityNodeKind.CONDITIONAL_NODE,
                                dev.kuml.uml.UmlActivityNodeKind.LOOP_NODE,
                                dev.kuml.uml.UmlActivityNodeKind.SEQUENCE_NODE,
                                dev.kuml.uml.UmlActivityNodeKind.OBJECT,
                                dev.kuml.uml.UmlActivityNodeKind.DATA_STORE,
                                dev.kuml.uml.UmlActivityNodeKind.ACTIVITY_PARAMETER,
                                dev.kuml.uml.UmlActivityNodeKind.FORK,
                                dev.kuml.uml.UmlActivityNodeKind.JOIN,
                                ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Rectangle(
                                        bounds = shiftedBounds,
                                    )
                            }
                        interactionFrameKindById.containsKey(nodeId.value) ->
                            when (interactionFrameKindById.getValue(nodeId.value)) {
                                dev.kuml.uml.UmlInteractionFrameKind.DECISION,
                                dev.kuml.uml.UmlInteractionFrameKind.MERGE,
                                ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Diamond(
                                        bounds = shiftedBounds,
                                    )
                                dev.kuml.uml.UmlInteractionFrameKind.INITIAL ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                        bounds = shiftedBounds,
                                        radiusPx = UML_INTERACTION_INITIAL_RADIUS_PX,
                                    )
                                dev.kuml.uml.UmlInteractionFrameKind.FINAL ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle(
                                        bounds = shiftedBounds,
                                        radiusPx = UML_INTERACTION_FINAL_OUTER_RADIUS_PX,
                                    )
                                dev.kuml.uml.UmlInteractionFrameKind.INTERACTION_REF ->
                                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Rectangle(
                                        bounds = shiftedBounds,
                                    )
                            }
                        else -> null
                    }
                if (shape != null) put(nodeId.value, shape)
            }
        }
    }

    /**
     * Wave D1: the exception handlers of all activities as drawings in drawn coordinates. The route comes from the
     * `umlHandler:` layout edge, is clipped to the node shapes and ends on the exception input pin of the body if that pin can
     * be placed; a handler without layout edge is not drawn (validation reports invalid handlers).
     */
    private fun collectExceptionHandlerDrawings(
        elements: Collection<Any?>,
        layout: dev.kuml.layout.LayoutResult,
        shapes: Map<String, dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape>,
        padding: Float,
    ): List<dev.kuml.io.svg.uml.UmlHandlerDrawing> {
        val activities = elements.filterIsInstance<dev.kuml.uml.UmlActivity>()
        if (activities.none { it.exceptionHandlers.isNotEmpty() }) return emptyList()
        val nodesById = elements.filterIsInstance<dev.kuml.uml.UmlActivityNode>().associateBy { it.id }
        val out = mutableListOf<dev.kuml.io.svg.uml.UmlHandlerDrawing>()
        for (activity in activities) {
            for (h in activity.exceptionHandlers.take(dev.kuml.uml.UmlExceptionHandler.MAX_PER_ACTIVITY)) {
                val raw =
                    layout.edges[
                        dev.kuml.layout.EdgeId(
                            dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry
                                .edgeId(h),
                        ),
                    ] ?: continue
                val clipped =
                    dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.clip(
                        route = shiftRoute(route = raw, dx = padding),
                        sourceShape = shapes[h.protectedNodeId],
                        targetShape = shapes[h.handlerBodyId],
                    )
                var pts =
                    dev.kuml.io.svg.uml
                        .routePoints(clipped)
                val body = nodesById[h.handlerBodyId]
                val bodyBounds =
                    layout.nodes[dev.kuml.layout.NodeId(h.handlerBodyId)]?.bounds?.let {
                        it.copy(origin = it.origin.copy(x = it.origin.x + padding, y = it.origin.y + padding))
                    }
                val pin =
                    dev.kuml.io.svg.uml.UmlActivityPinBinding.attachment(
                        node = body,
                        bounds = bodyBounds,
                        pinId = h.exceptionInputPinId,
                        expected = dev.kuml.uml.UmlPinDirection.IN,
                    )
                if (pin != null && pts.size >= 2) {
                    // Arrive at the pin from the left, along the body's side: out of the node, across, down, then a short straight stub.
                    val pinY = pin.rect.origin.y + pin.rect.size.height / 2f
                    val tip = dev.kuml.layout.Point(x = pin.rect.origin.x, y = pinY)
                    val stubX = tip.x - dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry.PIN_STUB
                    val first = pts.first()
                    val dropY = first.y + dev.kuml.layout.bridge.uml.UmlExceptionHandlerGeometry.EXIT_DROP
                    pts =
                        if (pinY > dropY) {
                            listOf(
                                first,
                                dev.kuml.layout.Point(x = first.x, y = dropY),
                                dev.kuml.layout.Point(x = stubX, y = dropY),
                                dev.kuml.layout.Point(x = stubX, y = pinY),
                                tip,
                            )
                        } else {
                            listOf(first, dev.kuml.layout.Point(x = stubX, y = pinY), tip)
                        }
                }
                out +=
                    dev.kuml.io.svg.uml.UmlHandlerDrawing(
                        handler = h,
                        route = pts,
                        protectedLabel = nodesById[h.protectedNodeId]?.name?.ifBlank { h.protectedNodeId } ?: h.protectedNodeId,
                        bodyLabel = body?.name?.ifBlank { h.handlerBodyId } ?: h.handlerBodyId,
                    )
            }
        }
        return out
    }

    internal fun shiftRoute(
        route: dev.kuml.layout.EdgeRoute,
        dx: Float,
        dy: Float = dx,
    ): dev.kuml.layout.EdgeRoute {
        fun dev.kuml.layout.Point.shift() = dev.kuml.layout.Point(x = x + dx, y = y + dy)
        return when (route) {
            is dev.kuml.layout.EdgeRoute.Direct ->
                route.copy(source = route.source.shift(), target = route.target.shift())
            is dev.kuml.layout.EdgeRoute.OrthogonalRounded ->
                route.copy(
                    source = route.source.shift(),
                    target = route.target.shift(),
                    waypoints = route.waypoints.map { it.shift() },
                )
            is dev.kuml.layout.EdgeRoute.TreeRounded ->
                route.copy(
                    source = route.source.shift(),
                    target = route.target.shift(),
                    waypoints = route.waypoints.map { it.shift() },
                )
            is dev.kuml.layout.EdgeRoute.Bezier ->
                route.copy(
                    source = route.source.shift(),
                    target = route.target.shift(),
                    controlPoints = route.controlPoints.map { it.shift() },
                )
        }
    }

    private fun fmt(v: Float): String = fmt2(v)

    // ── BPMN content margins ───────────────────────────────────────────────────

    /**
     * Draws the planned labels of events, gateways, data stores and data objects above all edges. The halo takes the colour of the area the label lies
     * on: the node fill inside a sub-process or pool, else the page background.
     */
    private fun renderBpmnSymbolLabels(
        elementIndex: Map<String, KumlElement>,
        layoutResult: LayoutResult,
        filledGroupIds: Set<String>,
        theme: KumlTheme,
        padding: Float,
        builder: SvgBuilder,
    ) {
        val filled = layoutResult.groups.filterKeys { it.value in filledGroupIds }.values
        for ((nodeId, nodeLayout) in layoutResult.nodes) {
            val box = nodeLayout.labels[BpmnLayoutRefinement.NODE_LABEL_KEY] ?: continue
            val name =
                when (val element = elementIndex[nodeId.value]) {
                    is dev.kuml.bpmn.model.BpmnFlowNode -> element.name
                    is dev.kuml.bpmn.model.BpmnDataObject -> element.name
                    is dev.kuml.bpmn.model.BpmnDataStore -> element.name
                    else -> null
                } ?: continue
            val cx = box.origin.x + box.size.width / 2f
            val cy = box.origin.y + box.size.height / 2f
            val inside =
                filled.any {
                    val b = it.bounds
                    cx >= b.origin.x && cx <= b.origin.x + b.size.width && cy >= b.origin.y && cy <= b.origin.y + b.size.height
                }
            dev.kuml.io.svg.bpmn.renderBpmnSymbolLabel(
                elementId = nodeId.value,
                label = name,
                box = box.copy(origin = Point(x = box.origin.x + padding, y = box.origin.y + padding)),
                haloFill = if (inside) theme.colors.effectiveNodeFill.toHex() else theme.colors.background.toHex(),
                theme = theme,
                builder = builder,
            )
        }
    }

    /**
     * How far anything the BPMN renderer draws (edge labels, symbol labels, moved notes, nodes, groups, routes)
     * reaches beyond the layout canvas, per side: `[left, top, right, bottom]` in px (each >= 0).
     */
    private fun bpmnContentMargins(
        elements: Collection<KumlElement>,
        layoutResult: LayoutResult,
    ): FloatArray {
        var minX = 0f
        var minY = 0f
        var maxX = layoutResult.canvas.width
        var maxY = layoutResult.canvas.height

        fun add(
            x0: Float,
            y0: Float,
            x1: Float,
            y1: Float,
        ) {
            if (!x0.isFinite() || !y0.isFinite() || !x1.isFinite() || !y1.isFinite()) return
            minX = minOf(minX, x0)
            minY = minOf(minY, y0)
            maxX = maxOf(maxX, x1)
            maxY = maxOf(maxY, y1)
        }

        fun add(r: Rect) = add(x0 = r.origin.x, y0 = r.origin.y, x1 = r.origin.x + r.size.width, y1 = r.origin.y + r.size.height)

        layoutResult.nodes.values.forEach { node ->
            add(node.bounds)
            node.labels.values.forEach { add(it) }
        }
        layoutResult.groups.values.forEach { add(it.bounds) }
        val index = elements.associateBy { it.id }
        for ((edgeId, route) in layoutResult.edges) {
            val label =
                when (val element = index[edgeId.value]) {
                    is dev.kuml.bpmn.model.SequenceFlow ->
                        dev.kuml.io.svg.bpmn.edge
                            .sequenceFlowLabel(flow = element, route = route)
                    is dev.kuml.bpmn.model.MessageFlow ->
                        dev.kuml.io.svg.bpmn.edge
                            .messageFlowLabel(flow = element, route = route)
                    else -> null
                }
            label?.let { add(it.box()) }
        }
        return floatArrayOf(-minX, -minY, maxX - layoutResult.canvas.width, maxY - layoutResult.canvas.height)
    }

    /**
     * Returns a copy of [layoutResult] with all content shifted by ([left], [top])
     * and the canvas inflated by the per-side margins, so out-of-footprint labels
     * fit inside the viewBox. The symmetric [SvgRenderOptions.paddingPx] is still
     * applied on top by the caller / [SvgDocument].
     */
    private fun applyCanvasMargins(
        layoutResult: LayoutResult,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): LayoutResult {
        if (left == 0f && top == 0f && right == 0f && bottom == 0f) return layoutResult

        fun Rect.shifted() = copy(origin = Point(x = origin.x + left, y = origin.y + top))
        return layoutResult.copy(
            canvas =
                dev.kuml.layout.Size(
                    width = layoutResult.canvas.width + left + right,
                    height = layoutResult.canvas.height + top + bottom,
                ),
            nodes =
                layoutResult.nodes.mapValues { (_, n) ->
                    n.copy(
                        bounds = n.bounds.shifted(),
                        ports = n.ports.mapValues { (_, p) -> Point(x = p.x + left, y = p.y + top) },
                        labels = n.labels.mapValues { (_, r) -> r.shifted() },
                    )
                },
            groups = layoutResult.groups.mapValues { (_, g) -> g.copy(bounds = g.bounds.shifted()) },
            edges = layoutResult.edges.mapValues { (_, r) -> shiftRoute(route = r, dx = left, dy = top) },
        )
    }

    /**
     * Anteil von `min(halfW, halfH)`, den die SysML-2-Pseudo-Knoten (Initial
     * / Final / FlowFinal) als Außenradius gezeichnet bekommen — spiegelt die
     * Renderer-Konstanten in [dev.kuml.io.svg.sysml2.renderActionDefinition]
     * (0.45 für Final/FlowFinal, 0.40 für Initial). 0.45 ist der gemeinsame
     * Andock-Radius (V2.0.46); siehe KDoc auf
     * [dev.kuml.io.svg.sysml2.Sysml2ActivityEdgeClipper.Shape.Circle].
     */
    private const val SYSML2_PSEUDO_RADIUS_FACTOR: Float = 0.45f

    /**
     * Renderer-Konstanten der UML-1.1-Activity-Pseudo-Knoten — spiegeln
     * die hard-coded Radien in `dev.kuml.io.svg.uml.renderUmlActivityNode`
     * (Initial r=10, Activity-Final äußerer r=12, Flow-Final r=10).
     * Der Edge-Clipper braucht die exakten Pixel-Radien, weil die
     * Bounding-Box (28×28 ab V2.0.46) den sichtbaren Kreis nicht
     * tangential berührt — wir docken am tatsächlich gezeichneten
     * Kreisrand an, nicht an der Bounding-Box-Kante.
     */
    private const val UML_ACTIVITY_INITIAL_RADIUS_PX: Float = 10f
    private const val UML_ACTIVITY_FINAL_OUTER_RADIUS_PX: Float = 12f
    private const val UML_ACTIVITY_FLOWFINAL_RADIUS_PX: Float = 10f

    /**
     * Renderer-Konstanten der UML-1.1-Interaction-Overview-Pseudo-Knoten
     * — spiegeln die hard-coded Radien in
     * `dev.kuml.io.svg.uml.renderUmlInteractionOverviewFrame`
     * (Initial r=10, Final äußerer r=12). Werden vom Edge-Clipper
     * verwendet, damit Pfeile genau am sichtbaren Kreisrand und nicht
     * an der ELK-Bounding-Box-Kante enden (Vault-Feedback aus
     * [[03 Bereiche/kUML/Beispiele/22 UML Interaction Overview – Order Process]]).
     */
    private const val UML_INTERACTION_INITIAL_RADIUS_PX: Float = 10f
    private const val UML_INTERACTION_FINAL_OUTER_RADIUS_PX: Float = 12f

    /**
     * Plans the C4 relationship labels (PAL wave 2G-b) and grows / shifts the layout so that every planned label
     * rectangle lies inside the canvas. Returns the (possibly grown) layout and the plan, both in layout coordinates
     * (canvas padding is added when drawing). The plan is translation invariant, so it is simply recomputed after a shift.
     */
    private fun c4FitLabels(
        model: C4Model,
        layoutResult: LayoutResult,
        theme: KumlTheme,
    ): Pair<LayoutResult, dev.kuml.io.svg.c4.C4LabelPlan> {
        val relationships = model.relationships.associateBy { it.id }
        val edges =
            layoutResult.edges.keys.mapNotNull { id ->
                val rel = relationships[id.value] ?: return@mapNotNull null
                dev.kuml.io.svg.c4.C4LabelEdge(
                    id = id.value,
                    sourceId = rel.source,
                    targetId = rel.target,
                    text =
                        dev.kuml.io.svg.c4
                            .c4RelationshipLabel(rel),
                )
            }

        fun planFor(l: LayoutResult) =
            dev.kuml.io.svg.c4.C4EdgeLabelPlan.plan(
                routes = l.edges.entries.associate { it.key.value to it.value },
                nodes = l.nodes.entries.associate { it.key.value to it.value.bounds },
                edges = edges,
                fontSizePx = theme.typography.small.sizePt,
            )

        var layout = layoutResult
        var plan = planFor(layout)
        if (plan.placed.isNotEmpty()) {
            val rects = plan.placed.values.map { it.rect }
            val dx = maxOf(0f, -rects.minOf { it.origin.x })
            val dy = maxOf(0f, -rects.minOf { it.origin.y })
            if (dx > 0f || dy > 0f) {
                layout = c4ShiftLayout(layoutResult = layout, dx = dx, dy = dy)
                plan = planFor(layout)
            }
            val maxRight = plan.placed.values.maxOf { it.rect.origin.x + it.rect.size.width }
            val maxBottom = plan.placed.values.maxOf { it.rect.origin.y + it.rect.size.height }
            val growW = maxOf(0f, maxRight - layout.canvas.width)
            val growH = maxOf(0f, maxBottom - layout.canvas.height)
            if (growW > 0f || growH > 0f) {
                layout =
                    layout.copy(canvas = layout.canvas.copy(width = layout.canvas.width + growW, height = layout.canvas.height + growH))
            }
        }
        // PAL wave E2 (16b): the canvas is the tight content box (nodes, notes, groups, edges, planned labels); the
        // renderer padding then is the one and only outer margin on every side.
        val box = c4ContentBox(layout = layout, plan = plan)
        if (box != null && (box[0] != 0f || box[1] != 0f || box[2] != layout.canvas.width || box[3] != layout.canvas.height)) {
            layout = c4ShiftLayout(layoutResult = layout, dx = -box[0], dy = -box[1])
            layout = layout.copy(canvas = Size(width = box[2] - box[0], height = box[3] - box[1]))
            plan = planFor(layout)
        }
        return layout to plan
    }

    /** `[minX, minY, maxX, maxY]` of everything a C4 canvas has to hold, or null for an empty layout. */
    private fun c4ContentBox(
        layout: LayoutResult,
        plan: dev.kuml.io.svg.c4.C4LabelPlan,
    ): FloatArray? {
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE

        fun add(
            x: Float,
            y: Float,
        ) {
            x0 = minOf(x0, x)
            y0 = minOf(y0, y)
            x1 = maxOf(x1, x)
            y1 = maxOf(y1, y)
        }

        fun addRect(r: dev.kuml.layout.Rect) {
            add(x = r.origin.x, y = r.origin.y)
            add(x = r.origin.x + r.size.width, y = r.origin.y + r.size.height)
        }
        layout.nodes.values.forEach { addRect(it.bounds) }
        layout.groups.values.forEach { addRect(it.bounds) }
        plan.placed.values.forEach { addRect(it.rect) }
        for (route in layout.edges.values) {
            add(x = route.source.x, y = route.source.y)
            add(x = route.target.x, y = route.target.y)
            when (route) {
                is dev.kuml.layout.EdgeRoute.OrthogonalRounded -> route.waypoints.forEach { add(x = it.x, y = it.y) }
                is dev.kuml.layout.EdgeRoute.TreeRounded -> route.waypoints.forEach { add(x = it.x, y = it.y) }
                else -> Unit
            }
        }
        return if (x0 > x1) null else floatArrayOf(x0, y0, x1, y1)
    }

    private fun c4ShiftLayout(
        layoutResult: LayoutResult,
        dx: Float,
        dy: Float,
    ): LayoutResult =
        layoutResult.copy(
            canvas = layoutResult.canvas.copy(width = layoutResult.canvas.width + dx, height = layoutResult.canvas.height + dy),
            nodes =
                layoutResult.nodes.mapValues { (_, n) ->
                    n.copy(
                        bounds = n.bounds.copy(origin = n.bounds.origin.copy(x = n.bounds.origin.x + dx, y = n.bounds.origin.y + dy)),
                        ports = n.ports.mapValues { (_, p) -> p.copy(x = p.x + dx, y = p.y + dy) },
                    )
                },
            edges = layoutResult.edges.mapValues { (_, r) -> shiftRoute(route = r, dx = dx, dy = dy) },
            groups =
                layoutResult.groups.mapValues { (_, g) ->
                    g.copy(bounds = g.bounds.copy(origin = g.bounds.origin.copy(x = g.bounds.origin.x + dx, y = g.bounds.origin.y + dy)))
                },
        )

    /**
     * Pick the wider of an edge's stereotype / plain-label texts for the
     * [Sysml2EdgeRenderer.computeLabelStackIndices] clustering decision.
     *
     * Bbox-overlap clustering errs on the side of safety: when an edge
     * carries both a stereotype like `«derive»` and a plain `[guard]`, we
     * pick whichever string would paint the wider background rectangle.
     * Picking the shorter one would under-estimate the rectangle and miss
     * overlaps; picking a concatenation would over-estimate (the renderer
     * stacks the two labels on top of each other, not side by side).
     *
     * Returns `null` if neither slot is populated — the renderer's
     * "no-label early return" path is taken and clustering treats this edge
     * as zero-width.
     */
    private fun widestLabelText(meta: dev.kuml.sysml2.edge.Sysml2EdgeMetadata?): String? {
        if (meta == null) return null
        val s = meta.stereotype
        val l = meta.label
        return when {
            s == null && l == null -> null
            s == null -> l
            l == null -> s
            s.length >= l.length -> s
            else -> l
        }
    }

    /**
     * Rendert ein BPMN-Collaboration-Diagramm (Swimlanes) als SVG.
     *
     * Render-Reihenfolge:
     *  1. Pools (Participant-Rahmen mit Titel-Band) — als Hintergrund.
     *  2. Lanes (Trennlinien + Lane-Titel) — über den Pool-Rahmen, unter den Knoten.
     *  3. Flow-Nodes der referenzierten Prozesse — über den Lanes.
     *  4. MessageFlows — als gestrichelte Kanten ganz oben.
     *
     * @param model Das BPMN-Modell mit Collaborations und Prozessen.
     * @param diagram Das [CollaborationDiagram] mit dem Verweis auf eine Collaboration.
     * @param layoutResult Berechnete Positionen und Routing-Pfade.
     * @param theme Visuelles Theme; Standard: [PlainTheme].
     * @param options Renderer-Optionen; Standard: [SvgRenderOptions.DEFAULT].
     *
     * V3.1.4/3.1.5 — BPMN Collaboration: Metamodell, DSL und SVG-Renderer
     */
    public fun toSvg(
        model: BpmnModel,
        diagram: CollaborationDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String {
        val collaboration =
            model.collaborations.firstOrNull { it.id == diagram.collaborationId }
                ?: return SvgDocument.render(
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                    title = diagram.name,
                ) { _, _ -> }

        val refined = BpmnLayoutRefinement.refineCollaboration(model = model, diagram = diagram, layout = layoutResult)
        // Nacharbeit 103: annotations with a side hint are placed after the layout (unchanged layout without one).
        val placed = BpmnNotePlacement.placeCollaboration(model = model, diagram = diagram, layout = refined).layout
        val edgeElements: List<KumlElement> =
            collaboration.messageFlows +
                collaboration.participants.flatMap { p ->
                    model.processes
                        .firstOrNull { it.id == p.processRef }
                        ?.sequenceFlows
                        .orEmpty()
                }
        val (mLeft, mTop, mRight, mBottom) = bpmnContentMargins(elements = edgeElements, layoutResult = placed)

        @Suppress("NAME_SHADOWING")
        val layoutResult = applyCanvasMargins(layoutResult = placed, left = mLeft, top = mTop, right = mRight, bottom = mBottom)

        // Build element index: participants, lanes (flat), message flows, and
        // flow-nodes from referenced processes.
        val participantIndex: Map<String, BpmnParticipant> =
            collaboration.participants.associateBy { it.id }

        val laneIndex: Map<String, dev.kuml.bpmn.model.BpmnLane> =
            buildMap {
                fun collectLanes(lanes: List<dev.kuml.bpmn.model.BpmnLane>) {
                    for (lane in lanes) {
                        put(lane.id, lane)
                        collectLanes(lane.childLanes)
                    }
                }
                for (p in collaboration.participants) collectLanes(p.lanes)
            }

        val messageFlowIndex: Map<String, dev.kuml.bpmn.model.MessageFlow> =
            collaboration.messageFlows.associateBy { it.id }

        // Flow-nodes from the referenced processes (for rendering inside pools)
        val flowNodeIndex: Map<String, dev.kuml.core.model.KumlElement> =
            buildMap {
                for (participant in collaboration.participants) {
                    val proc =
                        participant.processRef?.let { ref ->
                            model.processes.firstOrNull { it.id == ref }
                        } ?: continue
                    for (node in proc.flowNodes) put(node.id, node)
                    for (sf in proc.sequenceFlows) put(sf.id, sf)
                }
            }

        // Text annotations + associations: collaboration level and those of the referenced processes.
        val referencedProcesses =
            collaboration.participants.mapNotNull { p ->
                p.processRef?.let { ref -> model.processes.firstOrNull { it.id == ref } }
            }
        val noteIndex: Map<String, dev.kuml.core.model.KumlElement> =
            (
                collaboration.textAnnotations + collaboration.associations +
                    referencedProcesses.flatMap { it.textAnnotations + it.associations }
            ).associateBy { it.id }

        val allElementIndex: Map<String, dev.kuml.core.model.KumlElement> =
            participantIndex + laneIndex + messageFlowIndex + flowNodeIndex + noteIndex

        // Track lane orientation per parent pool
        val laneHorizontalByParticipantId: Map<String, Boolean> =
            collaboration.participants.associate { it.id to it.horizontal }

        // Lane's parent participant id (for orientation lookup)
        val laneParticipantId: Map<String, String> =
            buildMap {
                for (p in collaboration.participants) {
                    fun track(lanes: List<dev.kuml.bpmn.model.BpmnLane>) {
                        for (lane in lanes) {
                            put(lane.id, p.id)
                            track(lane.childLanes)
                        }
                    }
                    track(p.lanes)
                }
            }

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "collaboration",
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // Groups (pools and lanes rendered as group backgrounds)
            for ((groupId, groupLayout) in layoutResult.groups) {
                val gx = groupLayout.bounds.origin.x + padding
                val gy = groupLayout.bounds.origin.y + padding
                val gw = groupLayout.bounds.size.width
                val gh = groupLayout.bounds.size.height

                val participant = participantIndex[groupId.value]
                val lane = laneIndex[groupId.value]
                when {
                    participant != null -> {
                        val nl =
                            dev.kuml.layout.NodeLayout(
                                bounds =
                                    dev.kuml.layout.Rect(
                                        origin = dev.kuml.layout.Point(x = gx, y = gy),
                                        size = dev.kuml.layout.Size(width = gw, height = gh),
                                    ),
                            )
                        NodeRendererDispatcher.dispatch(element = participant, layout = nl, theme = theme, builder = nodesBuilder)
                    }

                    lane != null -> {
                        val parentParticipantId = laneParticipantId[groupId.value]
                        val horizontal =
                            parentParticipantId?.let {
                                laneHorizontalByParticipantId[it]
                            } ?: true
                        val nl =
                            dev.kuml.layout.NodeLayout(
                                bounds =
                                    dev.kuml.layout.Rect(
                                        origin = dev.kuml.layout.Point(x = gx, y = gy),
                                        size = dev.kuml.layout.Size(width = gw, height = gh),
                                    ),
                            )
                        dev.kuml.io.svg.bpmn
                            .renderBpmnLane(lane = lane, layout = nl, horizontal = horizontal, theme = theme, builder = nodesBuilder)
                    }

                    else -> {
                        // Generic group fallback
                        nodesBuilder.tag(
                            name = "g",
                            attrs =
                                mapOf(
                                    "id" to xmlEscapeAttr("bpmn-collab-group-${groupId.value}"),
                                    "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                                ),
                        ) {
                            tag(
                                name = "rect",
                                attrs =
                                    mapOf(
                                        "width" to fmt(gw),
                                        "height" to fmt(gh),
                                        "class" to "kuml-system",
                                        "rx" to fmt(theme.borders.cornerRadiusPx),
                                        "ry" to fmt(theme.borders.cornerRadiusPx),
                                    ),
                            )
                        }
                    }
                }
            }

            // IDs that were added as phantom LayoutNodes (size 0×0) to serve as
            // message-flow anchors for pool participants. These same IDs are already
            // rendered above via the group loop as full pool frames, so we must skip
            // them here to avoid a second, degenerate render derived from the 0×0
            // phantom bounds.
            val phantomNodeIds: Set<String> =
                layoutResult.groups.keys
                    .map { it.value }
                    .toSet()

            // Nodes (flow nodes inside pools)
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                if (nodeId.value in phantomNodeIds) continue
                val element = allElementIndex[nodeId.value] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = element, layout = shifted, theme = theme, builder = nodesBuilder)
            }

            // Edges (MessageFlows and SequenceFlows inside processes)
            for ((edgeId, route) in layoutResult.edges) {
                val element = allElementIndex[edgeId.value] ?: continue
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                EdgeRendererDispatcher.dispatch(relationship = element, route = shiftedRoute, theme = theme, builder = edgesBuilder)
            }
            renderBpmnSymbolLabels(
                elementIndex = allElementIndex,
                layoutResult = layoutResult,
                filledGroupIds = participantIndex.keys,
                theme = theme,
                padding = padding,
                builder = edgesBuilder,
            )
        }
    }

    /**
     * Rendert ein BPMN-Choreografie-Diagramm als SVG.
     *
     * Render-Reihenfolge (flach, keine Groups/Pools):
     *  1. ChoreographyTasks mit doppeltem Rahmen und Participant-Bands.
     *  2. ChoreographyGateways als Rauten.
     *  3. ChoreographyEvents als Kreise.
     *  4. ChoreographySequenceFlows als Pfeile.
     *
     * @param model Das BPMN-Modell mit der referenzierten Choreography.
     * @param diagram Das [ChoreographyDiagram] mit dem Verweis auf eine Choreography.
     * @param layoutResult Berechnete Positionen und Routing-Pfade.
     * @param theme Visuelles Theme; Standard: [PlainTheme].
     * @param options Renderer-Optionen; Standard: [SvgRenderOptions.DEFAULT].
     *
     * V3.2.2 — BPMN Choreography SVG-Renderer
     */
    public fun toSvg(
        model: BpmnModel,
        diagram: ChoreographyDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String = renderBpmnChoreography(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)

    /**
     * Rendert ein BPMN-Conversation-Diagramm als SVG.
     *
     * Render-Reihenfolge (flach, keine Groups/Pools):
     *  1. Participants als Rechtecke.
     *  2. Konversationsknoten als Hexagons (ConversationNode / CallConversation / SubConversation).
     *  3. Conversation Links als Linien OHNE Pfeilkopf (BPMN 2.0 §9.5.3).
     *
     * @param model Das BPMN-Modell mit der referenzierten Conversation.
     * @param diagram Das [ConversationDiagram] mit dem Verweis auf eine Conversation.
     * @param layoutResult Berechnete Positionen und Routing-Pfade.
     * @param theme Visuelles Theme; Standard: [PlainTheme].
     * @param options Renderer-Optionen; Standard: [SvgRenderOptions.DEFAULT].
     *
     * V3.2.3 — BPMN Conversation Diagram: SVG-Renderer
     */
    public fun toSvg(
        model: BpmnModel,
        diagram: ConversationDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme = PlainTheme(),
        options: SvgRenderOptions = SvgRenderOptions.DEFAULT,
    ): String = renderBpmnConversation(model = model, diagram = diagram, layoutResult = layoutResult, theme = theme, options = options)

    /**
     * Dedizierter Render-Pfad für BPMN-Choreografie-Diagramme.
     *
     * Flache Struktur (keine Groups): Tasks, Gateways und Events werden direkt
     * als Nodes gerendert, SequenceFlows als Kanten. Keine Canvas-Inflation
     * für Event-/Gateway-Labels (TODO V3.2.3).
     *
     * V3.2.2 — BPMN Choreography SVG-Renderer
     */
    private fun renderBpmnChoreography(
        model: BpmnModel,
        diagram: ChoreographyDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val choreography =
            model.choreographies.firstOrNull { it.id == diagram.choreographyId }
                ?: return SvgDocument.render(
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                    title = diagram.name,
                ) { _, _ -> }

        // Build element index
        val taskById: Map<String, ChoreographyTask> = choreography.tasks.associateBy { it.id }
        val gatewayById: Map<String, ChoreographyGateway> = choreography.gateways.associateBy { it.id }
        val eventById: Map<String, ChoreographyEvent> = choreography.events.associateBy { it.id }
        val flowById: Map<String, ChoreographySequenceFlow> = choreography.sequenceFlows.associateBy { it.id }

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "choreography",
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // Nodes
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                when {
                    taskById.containsKey(nodeId.value) ->
                        renderChoreographyTask(task = taskById[nodeId.value]!!, layout = shifted, theme = theme, builder = nodesBuilder)
                    gatewayById.containsKey(nodeId.value) ->
                        renderChoreographyGateway(gw = gatewayById[nodeId.value]!!, layout = shifted, theme = theme, builder = nodesBuilder)
                    eventById.containsKey(nodeId.value) ->
                        renderChoreographyEvent(event = eventById[nodeId.value]!!, layout = shifted, theme = theme, builder = nodesBuilder)
                }
            }

            // Edges
            for ((edgeId, route) in layoutResult.edges) {
                val flow = flowById[edgeId.value] ?: continue
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                renderChoreoSequenceFlow(flow = flow, route = shiftedRoute, builder = edgesBuilder, theme = theme)
            }
        }
    }

    /**
     * Dedizierter Render-Pfad für BPMN-Conversation-Diagramme.
     *
     * Flache Struktur (keine Groups): Participants werden als Rechteck-Knoten
     * gerendert, ConversationNodes (Hexagons) als Hexagon-Shapes, Conversation
     * Links als ungerichtete Linien OHNE Pfeilkopf (BPMN 2.0 §9.5.3).
     *
     * V3.2.3 — BPMN Conversation Diagram: SVG-Renderer
     */
    private fun renderBpmnConversation(
        model: BpmnModel,
        diagram: ConversationDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val conversation: BpmnConversation =
            model.conversations.firstOrNull { it.id == diagram.conversationId }
                ?: return SvgDocument.render(
                    layoutResult = layoutResult,
                    theme = theme,
                    options = options,
                    title = diagram.name,
                ) { _, _ -> }

        // Build element indexes
        val participantNames: Set<String> = conversation.participants.toSet()
        val nodeById: Map<String, ConversationNodeElement> = conversation.nodes.associateBy { it.id }
        val linkById: Map<String, ConversationLink> = conversation.links.associateBy { it.id }

        return SvgDocument.render(
            layoutResult = layoutResult,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "conversation",
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // Nodes — Participants (Rechtecke) und ConversationNodes (Hexagons)
            for ((nodeId, nodeLayout) in layoutResult.nodes) {
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                when {
                    nodeId.value in participantNames ->
                        renderConversationParticipant(
                            participantName = nodeId.value,
                            layout = shifted,
                            theme = theme,
                            builder = nodesBuilder,
                        )
                    nodeById.containsKey(nodeId.value) ->
                        renderConversationNode(node = nodeById[nodeId.value]!!, layout = shifted, theme = theme, builder = nodesBuilder)
                }
            }

            // Edges — Conversation Links (keine Pfeilköpfe)
            for ((edgeId, route) in layoutResult.edges) {
                val link = linkById[edgeId.value] ?: continue
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                renderConversationLink(link = link, route = shiftedRoute, builder = edgesBuilder, theme = theme)
            }
        }
    }

    /**
     * Rendert ein BPMN-Prozess-Diagramm als SVG.
     *
     * Dieser dedizierte Pfad stellt die korrekte Z-Reihenfolge für expandierte
     * SubProcesses sicher: der Rahmen eines [BpmnSubProcess] wird in einem
     * ersten Pass gerendert (Gruppen-Schleife), danach werden die Knoten im
     * zweiten Pass darüber gelegt. Ohne diesen Pfad würden SubProcess-Frames
     * im generischen [toSvg]-Loop (der maps in Einfügereihenfolge iteriert)
     * ihre Kind-Knoten überdecken — derselbe Bug wie der C4-Groups-Fix.
     *
     * Render-Reihenfolge:
     *  1. Expanded-SubProcess-Rahmen (Gruppen-Loop) — immer im Hintergrund.
     *  2. Alle anderen Flow-Nodes (Knoten-Loop) — im Vordergrund der Rahmen.
     *  3. SequenceFlows (Kanten-Loop) — ganz oben.
     */
    private fun renderBpmnProcess(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String =
        renderPreparedBpmnProcess(
            diagram = diagram,
            prepared = prepareBpmnProcess(diagram = diagram, layoutResult = layoutResult),
            theme = theme,
            options = options,
        )

    /**
     * Everything that changes the geometry of a BPMN process before drawing: readability refinement, placement of hinted
     * notes and canvas margins. The result is what [renderPreparedBpmnProcess] draws, so token paths built from it match.
     */
    internal fun prepareBpmnProcess(
        diagram: KumlDiagram,
        layoutResult: LayoutResult,
    ): LayoutResult {
        val refined = BpmnLayoutRefinement.refineProcess(elements = diagram.elements, layout = layoutResult)
        // Nacharbeit 103: annotations with a side hint are placed after the layout (unchanged layout without one).
        val placed = BpmnNotePlacement.placeProcess(diagram = diagram, layout = refined).layout
        val (left, top, right, bottom) = bpmnContentMargins(elements = diagram.elements, layoutResult = placed)
        return applyCanvasMargins(layoutResult = placed, left = left, top = top, right = right, bottom = bottom)
    }

    internal fun renderPreparedBpmnProcess(
        diagram: KumlDiagram,
        prepared: LayoutResult,
        theme: KumlTheme,
        options: SvgRenderOptions,
    ): String {
        val renderLayout = prepared
        // Build a flat element index (id → element) for all BPMN elements.
        // BPMN diagrams are flat (no recursive containers beyond SubProcess, which
        // the bridge handles as a group rather than nesting in the element list).
        val elementIndex = diagram.elements.associateBy { it.id }

        // Collect the IDs of expanded SubProcesses that surface as LayoutGroups,
        // so the groups loop can identify them for SubProcess-frame rendering.
        val expandedSubProcessIds: Set<String> =
            diagram.elements
                .filterIsInstance<BpmnSubProcess>()
                .filter { it.expanded }
                .map { it.id }
                .toSet()

        return SvgDocument.render(
            layoutResult = renderLayout,
            theme = theme,
            options = options,
            title = diagram.name,
            frameName = diagram.name,
            frameTypeLabel = "process",
        ) { nodesBuilder, edgesBuilder ->
            val padding = options.paddingPx

            // 1. Groups FIRST — render expanded SubProcess frames behind their contents.
            //    Any group whose id matches an expanded SubProcess is rendered as a
            //    SubProcess background rect; unknown groups get the generic kuml-system rect.
            for ((groupId, groupLayout) in renderLayout.groups) {
                val gx = groupLayout.bounds.origin.x + padding
                val gy = groupLayout.bounds.origin.y + padding
                val gw = groupLayout.bounds.size.width
                val gh = groupLayout.bounds.size.height

                if (groupId.value in expandedSubProcessIds) {
                    val sp = elementIndex[groupId.value] as? BpmnSubProcess
                    if (sp != null) {
                        // Render the expanded SubProcess as a rounded frame.
                        // We delegate to the existing activity renderer via a synthetic
                        // NodeLayout so the frame + label + transactional inner rect
                        // are all drawn consistently.
                        val groupNodeLayout =
                            dev.kuml.layout.NodeLayout(
                                bounds =
                                    dev.kuml.layout.Rect(
                                        origin = dev.kuml.layout.Point(x = gx, y = gy),
                                        size = dev.kuml.layout.Size(width = gw, height = gh),
                                    ),
                            )
                        NodeRendererDispatcher.dispatch(element = sp, layout = groupNodeLayout, theme = theme, builder = nodesBuilder)
                    } else {
                        // Fallback: generic frame rect if element not found
                        nodesBuilder.tag(
                            name = "g",
                            attrs =
                                mapOf(
                                    "id" to xmlEscapeAttr("bpmn-subprocess-${groupId.value}"),
                                    "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                                ),
                        ) {
                            tag(
                                name = "rect",
                                attrs =
                                    mapOf(
                                        "width" to fmt(gw),
                                        "height" to fmt(gh),
                                        "rx" to "8",
                                        "fill" to "white",
                                        "stroke" to "#333",
                                        "stroke-width" to "1.5",
                                    ),
                            )
                        }
                    }
                } else {
                    // Generic group rect (pools, lanes, or unknown groups)
                    nodesBuilder.tag(
                        name = "g",
                        attrs =
                            mapOf(
                                "id" to xmlEscapeAttr("bpmn-group-${groupId.value}"),
                                "transform" to "translate(${fmt(gx)},${fmt(gy)})",
                            ),
                    ) {
                        tag(
                            name = "rect",
                            attrs =
                                mapOf(
                                    "width" to fmt(gw),
                                    "height" to fmt(gh),
                                    "class" to "kuml-system",
                                    "rx" to fmt(theme.borders.cornerRadiusPx),
                                    "ry" to fmt(theme.borders.cornerRadiusPx),
                                ),
                        )
                    }
                }
            }

            // 2. Nodes SECOND — all flow nodes (events, gateways, tasks, collapsed
            //    sub-processes, call activities, data objects, boundary events) are
            //    rendered on top of the group backgrounds.
            for ((nodeId, nodeLayout) in renderLayout.nodes) {
                val element = elementIndex[nodeId.value] ?: continue
                val shifted =
                    nodeLayout.copy(
                        bounds =
                            nodeLayout.bounds.copy(
                                origin =
                                    nodeLayout.bounds.origin.copy(
                                        x = nodeLayout.bounds.origin.x + padding,
                                        y = nodeLayout.bounds.origin.y + padding,
                                    ),
                            ),
                    )
                NodeRendererDispatcher.dispatch(element = element, layout = shifted, theme = theme, builder = nodesBuilder)
            }

            // 3. Edges LAST — SequenceFlows and any other BPMN edges render on top. The refinement pass has already
            // cut them at the event and gateway contours.
            for ((edgeId, route) in renderLayout.edges) {
                val element = elementIndex[edgeId.value] ?: continue
                val shiftedRoute = shiftRoute(route = route, dx = padding)
                EdgeRendererDispatcher.dispatch(relationship = element, route = shiftedRoute, theme = theme, builder = edgesBuilder)
            }
            // 4. Event and gateway labels above the edges.
            renderBpmnSymbolLabels(
                elementIndex = elementIndex,
                layoutResult = renderLayout,
                filledGroupIds = expandedSubProcessIds,
                theme = theme,
                padding = padding,
                builder = edgesBuilder,
            )
        }
    }

    /**
     * Builds a map from top-level [UmlComponent] id to the list of [UmlConnector]s
     * that are "internal" to that component — i.e. both endpoint nodeIds (the part
     * before the last `"::"` separator) fall within that component's subtree
     * (the component itself for boundary ports, or any of its nestedComponents for
     * part ports).
     *
     * Internal connectors are NOT routed by ELK ([dev.kuml.layout.bridge.UmlLayoutBridge]
     * filters them out). They are drawn by the SVG renderer inside the component's
     * local coordinate frame via `drawComponentBox`.
     *
     * Only top-level [UmlComponent]s in [elements] are considered as potential
     * parent containers. UmlConnectors that do not qualify as internal (at least
     * one endpoint is a top-level ELK node) are excluded from the result.
     */
    private fun buildInternalConnectorIndex(elements: List<dev.kuml.core.model.KumlElement>): Map<String, List<UmlConnector>> {
        val result = mutableMapOf<String, MutableList<UmlConnector>>()
        val sep = "::"

        // Collect top-level components and their nested subtree ids.
        data class ComponentSubtree(
            val parent: UmlComponent,
            val subtreeIds: Set<String>,
        )

        // Collects all component ids in the subtree rooted at [comp].
        // [visited] is a shared cycle-detection set: a component id already in
        // [visited] is skipped to prevent infinite recursion on cyclic graphs
        // (e.g. XMI-imported models where A.nestedComponents contains B and
        // B.nestedComponents contains A).
        fun collectSubtreeIds(
            comp: UmlComponent,
            visited: MutableSet<String> = mutableSetOf(),
        ): Set<String> {
            if (!visited.add(comp.id)) return emptySet() // cycle guard
            val ids = mutableSetOf(comp.id)
            for (nested in comp.nestedComponents) ids += collectSubtreeIds(nested, visited)
            return ids
        }

        val subtrees: List<ComponentSubtree> =
            elements.filterIsInstance<UmlComponent>().map { comp ->
                ComponentSubtree(comp, collectSubtreeIds(comp))
            }

        val componentsById =
            dev.kuml.uml.UmlConnectorEnds
                .componentsById(elements)

        // A component ID may itself contain the separator (nested parts), so resolve before splitting.
        fun nodeIdOf(endId: String): String =
            dev.kuml.uml.UmlConnectorEnds
                .resolve(endId = endId, componentsById = componentsById)
                ?.componentId
                ?: endId.substringBeforeLast(sep)

        // For each UmlConnector in elements, check whether both endpoint nodeIds
        // fall within a single top-level component's subtree.
        val partOwners =
            dev.kuml.uml.UmlConnectorEnds
                .partOwnersById(elements)

        for (element in elements) {
            if (element !is UmlConnector) continue
            // UML-0009: a connector that touches a part is only drawn between two different parts of one class.
            val partEnds =
                listOf(element.end1Id, element.end2Id).map {
                    dev.kuml.uml.UmlConnectorEnds
                        .partIdOf(endId = it, partOwners = partOwners)
                }
            if (partEnds.any { it != null }) {
                val owner = partOwners[element.end1Id]
                if (owner != null && owner == partOwners[element.end2Id] && element.end1Id != element.end2Id) {
                    result.getOrPut(owner) { mutableListOf() } += element
                }
                continue
            }
            val end1NodeId = nodeIdOf(element.end1Id)
            val end2NodeId = nodeIdOf(element.end2Id)
            // Find the unique top-level component whose subtree contains both endpoints.
            val parentSubtree =
                subtrees.firstOrNull { st ->
                    end1NodeId in st.subtreeIds && end2NodeId in st.subtreeIds
                } ?: continue
            // The connector is internal only if at least one endpoint is a NESTED part
            // (not the parent component itself on both sides). A connector between two
            // boundary ports of the same component has both nodeIds == parent.id, which
            // would still qualify here — include it (a self-boundary connector is still
            // drawn inside the box, not by ELK).
            result.getOrPut(parentSubtree.parent.id) { mutableListOf() } += element
        }
        return result
    }
}

// Suppress unused import warning for NodeId/EdgeId/GroupId — used via layoutResult

/**
 * Wave 2E-a: the parts of a group frame an edge label must not touch - the left, right and bottom border as 12 px
 * strips and the header band (border plus tab) on top.
 */
private fun frameStrips(frame: dev.kuml.layout.Rect): List<dev.kuml.layout.Rect> {
    val x = frame.origin.x
    val y = frame.origin.y
    val w = frame.size.width
    val h = frame.size.height
    val d = 6f
    return listOf(
        // PAL Welle C2: the top outline itself counts twice (header band + this strip), see Sysml2LabelPlacement.
        dev.kuml.layout.Rect(
            origin = dev.kuml.layout.Point(x = x - d, y = y - 3f),
            size = dev.kuml.layout.Size(width = w + 2 * d, height = 6f),
        ),
        dev.kuml.layout.Rect(
            origin = dev.kuml.layout.Point(x = x - d, y = y - d),
            size =
                dev.kuml.layout.Size(
                    width = w + 2 * d,
                    height =
                        28f + d,
                ),
        ),
        dev.kuml.layout.Rect(origin = dev.kuml.layout.Point(x = x - d, y = y), size = dev.kuml.layout.Size(width = 2 * d, height = h)),
        dev.kuml.layout.Rect(origin = dev.kuml.layout.Point(x = x + w - d, y = y), size = dev.kuml.layout.Size(width = 2 * d, height = h)),
        dev.kuml.layout.Rect(
            origin = dev.kuml.layout.Point(x = x - d, y = y + h - d),
            size =
                dev.kuml.layout.Size(
                    width = w + 2 * d,
                    height =
                        2 * d,
                ),
        ),
    )
}

@Suppress("UnusedPrivateMember")
private fun unusedImportSuppressor(
    a: NodeId,
    b: EdgeId,
) = Unit

/** Final size of an activity diagram image (padding included) and whether it carries notes. */
public data class ActFinalCanvas(
    val width: Float,
    val height: Float,
    val hasNotes: Boolean,
)

/** Every [UmlCollaboration] of [roots], also inside packages and components, by id (UML-0045). Iterative. */
private fun collectCollaborationsById(roots: List<dev.kuml.core.model.KumlElement>): Map<String, UmlCollaboration> {
    val out = mutableMapOf<String, UmlCollaboration>()
    val pending = ArrayDeque(roots)
    while (pending.isNotEmpty()) {
        when (val element = pending.removeFirst()) {
            is UmlCollaboration -> out[element.id] = element
            is dev.kuml.uml.UmlPackage -> pending.addAll(element.members)
            is UmlComponent -> pending.addAll(element.nestedComponents)
            else -> Unit
        }
    }
    return out
}
