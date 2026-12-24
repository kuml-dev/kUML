package dev.kuml.layout.bridge

import dev.kuml.core.model.ClassDiagramConfig
import dev.kuml.core.model.KumlDiagram
import dev.kuml.core.model.KumlElement
import dev.kuml.core.model.ObjectDiagramConfig
import dev.kuml.layout.LayoutDirection
import dev.kuml.layout.Size
import dev.kuml.layout.bridge.uml.UmlActivityFrameGeometry
import dev.kuml.layout.bridge.uml.UmlCallBehaviorGeometry
import dev.kuml.layout.bridge.uml.UmlDataStoreGeometry
import dev.kuml.layout.bridge.uml.UmlEventActionGeometry
import dev.kuml.layout.bridge.uml.UmlLinkActionGeometry
import dev.kuml.layout.bridge.uml.UmlSimpleActionGeometry
import dev.kuml.layout.bridge.uml.UmlStructuralFeatureActionGeometry
import dev.kuml.layout.bridge.uml.UmlVariableActionGeometry
import dev.kuml.uml.ActivityFrames
import dev.kuml.uml.AppliedStereotype
import dev.kuml.uml.UmlActivity
import dev.kuml.uml.UmlActivityEdge
import dev.kuml.uml.UmlActivityNode
import dev.kuml.uml.UmlActivityNodeKind
import dev.kuml.uml.UmlActor
import dev.kuml.uml.UmlArtifact
import dev.kuml.uml.UmlAssociation
import dev.kuml.uml.UmlAssociationClass
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlCollaboration
import dev.kuml.uml.UmlComment
import dev.kuml.uml.UmlCommunicationPath
import dev.kuml.uml.UmlComponent
import dev.kuml.uml.UmlConnector
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlDependency
import dev.kuml.uml.UmlEnumeration
import dev.kuml.uml.UmlExtend
import dev.kuml.uml.UmlGeneralization
import dev.kuml.uml.UmlInclude
import dev.kuml.uml.UmlInheritedMembers
import dev.kuml.uml.UmlInstanceSpecification
import dev.kuml.uml.UmlInstanceValueFormat
import dev.kuml.uml.UmlInterface
import dev.kuml.uml.UmlInterfaceRealization
import dev.kuml.uml.UmlLink
import dev.kuml.uml.UmlNode
import dev.kuml.uml.UmlOperation
import dev.kuml.uml.UmlPackage
import dev.kuml.uml.UmlPart
import dev.kuml.uml.UmlPin
import dev.kuml.uml.UmlPinDirection
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlState
import dev.kuml.uml.UmlStateMachine
import dev.kuml.uml.UmlStereotype
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlUseCase
import dev.kuml.uml.behaviorNameResolver
import dev.kuml.uml.compartmentLines
import dev.kuml.uml.displayLine
import dev.kuml.uml.displayName
import dev.kuml.uml.hasRowParts
import dev.kuml.uml.headerText
import dev.kuml.uml.inheritedLine
import dev.kuml.uml.isAssociationAction
import dev.kuml.uml.isExpansionRegion
import dev.kuml.uml.isSimpleAction
import dev.kuml.uml.isStructuralFeatureAction
import dev.kuml.uml.isVariableAction
import dev.kuml.uml.multiplicityLabel
import dev.kuml.uml.operationDetailLines
import dev.kuml.uml.partLabel
import dev.kuml.uml.partitionLine
import dev.kuml.uml.partitionNameResolver

/**
 * Content-aware [SizeProvider] for UML class diagrams (V2.0.44).
 *
 * The default [SizeProvider.constant] returns `160 × 80` which is too small
 * for any classifier with more than one attribute or operation — the SVG
 * renderer happily writes the feature lines below the box bottom or runs the
 * trailing characters past the box right edge.
 *
 * This provider walks the diagram once and pre-computes an
 * `elementId → Size` map. For each [UmlClass], [UmlInterface] or
 * [UmlComponent] it measures:
 *
 * - **Width**: max over the title, the `«stereo»` header, and every feature
 *   line (attributes + operations), using fixed per-character width estimates
 *   (no real font metrics — they live in the renderer). For components with
 *   ports an extra horizontal reserve is added so port labels don't collide
 *   with the title.
 * - **Height**: stereotype header + name line + divider + feature lines +
 *   bottom padding, matching the cumulative `cy` increments in
 *   [dev.kuml.io.svg.uml.renderUmlClass] etc.
 *
 * All other element kinds fall back to the constant size — keeps state-machine
 * vertices, use-case nodes, packages and partitions unchanged for V2.0.44.
 *
 * Char-width estimates are intentionally generous (~10 % padding) to absorb
 * proportional-font variance across themes (Plain, kUML, Elegant, Playful).
 *
 * Usage:
 * ```kotlin
 * val sizes = UmlContentSizeProvider(diagram)
 * val graph = UmlLayoutBridge.toLayoutGraph(diagram, sizes)
 * ```
 */
