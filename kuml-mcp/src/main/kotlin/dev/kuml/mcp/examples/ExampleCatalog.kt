package dev.kuml.mcp.examples

/**
 * One curated bundled example, keyed by its exact bundled filename.
 *
 * @property fileName exact bundled name, including the EN DASH (U+2013) and umlauts used
 *   by the vault notes, e.g. "01 UML Klasse – Order Domain.md". Must match a name
 *   returned by [BundledExamples.listNames] byte-for-byte.
 * @property language one of [ExampleCatalog.languages] — `uml`, `sysml2`, `c4`, `bpmn`,
 *   `blueprint`, or `erm`.
 * @property diagramType kebab-case diagram-type token within [language], e.g. `class`,
 *   `sequence`, `composite-structure`, `bdd`, `container`, `service-blueprint`, `journey`.
 * @property description one-sentence English description of what the example shows.
 */
internal data class CuratedExample(
    val fileName: String,
    val language: String,
    val diagramType: String,
    val description: String,
) {
    /** Source note title — the filename without the trailing ".md". */
    val sourceNote: String get() = fileName.removeSuffix(".md")
}

/**
 * Hand-maintained mapping from bundled `*.md` files under `dsl/examples` to (language,
 * diagramType, description) — the single source of truth backing both the `kuml.examples`
 * MCP tool and the granular `kuml://dsl/examples/<language>/<diagramType>` resources.
 *
 * The language taxonomy mirrors the seven [dev.kuml.core.script.ExtractedDiagram] families,
 * in catalog order: `uml`, `c4`, `sysml2`, `bpmn`, `blueprint`, `erm`, `ui`. `journey` is a **diagramType** within
 * `blueprint` (both `journeyDiagram(...)` and `blueprintDiagram(...)` build a
 * `BlueprintModel`) — not a separate language.
 *
 * Classification is by DSL entry-point builder, not by the note's German title: e.g.
 * "10 BPMN zu UML-Aktivität" opens with `bpmnModel("...")` and is classified `bpmn/process`,
 * even though it also contains a second (non-curated) UML-activity `kuml` block.
 */
internal object ExampleCatalog {
    /** Bundled files intentionally not served, keyed by filename, with a machine-readable reason. */
    internal val excludedFiles: Map<String, String> =
        mapOf(
            "00 Übersicht.md" to "index-note-no-dsl-block",
            "07 BPMN animiert – PdV Mitgliedsantrag.md" to "smil-animation-variant",
            "08 STM animiert – Traffic Light.md" to "smil-animation-variant",
            "19 UML Sequence animiert – API Submit.md" to "smil-animation-variant",
            "61 C4 Container – Layout-Block.md" to "layout-regression-fixture",
            "62 ERM – Seitenverhältnis und Breite.md" to "layout-regression-fixture",
            "63 SysML 2 BDD – sameLayer mit Id-Strings.md" to "layout-regression-fixture",
            "64 UML-Klasse – Dichte Kanten und Labels.md" to "layout-regression-fixture",
            "65 Service Blueprint – Layout-Block (Determinismus).md" to "layout-regression-fixture",
        )