public class UmlContentSizeProvider
    constructor(
        diagram: KumlDiagram,
        private val layoutDirection: LayoutDirection = LayoutDirection.TopToBottom,
    ) : SizeProvider {
        /** UML-0027: a bound-name binding titles the bound class `Template<T -> Actual>`; the width follows that title. */
        private val view: KumlDiagram = UmlEmbeddedActionView.apply(UmlBoundNameView.apply(diagram))

        /**
         * UML-0010: `showVisibility` of the class diagram; every other diagram type keeps the marks.
         * MUST be declared before [byId], whose initializer already measures the feature lines.
         */
        private val showVisibility: Boolean = (view.config as? ClassDiagramConfig)?.showVisibility ?: true

        /**
         * UML-0016: resolver for the inherited members a class box also draws; `null` unless `showInheritedMembers` is on.
         * MUST be declared before [byId]. Built from the root elements like the renderers' resolver (packages expanded).
         */
        private val inherited: UmlInheritedMembers? =
            if ((view.config as? ClassDiagramConfig)?.showInheritedMembers == true) UmlInheritedMembers.forRoots(view.elements) else null

        /**
         * UML-0050: `showOperationDetails`; the `{parameterSets: …}` / `{method: …}` lines under an operation.
         * MUST be declared before [byId].
         */
        private val operationDetails: Boolean = (view.config as? ClassDiagramConfig)?.showOperationDetails ?: true
        private val behaviorName: (String) -> String? = behaviorNameResolver(view.elements)

        /** UML-0050: the detail lines of the own operations (inherited operations draw none). */
        private fun detailLinesOf(operations: List<UmlOperation>): List<String> =
            if (operationDetails) operations.flatMap { it.operationDetailLines(behaviorName) } else emptyList()

        /**
         * Anzahl ein-/ausgehender Relationship-Kanten pro Knoten-ID. Wird einmal
         * beim Konstruktor-Lauf berechnet und in [classSize] / [interfaceSize] /
         * [componentSize] als "Anschluss-Puffer" auf die Seitenlänge addiert, an
         * der die ELK-Layered-Engine voraussichtlich Kanten andocken lässt.
         *
         * Selbst-Loops zählen 2 (sie greifen an zwei Punkten derselben Box an).
         */
        private val connectionsById: Map<String, Int> =
            run {
                val out = mutableMapOf<String, Int>()
                countConnections(elements = view.elements, out = out)
                out
            }

        /**
         * PAL 2B-b: extra px per node on top of [CONNECTION_PUFFER_PX] per edge for the end labels (role, multiplicity)
         * that dock at the node. Edges that fan into one face of a hub are spread by the node width, so a hub whose edges
         * carry long role names must be wide enough that neighbouring labels do not need the same room.
         */
        private val labelExtraById: Map<String, Float> =
            run {
                val out = mutableMapOf<String, Float>()
                countLabelExtras(elements = view.elements, out = out)
                out
            }

        /** UML-0033: `showSlotTypes` of the object diagram. Declared before [byId], whose initializer already measures. */
        private val showSlotTypes: Boolean = (view.config as? ObjectDiagramConfig)?.showSlotTypes ?: true

        /** UML-0007: slot references are measured with the instance name they show. Declared before [byId]. */
        private val instancesById: Map<String, UmlInstanceSpecification> by lazy {
            UmlInstanceValueFormat.instancesById(view.elements)
        }

        /** UML-0045: the collaborations of the diagram by id, to name the uses a band draws. Declared before [byId]. */
        private val collaborationsById: Map<String, UmlCollaboration> =
            collectCollaborations(view.elements)

        /** UML-0083: the activities by ID, so a call behavior action with a blank name is measured with the name it shows. */
        private val activitiesById: Map<String, UmlActivity> = ActivityFrames.activitiesById(view.elements)

        /** Wave 58: partition names, for the line of a node in several partitions. Declared before [byId]. */
        private val partitionName: (String) -> String? = partitionNameResolver(activitiesById.values)

        private val byId: Map<String, Size> =
            run {
                val out = mutableMapOf<String, Size>()
                collect(elements = view.elements, out = out)
                out
            }

        override fun sizeOf(
            elementId: String,
            elementKind: String,
        ): Size = byId[elementId] ?: Size(width = DEFAULT_W, height = DEFAULT_H)

        private fun collect(
            elements: Iterable<*>,
            out: MutableMap<String, Size>,
        ) {
            for (e in elements) {
                when (e) {
                    is UmlStereotype -> out[e.id] = stereotypeSize(e)
                    is UmlClass -> out[e.id] = classSize(e)
                    is UmlAssociationClass -> out[e.id] = associationClassSize(e)
                    is UmlInterface -> out[e.id] = interfaceSize(e)
                    is UmlDataType -> out[e.id] = dataTypeSize(e)
                    is UmlEnumeration -> out[e.id] = enumSize(e)
                    is UmlInstanceSpecification -> {
                        out[e.id] = if (e.deploymentKind != null) deploymentInstanceSize(e) else instanceSize(e)
                        collect(elements = e.deployedInstances, out = out)
                    }
                    is UmlComment -> out[e.id] = UmlCommentLayout.sizeOf(e)
                    is UmlComponent -> {
                        out[e.id] = componentSize(e)
                        collect(elements = e.nestedComponents, out = out)
                    }
                    is UmlNode -> {
                        out[e.id] = deploymentNodeSize(e)
                        collect(elements = e.children, out = out)
                        e.artifacts.forEach { out[it.id] = deploymentArtifactSize(it) }
                    }
                    is UmlArtifact -> out[e.id] = deploymentArtifactSize(e)
                    is dev.kuml.uml.UmlDeploymentSpecification -> out[e.id] = deploymentSpecSize(e)
                    is UmlActor -> out[e.id] = actorSize(e)
                    is UmlUseCase -> out[e.id] = usecaseSize(e)
                    // UML-0076: the activity is a frame drawn after layout, not a layout node.
                    is UmlActivity -> {}
                    is UmlActivityNode ->
                        when (e.kind) {
                            UmlActivityNodeKind.ACTION, UmlActivityNodeKind.OBJECT ->
                                out[e.id] =
                                    if (e.isExpansionRegion) expansionRegionSize(e) else activityActionSize(node = e)
                            // Wave D1: a data store is an object node with a stereotype line `«datastore»` above the name.
                            UmlActivityNodeKind.DATA_STORE -> {
                                val base = activityActionSize(node = e)
                                val stereoW =
                                    estimateLabelWidth(text = UmlDataStoreGeometry.STEREOTYPE, charPx = STEREO_CHAR_PX).toFloat() +
                                        BOX_H_PADDING
                                out[e.id] =
                                    Size(
                                        width = maxOf(base.width, stereoW),
                                        height = base.height + UmlDataStoreGeometry.STEREOTYPE_LINE_HEIGHT,
                                    )
                            }
                            // UML-0083: an action with a rake in the corner; wider, and not lower than the rake needs.
                            UmlActivityNodeKind.CALL_BEHAVIOR -> {
                                val base = activityActionSize(node = e)
                                // UML-0089: pins get the band above the bottom strip; the rake stays where it is.
                                val pinned = e.pins.take(UmlPin.MAX_PER_ACTION).isNotEmpty()
                                out[e.id] =
                                    Size(
                                        width = base.width + UmlCallBehaviorGeometry.WIDTH_EXTRA,
                                        height =
                                            if (pinned) {
                                                maxOf(
                                                    UmlCallBehaviorGeometry.MIN_HEIGHT,
                                                    base.height + UmlCallBehaviorGeometry.PIN_BAND_BOTTOM_RESERVE,
                                                )
                                            } else {
                                                maxOf(base.height, UmlCallBehaviorGeometry.MIN_HEIGHT)
                                            },
                                    )
                            }
                            // Wave D3: a simple action is an action plus a keyword band and its extra lines.
                            UmlActivityNodeKind.CREATE_OBJECT,
                            UmlActivityNodeKind.DESTROY_OBJECT,
                            UmlActivityNodeKind.READ_SELF,
                            UmlActivityNodeKind.VALUE_SPECIFICATION,
                            UmlActivityNodeKind.RAISE_EXCEPTION,
                            UmlActivityNodeKind.BROADCAST_SIGNAL,
                            -> {
                                val base = activityActionSize(node = e)
                                val texts =
                                    UmlSimpleActionGeometry.titleLines(node = e, activitiesById = activitiesById) +
                                        listOfNotNull(UmlSimpleActionGeometry.flagLine(e), UmlSimpleActionGeometry.keyword(e.kind))
                                val textW =
                                    texts.maxOf { estimateLabelWidth(text = it, charPx = TITLE_CHAR_PX).toFloat() } + BOX_H_PADDING
                                out[e.id] =
                                    Size(
                                        width = maxOf(base.width, textW),
                                        height =
                                            base.height +
                                                UmlSimpleActionGeometry.extraHeight(node = e, activitiesById = activitiesById),
                                    )
                            }
                            // Wave D4: a variable action is an action plus a keyword band and its variable line.
                            UmlActivityNodeKind.READ_VARIABLE,
                            UmlActivityNodeKind.ADD_VARIABLE_VALUE,
                            UmlActivityNodeKind.REMOVE_VARIABLE_VALUE,
                            UmlActivityNodeKind.CLEAR_VARIABLE,
                            -> {
                                val titles = UmlVariableActionGeometry.titleLines(node = e, activitiesById = activitiesById)
                                // The pin columns are reserved around the widest title line, not only the display name.
                                val base = activityActionSize(node = e, labelOverride = titles.maxBy { it.length })
                                val texts = titles + UmlVariableActionGeometry.keyword(e.kind)
                                val textW =
                                    texts.maxOf { estimateLabelWidth(text = it, charPx = TITLE_CHAR_PX).toFloat() } + BOX_H_PADDING
                                out[e.id] =
                                    Size(
                                        width = maxOf(base.width, textW),
                                        height =
                                            base.height +
                                                UmlVariableActionGeometry.extraHeight(node = e, activitiesById = activitiesById),
                                    )
                            }
                            // Wave D5: a structural feature action is an action plus a keyword band and its feature line.
                            UmlActivityNodeKind.READ_STRUCTURAL_FEATURE,
                            UmlActivityNodeKind.CLEAR_STRUCTURAL_FEATURE,
                            UmlActivityNodeKind.ADD_STRUCTURAL_FEATURE_VALUE,
                            UmlActivityNodeKind.REMOVE_STRUCTURAL_FEATURE_VALUE,
                            -> {
                                val titles = UmlStructuralFeatureActionGeometry.titleLines(node = e)
                                val base = activityActionSize(node = e, labelOverride = titles.maxBy { it.length })
                                val texts = titles + UmlStructuralFeatureActionGeometry.keyword(e.kind)
                                val textW =
                                    texts.maxOf { estimateLabelWidth(text = it, charPx = TITLE_CHAR_PX).toFloat() } + BOX_H_PADDING
                                out[e.id] =
                                    Size(
                                        width = maxOf(base.width, textW),
                                        height = base.height + UmlStructuralFeatureActionGeometry.extraHeight(node = e),
                                    )
                            }
                            // Wave D6: an association action is an action plus a keyword band and its association line.
                            UmlActivityNodeKind.READ_LINK,
                            UmlActivityNodeKind.CREATE_LINK,
                            UmlActivityNodeKind.DESTROY_LINK,
                            UmlActivityNodeKind.CLEAR_ASSOCIATION,
                            -> {
                                val titles = UmlLinkActionGeometry.titleLines(node = e)
                                val base = activityActionSize(node = e, labelOverride = titles.maxBy { it.length })
                                val texts = titles + UmlLinkActionGeometry.keyword(e.kind)
                                val textW =
                                    texts.maxOf { estimateLabelWidth(text = it, charPx = TITLE_CHAR_PX).toFloat() } + BOX_H_PADDING
                                out[e.id] =
                                    Size(
                                        width = maxOf(base.width, textW),
                                        height = base.height + UmlLinkActionGeometry.extraHeight(node = e),
                                    )
                            }
                            // Wave 79: send signal and accept event shapes grow with their label lines.
                            UmlActivityNodeKind.SEND_SIGNAL, UmlActivityNodeKind.ACCEPT_EVENT -> {
                                val lines = UmlEventActionGeometry.signalLines(node = e, displayName = e.displayName(activitiesById))
                                val textW = lines.maxOf { estimateLabelWidth(text = it, charPx = TITLE_CHAR_PX).toFloat() }
                                out[e.id] = UmlEventActionGeometry.signalSize(textWidth = textW, lineCount = lines.size)
                            }
                            // Wave 79: the hourglass with its label below.
                            UmlActivityNodeKind.ACCEPT_TIME_EVENT ->
                                out[e.id] = UmlEventActionGeometry.timeSize(UmlEventActionGeometry.timeLines(e))
                            // Pseudo-/decision-/sync-nodes are shape-constrained, not
                            // text-constrained — [UmlLayoutBridge] keeps its own
                            // hardcoded sizes for these and never calls [sizeOf] for
                            // them, so no entry is needed here.
                            else -> {}
                        }
                    is UmlPackage -> collect(elements = e.members, out = out)
                    is UmlStateMachine -> collect(elements = e.vertices, out = out)
                    is UmlState ->
                        if (e.substates.isEmpty()) {
                            out[e.id] = stateSize(e)
                        } else {
                            // Composite state itself is intentionally skipped: UmlLayoutBridge
                            // sizes it as an ELK compound group from its substates' own
                            // layout, never calling sizeOf() for the composite state — see
                            // stateSize() doc comment below. Its substates (possibly nested
                            // composite states of their own) still need collecting so any
                            // simple states inside get content-aware sizing too.
                            collect(elements = e.substates, out = out)
                        }
                    else -> {} // ignore — fall back to default
                }
            }
        }

        /**
         * Geht rekursiv durch [elements] und zählt für jeden in einem Edge-Element
         * auftauchenden Knoten ein Vorkommen. Self-Loops zählen 2, weil beide
         * Endpunkte an derselben Box andocken.
         */
        private fun countLabelExtras(
            elements: Iterable<*>,
            out: MutableMap<String, Float>,
        ) {
            fun endExtra(end: dev.kuml.uml.UmlAssociationEnd) {
                val texts = listOfNotNull(end.role, end.multiplicity.let { m -> labelOf(m) })
                if (texts.isEmpty()) return
                // Role and multiplicity sit on opposite sides of the line, so the next edge's label meets the larger of
                // the two on either side; the sum is the safe slot width.
                val width = texts.sumOf { it.length } * END_LABEL_CHAR_PX + END_LABEL_PAD_PX
                val extra = (width - CONNECTION_PUFFER_PX).coerceAtLeast(0f)
                out[end.typeId] = (out[end.typeId] ?: 0f) + extra
            }
            for (e in elements) {
                when (e) {
                    is UmlAssociation -> e.ends.forEach { endExtra(it) }
                    is UmlAssociationClass -> e.ends.forEach { endExtra(it) }
                    is UmlComponent -> countLabelExtras(elements = e.nestedComponents, out = out)
                    is UmlPackage -> countLabelExtras(elements = e.members, out = out)
                    else -> {}
                }
            }
        }

        private fun labelOf(m: dev.kuml.uml.Multiplicity): String? = multiplicityLabel(multiplicity = m, explicit = false)

        private fun countConnections(
            elements: Iterable<*>,
            out: MutableMap<String, Int>,
        ) {
            fun bump(id: String) {
                out[id] = (out[id] ?: 0) + 1
            }
            for (e in elements) {
                when (e) {
                    is UmlAssociation -> {
                        e.ends.forEach { bump(it.typeId) }
                    }
                    is UmlAssociationClass -> {
                        // Both the two association ends AND the association class node
                        // itself get a connection bump — the latter for the invisible
                        // tether (ASSOCIATION_CLASS_ANCHOR_SUFFIX anchor edge) the SVG
                        // renderer draws from its box to the association line's midpoint.
                        e.ends.forEach { bump(it.typeId) }
                        bump(e.id)
                    }
                    is UmlGeneralization -> {
                        bump(e.specificId)
                        bump(e.generalId)
                    }
                    is UmlInterfaceRealization -> {
                        bump(e.implementingId)
                        bump(e.interfaceId)
                    }
                    is UmlDependency -> {
                        bump(e.clientId)
                        bump(e.supplierId)
                    }
                    is dev.kuml.uml.UmlRealization -> {
                        bump(e.clientId)
                        bump(e.supplierId)
                    }
                    is UmlSubstitution -> {
                        bump(e.clientId)
                        bump(e.supplierId)
                    }
                    is dev.kuml.uml.UmlManifestation -> {
                        bump(e.artifactId)
                        bump(e.utilizedElementId)
                    }
                    is dev.kuml.uml.UmlDeploymentSpecLink -> {
                        bump(e.specId)
                        bump(e.clientId)
                    }
                    is UmlTemplateBinding -> {
                        bump(e.boundId)
                        bump(e.templateId)
                    }
                    is UmlConnector -> {
                        bump(e.end1Id)
                        bump(e.end2Id)
                    }
                    is UmlCommunicationPath -> {
                        bump(e.end1Id)
                        bump(e.end2Id)
                    }
                    is UmlInclude -> {
                        bump(e.baseId)
                        bump(e.additionId)
                    }
                    is UmlExtend -> {
                        bump(e.baseId)
                        bump(e.extensionId)
                    }
                    is UmlLink -> {
                        bump(e.sourceInstanceId)
                        bump(e.targetInstanceId)
                    }
                    is UmlActivityEdge -> {
                        bump(e.sourceId)
                        bump(e.targetId)
                    }
                    is UmlComponent -> countConnections(elements = e.nestedComponents, out = out)
                    is UmlPackage -> countConnections(elements = e.members, out = out)
                    else -> {}
                }
            }
        }

        /**
         * Anschluss-Puffer in px für [nodeId]. Die Wachstumsrichtung folgt der
         * voraussichtlichen Edge-Andock-Seite:
         *
         * - Layout fließt vertikal (`TopToBottom` / `BottomToTop`) →
         *   Edges andocken oben/unten → Puffer wandert in die **Breite**.
         * - Layout fließt horizontal (`LeftToRight` / `RightToLeft`) →
         *   Edges andocken links/rechts → Puffer wandert in die **Höhe**.
         *
         * Returns `Pair(widthExtra, heightExtra)`.
         */
        private fun connectionPuffer(nodeId: String): Pair<Float, Float> {
            val n = connectionsById[nodeId] ?: 0
            if (n == 0) return 0f to 0f
            val raw = (n * CONNECTION_PUFFER_PX + (labelExtraById[nodeId] ?: 0f)).coerceAtMost(CONNECTION_PUFFER_MAX_PX)
            return when (layoutDirection) {
                LayoutDirection.TopToBottom,
                LayoutDirection.BottomToTop,
                -> raw to 0f
                LayoutDirection.LeftToRight,
                LayoutDirection.RightToLeft,
                -> 0f to raw
            }
        }

        // ── Size computations ─────────────────────────────────────────────────────

        /**
         * Größe eines `UmlStereotype`-Knotens in einem Profildiagramm.
         *
         * Der Renderer [dev.kuml.io.svg.uml.renderUmlStereotype] zeigt:
         *   - `«stereotype»`-Header bei y=18 (STEREO_CHAR_PX — italic 10pt)
         *   - Stereotyp-Name bei y=34 (TITLE_CHAR_PX — bold 14pt)
         *
         * Vor diesem Fix fiel [UmlStereotype] durch den `else`-Zweig in [collect]
         * und erhielt immer `DEFAULT_W × DEFAULT_H` (160 × 80). Lange Namen wie
         * `AtomicSoftwareComponent` (22 Zeichen → ~209 px) und
         * `SenderReceiverInterface` (23 Zeichen → ~217 px) liefen damit aus der Box.
         */
        private fun stereotypeSize(s: UmlStereotype): Size {
            val w = boxWidth(nameLine = s.name, stereoLine = "«stereotype»", bodyLines = emptyList())
            val (wExtra, hExtra) = connectionPuffer(s.id)
            return Size(width = w + wExtra, height = DEFAULT_H + hExtra)
        }

        /**
         * Shared sizing kernel for anything that renders as a class-shaped box
         * with a stereotype header, a name, and attribute/operation
         * compartments — currently [UmlClass] and [UmlAssociationClass], which
         * intentionally reuse the *exact same* box rendering (see
         * `dev.kuml.io.svg.uml.UmlClassSvg.renderClassBox`). [classSize] and
         * [associationClassSize] both delegate here so the two can never drift
         * apart on width/height math, mirroring how the SVG renderer shares
         * one box-drawing routine for both element kinds.
         */
        private fun classLikeSize(
            id: String,
            name: String,
            stereotypes: List<String>,
            appliedStereotypes: List<AppliedStereotype>,
            attributes: List<UmlProperty>,
            operations: List<UmlOperation>,
            parts: List<UmlPart> = emptyList(),
            templateParameters: List<UmlTemplateParameter> = emptyList(),
            partsInRow: Boolean = false,
            titleOnly: Boolean = false,
            band: List<UmlCollaborationUseGeometry.Item> = emptyList(),
        ): Size {
            // V2.x: stereoLabel() only covered appliedStereotypes (typed, via profiles).
            // Plain `stereotypes: List<String>` (e.g. "metaclass" set by ProfileDiagramBuilder)
            // was silently dropped from the width estimate even though StereotypeHelper renders
            // it. We now combine both — same merging logic as StereotypeHelper.headerLabel().
            val appliedLabel = stereoLabel(appliedStereotypes)
            val plainNames = stereotypes.filter { it.isNotBlank() }
            val stereoLine =
                when {
                    appliedLabel != null && plainNames.isEmpty() -> appliedLabel
                    appliedLabel == null && plainNames.isNotEmpty() ->
                        "«" + plainNames.joinToString(", ") + "»"
                    appliedLabel != null && plainNames.isNotEmpty() -> {
                        val merged =
                            (appliedStereotypes.map { it.stereotypeName } + plainNames).distinct()
                        "«" + merged.joinToString(", ") + "»"
                    }
                    // isAbstract alone is NOT a stereotype header (UML 2.5): the renderer
                    // italicizes the name instead of printing a fake «abstract» line, so no
                    // stereotype-header height/width may be reserved for it here.
                    else -> ""
                }

            val attrLines = attributes.map { it.toFormattedLine() } + inheritedAttributeLines(id)
            val opLines = operations.map { it.toFormattedLine() } + inheritedOperationLines(id)
            val details = detailLinesOf(operations)
            val detailH = UmlOperationDetailGeometry.height(details)

            var w = boxWidth(nameLine = name, stereoLine = stereoLine, bodyLines = attrLines + opLines, detailLines = details)
            var h = boxHeight(hasStereo = stereoLine.isNotEmpty(), attrs = attrLines.size, ops = opLines.size, extra = detailH)
            if (parts.isNotEmpty()) {
                val content =
                    boxContentHeight(hasStereo = stereoLine.isNotEmpty(), attrs = attrLines.size, ops = opLines.size, extra = detailH)
                val stack: Float
                if (partsInRow) {
                    // UML-0034: side by side; mirrors `partRowRects` in kuml-io-svg through the shared UmlPartsRowGeometry.
                    val row =
                        UmlPartsRowGeometry.layout(
                            widths = parts.map { partWidth(it) },
                            spans = UmlPartsRowGeometry.spans(parts = parts, connectors = partConnectors(id = id, parts = parts)),
                        )
                    w = maxOf(w, row.contentWidth + 2 * PART_SIDE_PAD)
                    stack = PART_H + row.bracketDepth
                } else {
                    w = maxOf(w, parts.maxOf { partWidth(it) } + 2 * PART_SIDE_PAD)
                    stack = parts.size * PART_H + (parts.size - 1) * PART_GAP
                }
                h = maxOf(DEFAULT_H, content - BOX_BOTTOM_PAD + PART_HEADER_RESERVE + PART_TOP_GAP + stack + PART_BOTTOM_PAD)
            }
            if (titleOnly && attributes.isEmpty() && operations.isEmpty() && parts.isEmpty()) {
                // UML-0037: a bound class drawn as a title has no compartments, so the box is only as high as its title.
                h = boxContentHeight(hasStereo = stereoLine.isNotEmpty(), attrs = 0, ops = 0)
            }
            if (templateParameters.isNotEmpty()) {
                val adjusted =
                    withTemplateBox(
                        size = Size(width = w, height = h),
                        name = name,
                        stereoLine = stereoLine,
                        params = templateParameters,
                        naturalHeader = UmlTemplateGeometry.NATURAL_HEADER_H,
                    )
                w = adjusted.width
                h = adjusted.height
            }
            val (wExtra, hExtra) = connectionPuffer(id)
            return withBand(size = Size(width = w + wExtra, height = h + hExtra), band = band)
        }

        /** UML-0045: the box grows by the collaboration use band, which is drawn at its bottom edge. */
        private fun withBand(
            size: Size,
            band: List<UmlCollaborationUseGeometry.Item>,
        ): Size =
            if (band.isEmpty()) {
                size
            } else {
                Size(
                    width = maxOf(size.width, UmlCollaborationUseGeometry.bandWidth(band)),
                    height = size.height + UmlCollaborationUseGeometry.bandHeight(band),
                )
            }

        private fun collectCollaborations(elements: List<KumlElement>): Map<String, UmlCollaboration> {
            val out = mutableMapOf<String, UmlCollaboration>()
            val pending = ArrayDeque(elements)
            while (pending.isNotEmpty()) {
                when (val e = pending.removeFirst()) {
                    is UmlCollaboration -> out[e.id] = e
                    is UmlPackage -> pending.addAll(e.members)
                    is UmlComponent -> pending.addAll(e.nestedComponents)
                    else -> Unit
                }
            }
            return out
        }

        /**
         * UML-0003, UML-0040: room for the dashed template parameter box on the top right corner. The centred title
         * stays clear of the box on both sides and the header grows until the box ends above the first divider.
         * [naturalHeader] is the header height without a box: 24 for a class, 38 for an interface or enumeration.
         */
        private fun withTemplateBox(
            size: Size,
            name: String,
            stereoLine: String,
            params: List<UmlTemplateParameter>,
            naturalHeader: Float,
        ): Size {
            val box = UmlTemplateGeometry.boxSize(params)
            val inner = box.width - UmlTemplateGeometry.TEMPLATE_OUT
            val titleW = estimateLabelWidth(text = name, charPx = TITLE_CHAR_PX)
            val stereoW = if (stereoLine.isEmpty()) 0 else estimateLabelWidth(text = stereoLine, charPx = STEREO_CHAR_PX)
            val w = maxOf(size.width, maxOf(titleW, stereoW) + 2 * (inner + UmlTemplateGeometry.TEMPLATE_TITLE_GAP) + BOX_H_PADDING)
            val h = size.height + maxOf(0f, UmlTemplateGeometry.requiredHeaderHeight(box.height) - naturalHeader)
            return Size(width = w, height = h)
        }

        /** Width of one part box (UML-0009); mirrors `partWidth` in `UmlClassPartsSvg`. */
        private fun partWidth(part: UmlPart): Float =
            maxOf(PART_MIN_W, estimateLabelWidth(text = partLabel(part), charPx = BODY_CHAR_PX) + 2 * PART_TEXT_PAD_X)

        private fun classSize(c: UmlClass): Size =
            classLikeSize(
                id = c.id,
                name = c.name,
                stereotypes = c.stereotypes,
                appliedStereotypes = c.appliedStereotypes,
                attributes = c.attributes,
                operations = c.operations,
                parts = c.parts,
                templateParameters = c.templateParameters,
                partsInRow = c.hasRowParts(),
                titleOnly = UmlBoundNameView.isBoundTitle(c),
                band = UmlCollaborationUseGeometry.items(owner = c, collaborations = collaborationsById),
            )

        /** The connectors of the diagram that join two parts of the class [id] (UML-0034 row layout). */
        private fun partConnectors(
            id: String,
            parts: List<UmlPart>,
        ): List<UmlConnector> {
            val ids = parts.mapTo(mutableSetOf()) { it.id }
            return view.elements.filterIsInstance<UmlConnector>().filter { it.end1Id in ids && it.end2Id in ids }
        }

        /**
         * Association-class sizing — identical box shape to [classSize] (same
         * renderer, see [classLikeSize] KDoc). The extra connection an
         * association class carries for its tether (see [countConnections])
         * is already folded into [connectionsById] before this runs, so no
         * additional adjustment is needed here beyond what [classLikeSize]
         * already applies via [connectionPuffer].
         */
        private fun associationClassSize(ac: UmlAssociationClass): Size =
            classLikeSize(
                id = ac.id,
                name = ac.name,
                stereotypes = ac.stereotypes,
                appliedStereotypes = ac.appliedStereotypes,
                attributes = ac.attributes,
                operations = ac.operations,
                templateParameters = ac.templateParameters,
            )

        /**
         * Enum-Größe — entspricht dem cy-Akkumulator in
         * [dev.kuml.io.svg.uml.renderUmlEnum]:
         *   start 18 (Top-Padding) + applied stereo header
         *   + 14 («enumeration»-Keyword) + 20 (Titel) + 6 (Gap)
         *   + 14 (Divider, falls Literals vorhanden)
         *   + literals × 13 + Bottom-Padding.
         *
         * Vor V3.0.11 fielen Enums durch das `when` in [collect] und bekamen den
         * `DEFAULT_W × DEFAULT_H` (160 × 80) Fallback — schon ab 3 Literals lief
         * die Liste unten aus der Box (siehe Vault-Note OrderStatus / CANCELLED).
         */
        private fun enumSize(e: UmlEnumeration): Size {
            val nameLine = e.name
            val stereoLine = stereoLabel(e.appliedStereotypes) ?: "«enumeration»"
            val literalLines = e.literals.map { it.name }
            var w = boxWidth(nameLine = nameLine, stereoLine = stereoLine, bodyLines = literalLines)
            // Enum has «enumeration» keyword always → hasStereo = true.
            // Literals slot into the "attributes" compartment shape.
            var h = boxHeight(hasStereo = true, attrs = e.literals.size, ops = 0)
            if (e.templateParameters.isNotEmpty()) {
                val adjusted =
                    withTemplateBox(
                        size = Size(width = w, height = h),
                        name = nameLine,
                        stereoLine = stereoLine,
                        params = e.templateParameters,
                        naturalHeader = UmlTemplateGeometry.KEYWORD_HEADER_H,
                    )
                w = adjusted.width
                h = adjusted.height
            }
            val (wExtra, hExtra) = connectionPuffer(e.id)
            return Size(width = w + wExtra, height = h + hExtra)
        }

        /**
         * Instance-Größe für UmlInstanceSpecification (Object Diagram).
         *
         * Renderer-Konvention aus [dev.kuml.io.svg.uml.renderUmlInstance]:
         *   - Header `name : Classifier` (oder `: Classifier` anonym), unterstrichen.
         *   - Divider bei cy = 24 falls Slots existieren.
         *   - Pro Slot eine Zeile `featureName = value`, cy += 13.
         *   - Slot-Texte (auch Instanzreferenzen) kommen aus [UmlInstanceValueFormat], derselben
         *     Funktion, die der Renderer nutzt.
         */
        private fun instanceSize(i: UmlInstanceSpecification): Size {
            val nameLine = i.headerText
            val slotLines =
                i.slots.map {
                    UmlInstanceValueFormat.slotText(
                        slot = it,
                        instancesById = instancesById,
                        showType = showSlotTypes,
                    )
                }
            val specLine = i.specification?.let { UmlInstanceValueFormat.valueText(value = it, instancesById = instancesById) }
            // Instance hat keine Stereotype-Zeile — Header ist nur der unterstrichene
            // Klassifikator-Bezug. Der Instanzwert (falls vorhanden) steht als eigene Zeile darunter.
            val w = boxWidth(nameLine = nameLine, stereoLine = "", bodyLines = listOfNotNull(specLine) + slotLines)
            val extra = if (specLine != null) INSTANCE_SPEC_LINE_H else 0f
            val h = boxHeight(hasStereo = false, attrs = i.slots.size, ops = 0, extra = extra)
            val (wExtra, hExtra) = connectionPuffer(i.id)
            return Size(width = w + wExtra, height = h + hExtra)
        }

        /**
         * Größe einer ACTION-/OBJECT-Activity-Node-Box.
         *
         * Vorher (siehe [dev.kuml.layout.bridge.UmlLayoutBridge.ACTIVITY_ACTION_WIDTH])
         * bekam JEDE Action-Box unabhängig vom Label immer exakt
         * `160 × 60` — lange Labels wie
         * `"2. Hostsprachen-Wahl nach Trainingsdaten-Affinität"` liefen rechts
         * aus der Box, weil [dev.kuml.io.svg.uml.renderUmlActivityNode] das
         * Label als einzeiligen, zentrierten `<text>` ohne Wort-Wrap zeichnet.
         *
         * Fix: Breite wächst mit der Label-Länge, analog zu [boxWidth] für
         * Klassen — `estimateLabelWidth` mit [TITLE_CHAR_PX] (Action-Labels
         * werden wie Klassentitel gerendert, CSS-Klasse `kuml-title`), plus
         * horizontales Padding, gedeckelt nach unten auf die bisherige
         * `160`-Konstante (kurze Labels behalten die gewohnte Box-Größe).
         * Höhe bleibt fix bei `ACTIVITY_ACTION_HEIGHT` (60 px) — Single-Line-
         * Text, kein Wort-Wrap in V1 dieses Fixes.
         */
        private fun activityActionSize(
            node: UmlActivityNode,
            labelOverride: String? = null,
        ): Size {
            val label = labelOverride ?: node.displayName(activitiesById)
            val measured = estimateLabelWidth(text = label, charPx = TITLE_CHAR_PX).toFloat() + BOX_H_PADDING
            // Wave 58: the partition line above the name; 0 without one, so the old sizes stay.
            val line = node.partitionLine(partitionName)
            val lineW = if (line == null) 0f else estimateLabelWidth(text = line, charPx = STEREO_CHAR_PX).toFloat()
            val lineH = if (line == null) 0f else ACTIVITY_PARTITION_LINE_HEIGHT
            val w =
                maxOf(
                    UmlLayoutBridge.ACTIVITY_ACTION_WIDTH,
                    measured,
                    if (line == null) 0f else lineW + BOX_H_PADDING,
                )
            val pins =
                if (node.kind == UmlActivityNodeKind.ACTION ||
                    node.kind == UmlActivityNodeKind.CALL_BEHAVIOR ||
                    node.kind.isSimpleAction ||
                    node.kind.isVariableAction ||
                    node.kind.isStructuralFeatureAction ||
                    node.kind.isAssociationAction
                ) {
                    node.pins.take(UmlPin.MAX_PER_ACTION)
                } else {
                    emptyList()
                }
            if (pins.isEmpty()) return Size(width = w, height = UmlLayoutBridge.ACTIVITY_ACTION_HEIGHT + lineH)
            // UML-0074: pins sit on the left (input) and right (output) edge; their labels are drawn inside the box,
            // so the width must hold the title between the two label columns, the height the longer pin column.
            val inputs = pins.filter { it.direction == UmlPinDirection.IN }
            val outputs = pins.filter { it.direction == UmlPinDirection.OUT }

            fun column(side: List<UmlPin>): Float =
                if (side.isEmpty()) {
                    0f
                } else {
                    side.maxOf { estimateLabelWidth(text = it.displayLabel(), charPx = BODY_CHAR_PX) }.toFloat() +
                        UmlPin.SIZE / 2f + ACTIVITY_PIN_LABEL_GAP * 2f +
                        (if (side.any { it.isException }) ACTIVITY_PIN_EXCEPTION_ROOM else 0f)
                }
            val titleW = maxOf(estimateLabelWidth(text = label, charPx = TITLE_CHAR_PX).toFloat(), lineW)
            val wide = maxOf(w, titleW + 2f * maxOf(column(inputs), column(outputs)) + ACTIVITY_PIN_LABEL_GAP * 2f)
            val rows = maxOf(inputs.size, outputs.size)
            val high = maxOf(UmlLayoutBridge.ACTIVITY_ACTION_HEIGHT, 2f * UmlPin.EDGE_PAD + (rows - 1) * UmlPin.PITCH)
            return Size(width = wide, height = high + lineH)
        }

        /**
         * An expansion region (UML 2.5.1 16.12): at least the frame of a structured node and wide or high enough for the
         * cell rows on one side. Also used when it has no children and is drawn from its node bounds.
         */
        private fun expansionRegionSize(node: UmlActivityNode): Size {
            val base = activityActionSize(node = node)
            val cells = UmlActExpansionLayout.minSize(nodes = node.expansionNodes, flow = layoutDirection)
            return Size(
                width = maxOf(base.width, UmlActivityFrameGeometry.STRUCT_MIN_W, cells.width),
                height = maxOf(base.height, UmlActivityFrameGeometry.STRUCT_MIN_H, cells.height),
            )
        }

        /**
         * Größe eines `UmlNode`-Knotens (Deployment-Diagramm: node / device /
         * executionEnvironment).
         *
         * [dev.kuml.io.svg.uml.renderUmlNode] zeichnet einen zentrierten, einzeiligen
         * `«device»`/`«executionEnvironment»`-Stereotyp-Header (nur für diese beiden
         * `nodeKind`s) gefolgt vom Namen — beides ohne Wort-Wrap.
         *
         * Vor diesem Fix fiel [UmlNode] durch den `else`-Zweig in [collect] und
         * Blatt-Knoten (keine Kinder/Artefakte) erhielten immer `DEFAULT_W × DEFAULT_H`
         * (160 × 80) — lange Server-Titel wie
         * `"netcup VPS 1000 G12 (Debian 13, 159.195.157.203)"` (~50 Zeichen → ~444 px)
         * liefen weit über die Box hinaus.
         *
         * Wird auch für **Compound**-Knoten (mit Kindern/Artefakten) berechnet: dort
         * fließt derselbe Wert als [dev.kuml.layout.LayoutGroup.minSize] in
         * [UmlLayoutBridge.addDeploymentNode] ein und garantiert, dass der eigene
         * zentrierte Titel-Header in den Rahmen passt, selbst wenn die enthaltenen
         * Kinder/Artefakte schmaler wären — analog zum bestehenden Muster für
         * expandierte BPMN-Sub-Prozesse
         * ([dev.kuml.layout.bridge.bpmn.BpmnContentSizeProvider]).
         */
        private fun deploymentNodeSize(n: UmlNode): Size {
            val stereoLine =
                when (n.nodeKind) {
                    "device" -> "«device»"
                    "executionEnvironment" -> "«executionEnvironment»"
                    else -> ""
                }
            val w = boxWidth(nameLine = n.name, stereoLine = stereoLine, bodyLines = emptyList())
            return Size(width = w, height = DEFAULT_H)
        }

        /**
         * Size of a node or artifact instance (UML-0055): the width follows the keyword, the header `name : Type` and
         * the body lines; the height is the larger of the node/artifact minimum and the geometry of
         * [UmlDeploymentInstanceGeometry]. An instance that holds nested instances shows no body (the nested
         * instances take its inside), so only the header counts for it.
         */
        private fun deploymentInstanceSize(i: UmlInstanceSpecification): Size {
            val kind = i.deploymentKind ?: return instanceSize(i)
            val body =
                if (i.deployedInstances.isNotEmpty()) {
                    emptyList()
                } else {
                    (
                        listOfNotNull(
                            i.specification?.let { UmlInstanceValueFormat.valueText(value = it, instancesById = instancesById) },
                        ) +
                            i.slots.map {
                                UmlInstanceValueFormat.slotText(slot = it, instancesById = instancesById, showType = showSlotTypes)
                            }
                    ).take(UmlDeploymentInstanceGeometry.MAX_BODY_LINES)
                }
            val w = boxWidth(nameLine = i.headerText, stereoLine = UmlDeploymentInstanceGeometry.keyword(kind) ?: "", bodyLines = body)
            val minH = if (UmlDeploymentInstanceGeometry.isNodeLike(kind)) DEFAULT_H else UmlLayoutBridge.DEPLOYMENT_ARTIFACT_SIZE.height
            val h = maxOf(minH, UmlDeploymentInstanceGeometry.contentHeight(kind = kind, bodyLines = body.size))
            return Size(width = w, height = h)
        }

        /**
         * Größe eines `UmlArtifact`-Knotens (Deployment-Diagramm).
         *
         * [dev.kuml.io.svg.uml.renderUmlArtifact] zeichnet immer einen zentrierten
         * `«artifact»`-Header gefolgt vom Namen, beides einzeilig ohne Wort-Wrap.
         *
         * Vor diesem Fix rief [collect] [sizeOf] für Artefakte gar nicht erst auf —
         * jedes Artefakt bekam unabhängig vom Namen die feste Konstante
         * [UmlLayoutBridge.DEPLOYMENT_ARTIFACT_SIZE] (120 × 52). Namen wie
         * `"GHCR Images (kuml-render, kuml-portal)"` (~39 Zeichen → ~352 px) liefen
         * weit über die Box hinaus.
         */
        private fun deploymentArtifactSize(a: UmlArtifact): Size {
            val w = boxWidth(nameLine = a.name, stereoLine = "«artifact»", bodyLines = emptyList())
            return Size(width = w, height = UmlLayoutBridge.DEPLOYMENT_ARTIFACT_SIZE.height)
        }

        /**
         * Size of a deployment specification box (wave D2): the keyword, the name and the compartment lines; the width
         * follows the longest text, the height [dev.kuml.layout.bridge.uml.UmlDeploymentSpecGeometry.height].
         */
        private fun deploymentSpecSize(spec: dev.kuml.uml.UmlDeploymentSpecification): Size {
            val lines = spec.compartmentLines()
            val w = boxWidth(nameLine = spec.name, stereoLine = dev.kuml.uml.UmlDeploymentSpecification.KEYWORD, bodyLines = lines)
            val h =
                dev.kuml.layout.bridge.uml.UmlDeploymentSpecGeometry
                    .height(lines = lines.size)
            return Size(width = w, height = maxOf(h, UmlLayoutBridge.DEPLOYMENT_ARTIFACT_SIZE.height))
        }

        /**
         * Größe eines `UmlActor`-Knotens (Use-Case-Diagramm) — Strichmännchen mit
         * zentriertem, einzeiligem Namen darunter
         * ([dev.kuml.io.svg.uml.renderUmlActor]).
         *
         * Vor diesem Fix fiel [UmlActor] durch den `else`-Zweig in [collect] und
         * bekam immer `DEFAULT_W × DEFAULT_H` (160 × 80) — lange Actor-Namen wie
         * `"Payment Provider (BOG iPay / TBC Pay)"` (38 Zeichen → ~251 px) liefen
         * über die Box hinaus, auch wenn das ohne sichtbaren Box-Rahmen (nur das
         * Strichmännchen selbst hat eine Umrandung) weniger sofort auffällt als
         * bei Use-Case-Ellipsen oder Klassenboxen.
         */
        private fun actorSize(a: UmlActor): Size {
            val nameW = estimateLabelWidth(text = a.name, charPx = BODY_CHAR_PX)
            return Size(width = maxOf(DEFAULT_W, nameW.toFloat() + BOX_H_PADDING), height = DEFAULT_H)
        }

        /**
         * Größe eines `UmlUseCase`-Knotens — Ellipse mit zentriertem, einzeiligem
         * Namen ([dev.kuml.io.svg.uml.renderUmlUseCase]). Analog zum SysML-2-
         * Pendant (`Sysml2LayoutBridge.UC_ELLIPSE_H_PAD`, kuml-layout-bridge):
         * eine Ellipse erreicht ihre volle Breite nur exakt auf der vertikalen
         * Mitte, daher braucht Text dort mehr Randabstand als eine Rechteck-Box —
         * sonst wirkt er, als würde er die gekrümmte Kontur berühren oder
         * überschreiten.
         *
         * Vor diesem Fix fiel [UmlUseCase] durch den `else`-Zweig in [collect] und
         * bekam immer `DEFAULT_W × DEFAULT_H` (160 × 80) — lange Use-Case-Namen wie
         * `"Rate Tradesperson (Symmetric, Double-Blind)"` (44 Zeichen → ~290 px)
         * liefen weit über den Ellipsenrand hinaus (siehe Vault-Diagramm
         * `use-case-customer.kuml.kts`, Pepela Portal).
         */
        private fun usecaseSize(u: UmlUseCase): Size {
            val nameW = estimateLabelWidth(text = u.name, charPx = BODY_CHAR_PX)
            return Size(width = maxOf(DEFAULT_W, nameW.toFloat() + 2 * ELLIPSE_H_PAD), height = DEFAULT_H)
        }

        /**
         * Counts how many lines [text] wraps to at [maxWidthPx] — mirrors the
         * word-boundary algorithm in `wrapStateName()`
         * (`dev.kuml.io.svg.uml.UmlStateSvg.kt`, kuml-io-svg) exactly, just
         * returning a count instead of the line list. kuml-io-svg doesn't
         * depend on kuml-layout-bridge, so this is duplicated rather than
         * shared — same established pattern as `wrappedLineCount` in
         * `Sysml2LayoutBridge` and `contentAwareRowHeight` in
         * `BlueprintGridConstants`.
         */
        private fun stateWrappedLineCount(
            text: String,
            maxWidthPx: Float,
        ): Int {
            val maxChars = (maxWidthPx / BODY_CHAR_PX).toInt().coerceAtLeast(1)
            val words = text.split(" ")
            var lines = 0
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (candidate.length <= maxChars) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) lines++
                    current = word
                }
            }
            if (current.isNotEmpty()) lines++
            return lines.coerceAtLeast(1)
        }

        /**
         * Größe eines einfachen `UmlState`-Knotens (ein Composite State —
         * `substates` nicht leer — wird nicht hier, sondern von
         * `UmlLayoutBridge` als ELK-Compound-Gruppe aus seinen Substates
         * heraus dimensioniert; [collect] ruft diese Funktion dafür gar
         * nicht erst auf).
         *
         * Vor diesem Fix fiel [UmlState] durch den `else`-Zweig in [collect]
         * und bekam immer `DEFAULT_W × DEFAULT_H` (160 × 80) — der Renderer
         * ([dev.kuml.io.svg.uml.renderUmlState]) zeichnete den Namen zudem
         * immer einzeilig, sodass ein Name wie "Antragsvorschlag
         * Eingereicht auf Agora-Platform" seitlich weit über den Rand
         * hinauslief (State-Machine-Diagramm "Meeting Document Status").
         * `renderUmlState` bricht den Namen jetzt wortweise um; die Breite
         * bleibt bewusst bei [DEFAULT_W] (wie schon für kürzere Namen) —
         * nur die Höhe wächst content-aware, analog zum "Breite fix, Höhe
         * wächst"-Muster von Blueprint-Step-Cards und
         * SysML-2-Requirement-Boxen.
         */
        private fun stateSize(s: UmlState): Size {
            val compartment =
                StateActionCompartment.lines(invariant = s.invariant, entry = s.entry, doActivity = s.doActivity, exit = s.exit)
            if (compartment.isNotEmpty()) {
                // PAL wave 2D-b: name on top (wrapped), separator, then the action compartment. The box grows
                // with the longest compartment line (width) and with name lines + compartment lines (height).
                val width = maxOf(DEFAULT_W, StateActionCompartment.width(compartment))
                val nameLines = stateWrappedLineCount(text = s.name, maxWidthPx = width - STATE_H_PADDING)
                val dividerY = stateDividerY(nameLines)
                val needed =
                    dividerY + STATE_COMPARTMENT_TOP_GAP + compartment.size * StateActionCompartment.LINE_H + STATE_COMPARTMENT_BOTTOM_PAD
                return Size(width = width, height = maxOf(needed, STATE_COMPARTMENT_MIN_H))
            }
            val wrapWidthPx = DEFAULT_W - STATE_H_PADDING
            val lines = stateWrappedLineCount(text = s.name, maxWidthPx = wrapWidthPx)
            val neededHeight = (lines - 1) * STATE_LINE_HEIGHT + STATE_HEIGHT_SAFETY_PADDING
            return Size(width = DEFAULT_W, height = maxOf(DEFAULT_H, neededHeight))
        }

        private fun interfaceSize(i: UmlInterface): Size {
            val nameLine = i.name
            val stereoLine = stereoLabel(i.appliedStereotypes) ?: "«interface»"

            val opLines = i.operations.map { it.toFormattedLine() } + inheritedOperationLines(i.id)
            val attrLines = i.attributes.map { it.toFormattedLine() } + inheritedAttributeLines(i.id)
            val details = detailLinesOf(i.operations)

            var w = boxWidth(nameLine = nameLine, stereoLine = stereoLine, bodyLines = attrLines + opLines, detailLines = details)
            var h =
                boxHeight(hasStereo = true, attrs = attrLines.size, ops = opLines.size, extra = UmlOperationDetailGeometry.height(details))
            if (i.templateParameters.isNotEmpty()) {
                val adjusted =
                    withTemplateBox(
                        size = Size(width = w, height = h),
                        name = nameLine,
                        stereoLine = stereoLine,
                        params = i.templateParameters,
                        naturalHeader = UmlTemplateGeometry.KEYWORD_HEADER_H,
                    )
                w = adjusted.width
                h = adjusted.height
            }
            val (wExtra, hExtra) = connectionPuffer(i.id)
            return withBand(
                size = Size(width = w + wExtra, height = h + hExtra),
                band = UmlCollaborationUseGeometry.items(owner = i, collaborations = collaborationsById),
            )
        }

        /**
         * Data-type size, mirrors `renderUmlDataType` in kuml-io-svg: an optional applied-stereotype line, always the
         * «dataType» keyword line, then the name. Unlike [interfaceSize], BOTH header lines are measured when stereotypes exist.
         */
        private fun dataTypeSize(d: UmlDataType): Size {
            val merged = (d.appliedStereotypes.map { it.stereotypeName } + d.stereotypes.filter { it.isNotBlank() }).distinct()
            val stereoLabel = if (merged.isEmpty()) null else "«" + merged.joinToString(", ") + "»"
            val keywordLine = "«dataType»"
            val widestHeader = if ((stereoLabel?.length ?: 0) > keywordLine.length) stereoLabel!! else keywordLine

            val attrLines = d.attributes.map { it.toFormattedLine() } + inheritedAttributeLines(d.id)
            val opLines = d.operations.map { it.toFormattedLine() } + inheritedOperationLines(d.id)
            val details = detailLinesOf(d.operations)
            var w = boxWidth(nameLine = d.name, stereoLine = widestHeader, bodyLines = attrLines + opLines, detailLines = details)
            var h =
                boxHeight(
                    hasStereo = true,
                    attrs = attrLines.size,
                    ops = opLines.size,
                    extra = (if (stereoLabel != null) DATATYPE_STEREO_EXTRA_H else 0f) + UmlOperationDetailGeometry.height(details),
                )
            if (d.templateParameters.isNotEmpty()) {
                val adjusted =
                    withTemplateBox(
                        size = Size(width = w, height = h),
                        name = d.name,
                        stereoLine = widestHeader,
                        params = d.templateParameters,
                        naturalHeader = UmlTemplateGeometry.KEYWORD_HEADER_H + (if (stereoLabel != null) DATATYPE_STEREO_EXTRA_H else 0f),
                    )
                w = adjusted.width
                h = adjusted.height
            }
            val (wExtra, hExtra) = connectionPuffer(d.id)
            return Size(width = w + wExtra, height = h + hExtra)
        }

        private fun componentSize(c: UmlComponent): Size {
            // V3.x — Composite-Structure: Wenn die Komponente verschachtelte
            // Parts (`nestedComponents`) hat, wächst die Box so weit, dass sie
            // alle Parts als Innenstruktur umschließt. Die Innen-Layout-Mathe
            // (Stack + Insets) ist mit dem SVG-Renderer
            // [dev.kuml.io.svg.uml.renderUmlComponent] spiegelbar gehalten —
            // beide nutzen identische `chromeHeight` / `nestedPart*`-Konstanten,
            // weil kuml-io-svg bewusst NICHT an kuml-layout-bridge hängt.
            if (c.nestedComponents.isNotEmpty()) {
                val (wExtra, hExtra) = connectionPuffer(c.id)
                return withBand(
                    size =
                        Size(
                            width = componentTemplateWidth(c = c, width = compositeWidth(c = c)) + wExtra,
                            height = maxOf(compositeHeight(c = c), DEFAULT_H) + hExtra,
                        ),
                    band = UmlCollaborationUseGeometry.items(owner = c, collaborations = collaborationsById),
                )
            }

            // ── Klassischer (flacher) Component ohne Innenleben — unverändert ──
            val w = componentTemplateWidth(c = c, width = chromeWidth(c))
            val hasFeatures = c.attributes.isNotEmpty() || c.operations.isNotEmpty()
            // Component always has «component» line + optional applied stereo line.
            val stereoLine = stereoLabel(c.appliedStereotypes) ?: ""
            val h =
                COMP_HEADER_H +
                    (if (stereoLine.isNotEmpty()) STEREO_LINE_H else 0f) +
                    NAME_LINE_H +
                    (if (hasFeatures) DIVIDER_GAP + (c.attributes.size + c.operations.size) * FEATURE_LINE_H + DIVIDER_GAP else 0f) +
                    BOX_BOTTOM_PAD
            val (wExtra, hExtra) = connectionPuffer(c.id)
            return withBand(
                size = Size(width = w + wExtra, height = maxOf(h, DEFAULT_H) + hExtra),
                band = UmlCollaborationUseGeometry.items(owner = c, collaborations = collaborationsById),
            )
        }

        /**
         * UML-0040: a component with template parameters is wide enough for the title (centred at `(w - 20) / 2`), the
         * component symbol and the parameter box side by side; mirrors `drawComponentBox` through [UmlTemplateGeometry].
         */
        private fun componentTemplateWidth(
            c: UmlComponent,
            width: Float,
        ): Float {
            if (c.templateParameters.isEmpty()) return width
            val box = UmlTemplateGeometry.boxSize(c.templateParameters)
            val titleW = estimateLabelWidth(text = c.name, charPx = TITLE_CHAR_PX)
            val stereoW = estimateLabelWidth(text = stereoLabel(c.appliedStereotypes) ?: "«component»", charPx = STEREO_CHAR_PX)
            // title right edge (w - 20) / 2 + titleW / 2 + gap  <=  symbol left edge w - box.width - 8 - gap
            val gap = UmlTemplateGeometry.TEMPLATE_TITLE_GAP
            return maxOf(width, maxOf(titleW, stereoW) + 2 * (box.width + gap) - 4f)
        }

        /**
         * Inhalts-Breite einer Component-Box (Titel/Stereotyp/Features + Port-
         * Label-Reserve), OHNE Anschluss-Puffer und OHNE Innenstruktur.
         *
         * V2.0.45 — Ports wechseln zwischen links (gerader Index) und rechts
         * (ungerader Index); Inside-Labels sitzen auf der Titel-Zeile. Links/
         * rechts-Maxima werden getrennt addiert plus Gap, damit Titel und Labels
         * auf derselben Zeile koexistieren (AUTOSAR engine-control Bug).
         */
        private fun chromeWidth(c: UmlComponent): Float {
            val stereoLine = stereoLabel(c.appliedStereotypes) ?: ""
            val attrLines = c.attributes.map { it.toFormattedLine() }
            val opLines = c.operations.map { it.toFormattedLine() }
            var w = boxWidth(nameLine = c.name, stereoLine = stereoLine, bodyLines = attrLines + opLines)
            if (c.ports.isNotEmpty()) {
                val leftPorts = c.ports.filterIndexed { idx, _ -> idx % 2 == 0 }
                val rightPorts = c.ports.filterIndexed { idx, _ -> idx % 2 == 1 }
                val maxLeftLabel = leftPorts.maxOfOrNull { estimateLabelWidth(text = it.name, charPx = SMALL_CHAR_PX) } ?: 0
                val maxRightLabel = rightPorts.maxOfOrNull { estimateLabelWidth(text = it.name, charPx = SMALL_CHAR_PX) } ?: 0
                w += maxLeftLabel + maxRightLabel + PORT_RESERVE * 2f
            }
            return w
        }

        /**
         * Gesamthöhe einer Component-Box inklusive verschachtelter Parts.
         * Rekursiv: ein Part kann selbst Parts haben.
         *
         * Spiegelt die Stack-Mathe in `renderUmlComponent`:
         *   Chrome-Höhe + Top-Gap + Σ Part-Höhen + (n-1)·Part-Gap + Bottom-Pad.
         *
         * [depth] wird bei jedem rekursiven Abstieg dekrementiert. Erreicht er 0,
         * wird ein [IllegalStateException] geworfen — Schutz gegen zyklische oder
         * pathologisch tiefe `nestedComponents`-Graphen (z.B. nach XMI-Import).
         */
        private fun compositeHeight(
            c: UmlComponent,
            depth: Int = MAX_NESTING_DEPTH,
        ): Float {
            if (depth <= 0) {
                throw IllegalStateException(
                    "UmlComponent nesting depth exceeds $MAX_NESTING_DEPTH — " +
                        "possible cycle in nestedComponents (component id: ${c.id})",
                )
            }
            val chrome = chromeHeight(c)
            if (c.nestedComponents.isEmpty()) {
                return maxOf(chrome + NESTED_BOTTOM_PAD, NESTED_PART_MIN_H)
            }
            val parts = c.nestedComponents
            val stack =
                parts.sumOf { compositeHeight(c = it, depth = depth - 1).toDouble() }.toFloat() +
                    (parts.size - 1) * NESTED_PART_GAP
            return chrome + NESTED_TOP_GAP + stack + NESTED_BOTTOM_PAD
        }

        /**
         * Gesamtbreite einer Component-Box inklusive verschachtelter Parts.
         * Rekursiv: max(eigene Chrome-Breite, breitester Part + 2·Seiten-Inset).
         *
         * [depth] wird bei jedem rekursiven Abstieg dekrementiert. Erreicht er 0,
         * wird ein [IllegalStateException] geworfen — Schutz gegen zyklische oder
         * pathologisch tiefe `nestedComponents`-Graphen (z.B. nach XMI-Import).
         */
        private fun compositeWidth(
            c: UmlComponent,
            depth: Int = MAX_NESTING_DEPTH,
        ): Float {
            if (depth <= 0) {
                throw IllegalStateException(
                    "UmlComponent nesting depth exceeds $MAX_NESTING_DEPTH — " +
                        "possible cycle in nestedComponents (component id: ${c.id})",
                )
            }
            val cw = chromeWidth(c)
            if (c.nestedComponents.isEmpty()) return cw
            val sideInset = NESTED_SIDE_PAD + if (c.ports.isNotEmpty()) NESTED_PORT_CLEARANCE else 0f
            val innerMax = c.nestedComponents.maxOf { compositeWidth(c = it, depth = depth - 1) }
            return maxOf(cw, innerMax + sideInset * 2f)
        }

        /**
         * Vertikaler Platz, den die "Chrome" einer Komponente belegt — Stereotyp-
         * Zeile (falls vorhanden) + «component»-Keyword + Titel + Feature-
         * Compartments. Das ist die Y-Position, ab der die Innenstruktur (Parts)
         * beginnen darf. Spiegelt die `cy`-Progression in `renderUmlComponent`
         * (zeilenbasiert, KEINE Zeichenbreiten — daher leicht spiegelbar).
         */
        private fun chromeHeight(c: UmlComponent): Float {
            val hasStereoHeader =
                c.appliedStereotypes.isNotEmpty() || c.stereotypes.any { it.isNotBlank() }
            var cy = NESTED_CHROME_START
            if (hasStereoHeader) cy += NESTED_STEREO_H
            cy += NESTED_KEYWORD_H
            cy += NESTED_NAME_H
            val hasFeatures = c.attributes.isNotEmpty() || c.operations.isNotEmpty()
            if (hasFeatures) {
                cy += NESTED_FEATURE_TOP_GAP + NESTED_FEATURE_DIVIDER_GAP
                cy += c.attributes.size * NESTED_FEATURE_LINE_H
                if (c.attributes.isNotEmpty() && c.operations.isNotEmpty()) {
                    cy += NESTED_FEATURE_DIVIDER_GAP
                }
                cy += c.operations.size * NESTED_FEATURE_LINE_H
            }
            return cy
        }

        // ── Formatting helpers (mirrors UmlFormatHelpers.kt, kept local to bridge) ──

        /** UML-0016: the `^` lines of the inherited attributes of [id]; empty when the switch is off. */
        private fun inheritedAttributeLines(id: String): List<String> =
            inherited?.attributesOf(id).orEmpty().map { inheritedLine(it.property.toFormattedLine()) }

        /** UML-0016: the `^` lines of the inherited operations of [id]; empty when the switch is off. */
        private fun inheritedOperationLines(id: String): List<String> =
            inherited?.operationsOf(id).orEmpty().map { inheritedLine(it.operation.toFormattedLine()) }

        private fun UmlProperty.toFormattedLine(): String {
            // ADR-0017: merge applied (typed) stereotypes with the plain display-label
            // `stereotypes: List<String>` field — StereotypeHelper.featureStereotypeTspan()
            // renders both, so the width estimate has to account for both too, otherwise
            // a plain `stereotypes += "Column"` overflows the class box to the right.
            val names = (appliedStereotypes.map { it.stereotypeName } + stereotypes.filter { it.isNotBlank() }).distinct()
            val stereoPrefix = if (names.isEmpty()) "" else "«${names.joinToString(", ")}» "
            return stereoPrefix + displayLine(showVisibility = showVisibility)
        }

        private fun UmlOperation.toFormattedLine(): String {
            // ADR-0017: see UmlProperty.toFormattedLine() above — merge applied + plain.
            val names = (appliedStereotypes.map { it.stereotypeName } + stereotypes.filter { it.isNotBlank() }).distinct()
            val stereoPrefix = if (names.isEmpty()) "" else "«${names.joinToString(", ")}» "
            return stereoPrefix + displayLine(showVisibility = showVisibility)
        }

        private fun stereoLabel(applied: List<AppliedStereotype>): String? =
            if (applied.isEmpty()) {
                null
            } else {
                "«" + applied.joinToString(", ") { it.stereotypeName } + "»"
            }

        private fun boxWidth(
            nameLine: String,
            stereoLine: String,
            bodyLines: List<String>,
            detailLines: List<String> = emptyList(),
        ): Float {
            val titleW = estimateLabelWidth(text = nameLine, charPx = TITLE_CHAR_PX)
            val stereoW = if (stereoLine.isEmpty()) 0 else estimateLabelWidth(text = stereoLine, charPx = STEREO_CHAR_PX)
            val bodyMax = bodyLines.maxOfOrNull { estimateLabelWidth(text = it, charPx = BODY_CHAR_PX) } ?: 0
            val detailMax = UmlOperationDetailGeometry.width(lines = detailLines, bodyCharPx = BODY_CHAR_PX)
            val raw = maxOf(titleW, stereoW, bodyMax, detailMax)
            return maxOf(DEFAULT_W, raw.toFloat() + BOX_H_PADDING)
        }

        private fun boxHeight(
            hasStereo: Boolean,
            attrs: Int,
            ops: Int,
            extra: Float = 0f,
        ): Float = maxOf(boxContentHeight(hasStereo = hasStereo, attrs = attrs, ops = ops, extra = extra), DEFAULT_H)

        /** [boxHeight] without the minimum height. */
        private fun boxContentHeight(
            hasStereo: Boolean,
            attrs: Int,
            ops: Int,
            extra: Float = 0f,
        ): Float {
            val attrCompartment = if (attrs > 0) DIVIDER_GAP + attrs * FEATURE_LINE_H else 0f
            val opsCompartment = if (ops > 0) DIVIDER_GAP + ops * FEATURE_LINE_H else 0f
            return (if (hasStereo) STEREO_LINE_H else 0f) +
                NAME_LINE_H +
                attrCompartment + opsCompartment +
                BOX_BOTTOM_PAD +
                extra
        }

        private fun estimateLabelWidth(
            text: String,
            charPx: Float = BODY_CHAR_PX,
        ): Int = (text.length * charPx).toInt()

        public companion object {
            /** Height of an activity parameter node (UML-0076). */
            public const val ACTIVITY_PARAMETER_HEIGHT: Float = 28f

            /** Smallest and largest width of an activity parameter node (UML-0076). */
            public const val ACTIVITY_PARAMETER_MIN_WIDTH: Float = 72f
            public const val ACTIVITY_PARAMETER_MAX_WIDTH: Float = 220f

            /** Width of an activity parameter node for [label] (UML-0076): text plus padding, clamped. */
            public fun activityParameterWidth(label: String): Float =
                ((label.length * BODY_CHAR_PX) + ACTIVITY_PARAMETER_PADDING).coerceIn(
                    ACTIVITY_PARAMETER_MIN_WIDTH,
                    ACTIVITY_PARAMETER_MAX_WIDTH,
                )

            private const val ACTIVITY_PARAMETER_PADDING: Float = 16f

            // ── Defaults (match UmlLayoutBridge fallback) ─────────────────────────
            public const val DEFAULT_W: Float = 160f

            /** Gap between a pin square and its label, and between a label and the title (UML-0074). */
            private const val ACTIVITY_PIN_LABEL_GAP: Float = 4f

            /** Wave 58: height of the line of further partitions above the name of an activity node. */
            private const val ACTIVITY_PARTITION_LINE_HEIGHT: Float = 14f

            /** Room for the exception triangle next to an output pin (UML-0074). */
            private const val ACTIVITY_PIN_EXCEPTION_ROOM: Float = 12f
            public const val DEFAULT_H: Float = 80f

            // ── Vertical line metrics — match cy increments in the SVG renderers ─
            public const val STEREO_LINE_H: Float = 18f

            /** Height of the applied-stereotype line above the «dataType» keyword (header font 10 + 4). */
            public const val DATATYPE_STEREO_EXTRA_H: Float = 14f
            public const val NAME_LINE_H: Float = 20f
            public const val FEATURE_LINE_H: Float = 13f
            public const val DIVIDER_GAP: Float = 14f
            public const val BOX_BOTTOM_PAD: Float = 12f

            /** Height of the instance value line of an object box. */
            public const val INSTANCE_SPEC_LINE_H: Float = 22f

            /** Component-glyph header reserve (two stacked 6px rects + top padding). */
            public const val COMP_HEADER_H: Float = 4f

            // ── Class parts (UML-0009) — mirrored in kuml-io-svg `UmlClassPartsSvg` ──

            /** The renderer starts its compartments up to this much below the measured header (name baseline). */
            public const val PART_HEADER_RESERVE: Float = 4f
            public const val PART_TOP_GAP: Float = 10f
            public const val PART_GAP: Float = 10f
            public const val PART_SIDE_PAD: Float = 14f
            public const val PART_BOTTOM_PAD: Float = 12f
            public const val PART_H: Float = 28f
            public const val PART_TEXT_PAD_X: Float = 10f
            public const val PART_MIN_W: Float = 60f

            // ── Horizontal char-width estimates ───────────────────────────────────

            /** Avg width of a 14pt bold sans-serif char (incl. ~10% slack). */
            public const val TITLE_CHAR_PX: Float = 8.4f

            /** Avg width of an 11pt regular sans-serif char. */
            public const val BODY_CHAR_PX: Float = 6.6f

            /** Avg width of a 10pt italic sans-serif char (stereotype label). */
            public const val STEREO_CHAR_PX: Float = 5.6f

            /** Avg width of a 9pt sans-serif char (small / port label). */
            public const val SMALL_CHAR_PX: Float = 5.4f

            /** Horizontal padding (left + right) inside a box. */
            public const val BOX_H_PADDING: Float = 24f

            /** Extra reserve so port labels can sit inside without overlapping the title. */
            public const val PORT_RESERVE: Float = 12f

            /**
             * Horizontal padding (left + right) reserved around a Use-Case
             * ellipse's name text. Wider than [BOX_H_PADDING] because text near
             * an ellipse's horizontal extremes visually crowds the curved
             * boundary — the ellipse is only full-width at its vertical center.
             */
            public const val ELLIPSE_H_PAD: Float = 30f

            // ── UmlState: einfacher State mit umgebrochenem Namen ─────────────────
            //
            // Diese Konstanten MÜSSEN mit den gleichnamigen Werten in
            // `dev.kuml.io.svg.uml.UmlStateSvg.kt` (Modul kuml-io-svg) übereinstimmen
            // — gleiche Hauskonvention wie bei NESTED_* oben.

            /** Horizontal padding (left + right) reserved around a simple state's name — mirrors H_PADDING_PX. */
            public const val STATE_H_PADDING: Float = 16f

            /** Line height for a wrapped simple-state name (px) — mirrors LINE_HEIGHT_PX. */
            public const val STATE_LINE_HEIGHT: Float = 13f

            /**
             * Extra vertical clearance so a vertically-centered, wrapped name
             * block never touches the rounded box edge — covers first-line
             * ascent + last-line descent + a small margin.
             */
            public const val STATE_HEIGHT_SAFETY_PADDING: Float = 28f

            /** Y of the separator below the name block of a UML state with an action compartment (first name baseline at 18). */
            public fun stateDividerY(nameLines: Int): Float = 26f + (nameLines - 1) * STATE_LINE_HEIGHT

            /** Distance from that separator to the first compartment baseline. */
            public const val STATE_COMPARTMENT_TOP_GAP: Float = 14f

            /** Space below the last compartment line. */
            public const val STATE_COMPARTMENT_BOTTOM_PAD: Float = 8f

            /** Minimum height of a UML state with an action compartment. */
            public const val STATE_COMPARTMENT_MIN_H: Float = 50f

            // ── Composite-Structure: verschachtelte Parts (V3.x) ──────────────────
            //
            // Diese Konstanten MÜSSEN mit den gleichnamigen Werten in
            // [dev.kuml.io.svg.uml.renderUmlComponent] (Modul kuml-io-svg)
            // übereinstimmen. kuml-io-svg hängt bewusst nicht an
            // kuml-layout-bridge, daher werden Layout-Konstanten gespiegelt
            // (etablierte Hauskonvention, vgl. C4DescriptionWrap ↔
            // C4ContentSizeProvider). Bei Änderung: BEIDE Stellen anpassen.

            /** Gap zwischen der Chrome-Unterkante und dem ersten Part. */
            public const val NESTED_TOP_GAP: Float = 12f

            /** Vertikaler Abstand zwischen zwei gestapelten Parts. */
            public const val NESTED_PART_GAP: Float = 12f

            /** Horizontaler Innen-Abstand von der Parent-Wand zum Part. */
            public const val NESTED_SIDE_PAD: Float = 14f

            /** Abstand vom letzten Part zur Parent-Unterkante. */
            public const val NESTED_BOTTOM_PAD: Float = 14f

            /** Mindesthöhe eines Parts ohne eigenes Innenleben. */
            public const val NESTED_PART_MIN_H: Float = 48f

            /**
             * Zusätzlicher Seiten-Inset, wenn der Parent eigene Boundary-Ports
             * hat — hält einen freien Rand-Streifen für Port-Quadrat + Label frei.
             */
            public const val NESTED_PORT_CLEARANCE: Float = 30f

            // chromeHeight-Zeilenmetriken (spiegeln die cy-Progression im Renderer):
            public const val NESTED_CHROME_START: Float = 20f
            public const val NESTED_STEREO_H: Float = 18f
            public const val NESTED_KEYWORD_H: Float = 15f
            public const val NESTED_NAME_H: Float = 16f
            public const val NESTED_FEATURE_TOP_GAP: Float = 6f
            public const val NESTED_FEATURE_DIVIDER_GAP: Float = 12f

            /**
             * Höhe einer Feature-Zeile (Attribut oder Operation) im Kontext der
             * Composite-Structure-Chrome. Spiegelt `NESTED_FEATURE_LINE_H` in
             * [dev.kuml.io.svg.uml.UmlComponentSvg] — beide Stellen müssen
             * denselben Wert haben damit Layout und Renderer übereinstimmen.
             */
            public const val NESTED_FEATURE_LINE_H: Float = 13f

            // ── Connection-aware sizing (V2.x — siehe CLAUDE.md "Renderer-Sizing-Heuristik") ─

            /**
             * Zusätzliche Pixel pro ein-/ausgehender Kante, addiert auf der Seite,
             * an der ELK Kanten andocken lässt. 14 px liegt in der Mitte des
             * 12–16-px-Bands aus der Heuristik und entspricht ungefähr dem
             * horizontalen Abstand, den ELK pro Edge-Endpunkt am Knotenrand
             * reserviert.
             */
            public const val CONNECTION_PUFFER_PX: Float = 14f

            /**
             * Obergrenze für den Anschluss-Puffer pro Seite. Verhindert, dass
             * Hub-Klassen wie `BankUsers` (20+ FKs) absurd groß werden.
             * 200 px ≈ 14 Kanten — ab da gewinnt nur noch ELK über mehr Layer.
             */
            public const val CONNECTION_PUFFER_MAX_PX: Float = 200f

            /** Estimated width of one character of a role / multiplicity label (same estimate as the label placer). */
            public const val END_LABEL_CHAR_PX: Float = 6f

            /** Padding added to an estimated end-label width. */
            public const val END_LABEL_PAD_PX: Float = 12f

            /**
             * Maximale Schachtelungstiefe für `compositeHeight` / `compositeWidth`.
             * Schützt gegen zyklische `nestedComponents`-Graphen (z.B. nach
             * XMI-Import: A enthält B, B enthält A) und pathologisch tiefe,
             * nicht-zyklische Hierarchien, die einen StackOverflow auslösen würden.
             * 64 ist weit über jedem realistischen UML-Composite-Structure-Modell.
             */
            public const val MAX_NESTING_DEPTH: Int = 64
        }
    }