    internal val entries: List<CuratedExample> =
        listOf(
            CuratedExample(
                fileName = "01 UML Klasse – Order Domain.md",
                language = "uml",
                diagramType = "class",
                description =
                    "UML class diagram of an order domain — classes, interface, enum, association, " +
                        "composition, dependency, generalization, OCL constraint.",
            ),
            CuratedExample(
                fileName = "02 C4 Container – Internet Banking.md",
                language = "c4",
                diagramType = "container",
                description = "Minimal C4 container diagram for an internet-banking system.",
            ),
            CuratedExample(
                fileName = "03 SysML 2 BDD – Hybrid Vehicle.md",
                language = "sysml2",
                diagramType = "bdd",
                description = "SysML 2 block-definition diagram of a hybrid vehicle's part structure.",
            ),
            CuratedExample(
                fileName = "04 SysML 2 STM – Traffic Light.md",
                language = "sysml2",
                diagramType = "stm",
                description = "SysML 2 state-machine diagram of a traffic-light controller.",
            ),
            CuratedExample(
                fileName = "05 SysML 2 UC – Library System.md",
                language = "sysml2",
                diagramType = "uc",
                description = "SysML 2 use-case diagram for a library system.",
            ),
            CuratedExample(
                fileName = "06 SysML 2 SEQ – Login Flow.md",
                language = "sysml2",
                diagramType = "seq",
                description = "SysML 2 sequence diagram of a login flow with a combined fragment.",
            ),
            CuratedExample(
                fileName = "07 SysML 2 ACT – Order Processing.md",
                language = "sysml2",
                diagramType = "act",
                description = "SysML 2 activity diagram of order processing with action pins.",
            ),
            CuratedExample(
                fileName = "08 SysML 2 REQ – Vehicle Requirements.md",
                language = "sysml2",
                diagramType = "req",
                description = "SysML 2 requirement diagram for vehicle requirements.",
            ),
            CuratedExample(
                fileName = "09 C4 Landscape – Enterprise Banking.md",
                language = "c4",
                diagramType = "landscape",
                description = "C4 system-landscape diagram for enterprise banking.",
            ),
            CuratedExample(
                fileName = "10 BPMN zu UML-Aktivität – PdV Prozess.md",
                language = "bpmn",
                diagramType = "process",
                description =
                    "BPMN process model (PdV membership) authored via `bpmnModel { }`, illustrating " +
                        "the BPMN-to-UML-activity transformation bridge.",
            ),
            CuratedExample(
                fileName = "10 UML Objekt – Order Snapshot.md",
                language = "uml",
                diagramType = "object",
                description = "UML object diagram — a concrete instance snapshot of the order domain.",
            ),
            CuratedExample(
                fileName = "11 UML Paket – Domain Modules.md",
                language = "uml",
                diagramType = "package",
                description = "UML package diagram of domain modules.",
            ),
            CuratedExample(
                fileName = "12 UML Component – Order Architecture.md",
                language = "uml",
                diagramType = "component",
                description = "UML component diagram of an order-service architecture.",
            ),
            CuratedExample(
                fileName = "13 UML Composite Structure – Order Internals.md",
                language = "uml",
                diagramType = "composite-structure",
                description = "UML composite-structure diagram of order-service internals.",
            ),
            CuratedExample(
                fileName = "14 UML Deployment – Cloud Stack.md",
                language = "uml",
                diagramType = "deployment",
                description = "UML deployment diagram of a production cloud stack.",
            ),
            CuratedExample(
                fileName = "15 UML Profil – Java EE Profile.md",
                language = "uml",
                diagramType = "profile",
                description = "UML profile diagram defining a Java EE stereotype profile.",
            ),
            CuratedExample(
                fileName = "16 UML Use Case – Online Shop.md",
                language = "uml",
                diagramType = "use-case",
                description = "UML use-case diagram for an online shop.",
            ),
            CuratedExample(
                fileName = "17 UML Activity – Checkout Flow.md",
                language = "uml",
                diagramType = "activity",
                description = "UML activity diagram of a checkout flow.",
            ),
            CuratedExample(
                fileName = "18 UML State Machine – Order Lifecycle.md",
                language = "uml",
                diagramType = "state-machine",
                description = "UML state-machine diagram of an order lifecycle.",
            ),
            CuratedExample(
                fileName = "19 UML Sequence – API Submit.md",
                language = "uml",
                diagramType = "sequence",
                description = "UML sequence diagram of an order-placement API submit.",
            ),
            CuratedExample(
                fileName = "20 UML Communication – Place Order.md",
                language = "uml",
                diagramType = "communication",
                description = "UML communication diagram of placing an order.",
            ),
            CuratedExample(
                fileName = "21 UML Timing – TCP Handshake.md",
                language = "uml",
                diagramType = "timing",
                description = "UML timing diagram of a TCP three-way handshake.",
            ),
            CuratedExample(
                fileName = "22 UML Interaction Overview – Order Process.md",
                language = "uml",
                diagramType = "interaction-overview",
                description = "UML interaction-overview diagram of an order process.",
            ),
            CuratedExample(
                fileName = "23 C4 Context – Internet Banking.md",
                language = "c4",
                diagramType = "context",
                description = "C4 system-context diagram for internet banking.",
            ),
            CuratedExample(
                fileName = "24 C4 Component – Web App Internals.md",
                language = "c4",
                diagramType = "component",
                description = "C4 component diagram of a web-app container's internals.",
            ),
            CuratedExample(
                fileName = "25 C4 Deployment – AWS Production.md",
                language = "c4",
                diagramType = "deployment",
                description = "C4 deployment diagram of an AWS production environment.",
            ),
            CuratedExample(
                fileName = "26 C4 Dynamic – Checkout Flow.md",
                language = "c4",
                diagramType = "dynamic",
                description = "C4 dynamic diagram of a checkout flow.",
            ),
            CuratedExample(
                fileName = "27 SysML 2 IBD – Hybrid Vehicle Wiring.md",
                language = "sysml2",
                diagramType = "ibd",
                description = "SysML 2 internal-block diagram of hybrid-vehicle wiring.",
            ),
            CuratedExample(
                fileName = "28 SysML 2 PAR – Newton.md",
                language = "sysml2",
                diagramType = "par",
                description = "SysML 2 parametric diagram binding Newton's-law constraints.",
            ),
            CuratedExample(
                fileName = "29 UML Profil – AUTOSAR.md",
                language = "uml",
                diagramType = "profile",
                description = "UML profile diagram defining an AUTOSAR Adaptive Platform profile.",
            ),
            CuratedExample(
                fileName = "30 BPMN Process – Order Fulfillment.md",
                language = "bpmn",
                diagramType = "process",
                description = "BPMN process model of order fulfillment.",
            ),
            CuratedExample(
                fileName = "31 BPMN Process – Sub-Process Loop.md",
                language = "bpmn",
                diagramType = "process",
                description = "BPMN process model with a looping sub-process.",
            ),
            CuratedExample(
                fileName = "32 BPMN Collaboration – Customer und Supplier.md",
                language = "bpmn",
                diagramType = "collaboration",
                description = "BPMN collaboration diagram between customer and supplier pools.",
            ),
            CuratedExample(
                fileName = "33 Blueprint – PdV Mitglieder-Journey.md",
                language = "blueprint",
                diagramType = "service-blueprint",
                description =
                    "Full service blueprint (four layers, three lines, emotion curve) of the " +
                        "PdV member journey.",
            ),
            CuratedExample(
                fileName = "34 User Journey – PdV Mitglieder-Journey.md",
                language = "blueprint",
                diagramType = "journey",
                description = "User-journey map (emotion curve) of the PdV member journey.",
            ),
            CuratedExample(
                fileName = "35 AUTOSAR Classic – SW-Komponenten.md",
                language = "uml",
                diagramType = "component",
                description =
                    "UML component diagram of AUTOSAR Classic software components with " +
                        "provided/required ports.",
            ),
            CuratedExample(
                fileName = "36 BPMN Conversation – PdV Kommunikation.md",
                language = "bpmn",
                diagramType = "conversation",
                description = "BPMN conversation diagram of PdV communication.",
            ),
            CuratedExample(
                fileName = "37 BPMN Choreography – Bestellprozess.md",
                language = "bpmn",
                diagramType = "choreography",
                description = "BPMN choreography diagram of an ordering process.",
            ),
            CuratedExample(
                fileName = "38 UML Profil – Exposed.md",
                language = "uml",
                diagramType = "profile",
                description =
                    "UML profile diagram defining the Kotlin Exposed ORM stereotype profile " +
                        "(Table/Column/FK) used by the MDA persistence pipeline (ADR-0016).",
            ),
            CuratedExample(
                fileName = "39 ERM Martin – E-Commerce Schema.md",
                language = "erm",
                diagramType = "martin",
                description =
                    "ERM entity-relationship diagram (Martin/crow's-foot notation) of a neutral " +
                        "e-commerce schema — entities, FKs, self-reference, identifying/weak entity, " +
                        "multiple FKs to one table, views, indexes and check constraints.",
            ),
            CuratedExample(
                fileName = "40 UML Component – kUML Plugin API.md",
                language = "uml",
                diagramType = "component",
                description =
                    "UML component diagram of the kUML plugin API itself — kUML Core requiring " +
                        "three SPIs (theme, renderer, codegen) over separate ports, each provided by " +
                        "an independent plugin component.",
            ),
            CuratedExample(
                fileName = "41 UML Activity – Order Fulfillment (Objektfluss).md",
                language = "uml",
                diagramType = "activity",
                description =
                    "UML activity diagram of order fulfillment using object flow — object nodes and " +
                        "objectFlow edges show which data objects pass between actions, not just " +
                        "control-flow order.",
            ),
            CuratedExample(
                fileName = "42 SysML 2 STM – Timer.md",
                language = "sysml2",
                diagramType = "stm",
                description =
                    "SysML 2 state machine with timer transitions: timer = after(duration = ...) and " +
                        "timer = at(iso = ...), simulated on a virtual clock.",
            ),
            CuratedExample(
                fileName = "43 SysML 2 STM – Regionen mit Fork-Join.md",
                language = "sysml2",
                diagramType = "stm",
                description =
                    "SysML 2 state machine with orthogonal regions in a composite state, entered " +
                        "through a fork and synchronised by a join.",
            ),
            CuratedExample(
                fileName = "44 SysML 2 STM – History und Junction.md",
                language = "sysml2",
                diagramType = "stm",
                description =
                    "SysML 2 state machine with a deep history state and a junction that picks a " +
                        "branch by guard.",
            ),
            CuratedExample(
                fileName = "45 SysML 2 STM – Prosa-Guards.md",
                language = "sysml2",
                diagramType = "stm",
                description =
                    "SysML 2 state machine with a free-text guard (prose) next to an evaluable " +
                        "expression guard.",
            ),
            CuratedExample(
                fileName = "46 SysML 2 REQ – Anforderungen mit Gruppen.md",
                language = "sysml2",
                diagramType = "req",
                description =
                    "SysML 2 requirement diagram with nested groups, a test case, an assumption and all " +
                        "seven relationships (satisfy, verify, derive, contains, refine, trace, copy).",
            ),
            CuratedExample(
                fileName = "47 SysML 2 UC – Systemgrenzen und Generalisierung.md",
                language = "sysml2",
                diagramType = "uc",
                description =
                    "SysML 2 use-case diagram with two system-boundary frames, actor generalisation " +
                        "and use-case descriptions.",
            ),
            CuratedExample(
                fileName = "48 SysML 2 ACT – Signale, Regionen und Ausnahmen.md",
                language = "sysml2",
                diagramType = "act",
                description =
                    "SysML 2 activity diagram with send/accept signal and time-event nodes, a call-behavior " +
                        "action, nested interruptible regions, an exception handler and an interrupting flow.",
            ),
            CuratedExample(
                fileName = "49 SysML 2 ACT – Pins an allen Seiten.md",
                language = "sysml2",
                diagramType = "act",
                description =
                    "SysML 2 activity diagram with pins on all four sides of an action and pin-to-pin " +
                        "object flows.",
            ),
            CuratedExample(
                fileName = "50 SysML 2 SEQ – Verschachtelte Fragmente, ref, Zeit.md",
                language = "sysml2",
                diagramType = "seq",
                description =
                    "SysML 2 sequence diagram with an alt fragment containing a nested loop, an interaction " +
                        "reference, a time constraint and found/lost messages.",
            ),
            CuratedExample(
                fileName = "51 SysML 2 PAR – Verschachtelte Constraints.md",
                language = "sysml2",
                diagramType = "par",
                description =
                    "SysML 2 parametric diagram with a constraint nested in another constraint, parameter " +
                        "pins on the frame and bindings that end at the pins (constraint.pin(\"name\")).",
            ),
            CuratedExample(
                fileName = "52 SysML 2 REQ – Breites Diagramm mit wrapColumns.md",
                language = "sysml2",
                diagramType = "req",
                description =
                    "SysML 2 requirement diagram with twelve requirements wrapped into four columns by the " +
                        "layout hint wrapColumns.",
            ),
            CuratedExample(
                fileName = "53 SysML 2 STM – Notiz an einer Transition.md",
                language = "sysml2",
                diagramType = "stm",
                description = "SysML 2 state machine with a note anchored to a transition.",
            ),
            CuratedExample(
                fileName = "54 SysML 2 IBD – Notizen an Port, Verbindung und Owner.md",
                language = "sysml2",
                diagramType = "ibd",
                description = "SysML 2 internal block diagram with notes anchored to a part port, a connection and the owner.",
            ),
            CuratedExample(
                fileName = "55 SysML 2 ACT – Notiz an einer Partition.md",
                language = "sysml2",
                diagramType = "act",
                description = "SysML 2 activity diagram with a note anchored to a partition.",
            ),
            CuratedExample(
                fileName = "56 SysML 2 PAR – Notiz an einem verschachtelten Constraint.md",
                language = "sysml2",
                diagramType = "par",
                description = "SysML 2 parametric diagram with a note anchored to a nested constraint.",
            ),
            CuratedExample(
                fileName = "57 SysML 2 SEQ – Notizen an Lebenslinien.md",
                language = "sysml2",
                diagramType = "seq",
                description = "SysML 2 sequence diagram with a note whose anchor line ends on the lifeline stem.",
            ),
            CuratedExample(
                fileName = "58 C4 Context – Notizen.md",
                language = "c4",
                diagramType = "context",
                description = "C4 system context diagram with anchored and free-standing notes.",
            ),
            CuratedExample(
                fileName = "59 Service Blueprint – Notizen.md",
                language = "blueprint",
                diagramType = "service-blueprint",
                description = "Service blueprint with notes in a column right of the lanes and dotted anchor lines.",
            ),
            CuratedExample(
                fileName = "60 SysML 2 REQ – Mehrere Notizen.md",
                language = "sysml2",
                diagramType = "req",
                description = "SysML 2 requirement diagram with several anchored and free-standing notes.",
            ),
            CuratedExample(
                fileName = "66 UML-Klasse – Notiz-Arten mit Symbolen.md",
                language = "uml",
                diagramType = "class",
                description = "UML class diagram with note kinds: symbol, accent stripe and colour per kind.",
            ),
            CuratedExample(
                fileName = "67 SysML 2 BDD – Notiz-Arten.md",
                language = "sysml2",
                diagramType = "bdd",
                description = "SysML 2 block definition diagram with note kinds.",
            ),
            CuratedExample(
                fileName = "68 ERM – Notiz-Arten.md",
                language = "erm",
                diagramType = "martin",
                description = "ERM diagram with note kinds anchored to entities.",
            ),
            CuratedExample(
                fileName = "69 BPMN – Notiz-Arten.md",
                language = "bpmn",
                diagramType = "process",
                description = "BPMN process with text annotations of several kinds (coloured bracket and symbol).",
            ),
            CuratedExample(
                fileName = "70 UML-Klasse – Formatierter Notiztext.md",
                language = "uml",
                diagramType = "class",
                description = "UML class diagram with formatted note text: bold, italic, code, lists and links.",
            ),
            CuratedExample(
                fileName = "71 SysML 2 BDD – Formatierter Notiztext.md",
                language = "sysml2",
                diagramType = "bdd",
                description = "SysML 2 block definition diagram with formatted note text.",
            ),
            CuratedExample(
                fileName = "72 C4 Context – Notiz-Arten und Formatierung.md",
                language = "c4",
                diagramType = "context",
                description = "C4 system context diagram with note kinds and formatted note text.",
            ),
            CuratedExample(
                fileName = "73 BPMN – Formatierter Notiztext.md",
                language = "bpmn",
                diagramType = "process",
                description = "BPMN process with formatted text annotations.",
            ),
            CuratedExample(
                fileName = "74 SysML 2 STM – Notiz-Arten mit Symbolen.md",
                language = "sysml2",
                diagramType = "stm",
                description = "SysML 2 state machine (traffic light) with five note kinds, each beside its state or transition.",
            ),
            CuratedExample(
                fileName = "75 UI-Wireframe – Login.md",
                language = "ui",
                diagramType = "form",
                description =
                    "UI wireframe of a sign-in form with required fields, autocomplete tokens and an error variant; " +
                        "note: it uses a lateinit handle, prefer id + elementRef.",
            ),
            CuratedExample(
                fileName = "76 UI-Wireframe – Liste.md",
                language = "ui",
                diagramType = "list",
                description =
                    "UI wireframe of a member list as a table with sample rows, an empty state and a row target; " +
                        "note: it uses a lateinit screen handle, prefer screenRef(\"id\").",
            ),
            CuratedExample(
                fileName = "77 UI-Wireframe – Detail.md",
                language = "ui",
                diagramType = "detail",
                description = "UI wireframe of a detail screen with labelled entries and a destructive action.",
            ),
            CuratedExample(
                fileName = "78 UI-Wireframe – Formular.md",
                language = "ui",
                diagramType = "form",
                description = "UI wireframe of a two-column application form with required fields and primary and secondary actions.",
            ),
            CuratedExample(
                fileName = "79 UI-Wireframe – Dashboard.md",
                language = "ui",
                diagramType = "dashboard",
                description = "UI wireframe of a dashboard with statistic tiles, a notice and a chart placeholder.",
            ),
        )

    /** Distinct languages in catalog order: uml, c4, sysml2, bpmn, blueprint, erm, ui. */
    internal fun languages(): List<String> = entries.map { it.language }.distinct()

    /** Distinct diagramTypes for [language], in catalog order; empty if [language] is unknown. */
    internal fun diagramTypes(language: String): List<String> =
        entries
            .filter { it.language == language }
            .map { it.diagramType }
            .distinct()

    /** All curated examples for a (language, diagramType) pair; may contain more than one entry. */
    internal fun find(
        language: String,
        diagramType: String,
    ): List<CuratedExample> = entries.filter { it.language == language && it.diagramType == diagramType }

    /** All curated examples for [language]. */
    internal fun byLanguage(language: String): List<CuratedExample> = entries.filter { it.language == language }

    /**
     * Loads and extracts the first ` ```kuml ` fenced block for [example].
     * @throws IllegalStateException if the bundled file is missing or has no fenced block.
     */
    internal fun loadScript(example: CuratedExample): String {
        val markdown =
            BundledExamples.readRaw(example.fileName)
                ?: error("Missing bundled example resource: '${example.fileName}'")
        return BundledExamples.extractKumlBlock(markdown)
            ?: error("Bundled example '${example.fileName}' has no ```kuml fenced block")
    }
}
