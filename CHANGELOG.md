# Changelog

All notable changes to this project are documented here. Format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and adheres to
[Semantic Versioning](https://semver.org/).

## [Unreleased]

### UML conformance wave 35: parameter sets and methods drawn (UML-0050)

- Feature: an operation with parameter sets or methods gets up to two lines under its signature, indented, smaller and muted: `{parameterSets: byOrder(order) | byCoupon(coupon, region)}` (model order, at most eight sets and then `| ... (+n)`, conditions are not shown) and `{method: OrderLifecycle, CheckoutFlow}` (the name of a behavior found in the diagram, else its id; never cut). Drawn in the class, interface and data type box by SVG, LaTeX (`\scriptsize`, muted, braces and bars escaped) and the Kuiver desktop renderer; inherited operations (wave 34) draw no such lines. The size estimation measures the lines with the same helper (`operationDetailLines`, `kuml-metamodel-uml`), so the box grows in height and, for a long line, in width.
- New diagram option `showOperationDetails` (default on; `showOperationDetails = false` in the DSL and the script interpreter, written by both DSL printers): switched off, the output equals that of an operation without sets and methods. JSON: old files read as `true`, `true` is not written. Only operations that have sets or methods change.
- XMI: the ids of an operation's methods are exported as `kuml:method=<id>` comments (one per method, in order) and read back; they are not imported as model comments, and export, import, export is idempotent. Parameter sets with their conditions already round-tripped.
- Script interpreter: `parameterSet("name", "p1", "p2", conditions = listOf("..."))` and `methodIds = listOf("id")` in an `operation { }`; the interpreter DSL printer writes both, sharing the line format with the compiler printer. The wave 31 statements "not drawn", "not exported to XMI" (the ids are exported now) and "the script interpreter ignores `parameterSet`/`methodIds`" no longer hold.
- Limits: no `ownedBehavior`/`specification` in the XMI export (another tool sees only the comments); the handle form `method = listOf(handle)` is not available in the interpreter (use the id form); the interpreter still ignores `isLeaf`, `isQuery`, `redefines` and the parameter `direction`/`defaultValue`; a duplicate parameter name in one operation resolves to the first parameter; behaviors are named only when they are elements of the same diagram; the Kuiver renderer draws no detail lines on other nodes than class, interface and data type; the LaTeX text is `\scriptsize` (about 85 %), the SVG uses the muted small class of the theme.
- Activity pins (direction, effect, exception, stream) need a pin model in the UML metamodel; tracked as UML-0074 (new finding). UML-0050 is otherwise closed.
- No database or portal migration: metamodel, renderer and XMI only.

### UML conformance wave 34: inherited members in the class box (UML-0016 rest)

- New switch `showInheritedMembers` (diagram option, default off): a class, interface, data type or association class also lists the attributes and operations it inherits through its generalizations, after its own and with a leading `^` (`^# size: Area`). With the switch off the output is byte-identical to before; old JSON without the field reads as `false`, and `false` is not written.
- New API `UmlInheritedMembers` (`kuml-metamodel-uml`, `forRoots(elements)`, `attributesOf(id)`, `operationsOf(id)`) and `inheritedLine(line)`. Nothing is stored; the members are derived from the generalizations like the template parameters of UML-0041. Iterative and memoized: cycles, missing parents and chains of any depth do not throw. Size estimation and the SVG, LaTeX and Kuiver renderers use the same resolver, so the measured and the drawn box agree.
- Rules: private members are not inherited (and attributes are private by default: set `protected` or `public`); static members are, enumeration literals are not; parents are taken in generalization order, own lines first; on a name clash the first parent wins without a warning; an own member hides what it redefines (`redefinedProperty`/`redefinedPropertyId`, `redefinedOperations`/`redefinedOperationIds`) or an inherited member with the same key (attribute: name; operation: name and parameter type names), transitively. Only generalization counts, not realization or substitution.
- DSL and script interpreter accept `showInheritedMembers = true`; both DSL printers write it only when on.
- Limits: nested components and nodes are not measured with inherited lines; association classes get inherited lines in SVG only (LaTeX and Kuiver do not draw their members at all); no validation finding for a name clash (own finding).
- Tests: resolver (16), JSON compatibility, both printers' round trip, interpreter, size provider, SVG, LaTeX and Kuiver output with the switch on and off.

### UML conformance wave 33: association end labels and ownership dot in LaTeX (UML-0071)

- LaTeX/TikZ: role and multiplicity of an association end now sit beside the line, the multiplicity above and the role below it (left and right on a vertical line), as in the SVG output. Before, both labels shared one anchor point on the tip of a short segment and overlapped the arrowhead and each other.
- The sideways distance from the line is half the width of the tip drawn at that end (open head and diamonds 5 pt, ownership dot alone 3 pt) plus 3 pt, the distance along the line is a fixed 4 pt (on slanted segments the labels sit beyond the tip). The old 40-percent cap and the 10 pt minimum offset are gone, so the offsets no longer depend on the segment length. The internal `endLabelOffset` is removed; `endLabelPerp` and `UmlEdgeLatexRenderer.endHalfWidth` replace it.
- Checked at 400 dpi: the `Straight Barb` head with the ownership dot is drawn undistorted on a straight route (horizontal and vertical, as produced by the grid layout); no code was changed for it. The S-bend of the report could not be reproduced from kUML routes: the grid layout leaves at least 37.5 pt for the last segment, which is more than the longest tip needs for the usual ends, so no short-segment fallback was added (it would only arise from hand-written TikZ).
- SVG output and layout are unchanged. The goldens `uml-class-edge-labels.tex` and `uml-class-edge-ends.tex` were regenerated (only end label positions differ).

### UML conformance wave 32: n-ary associations are drawn (UML-0053)

- Feature (UML-0053): an association with three or more ends is drawn as a hollow diamond (32 px, growing by 8 px per end above four, at most 48 px) with one plain line per end, the name above the right corner, role and multiplicity at the classifier end. No arrowheads, crosses, ownership dots or qualifiers. SVG: `<g id class="uml-nary-association">` with `uml-nary-diamond`, `uml-nary-end` (`data-end-index`, `data-end-type`), `uml-nary-name`/`-role`/`-multiplicity`.
- DSL: `naryAssociation(name = ..., id = ...) { end(type = ..., role = ..., multiplicity = ..., navigable = ...) }` (also `typeId`, multiplicity as string); fewer than three ends fail with a message pointing to `association(...)`. The script interpreter and both DSL printers handle it; `association(ends = listOf(...))` stays valid input.
- Validation: `KUML-UML-W009` ("n-ary association not drawn") is removed and no longer reported. `E008` and `E009` stay.
- Layout: the diamond is the layout node `{id}#nary`, each end the edge `{id}#end{i}`; binary associations lay out byte-identically. At most 32 ends are laid out and drawn.
- Limits: `navigable = false` is stored but not drawn on an n-ary end; no n-ary association class; the Kuiver renderer and LaTeX output draw no n-ary association; an end whose classifier is not in the diagram is not drawn (fewer than two drawn ends draw nothing); the diamond is placed by the layout engine and can sit far from the classifiers.
- JSON and XMI are unchanged (the metamodel already carried the ends).

### UML conformance wave 31: parameter sets and methods (UML-0050, UML-0048)

- Feature (UML-0050): an operation has `parameterSets` (name, parameters, conditions as free text); DSL `parameterSet("name", "p1", "p2", conditions = ...)` inside `operation { }`. Written to XMI as `ownedParameterSet` and read back; the DSL printer writes them. ~~Not drawn.~~ Drawn since wave 35.
- Feature (UML-0048): an operation has `methodIds` (state machines or interactions that implement it); DSL `methodIds = listOf(...)` or `method = listOf(handle)`. ~~Not drawn; not exported to XMI~~ (the export writes no behaviors, it reports a warning); drawn and exported as `kuml:method` comments since wave 35.
- Validation: `KUML-UML-E025` (set names an unknown parameter), `E026` (parameter twice in a set), `E027` (method names no element), `E028` (method is no state machine or interaction), `E029` (two sets of one name), `W020` (empty set), `W021` (blank condition). They run in `kuml validate`, the note checks and the AI patch validator. `kuml_describe` lists sets and methods.
- JSON models stay compatible: both fields are written only when set. No database migration is needed.
- Limits: ~~parameter sets are not drawn~~ (drawn under the operation since wave 35), pin notation for direction, effect, exception and stream is still missing (no activity container or pins in the metamodel; UML-0074), ~~the script interpreter ignores `parameterSet`/`methodIds`~~ (read since wave 35), behaviors own no parameter sets. UML-0048 and UML-0052 are now closed; UML-0050 was closed by wave 35.

### UML conformance wave 30: XMI round-trip gaps (UML-0066)

- Feature (UML-0066): XMI export resolves `redefinedProperty`, `redefinedOperations` and `subsettedProperties` given as names against the generalization hierarchy and writes real `redefinedProperty`, `redefinedOperation` and `subsettedProperty`; the import reads the subsets back. An id still wins over a name.
- Feature (UML-0066): `Visibility.UNSPECIFIED` survives XMI through a `kuml:visibility=unspecified` comment (Eclipse UML2 cannot tell it from public); the diagram name survives through a `kuml:diagramName` comment, the model name stays the file name.
- Compat: XMI files from other tools without the markers are read as before (public visibility, diagram name = model name). JSON and the metamodel are unchanged.
- Limits: the name lookup covers inherited features only (plus owner and unique model-wide names for subsets); operation overloads are matched by parameter count; unresolvable names are dropped with a warning; the import keeps only the first redefinition of a property; the marker comments are plain comments for other tools. Inherited features are shown only with `showInheritedMembers` (UML-0016 rest, wave 34).

### UML conformance wave 29: instances of nodes and artifacts (UML-0055)

- Feature (UML-0055): `UmlInstanceSpecification` can be an instance of a node, device, execution environment or artifact (UML 2.5.1 Figure 9.27) and can be a deployment target or package member. New fields `deploymentKind` (`node`, `device`, `executionEnvironment`, `artifact`) and `deployedInstances` (instances nested in a node instance). DSL: `nodeType` / `deviceType` / `executionEnvironmentType` / `artifactType` declare a type without drawing it; `nodeInstance(...)` and `artifactInstance(...)` in a deployment diagram, `instanceOf(node = ...)` / `instanceOf(artifact = ...)` in an object diagram or package; `deploy(artifactInstance, nodeInstance)` for an explicit «deploy».
- JSON is additive: the new fields are not written at their defaults, so JSON written before this wave loads and writes unchanged.
- Rendering: the instance uses the shape and CSS classes of the type-level node (3D cube) or artifact (dog ear) with the underlined header `name : Type`; a node instance with nested instances is a frame around them. Size provider and renderer share `UmlDeploymentInstanceGeometry`. No new CSS, so golden and hash tests stay byte-identical.
- Validation: `KUML-UML-E023` («deploy» with an instance end must run from an artifact instance to a node instance), `E024` (nested instance is no node/artifact instance, or an artifact instance holds instances), `W019` (node or artifact instance without name and type). They run in `kuml validate`, the note checks and the AI patch validator. The shared model walk now also visits node children and artifacts and nested instances, so existing checks see them too.
- XMI: instances are exported with a kind and parent comment (`kuml:deployment`, `kuml:deployedOn`), a «deploy» between instances as a dependency; import reads them back. Printer: `UmlModelDslPrinter` writes deployment diagrams (type and instance level). MCP `describe` / `list_elements` and OCL (`deploymentKind`, `deployedInstances`, `name`, `classifierName`) cover the instances.
- Limits: XMI exports no `uml:Node` / `uml:Artifact` types (the type of an instance is a synthetic class); LaTeX and Kuiver draw such an instance as an ordinary instance; code generation ignores them; slots of a node instance that holds nested instances are not drawn; the script interpreter dialect has no deployment diagrams (the interpreter printer is unchanged); the printer writes only the first type of an instance and no layout hints of deployment elements; the JSON importer has no depth limit for nested instances.

### UML conformance wave 28: CollaborationUse and representation (UML-0045)

- Feature (UML-0045): a class, interface, component or collaboration can use a collaboration (`UmlCollaborationUse`: name, type, role bindings) and mark one use as its `representation` (UML 2.5.1 11.7). DSL: `collaborationUse("login", auth) { bind("client", "user") }` and `representation("login")` inside the classifier; bindings are resolved when the owner is built, so a feature declared later works. `UmlCollaborationUse` is a plain value (like `UmlPart`), not a `UmlElement`.
- JSON is additive: the new fields (`collaborationUses`, `representationId`) are not written at their defaults, so JSON written before this wave loads and writes unchanged.
- Rendering: a band of dashed ellipses `name : Collaboration` at the bottom of the box, `«represents»` above the representation, bindings as text lines `role -> target`; one real dashed line from the last part of a column layout to the first use. Size provider and SVG renderer share `UmlCollaborationUseGeometry`.
- XMI: collaborations (with roles), `collaborationUse`, `roleBinding` and `representation` are exported and imported for top level classes, interfaces and collaborations.
- Validation: `KUML-UML-E018` (type is no collaboration), `E019` (role unknown), `E020` (target is no feature of the owner), `E021` (use name repeated), `E022` (representation is no use of the owner); warnings `W017` (role bound twice), `W018` (role and target types differ). They run in `kuml validate`, the note checks and the AI patch validator.
- MCP `describe` and `list_elements` name the uses and the representation; OCL reaches `collaborationUse`, `representation`, and `name`, `type`, `roleBinding` of a use.
- Limits: not on data type, enumeration, association class, actor or use case; a collaboration drawn as an ellipse and nested components draw no band; no occurrence arrow; LaTeX and Kuiver do not draw uses; code generation ignores them; XMI covers no component, package or nested owner; the script interpreter dialect has no collaboration, so its printer writes `// TODO` markers; an attribute binding target returns from XMI with the import's attribute id.

### UML conformance wave 27: template specialization (UML-0041)

- Feature (UML-0041): a template that specializes another template inherits its parameters (UML 2.5.1 9.3.3.2, `extendedSignature` / derived `inheritedParameter`). The inheritance is derived from `UmlGeneralization`, so there is no new DSL syntax and no new JSON field (old and new JSON are identical). API: `inheritedTemplateParameters(id, elements)` / `UmlTemplateInheritance` in `kuml-metamodel-uml` (iterative, memoized, cycle- and depth-safe), `UmlTemplateable.allTemplateParameters(elements)`. An own parameter of the same name redefines the inherited one; a parent that is no template passes on what its parents inherit.
- XMI export writes `RedefinableTemplateSignature.extendedSignature` along the generalization (a classifier with only inherited parameters gets an empty signature); import derives the inheritance from the generalization again. MCP `describe` shows `inherited template parameters: ...`, `list_elements` adds `inheritedParameters=[...]`. A binding may now substitute an inherited parameter (no `UNKNOWN_TEMPLATE_PARAMETER`).
- Validation: `KUML-UML-W015` (own parameter redefines an inherited one), `W016` (same name inherited from different classifiers, not redefined); `W011` also covers inherited names. No new error code: a generalization cycle is already `CIRCULAR_INHERITANCE`.
- Limits: the template box shows own parameters only (inherited ones are read through the generalization arrow); an XMI `extendedSignature` without a generalization is not imported (logged); no explicit JSON field; the XMI export handles no packages.

### UML conformance wave 26: association-end qualifiers (UML-0051)

- Feature (UML-0051): `UmlAssociationEnd.qualifiers` (list of `UmlProperty`, UML 2.5.1 9.5.3). DSL: `target { qualifier("accountNumber", "Int") }` or with a classifier handle `qualifier("bank", bank)` inside `source { }` / `target { }` of an association and of an association class; repeat the call for several qualifiers, the order is kept. The box is drawn at the classifier of the **opposite** end (`target { qualifier(...) }` puts it at the source classifier), flush on its border, one `name : Type` line per qualifier; the line is shortened by the box, so arrowheads, diamonds and ownership dots sit outside it. The label plan keeps role and multiplicity labels off the box. Qualifier ids are `<associationId>-e<endIndex>-q-<name>`.
- Interpreter, both DSL printers, SVG (and PNG), LaTeX (TikZ box, real `pdflatex` build in the tests), XMI (`ownedQualifier` of the end property, in order, with type; import reads them with the end and never as attributes) and the MCP `describe` tool know qualifiers. The Kuiver renderer shows them as text `[name : Type, ...]` in front of the association label. The JSON field is not written when empty, so older documents load unchanged.
- Validation: `KUML-UML-E015` (qualifier name empty or repeated in one end), `E016` (qualifier type refers to no element of the model), `E017` (qualifiers on an association that is not binary). They run in `kuml validate` and in the render checks.
- Limits: the property syntax `qualifier = "k : Int"` is not supported (only `qualifier(name, type)`); curved (Bezier) routes are shortened at the end point only; LaTeX draws the box on associations, not on association classes; OCL has no qualified navigation (`self.role[k]`); code generators ignore qualifiers; n-ary associations carry none (E017).

### UML conformance wave 25: DataType as its own element (UML-0047)

- Feature (UML-0047): `UmlDataType` is a classifier of its own (attributes, operations, template parameters, stereotypes, generalization to another data type); before, a data type was a `UmlClass` with the stereotype `dataType`. DSL `dataType(name) { ... }` in class and package diagrams; interpreter, DSL printers, completion, SVG, LaTeX, Kuiver, XMI (`uml:DataType`), MCP and AI tools, OCL and code generation know it. Kotlin generates a data class, Java a class or record; TypeScript, C# and C++ write a note file; the ERM transformer logs a warning.
- Validation: new error `KUML-UML-E014` (a data type generalizing or being generalized by something that is not a data type). A template binding between a data type and a class stays the warning `W012`.
- Limits: no `PrimitiveType`; an XMI `uml:Enumeration` or `uml:PrimitiveType` is not imported as a data type; the XMI export handles no packages; no reverse engineering; `dataTypeSize` ignores tagged-value rows.

### UML conformance wave 24: templates on all classifiers and operations (UML-0040, UML-0049)

- Feature (UML-0040): `templateParameters` on interface, enumeration, component and association class, as on a class (new `UmlTemplateable`; the DSL scope `UmlTemplateScope` gives `templateParameter(...)` to all of them). The SVG draws the same dashed parameter box (the component symbol moves left of it) and LaTeX draws it on an interface and an enumeration. `templateBinding` joins any two classifiers. XMI exports and imports the `RedefinableTemplateSignature` of a class, interface and enumeration, and bindings between them. A data type is a `UmlClass` with the stereotype `dataType`.
- Feature (UML-0049): `UmlOperation.templateParameters`; the operation line reads `max<T > Comparable>(...)`. DSL: `templateParameter(...)` and `operationTemplateParameter(name, parameteredElementId, default, parameterType)` inside `operation { }`. XMI: a plain `TemplateSignature` on the operation with `OperationTemplateParameter`s (owned operation, or a reference to an operation of the model; a reference takes the name of that operation on import). A type named like an operation parameter resolves to it, before a parameter of the class.
- Validation: `KUML-UML-E013` (operation template parameter that is constrained, not substitutable or names no operation); warnings `W011` (operation parameter hides one of its owner), `W012` (binding between different kinds of element), `W013` (bound-name style between non-classes, drawn as an arrow), `W014` (template parameters on a nested component, not drawn). `DUPLICATE_TEMPLATE_PARAMETER` covers every kind and operations.
- Behaviour change: the checks of waves 23 and 24 walk package members and nested components through one shared walk (`UmlModelWalk`), so a classifier in a package is now checked too (`Wave23Checks` reached only the top level before). `StructuralValidator`, `StructuralPatchChecks` and `NoteChecks` pass the root elements.
- Behaviour note: new JSON fields (`kind`, `parameteredElementId`, `templateParameters` on more elements) are not written at their defaults; JSON written before this wave loads unchanged, while JSON that uses them needs a reader that ignores unknown keys when opened by an older kUML.
- Limits: no code generation; no templates on actor, use case or collaboration; no XMI for component and association class (not exported before either, still reported as left out); the bound-name style is drawn between two classes only; an operation cannot be the target of a binding; the box is not drawn on a nested component; the Kuiver desktop renderer draws no parameter box; LaTeX draws no box on a component or association class; the script interpreter and its DSL printer know no template parameters.

### UML conformance wave 23: metamodel, small findings (UML-0042, UML-0044, UML-0046, UML-0053, UML-0054, UML-0056)

- Feature (UML-0056): a generalization set can be a member of a package (`generalizationSet(...)` inside `packageOf`); the layout skips it and the XMI export finds it there. `UmlGeneralizationSet` is a named element now (`visibility`, `stereotypes`). Limits: a set in a package is not drawn as a member; the script interpreter has no packages.
- Feature (UML-0054): an instance specification has several classifiers (`classifierIds`, `classifierNames`) or none, and a slot has several values (`values`). DSL: `instanceOf(classifiers = listOf(a, b))`, `slot(feature, values = listOf(...))`; the header shows `name : A, B`, a slot `phone = 1, 2`. XMI carries all classifiers and values. New warning `KUML-UML-W008`: a model that carries the same slot twice. Limits: the script interpreter and the DSL printers know one classifier and one value per slot.
- Feature (UML-0046): `UmlRealization(clientId, supplierId)` is a general realization between any two named elements, DSL `realization(client = a, supplier = b)`; drawn as a dashed line with a hollow triangle like an interface realization. XMI: `uml:Realization` (export and import). New errors in structural validation: a realization of itself; dangling ends are warnings. Limits: no `mapping`, no abstraction stereotypes.
- Feature (UML-0053, partly): an association has two or more ends (`association(ends = listOf(...))`); model, JSON, DSL printer and XMI keep all of them. Limits: *the renderers draw nothing for an n-ary association* (no diamond, no lines); `KUML-UML-W009` says so, `KUML-UML-E008` (fewer than two ends) and `KUML-UML-E009` (`ownedByClassifier` on an n-ary association) are errors; the interpreter and the interpreter printer have no n-ary form; no n-ary association class.
- Feature (UML-0042): a template parameter has `constrainingClassifierIds` (several) and `allowSubstitutable`; DSL `templateParameter(name, constrainedBy = listOf(a, b), allowSubstitutable = false)`. XMI exports and imports `constrainingClassifier` and `isAllowSubstitutable`. New error `KUML-UML-E010`: a constraining classifier that is not in the model. Limits: the drawn text is the names joined with `, `; the interpreter has no template parameters.
- Feature (UML-0044): redefinition as references: `redefinedClassifierIds` (class, interface), `redefinedPropertyId`, `redefinedOperationIds`; DSL `redefinedClassifiers`, `redefines = property`, `redefinesOperations`. New errors `KUML-UML-E011` (target not in the model) and `KUML-UML-E012` (a classifier redefines itself), warning `KUML-UML-W010` (the owner of the target is not a general classifier of the redefining owner). XMI exports and imports `redefinedClassifier`, `redefinedProperty`, `redefinedOperation`. Limits: no redefinition for enumeration, component or use case; the DSL printers do not write the references; `isLeaf` is still not checked against redefinitions; no redefinition context.
- Not built: UML-0045 (`CollaborationUse`, `ownedUseCase`), UML-0055 (an instance specification as package member and deployment target), UML-0041 (`extendedSignature`, `inheritedParameter`).
- Behaviour change (UML-0054): the JSON of an instance specification has `classifierIds`/`classifierNames` (lists) instead of `classifierId`/`classifierName`, and a slot has `values` instead of `value`. Old JSON is read and migrated (a bare `UmlSlot` outside an instance is not); new JSON is not readable by an older kUML.
- Behaviour change (UML-0054): repeated `slot(...)` calls for the same feature in an object diagram are merged into one slot with several values; before, the later call replaced the earlier one.
- Behaviour change (UML-0046): an XMI `uml:Realization` is imported as `UmlRealization`; before it became a `UmlDependency`.
- Behaviour change (UML-0042): a template parameter constraint given as ID is exported by ID; one given only as text is still resolved by name.

### UML conformance wave 22: metamodel flags (UML-0043, UML-0048, UML-0050, UML-0052, UML-0057)

- Feature (UML-0043): every classifier has `isAbstract`, `isFinalSpecialization` and `isLeaf` (interface, enumeration, actor, use case, component, association class and collaboration gain `isAbstract`; before only class, component and association class had it). An abstract interface, enumeration, component, actor or use case is set in italics in SVG (and in LaTeX for interface and enumeration), as an abstract class already was. A property and an operation have `isLeaf`; a generalization has `isSubstitutable` (default `true`). The DSL takes them as block properties and `generalization(..., isSubstitutable = false)`, the DSL printers write them, and the XMI export/import carries them (a default is not written). New error `KUML-UML-E001`: a generalization whose general classifier is a final specialization.
- Feature (UML-0052, partly): a property has `isDerivedUnion`, `isID`, `isOrdered`, `isUnique` (default `true`) and `subsets` (a list of names). They are drawn in the modifier braces in the order `readOnly, union, subsets a, redefines x, ordered, nonunique, id`. New errors `KUML-UML-E002` (derived union that is not derived) and `KUML-UML-E003` (derived union that is not read-only); the DSL sets neither automatically. XMI carries `isDerivedUnion`, `isID`, `isOrdered`, `isUnique`; `subsets` is free text and not exported.
- Feature (UML-0048, partly): an operation has `isQuery` (drawn `{query}`), `redefines` (free text, drawn `{redefines x}`), `raisedExceptions`, `concurrency` and `isLeaf`. XMI carries all but `redefines`. `Operation.method` followed in wave 31.
- Feature (UML-0050, partly): a parameter has a `multiplicity`, `isOrdered`, `isUnique`, `isStream`, `isException` and `effect`. New errors `KUML-UML-E004` (effect does not fit the direction), `KUML-UML-E005` (exception parameter that is an input) and `KUML-UML-E006` (stream and exception). `ParameterSet` followed in wave 31.
- Fix (UML-0057): `KUML-UML-E007`: the power type of a generalization set that lies in its own hierarchy (a member's general or specific classifier, or an ancestor) is an error.
- Behaviour change: the display line of a parameter now shows its multiplicity and default value (`n: Int [0..*] = 3`) and its flags; a parameter without them is drawn as before. An operation line ends with `{query, redefines x}` when set.
- Behaviour change: `UmlReferenceFinding` has `isError`; the new rules report errors, the former `KUML-UML-W...` codes stay warnings.
- Limits: `subsets`, `redefinedProperty` and the operation `redefines` are names, not references (no check against the inheritance hierarchy, no XMI); `isLeaf` is not checked against redefinitions; `isOrdered`/`isUnique` are not available at association ends; the script interpreter knows the attribute flags and the class properties `isFinalSpecialization`/`isLeaf` only. See the handbook page `uml-dsl`.

### UML conformance wave 21: XMI export gaps (UML-0060, UML-0062, UML-0063, UML-0064, UML-0067)

- Fix (UML-0064): an object diagram is exported. Until now only an empty `<uml:Model>` came out, with exit code 0 and no message. Each instance becomes a `uml:InstanceSpecification` with its slots (`LiteralString`, `LiteralInteger`, `LiteralBoolean`, `LiteralNull`, `InstanceValue`), the classes they name are implied (one per classifier, attributes from the slots), and each link is an instance of an association (reused if named, else implied) with one slot per end. The import turns them back into instances, slots and links of an object diagram, without the implied classes.
- Fix (UML-0060): generalizations carry their id as `xmi:id`, and a generalization set is exported as `uml:GeneralizationSet` with `isCovering`, `isDisjoint`, power type and members (a member or power type that is not exported is left out with a warning). The import reads sets back, and a generalization takes its `xmi:id` as id.
- Fix (UML-0063): the parts of a class get an `xmi:id`, and the connectors between them are exported as `ownedConnector` with two `end role=...`. The import recognises a composite attribute that is the role of a connector end as a part, imports the connector, and sets the diagram type to composite structure. A connector between parts of different classes, or whose ends are no parts, is left out with a warning.
- Fix (UML-0062, partly): a type name is resolved to a template parameter of the class, to an exported classifier or to a built-in primitive; any other name no longer produces a stub `PrimitiveType` (so `type="//T"` or `//Engine` pointing to an invented primitive type is gone). The type stays unset and the name is kept in an owned comment `kuml:type=<name>`, which the import reads back. Constraint and default of a template parameter are exported where they name an exported classifier.
- Not reproducible (UML-0062, `0..k`): the lower bound `0` is a `LiteralInteger` whose value is the default `0`, which Eclipse UML2 leaves out of the file (`<lowerValue xsi:type="uml:LiteralInteger"/>`); that is valid UML, and a symbolic bound is written as an `OpaqueExpression` with its symbol as body.
- Fix: the CLI prints `warning: ...` on standard error for what an XMI export left out (elements without XMI counterpart such as comments, connectors, links, members), instead of ending silently with a thin or empty file; library users read `XmiExporter.warnings`.
- Behaviour change: an `xmi:id` is written percent-encoded (`kuml~...`) if it contains `:` or `#` (before, only other characters were encoded). EMF cannot resolve a reference to an id like `Car::engine` for a connector end, and reads `Person#1` as a fragment reference.
- Behaviour change: unresolved type names no longer create a `PrimitiveType` (see UML-0062); a model that used such names for classifiers that are not in the diagram now carries the name in a comment instead.
- Limits (UML-0067, documented, no code): the file is always the Eclipse UML2 dialect (namespace `http://www.eclipse.org/uml2/5.0.0/UML`, XMI 2.0, ASCII, path references for elements without an id). The OMG namespace would need a serializer of its own. See the handbook page `emf` ("XMI dialect"); other tools were not checked against the file. The `sharedTarget` and label of a generalization set are not part of the metamodel and are not exported.
- Limits: the script printer of `kuml import --format xmi` still writes class diagrams only; the parts, connectors, instances and links come back from `XmiImporter` (library) but are not printed into the generated script.

### UML conformance wave 20: remaining LaTeX findings (UML-0069, UML-0070, UML-0071, UML-0073)

- Fix (UML-0069): the LaTeX/TikZ output of a class draws its parts: a divider at the bottom compartment and one box per part, stacked, labelled `name : Type [multiplicity]` (the label of the SVG output; the default multiplicity and an empty name are left out). The measures are those the layout already reserves (`UmlContentSizeProvider.PART_*`), so a class with parts fits as in SVG. A class without parts produces the same TikZ as before.
- Feature (UML-0070): new option `--latex-frame` (`LatexRenderOptions.frame`, default off, so snippets stay embeddable) draws the diagram frame around a UML class or object diagram: a sharp-cornered rectangle with a 16 pt margin around nodes, groups and all points of every edge, and the name tab (a pentagon with the lower right corner cut) at the top left corner inside the frame. The heading is the one of the SVG output (`class: Name`, `object: Name`). The text is LaTeX-escaped.
- Fix (UML-0071, partly): polylines of edges are cleaned before drawing (`normalizePolyline`): points closer than 0.5 pt to their predecessor and collinear inner points are dropped. A route that is straight afterwards is drawn as a plain `--` without `rounded corners`; otherwise the corner radius is limited to half the shortest segment and to the room left behind the tip on the first and last segment, so `rounded corners` can no longer bend the line or distort the arrowhead. The golden files of the no-notes tests changed for that reason (a collinear middle point of an edge disappeared).
- Not reproducible (UML-0071): the finding's picture, an S-bend and swirled head in a plain two-class association with an owned end, did not occur with the current renderer: a straight route is drawn as a straight line with the open head and the dot, and role and multiplicity already stand on opposite sides of the line, past the tip (`end length + 3 pt` from the end point, different anchors). The bend needs a polyline with a duplicated or collinear point, which the layouts used here did not produce; the normalisation above removes that cause. Placement of the end labels was therefore left as it is. Unlike the SVG output, LaTeX puts the role above and the multiplicity below a horizontal line.
- Fix (UML-0073): a link of an object diagram is drawn with the new style `kuml-edge-link`, a bare solid line (a navigable link gets the open head at its target, as in SVG), and shows its role names `sourceRoleName` and `targetRoleName` near the ends, placed like those of an association. An instance is drawn with the underlined header `name : Classifier` (`: Classifier` for an anonymous instance, `name` alone without a classifier name). All texts are LaTeX-escaped.
- Behaviour change: the `\tikzset` block of every snippet and standalone document has one more style (`kuml-edge-link`). A navigable object link now has an arrowhead in LaTeX.
- Limits:
  - The frame is drawn for UML class and object diagrams only; other diagram types ignore `--latex-frame`.
  - The layout is not changed: a part label wider than the box overflows it, and the box of a class is never grown. Parts in a row (`partsLayout(ROW)`) are stacked and the connectors between parts are not drawn.
  - Slots of an instance are still not drawn in LaTeX; the tab width is estimated (6.6 pt per character).

### UML conformance wave 19: generalization sets and substitution in LaTeX (UML-0068, UML-0072)

- Fix (UML-0068): the LaTeX/TikZ output of a class diagram now shows generalization sets: the dashed line across the members (`kuml-genset-crossline`), the shared triangle of a set with `sharedTarget` (members then use `kuml-generalization-notip`), and the labels (constraint, name, power type, own labels of generalizations, also outside a set). Per-arrow and first-arrow styles work as in SVG. Texts are LaTeX-escaped.
- Change: the planning and placing of sets moved from the SVG renderer to `GeneralizationSetGeometry` in `kuml-layout-bridge`; SVG and LaTeX use the same code. The SVG output is unchanged byte for byte (checked against `kuml-io-svg` and `kuml-vault-examples-tests` sample output).
- Fix (UML-0072): a substitution is drawn in LaTeX with the open arrowhead (`kuml-substitution`), as in SVG, not with the filled stealth head of a dependency.
- Behaviour change: the `\tikzset` block of every class-family snippet and standalone document has three more styles (`kuml-generalization-notip`, `kuml-genset-crossline`, `kuml-substitution`). A diagram without sets draws the same as before apart from these style lines.
- Limits:
  - The label width is estimated as in SVG (5.4 px per character); the LaTeX sans-serif font is narrower, so a label can stand a few pt further from its line than in SVG. Labels of other edges are not avoided (the LaTeX renderer has no label plan).
  - Not part of this wave: LaTeX still draws every plain dependency and template binding with a filled stealth head, SVG with an open one.
  - XMI and Kuiver output still show no generalization sets.

### UML conformance wave 18: XMI import fidelity (UML-0059, UML-0061, UML-0065, UML-0066)

- Behaviour change: the XMI export now writes a kUML element's id as `xmi:id` for classes, interfaces, enumerations and associations. References are written as ids instead of name paths (`//Shape`). An id with characters outside `A-Z a-z 0-9 . _ : - #` is written as `kuml~` plus its percent-encoding and decoded again on import. The XMI file of an unchanged model therefore differs from earlier versions.
- Fix: XMI import no longer uses the name as the element id (UML-0059). The id is the `xmi:id` if present, else the name, else `Name#n`, assigned once in document order. Two classes called `Shape` stay two classes and each generalization, realization, substitution, dependency and association end points to its own classifier. Unnamed classes no longer share the empty id. A relationship whose partner is missing or unresolved is skipped with a warning instead of getting an empty id.
- Fix: associations are imported again (UML-0065). The export named an association with its kUML id (`p1-->s1`), and a name with `::` broke the `memberEnd` references on load, so the import found no association and said nothing. The export now writes only the real name (none for an anonymous association) and the id goes into `xmi:id`. For files written by older versions the import falls back to the owned ends and warns if an association has fewer than two ends.
- Fix: XMI import reads template signatures and bindings (UML-0061). A template parameter is no longer imported as an extra class (`T`, `k`); it becomes a `templateParameters` entry of the class, with constraining classifier and default if the file has them. Template bindings become `UmlTemplateBinding` with their substitutions.
- Fix: XMI import reads `isDerived` of attributes (UML-0066).
- Limits:
  - The diagram name is not exported; the UML model name in the XMI is the model name (often derived from the file name).
  - `redefinedProperty` is not exported, and `Visibility.UNSPECIFIED` returns as public.
  - Not part of this wave: UML-0060, 0062, 0063, 0064, 0067. XMI export writes no template-parameter constraint or default.
  - Foreign XMI with `xmi:id` values (Enterprise Architect, Papyrus) now yields those values as element ids instead of names.

### UML conformance wave 17: XMI/profile-uml/ARXML in the shipped JVM distributions (UML-0058)

- Fix: `kuml export --format xmi|profile-uml|arxml`, `kuml import --format xmi|arxml` and `kuml reverse --format arxml` failed with exit code 24 in every shipped distribution. `kuml-io-emf` and `kuml-io-arxml` were only on the test runtime classpath of `kuml-cli`. They are now `runtimeOnly` dependencies, so `installDist`/`distTar`, the `kuml-runtime` zip, the Docker image, the jpackage installers (`.deb`/`.rpm`/`.dmg`/`.msi`) and `kuml-cli-<version>-all.jar` contain them (Eclipse EMF/UML2 and JDOM2). The code still loads them reflectively; there is no compile-time dependency.
- Fix: the exit-24 message no longer refers to a non-existent "Fat-JAR" download. It now names the native-image case or the missing module, goes to stderr, and a `NoClassDefFoundError` from a partial classpath gives the same message instead of a stack trace. The handbook (`cli.adoc`, `arxml.adoc`, `emf.adoc`) names the real `kuml-cli-<version>-all.jar`.
- New: `./gradlew :kuml-cli:distributionSmokeTest` (part of `check`) starts the installed distribution in a child JVM with a clean classpath and runs XMI/profile-uml/ARXML export, import and reverse; `:kuml-cli:shadowSmokeTest` does the same for the `-all.jar` (not part of `check`). The ordinary CLI tests could not see this gap because they run on the test classpath. The new test fails without the dependency (checked with `-Pkuml.noJvmOnlyIo=true`).
- New: `-Pkuml.noJvmOnlyIo=true` leaves EMF/UML2/JDOM2 out of `kuml-cli` for the experimental GraalVM native-image path (`./gradlew -Pkuml.noJvmOnlyIo=true :kuml-cli:nativeCompile`).
- Fix: `NOTICE` lists Eclipse EMF, Eclipse UML2, JDOM2 and ELK.
- Limits:
  - The native image stays without XMI/profile-uml/ARXML (exit code 24). It is experimental and not shipped.
  - The distribution grows by the EMF/UML2/JDOM2 jars; EMF common/ecore are now resolved at 2.46.0/2.43.0 instead of 2.12.0 (conflict resolution against the ELK dependency).
  - Content errors in the XMI output (UML-0059 to UML-0067) are not part of this wave; wave 18 fixes UML-0059, 0061, 0065 and 0066.

### UML conformance wave 16: shared-target set labels, untyped attribute modifiers (UML-0029, UML-0039)

- Fix: with shared arrowheads (`sharedTarget = true`) several sets on one general classifier no longer put the label of one set beside the stem or branch of another (UML-0029, Figures 9.16, 9.18, 9.22 variant 2). A set with one member now has its label at its own leg, also under a shared head; before, the single path was taken for a shared stem and the label landed under the bar of the other set. A set with several members has it at its own stem or bar. Spots on lines two sets draw over each other no longer count as belonging to either set, and a spot must be 4 px nearer to its own set than to any other.
- New: `attribute(name = "n", ...)` without a type accepts `isStatic`, `isReadOnly`, `isDerived` and `redefinedProperty`, with `multiplicity` as a `Multiplicity` or a string (UML-0039). They behave as on the typed overload: `/width`, `id {redefines name}`, `{readOnly}`.
- Limits:
  - Two sets with several members each on one general classifier share their stem; both labels are at the head of their own stem or bar, which is readable but close together (tested for overlaps only).
  - No log message is written when every spot is blocked.
  - The script interpreter does not read `multiplicity` for an attribute without a type (not changed here).

### UML conformance wave 15: untyped attributes in generators (UML-0038)

- Fix: untyped attributes no longer produce invalid code. Kotlin maps them to `Any?` (`List<Any?>` for upper bound above 1), Java to `Object` (`java.util.List<Object>`), SQL (ERM) to `VARCHAR(255)`. JPA, REST and Exposed already fell back to String/varchar and are now covered by tests. The C++, C# and TypeScript plugin examples map to `std::any`, `object` and `unknown`.
- Fix: EMF/XMI export no longer creates a primitive type with an empty name for an untyped attribute; the UML2 type stays unset and the import returns an untyped attribute again.
- Fix: the script interpreter accepts `attribute(name = "n")` without `type`. `describe` output omits the colon for untyped attributes.

### UML conformance: generalization set labels, bound names, untyped attributes (UML-0029, UML-0035, UML-0036, UML-0037, UML-0038)

- Fix: the label of a set with one member and one path stands 6 px beside its own leg (the first segment seen from the specialist), on the side away from the nearest foreign route, instead of the middle of the route where it could sit between two parallel lines (UML-0029). A vertical leg has the text start (right) or end (left) at the gap. Sets with several members keep their cross-line label.
- Behaviour change: the label of a generalization set shows the constraint line first and the name or power type line second, as the specification figures do (UML-0035). This changes every stored and newly rendered diagram with sets, in all three styles.
- New: `GeneralizationSetStyle.FIRST_ARROW` puts the constraints and the name at the first arrow only; own member labels (`generalization(label = ...)`) stay at their arrows; no cross line, no shared arrowhead (UML-0036). Written as `firstArrow` in JSON; older kUML versions do not know the value and fall back to the default drawing.
- Behaviour change: a bound class in the bound-name style is titled `Name : Template<T -> Actual>` (UML-0037); a blank name keeps `Template<T -> Actual>`. The box is as wide as the title and, without attributes, operations and parts, only as high as its title (no empty compartment). The name is cut at 120 characters and cleaned of control characters. Many substitutions make a wide box.
- New: `attribute(name = "n")` (also with `defaultValue`, `multiplicity`, as a string too) declares an attribute without a type (UML-0038). It is stored as `UmlTypeRef(name = "")` (`UNTYPED_TYPE_REF`, `UmlTypeRef.isUntyped`), no schema change, and drawn `n`, `n = 5`, `n [0..1]` without a colon.
- API: `GeneralizationSets.STYLE_FIRST_ARROW`, `isFirstArrow`, `drawsPerArrow`; `boundNameTitle(template, boundName = "")`; `MAX_BOUND_NAME_CHARS`; `UmlBoundNameView.isBoundTitle`.
- Limits:
  - Superseded by wave 16: every set now shows its label at its own arrow group (see above). No log message is written when every spot is blocked.
  - A nullable type in the metamodel is not part of this wave. See the next section for the generators.
  - The LaTeX renderer and the script interpreter were not adapted for the new bound-name title; the interpreter supports `FIRST_ARROW` through the shared enum.
  - FIRST_ARROW with a member label on the first arrow: the label replaces the set name there.

### UML conformance: slot types in object diagrams (UML-0033)

- New: a slot is drawn as `name : Type = value` when the defining attribute has a type (UML-0033). The DSL derives the type from the attribute of the same name declared in `classifier(...)`, or from the `UmlProperty` passed to `slot`, and stores it in the new `UmlSlot.featureType`. Opt out per diagram with `showSlotTypes = false`.
- Behaviour change: instances whose classifier declares a typed attribute of the same name now show `name : Type = value`, and their boxes get wider. Set `showSlotTypes = false` to restore the old drawing. JSON written before this change is unchanged (no `featureType`, so no type is drawn) until the script is built again.
- API: `UmlSlot.featureType` and `ObjectDiagramConfig.showSlotTypes`, both with defaults and left out of JSON when default; `UmlInstanceValueFormat.slotText(..., showType = true)`.
- Limits:
  - Inherited attributes are not resolved; a slot without a matching own attribute has no type.
  - No explicit type for an ad-hoc slot, no multiplicity; the type name is taken verbatim.
  - LaTeX draws no slots, and the script interpreter does not handle instance values.
  - `showNullSlots` is still not evaluated by the SVG renderer.

### UML conformance: symbolic multiplicity and unspecified visibility (UML-0026, UML-0032)

- New: symbolic multiplicity bounds (UML-0026). `part(name = "items", type = "Item", multiplicity = "0..k")`, `attribute(..., multiplicity = "n+1")` and `parseMultiplicity("k..*")` draw `[0..k]`, `[n+1]`, `k..*`; `Multiplicity` gets `lowerSymbol` and `upperSymbol`, left out of JSON when unset, so existing models serialize as before. XMI exports a symbolic bound as an `OpaqueExpression` and imports it back. Symbols are not resolved against template parameters and are not validated against them; the AI patch tools stay numeric.
- New: `Visibility.UNSPECIFIED` draws no visibility mark and no blank (UML-0032); the defaults (attribute and part private, operation public) are unchanged. Code generation emits no modifier for it, XMI leaves the visibility unset and does not read `UNSPECIFIED` back (it returns as public), and `VisibilityFilter` is not evaluated by any renderer.
- Behaviour change: `parseMultiplicity` accepts any other bound text as a symbol (`"bad"` was an error before); structurally broken specs such as `"a..b..c"`, `"..k"` or symbols with `[ ] { }`, line breaks, control characters or more than 64 characters still throw.

### UML conformance: template notation (UML-0025, UML-0027, UML-0034)

- New: `templateParameter(name, parameterType = "LiteralInteger", default = "10")` draws `k : LiteralInteger = 10` (UML-0025). `type` stays the constraining classifier (`E > Number`); both together read `k : Integer > Number = 10`.
- New: `templateBinding(..., style = TemplateBindingStyle.BOUND_NAME)` draws no arrow and titles the bound class `Store<T -> Item>`; a template that only serves such bindings is not drawn (UML-0027). `kuml.describe` names the style. The binding stays in the model, JSON and XMI.
- New: `partsLayout(PartsLayout.ROW)` draws the parts of a class side by side, left to right; neighbours are joined by straight lines with the name above, other connectors are brackets below the row (UML-0034).
- Behaviour change: a template binding arrow now points upward like a generalization, the template one layer above the bound class (UML-0034), also with the default style. Diagrams with bindings can change their layout.
- Errors: a bound-name binding without substitution, or a second one for the same class (`BOUND_NAME_WITHOUT_SUBSTITUTION`, `BOUND_NAME_DUPLICATE`); the DSL rejects them when the diagram is built.
- API: `UmlTemplateParameter.parameterType` (between `name` and `constrainingType`, so construct it with named arguments), `TemplateBindingStyle`, `PartsLayout`, the metadata keys `kuml.layout.templateBindingStyle` and `kuml.layout.partsLayout`. All new parameters have defaults and old JSON loads unchanged.
- Limits:
  - ~~The own name of a bound class is not drawn in the bound-name style.~~ Fixed by UML-0037 below.
  - Bindings with their own `id` keep the direction of the model (only `bind::` IDs are turned).
  - A row of parts does not wrap; ~~LaTeX draws no parts;~~ (fixed by UML-0069 in wave 20) XMI does not export `parameterType`; the script interpreter supports none of the new options.
  - Names of brackets sit under their line and can touch a nested bracket.

### UML conformance: generalization set drawing (UML-0028 to UML-0031)

- New: `generalizationSet(style = GeneralizationSetStyle.PER_ARROW)` draws no cross line and puts the set name at every member arrow, the constraints once at the first (UML-0030). `CROSS_LINE` is the existing look.
- New: `generalization(..., label = "...")`, in and outside a set, draws a text at the arrow; in a per-arrow set it replaces the set name there.
- New: `generalizationSet(constraints = "incomplete")` and `powertypeText = "TreeSpecies"` for the label texts of the specification figures (`{incomplete}`, `kind:TreeSpecies`); an empty `constraints` hides the line (UML-0031). Both work in the script interpreter, `GeneralizationSetStyle.*` too.
- Behaviour change: a dashed cross line is only drawn across at least two member paths. A set with one member, or members under different general classifiers, no longer shows a loose stroke, but its label at the arrow (UML-0028).
- Behaviour change: with several sets in one diagram a label stays on a path of its own set (UML-0029). Pictures of diagrams without such sets keep their layout.
- Behaviour change: `PER_ARROW` or `CROSS_LINE` together with `sharedTarget = true` is an error. `CROSS_LINE` records separate arrowheads, independent of `mergeEdges`.
- API: `generalizationSet` and `generalization` have new parameters with defaults (source compatible, not binary compatible; `style`, `constraints` and `powertypeText` come before `id`, `label` after it, so positional use of `id` and `block` must become named). New layout metadata keys `kuml.layout.generalizationSetStyle`, `...Constraints`, `...PowertypeText` and `kuml.layout.generalizationLabel`.
- Limits:
  - The free texts are not compared with `isCovering` / `isDisjoint`.
  - XMI and Kuiver output still do not show generalization sets, so they show none of the new texts. LaTeX shows them since the LaTeX wave below.
  - Only one constraint line per set in the per-arrow style.
  - Labels on generalizations outside a set are placed beside the arrow; they reserve no space between layers.

### UML conformance: derived and redefined attributes (UML-0016), substitution (UML-0017), star multiplicity (UML-0018)

- New: `isDerived` (drawn `/name`) and `redefinedProperty` (drawn `{redefines x}`) on `attribute(...)`.
- New: `substitution(...)` draws a dashed `«substitute»` arrow from a classifier to the contract it substitutes. `kuml.describe`, `kuml.list_elements`, the compiler DSL printer, LaTeX and XMI export know it; a missing end is a `DANGLING_REFERENCE` warning.
- Behaviour change: a multiplicity written `*` is now drawn and printed as `*` instead of `0..*`, and JSON contains `"starShorthand": true`. The meaning is unchanged, and `Multiplicity` equality ignores the flag.
- API: `Multiplicity` and `UmlProperty` have new fields with defaults (source compatible, not binary compatible; in `UmlProperty` they come before `stereotypes`, which moves later positional arguments). `UmlSubstitution` is a new `UmlRelationship` subtype, so exhaustive `when`s over relationships need a branch.
- Limits:
  - A redefinition is not resolved or checked; there is no `subsets` or `union`.
  - `redefinedProperty` is not part of XMI or code generation; XMI import reads substitutions and, since wave 18, `isDerived`.
  - Not every path keeps `*`: XMI import yields `0..*`, and the script interpreter ignores `multiplicity` on attributes.
  - No AI patch operations for substitutions or the new fields.
  - The script interpreter does not know `substitution`.
  - `1..1` written on an attribute is not kept as `1`.
  - Substitutions are meant for class and package diagrams.
  - `kuml.describe` shows neither `/` nor redefinitions of attributes.

### UML conformance: ignored layout hints (UML-0021) and classifiers in object diagrams (UML-0022)

- New warning `KUML-LAYOUT-W015` in `kuml render` and `kuml validate`: element layout hints (`col`/`row`, spans, `pinned`, relative placement) that have no effect, for example with the default `elk.layered` engine, in C4 diagrams, or in the combinations `kuml.grid` does not honour. Layouts, pictures and JSON are unchanged.
- New: `classifier(name = ...)` inside `objectDiagram { }` declares a class for `instanceOf` without drawing or serialising it.
- Behaviour change: a script that throws while running is no longer reported as valid. `kuml validate` exits with the script error code and names the cause and line; `render` and the other front ends that extract the diagram name the cause instead of "did not produce a renderable diagram". This applies to all diagram kinds.
- Limits:
  - W015 appears only in CLI `render` / `validate` and in paths that use the validation service; web, Gradle, MCP, Markdown and Asciidoc rendering do not print it.
  - Hints on parts and nested components (they are not layout nodes) are not reported.
  - Occupied grid slots are not reported.
  - Automatic wrapping or the generalization grid can override grid positions, which is not reported.
  - C4 has no way to have element hints honoured.
  - `classifier` declares classes only, and the script interpreter does not know it.

### UML conformance: template classes and template bindings (UML-0003)

- New: `templateParameter(name, type, default)` inside `classOf { }` declares a template parameter; the class is drawn with a dashed parameter box on its top right corner.
- New: `templateBinding(...)` draws a dashed `«bind»` arrow from a bound element to a template, with the substitutions in a second line.
- `kuml.describe` and `kuml.list_elements` show templates and bindings, the compiler DSL printer keeps them, and XMI export writes the template signature and bindings.
- Validate codes: new errors `DUPLICATE_TEMPLATE_PARAMETER`, `UNKNOWN_TEMPLATE_PARAMETER`, `DUPLICATE_TEMPLATE_SUBSTITUTION`; a binding to a missing element is `DANGLING_REFERENCE`.
- Pictures and JSON of models without templates are unchanged and old JSON loads. Diagrams with template classes get 10 px more padding.
- API: `UmlClass` has a new last parameter with a default (source compatible, not binary compatible). `UmlTemplateBinding` is a new `UmlRelationship` subtype, so exhaustive `when`s over relationships need a branch.
- Limits:
  - No interface or association class templates.
  - Types, defaults and actuals are plain strings.
  - A binding written into a class name is plain text.
  - No code generation and no UML-to-ERM support.
  - The script interpreter does not support templates.
  - No AI patch operations, and the AI delete operations do not cascade to bindings.
  - The Kuiver renderer draws no parameter box.
  - LaTeX does not widen the class for the box.
  - XMI exports no constraint or default and drops substitutions it cannot resolve; since wave 18 it imports template signatures and bindings.
  - Edges, labels or notes near the top right corner can run across or under the box (edges are painted above the nodes).
  - Routing around packages handles dependencies only.
  - Inside a package, the box can touch the package frame.

### UML conformance: classes with parts (UML-0009)

- New: `part(name, type, multiplicity, id)` inside `classOf { }` adds a part, drawn as a nested box `name : Type [multiplicity]`. `connectByIds` between two parts of the same class is drawn inside the class box (straight line for neighbours, bracket on the right otherwise). `kuml.describe` lists the parts and the compiler DSL printer keeps them.
- Pictures of classes without parts are unchanged; JSON without parts is unchanged and old JSON loads.
- XMI export writes each part as a private composite owned attribute with its multiplicity.
- Validate codes: new error `DUPLICATE_PART_NAME`; colliding part IDs are `DUPLICATE_ID`; a connector that touches a part without joining two different parts of one class is `KUML-UML-W002`.
- API: `UmlClass` has a new last parameter with a default (source compatible, not binary compatible).
- Limits:
  - No ports on parts.
  - No connectors from a part to the outside of its owner class.
  - No recursive expansion of the part type.
  - No explicit `[1]`.
  - No multiplicity shadow or stack.
  - Parts stack vertically only.
  - Bracket offset after 4 overlaps.
  - TikZ and codegen ignore parts.
  - XMI import does not recognise parts.
  - The Kuiver renderer ignores parts, and the script interpreter does not support `part(...)`.
  - AI patch tools cannot set parts.
  - In narrow boxes, brackets can fall together earlier (only 14 px margin).
  - Connector names reserve no space.
  - The optional tagged-value compartment is not measured (unchanged behaviour); with parts, the content can then overflow.

### UML conformance: association-end ownership, nested references, layout warnings (UML-0015, UML-0019, UML-0020)

- New (UML-0015): `source { ownedByClassifier = true }` / `target { ownedByClassifier = true }` draws the ownership dot at that end (its property belongs to the classifier at the opposite end). SVG/PNG and LaTeX/TikZ draw it, `kuml.describe` names it, the DSL printers keep it. Without the flag pictures are unchanged and the field is omitted from JSON.
- **Visible change (XMI):** classifier-owned ends are exported as attributes of the opposite classifier. On import (also of models from other tools) classifier-owned ends of binary associations get the dot and no longer appear additionally as attributes. They stay attributes as well when the association end cannot hold everything: the type is not an imported class, interface or enumeration, or the property is non-public, static, read-only or has a default.
- Kotlin and Java generators and the REST (OpenAPI) transformation emit classifier-owned ends as fields of the owning class (an attribute of the same name wins; an end without a role is named after its type). This also applies to ends flagged in the DSL.
- Fixed (UML-0019): `validate` and the AI patch checks no longer report `DANGLING_REFERENCE` for elements nested in packages, components or deployment nodes; `validate` now also checks the ends of association classes declared inside packages.
- Fixed (UML-0020): `KUML-LAYOUT-W001` no longer names the automatic `wrapColumns` of wide class diagrams.
- API: `UmlAssociationEnd` has a new last parameter with a default (source compatible, not binary compatible).
- Not covered: LaTeX shows no dot on association classes; the Kuiver renderer draws no dot; the other code generators (including the TypeScript and C# example plugins) do not turn owned ends into fields; Kotlin and Java emit no interface properties; the UML-to-ERM merge treats declarations that differ only in ownership as the same (the first wins); AI patch tools cannot set the flag; `navigable` is not derived from it and there is no new validation rule. XMI loses `navigable = false` on a classifier-owned end. On a self-association, diamond, dot and arrowhead together reach past the first corner of the loop. Duplicate-ID, inheritance-cycle and stereotype checks still look at top-level elements only.

### UML conformance: instance values and navigable links (UML-0005, UML-0006)

- New (UML-0005): `value(...)` inside `instanceOf { }` sets the value of an instance as a whole (`literal(...)`, `ref(...)` or `nullValue`); it is drawn centred below the header. A second call fails.
- New (UML-0006): `link(from, to, navigable = true)` draws an open arrowhead at the `to` end; the target role name moves along the line past it. Only the `to` end can be navigable.
- `KUML-UML-W001` now also reports an instance value that refers to no instance of the diagram.
- Diagrams that use neither look the same as before; JSON without the new fields loads unchanged.
- API: `UmlInstanceSpecification`, `UmlLink` and `ObjectDiagramBuilder.link` have a new last parameter with a default (source compatible, not binary compatible).
- Not covered: LaTeX/TikZ shows only the instance name (no value) ~~and no arrowhead~~ (instance header and link fixed by UML-0073 in wave 20); XMI, code generators and the script interpreter ignore the new fields; the runtime widget keeps fixed box sizes, so a long value can overflow; a very long role name on a very short link can reach into the box at the other end.
- Docs: the handbook example for object diagrams used calls that do not exist; it is replaced by examples that render.

### UML conformance: generalization sets and per-set arrowheads (UML-0001, UML-0002)

**Visible change:** a horizontal class diagram (`LayoutFlow.Right` / `Left`) with a labelled generalization set gets a wider layer gap so that the label fits. Diagrams without generalization sets are unchanged.

Changes:

- New (UML-0001): `generalizationSet(name, isCovering, isDisjoint, powertype, sharedTarget, id) { ... }` on class diagrams and UML models, with `generalization(...)` and `include(...)` inside the block. Shown as `name : Powertype` and `{complete|incomplete, disjoint|overlapping}`. `generalization(...)` now also accepts an `id`.
- New (UML-0002): each set chooses its arrowhead with `sharedTarget`; unset, it follows the diagram's `mergeEdges`. A set with `sharedTarget = false` keeps separate arrowheads, joined by a dashed line, even with `mergeEdges`.
- New: `validate` and `render` report `KUML-UML-W003` to `W007` for generalization sets.
- Not covered yet: generalization sets are not shown in XMI and Kuiver output (LaTeX/TikZ shows them since the LaTeX generalization-set wave); code generators ignore them; the grid engine does not bundle per set.

### UML conformance: package names, instance references, portless connectors, edge bundling, render-path parity

**Visible change:**

- `kuml markdown` and the AsciiDoc/Antora processor now render with the theme `kuml` by default instead of `plain`. `theme=plain` (AsciiDoc) or the new `--theme plain` (Markdown) gives the old look.
- Markdown, AsciiDoc, Gradle, MCP, Web, Desktop, the AI rendering tool and `dump-json` now evaluate `mergeEdges`, orientation, state machine spacing, `layout { }` and `kuml.layout.engine` like `kuml render`, so their UML pictures change (general classes on top, content-sized boxes). `dump-json` of a state machine uses the wider edge spacing of `render` (56 instead of 36).
- Desktop now follows a `kuml.layout.engine = grid` set in the diagram.
- `mergeEdges` bundles only generalizations and realizations, each kind separately. Associations, dependencies and all other UML edges keep their own line.
- Class, object and other non-package diagrams now show the name and folder tab of a package.

Changes:

- Fix (UML-0013): `packageOf` in a class diagram drew an unnamed frame.
- Fix (UML-0007): a slot that refers to an instance shows the instance name (`content = first`, `:Item` for an anonymous instance) instead of an arrow and the internal ID. A reference to no instance of the diagram keeps the raw ID and is reported as `KUML-UML-W001` by `validate` and `render`.
- Fix (UML-0008): a connector between parts without ports is drawn from border to border (no port symbol is added). A connector that still cannot be drawn (unknown end, or a nested part connected across top-level components) is reported as `KUML-UML-W002`; it is not routed across composite borders.
- Fix (UML-0014): with `mergeEdges`, associations no longer share the stem of a generalization. ERM and other non-UML diagrams are unchanged.
- Fix (UML-0024): all UML render paths derive hints, box sizes and engine in one place (`DiagramLayoutSetup`). Limits: the WASM playground uses the grid engine (no `mergeEdges` bundling); the runtime widget takes the hints but keeps its fixed box sizes; the internal render smoke check of the AI patch tools is unchanged. Themes of Gradle, MCP, Web and Desktop are unchanged.
- New: `kuml markdown --theme <name>`.

### Class boxes and edge labels follow the UML notation more closely

**Visible change:** existing diagrams (reverse-engineered ones included) now show `[mult]` and `{readOnly}` behind attributes. Anyone who wrote these into the type text will see them twice. LaTeX/TikZ output now writes `name: Type` instead of `name : Type`.

- Fix (UML-0004): a long edge label of a class or object diagram is no longer cut off at the frame. The drawing area grows (and shifts for overhang to the left or top) when a planned label comes within 8 px of the visible edge; labels are not wrapped or shortened. Diagrams without such a label are unchanged. Label widths are font-independent estimates, so a label made mostly of very wide glyphs (e.g. `WWW…`) can still be clipped.
- Fix (UML-0010): `showVisibility = false` in `classDiagram` now hides the visibility marks (SVG, PNG, LaTeX, Compose viewer, box width estimate). Component diagrams have no such option.
- Fix (UML-0011): attributes show their multiplicity (`[0..1]`, `[1..*]`; `1..1` stays invisible) and `{readOnly}`.
- Fix (UML-0012): an attribute with a blank type is drawn without a dangling colon. The same applies to blank parameter and return types, and LaTeX no longer lists a `return` parameter among the parameters.

### Pinned note position (`pin`)

- New: `pin = pin(side = NotePlacement.BELOW, gap = 48, shift = -120)` on every note verb (UML, SysML 2, C4, BPMN, ERM, Service Blueprint). The note is put `gap` px (0..1000, default 24) from that side of its first anchor and moved by `shift` px (+/-2000) along the side. No snapping, no collision avoidance, no pin symbol; frames, lanes and layout rooms do not grow for a pinned note.
- `NEAR`, values outside the limits, `NaN`/infinity and a `placement` naming another side than the pin are rejected when the model is built or decoded.
- `KUML-NOTE-W007`: the pinned note covers something or crosses a frame (count and at most three ids). `KUML-NOTE-W008`: the output cannot honour a pin (sequence diagrams, Service Blueprint, BPMN process in LaTeX, BPMN collaboration LaTeX for notes outside its candidates, notes without a drawable anchor); the side is then used as a placement hint. ERM LaTeX honours the pin.
- JSON: `"pin": {"side": …, "gap": …, "shift": …}`; absent when unset. Older readers that do not ignore unknown keys (for example kUML Portal until it is updated) reject JSON that contains `pin`. DSL printers write the call back; the script interpreter accepts integers only.
- Without `pin` the output is unchanged: SVG and LaTeX hashes of the vault examples, `*.kuml.kts` fixtures and (authoring machine only) the PAL documents are identical to `master` (`PinByteIdentityCliProbeTest`; four entries fail to render on both).
- Measurement (`PalWelleZ1PinMeasurementTest`, opt-in with `KUML_PIN_MEASURE=1`, copies of PAL documents, 155 variants per note, CLI render path; the workspace is unchanged by SHA-256). Best variant per note, all without `KUML-NOTE-W007`; the anchor line of the note is not judged by W007:

| Doc | note | pin | variants without W007 | drawing area against baseline |
|---|---|---|---|---|
| 13 | a12-13 | `BELOW, gap = 24, shift = -520` | 32 | -0.02 % |
| 47 | a13e-47 | `BELOW, gap = 24, shift = -520` | 71 | -45.87 % |
| 62 | r23-62 | `ABOVE, gap = 24, shift = 280` | 57 | 0.00 % |
| 41 | p1-41 | `RIGHT, gap = 24, shift = -320` | 125 | -4.90 % |
| 41 | a6-41 | `ABOVE, gap = 144, shift = -320` | 40 | -0.22 % |
| 41 | a5e-41 | `LEFT, gap = 24, shift = 320` | 75 | 0.00 % |

- Diagnosis (`PalWelleZ1Doc13RenderPathDiagnosisTest`, local only): for Doc 13, theme (`kuml`, `elegant`) and padding (64, 16) do not change the route `satisfy:Partikelsensor::Sensorschnittstellen` or the position of a12-13 relative to the nodes; they only translate by the padding. The route is orthogonal with rounded corners in all four combinations. The diagonal route reported in Welle Y16 was therefore not reproduced by these two parameters; its cause is not determined by this wave.

### ACP spike: minimal Agent Client Protocol client (new module kuml-ai-acp, fake agent only)

- New module `:kuml-ai:kuml-ai-acp` (`dev.kuml.ai.acp`): ACP client, protocol version 1, JSON-RPC over the stdio of an agent subprocess. No SDK dependency (the Kotlin SDK is 0.x and changes quickly); only kotlinx-serialization and coroutines. No dependency on `kuml-desktop`, `kuml-ai-tools` or `kuml-mcp`.
- Supported: `initialize`, `session/new` (stdio MCP servers, e.g. kuml-mcp), `session/prompt`, `session/cancel`, `session/update` as a bounded `Flow<AcpUpdate>`, `fs/read_text_file`, `fs/write_text_file`, `session/request_permission`. `terminal/*` is not offered.
- Security: process started without a shell and killed as a whole tree; path sandbox below the workspace root (no `..`, no symlink escape, no path or root in error messages); file writes only as proposals to an `AcpWriteProposalSink` (the client never writes); permissions denied by default; per-line size limit, file size limits and timeouts everywhere; no secrets in logs or exception messages.
- Research result (2026-11-29): ACP v1 is stable, v2 is a draft; the Claude Code adapter is `@agentclientprotocol/claude-agent-acp`.
- Known gap: after `session/cancel` or a prompt timeout, open `session/request_permission` requests of that session are not yet answered with `outcome: cancelled` (ACP v1 requirement); they run until `permissionTimeout`.
- Not tested against a real agent (Claude Code, Gemini, Codex); only a fake agent (in-process and subprocess). No UI wiring: the `PatchPreviewDialog` integration (text diffs instead of model patches) is open. No change to renderers or diagrams.

### PAL Welle Y16: layout reservation for the BELOW hint note a12-13 evaluated and not adopted (diagnosis wave, no production change)

Question: in PAL Doc 13 (requirement diagram) the hint note a12-13 (`placement = BELOW`, anchored to the requirement Partikelsensor PAL) still has one foreign edge running through it (N1 = 1). Can a layout reservation, as Y4/Y14 do for IBD parts and connectors, give the note an edge-free slot?

Setup: `PalWelleY16ReqNoteRoomTest` (test only) renders every requirement diagram (7 classpath fixtures, 4 vault examples, Doc 13 locally from a temporary read-only copy) several times and measures the SVG. Prediction written down before the first run: NO-GO, because the foreign edge runs through the strip and a reservation moves the note, not the edge. Runs: A = today; V0 = control, a second layout without any room (asserted byte for byte equal to A); V1 = `LayoutNode.noteRoom` on the anchor (24 px anchor gap + note heights + 12 px + 16 px, at most 200 px); V2 = the note strip of the anchor's group grows by 24 px. Gate (a pure function `verdict`, unit-tested with hand-made metrics): N1 must fall strictly; N2, N3, W004 misses, E1, K1, K2, K4 and label findings must not rise; area at most 1.01 times A, height at most +200 px; leader length at most +24 px; same note count, every note stays in its group frame; stripe baseline skew at most +4 px.

| Doc 13 | N1 | W004 | area | leader | blocking edge | verdict |
|---|---|---|---|---|---|---|
| A (today) | 1 | 2 | 2379669.8 | 3064.8 px | `satisfy:Partikelsensor::Sensorschnittstellen` (diagonal, through a12-13) | |
| V0 control | 1 | 2 | identical | identical | same | byte-identical to A |
| V1 noteRoom on the anchor | 1 | 2 | 2379669.8 (0.0 %) | 3064.8 px | same | rejected: `no fewer note obstacles (1 -> 1)` |
| V2 group strip +24 px | 1 | 2 | 2535500.9 (+6.5 %) | 3484.2 px (+419 px) | same | rejected: N1 unchanged, also area +6.5 % against 1 % |

- **Result: NO-GO, nothing shipped.** The other 11 requirement diagrams have no eligible note (no ABOVE/BELOW hint note with a foreign edge or a missed hint), so Doc 13 is the only candidate.
- **Cause 1 (V1 has no effect).** A requirement diagram with `wrapColumns` is packed by `ReqGroupGrid`, which never reads `LayoutNode.noteRoom`; only the ELK graph builder does. The layout is identical to A.
- **Cause 2 (V2 does not free the note).** The edge `satisfy:Partikelsensor::Sensorschnittstellen` crosses the note diagonally and stays there when the group frame grows; the room moves the note, not the edge. A fix needs another route for that edge or an explicit note position (`note at`), not a bigger reservation.
- **Byte identity.** `PalWelleY16ByteIdentityTest` hashed 210 SVGs (vault examples, classpath fixtures, 54 PAL documents on the authoring machine) on `master` and on the branch: no difference, nothing in the production code changed. Only test code changed: the test helpers `renderReqVariant`/`reqOf` and the `rooms` parameter of the requirement branch in `VaultExampleRenderer.sysml2Layout` (empty rooms return the same graph).
- **Tests.** Four tests in `PalWelleY16ReqNoteRoomTest` (verdict with hand-made metrics, room height rule, V0 control on a fixture, the measurement; the table goes to `build/sample-output/note-room-y16-req.txt`) and a disabled `xtest` with the measured values; the comment of the disabled Doc 13 test in `PalWelleX6NoteObstacleGateTest` points here.

### PAL Welle Y15: label pair move for the remaining STM E1 labels (adopted, one diagram gains)

Question: after Y2 a few state-machine transition labels still sit closer than 6 px to their own line (E1) because every in-band position is taken by exactly one other label. Does moving that one blocking label aside, and putting the E1 label into the freed spot, lower E1 without making anything else worse?

Setup: first a test-only prototype (`PalWelleY15LabelPairRepairTest`) that rendered every state machine twice (pair move off and on) and measured the SVG: E1/E2/E3 (`EdgeLabelClearance`), K4 (`NoteLeaderMetrics`), overlapping label rectangles and drawing area. Accepted only when E1 fell strictly and the other numbers were not worse and the area was equal. Algorithm (`StmEdgeGapRepair.tryPair`, after the Y2 loop, only for labels Y2 could not place): candidates of the E1 label T are the Y2 raster plus the Y9 candidates; a candidate counts when it lies 6 to 16 px from T's line and exactly one label B (no node, no edge) blocks it; B then needs another position 6 to 16 px from its own line that breaks no rule with T at the freed spot. First hit in list order wins, no chains, B must have been clean. Prototype result with the caps now in production (1000 T candidates, 400 B candidates, 6 million work units per label): state machine 58 (door lock) goes from E1=3 to E1=2, K4 stays 9, E2/E3/label overlaps stay 0, area identical. No other diagram changes. Not reached: 50, 51, 53 (E1 1/3/1, no label is the single blocker of a free position) and T49a/T50a of 58 (nodes and foreign edges also block, 0 free positions even without the label). Verdict: GO, because one diagram gains and all other hashes stay identical.

Gate in `repair`: unchanged (E1+E2 strictly fewer, no clean label becomes unclean, no unclean label added, no new label overlap) plus a new check that every moved label, partner included, ends 6 to 16 px from its own line. The gate sees only the plan; K4, E2, E3 and area are measured by the test on the SVG. Work is bounded per label (`PAIR_BUDGET`) and over all labels (`OVERALL_FACTOR` times that); the partner moves only together with the target (`rects` is set for both or for neither); logging uses `logSafe`, ids cut to 120 characters.

Byte identity: `PalWelleY15ByteIdentityTest` hashed 210 SVGs (vault examples, classpath fixtures, locally the 9 PAL state-machine documents) on `master` and on the branch; only `fixture/sysml2-stm-x1/58-schleusentuer-stm` and its PAL copy `pal/58-schleusentuer-stm` differ. Hash tables are written to `build/sample-output/y15-hashes.txt` (hashes depend on the machine's fonts; PAL documents are rendered only locally, never on CI).

Clean up: the Y9 diagnosis (`diagnoseY9`, `firstFree`, the `Y9_OFFSETS_NO_12` and `Y9_OFFSETS_ONLY_12` variants) is removed; the Y9 candidate generators are now used by the pair move. `EdgeLabelGapGateTest` gets five Y15 tests (pair moves, gate refuses without room for the partner, node blocker, determinism, tiny work budget).

### PAL Welle Y14: note room for ABOVE/BELOW notes on a connector (gated)

Question: Y10 showed that the side strip of `ABOVE`/`BELOW` notes (H2) comes mostly from notes on a connector, which Y4 never gave room (only a note with one top-level part anchor reserves room). Can the room be reserved at the connector? `PalWelleY14ConnectorNoteRoomTest` (test only) measured it before any production code: a note qualifies when it has exactly one anchor that is a connector between two top-level parts, an `ABOVE`/`BELOW` hint, a horizontal middle segment of its line in the first layout and a W004 miss there. Variants of run B: V1 = the room of Y4 (24 px anchor gap + note heights + 12 px + 16 px clearance, at most 200 px) at both end parts, V2 = a centre label on the connector edge as wide as the note and as high as label plus room (the ELK label layer holds the room), V2c = the control, a centre label of the real label size only. Measured gate (pure function `verdict`, unit-tested with hand-made metrics): M (misses), K (note closer than 8 px to a line), O (note overlaps part, group or foreign line), S (notes in the side strip) and H2 do not rise, M+K+O+S falls strictly, area at most +0.01, height at most +200 px, E1/W001/W002 and the drawn notes do not get worse.

| Diagram | A (today): S / H2 / width / area | V1 (room at both end parts) | V2 and V2c |
|---|---|---|---|
| fixture `pal-ibd/42` (= PAL document 42) | 1 / 360.8 px / 1380.2 / 1135879.9 | **accepted**: 0 / 0.0 / 1106.2 / 1044224.5 (area -8.1 %, height +121 px) | identical to A, no effect (ELK does not use the centre label of an IBD connector as room) |
| fixture `pal-ibd/47` (= PAL document 47) | 1 / 634.2 px / 1249.4 / 723408.4 | rejected: area +23.5 %, width unchanged (production reason: `no fewer note misses (1 -> 1)`) | identical to A |
| fixtures 41 and 46 | no note on a connector that qualifies | none | none |

- **Result: GO for V1 on 42.** The strip note moves next to its connector, the drawing is 274 px narrower and 8.1 % smaller; the hint is still missed (the note lands below the line, M stays 1), so the gain is S and H2, not M. V2 changes nothing, so the layer-label route is not used. The control V2c is identical to A, so the gain is due to the room.
- **Production.** `IbdNoteRoom.eligibleConnectors` (room at both end parts, the first layout is read for the horizontal middle segment), `Sysml2LayoutBridge.ibdConnectorNoteRoomNoteIds` and the new `connectorLayout` parameter of `ibdNoteRooms`; `IbdNoteRoom.rooms` takes the larger value when two notes reserve room at the same side of a part. The Y4 gate in `KumlSvgRenderer.renderIbdGated` now also asks for the second layout when such a note missed its hint; `ibdGateVerdict` takes a narrower drawing with the same number of misses as the gain **only** for a room at a connector (`connectorRoom`), every other rule (no more misses, area not larger, no more port label findings, no lost note) is unchanged, and so is the message `no fewer note misses (a -> b)`.
- **Limit.** K, O and S are measured by the test on the SVG; the production gate (`IbdRun` holds only the SVG text, no geometry) uses the width as the proxy for the strip, so it does not check that the note keeps a distance to the lines. Y10 and Y14 tables use the full metrics.
- **Byte identity.** Of 210 rendered SVGs (vault examples, all classpath fixtures, the PAL documents on the authoring machine) only `pal-ibd/42` and PAL document 42 change; every other diagram is byte-identical to `master`. `PalWelleY10NoteRoomDiagnosisTest` was updated: 42 now takes the room, 47 asks for a second layout and is rejected (no gain: same width, larger drawing). New: `PalWelleY14ConnectorNoteRoomGateTest`, `PalWelleY14ByteIdentityTest`, `IbdNoteRoomTest` (connector rooms), `IbdNoteRoomGateTest` (verdict with `connectorRoom`). The PAL document numbers were measured locally only, the CI skips them. Table: `build/sample-output/note-room-y14-ibd-connector.txt`.

### PAL Welle Y13: STM note room evaluated and not adopted (diagnosis wave, no production change)

Question: can the note room of Y4 (space reserved above or below an IBD part box for ABOVE/BELOW notes) lower K4 (leader crosses a foreign edge, sum 20) and E1 (label closer than 6 px to its own line, sum 8) of state machines? A test-only prototype in `PalWelleY13StmNoteRoomTest` renders every state machine (the fixtures 50 to 58 and the A1/D2 fixtures, the vault STM examples) twice. Run A is today. From its SVG every note with exactly one anchor that is a plain state (not initial, final, choice, junction, history) gets a side (above or below the box). Run B reserves the room (24 px anchor gap + note heights + 12 px between notes + 16 px clearance, at most 200 px, 2 notes per side, 16 nodes, the `IbdNoteRoom` rule) through `LayoutNode.noteRoom` and renders again. Variants: V1 top-level states, V2 all plain states, V3 notes on transitions with the room at the source state (measured only). `VaultExampleRenderer` got two test helpers (`renderStmWithRooms`, `sysml2ModelOf`) and the STM branch of `sysml2Layout` applies `withNoteRooms`; with no rooms this is the same graph, so nothing else changes.

Gate (a pure function, unit-tested with hand-made metrics): K4 and E1 do not rise, their sum falls strictly, drawing area at most +10 %, width and height at most +200 px, same note count, honoured hints not fewer, no new warning.

- **Result: NO-GO.** Of 12 candidate runs none is accepted. Fixture 50 (V1/V2): K4 4 -> 2, E1 1 -> 0, but area +18.9 % (V3 +25.4 %). Fixture 53: E1 1 -> 0, K4 unchanged, area +38.5 %. Fixture 54 (V3): K4 1 -> 0 but E1 0 -> 1, area +16.1 %. Fixture 51 (V3): K4 3 -> 2, E1 3 -> 3, area +13.9 %. Fixtures 57 and 58: no change of K4+E1 (58 reserves room for one note, K4 9 and E1 3 stay). Fixtures 51, 54 and 57 have no note above or below a plain state, so V1/V2 find nothing. K4+E1 sum today 28, best accepted 28.
- **Why.** A room reserved on two sides of a box in a layered drawing grows the whole drawing (+19 % to +38 %), and the remaining crossings and label gaps sit on transitions, not at the note position.
- **Not shipped.** The disabled `xtest "STM note room lowers K4+E1 within the area limit"` stays as the open goal; no production class, no pipeline change, all SVGs byte-identical (nothing in production code was touched). Table: `build/sample-output/note-room-y13-stm.txt`. Only the classpath fixtures were measured (the PAL documents are copies of them).

### PAL Welle Y12: free-standing legend in a dense corner

Diagnosis wave, no layout change. The Y3 fixture `sysml2-act-y3-legend-dense-corner` keeps its legend below the content (image area
362628 against 326940.8 without the legend). The new `PalWelleY12DenseCornerDiagnosisTest` scans all four corners of the content box and
the bottom corners of each lane on a 4 px raster against the rendered SVG: the legend (230.2 x 46 px) is wider than half the content box
(447.6 px) and wider than the inner width of each lane (176 / 207.6 px), so no corner qualifies under the Y3 rules; occupancy-only
scans show a node in the bottom-right and an edge in the bottom-left corner. `NotePlacer` is therefore unchanged and the disabled Y3
test stays disabled with this reason in its comment. Neither the real PAL documents (read-only workspace, skipped on CI) nor the vault
examples contain a free-standing legend; only test fixtures are affected. All other diagrams are byte-identical.

### PAL Welle Y11: lane-end length exception for K2 evaluated and not adopted; STM K4 diagnosis (no production change)

- **Lane exception (a), rejected.** Hypothesis from Y5: Doc 62 `r23-62` (hint `ABOVE`, anchor in the middle of a lane) would be K2-free with a 230 px line to the upper lane end, but the Y5 limit `2.0 x 75 + 48 = 198 px` rejects it. Implemented in `improveByLanes` as an exception band `min(3.0 x winner length + 48, 240 px)` (strictly lower K2, K1/K4 not higher, every line straight, note overlapping the anchor lane across its axis; regular candidates win over the exception, among exceptions the shortest line). Measured over 67 diagrams with notes (50 PAL documents, vault examples, STM x1/j2): the band is never reached and no SVG changes; Doc 62 stays at K2 = 1. Reason: the three upper lane-end slots are not routable. The straight line (147.8, -24) to (147.8, 206) runs through a node of the anchor's lane (`routeCrossesBoxes`), the slot shifted right by 124.5 px has the same defect, the one shifted left by 124.5 px grows the drawing across the lane axis by 85 px. Raising the cap would not help. The code was removed again (no unused production code); `xtest "Doc 62 K2"` in the Y5 gate stays disabled with an updated comment.
- **A defect found on the way.** A first version applied the exception cap (240 px) also to regular candidates, which silently dropped lane-end plans of 351 to 585 px in Docs 60, 63 and 66 (K2 0 -> 1 / 2 -> 3 / 0 -> 2 on the SVG). The Y11 byte-identity gate caught it before it was committed; the cap must be `max(regular limit, exception cap)`. Worth remembering for any future length band in `improveByLanes`.
- **STM K4 (b), diagnosis.** For the 14 leaders of the fixtures 50, 51, 53, 54, 57, 58 with K4 > 0 (K4 sum 20, unchanged) test-side candidates on the rendered SVG: mirror at each crossed foreign edge, projection 24/48/72 px, sideways offset 1 and 2 grid gaps (16 px). Candidates counted as valid only with no overlap of node, note, label, edge (8 px clearance) or foreign leader, no new K1/K3, a line not longer than today and strictly fewer K4. Result: 13 of 14 leaders have no valid candidate, enlarging candidates (drawing area growth measured in percent) found none either. One residual: 51 `a9e-51-2` (no hint) mirrored, K4 2 -> 1 (sum 20 -> 19), inside the drawing, area +0 %. That is a single crossing of 20 and not checked against the real placer rules (edge clearance, frame, hints are not readable from the SVG), so it is **not** adopted; the K4 gate `xtest "STM K4 < 20"` stays disabled. Table: `build/sample-output/note-leaders-y11-stm-k4.txt` (`PalWelleY11StmK4DiagnosisTest`).
- **Rest.** The remaining STM K4 leaders cross edges because the note sits where the diagram has no free room next to the anchor; the real remedy is a layout reservation for STM notes (like the Y4 `noteRoom` for IBD), a separate wave.
- **Tests.** `PalWelleY11LaneExceptionGateTest` (measuring tool and byte-identity gate against a baseline table of master, PAL part skipped on CI) and `PalWelleY11StmK4DiagnosisTest` (classpath fixtures, runs on CI).

### PAL Welle Y10: diagnosis of the IBD width added by ABOVE/BELOW hints (41, 42, 47; no code change)

- **Correction of the premise.** PAL 46 has no `ABOVE`/`BELOW` hint (H2 = 0), it is the control and stays byte-identical. The wide diagrams are PAL 41 (618.6 px), 42 (360.8 px) and 47 (634.2 px). Measured on the rendered SVG by `PalWelleY10NoteRoomDiagnosisTest` (master 8dcc4719, theme `elegant`); the PAL document numbers are measured locally only, the test skips them on CI (the fixtures `pal-ibd/41, 42, 46, 47` run everywhere with structural asserts).
- **Mechanism.** H2 counts only notes whose rectangle lies completely outside the x range of the content, i.e. a side strip next to the diagram. Every H2 pixel comes from such a strip; no part widening and no port label is involved. The notes inside the x range contribute 0.

| Diagram / note | Anchor | H1 | Strip | Note width | Gap to content | H2 share |
|---|---|---|---|---|---|---|
| 41 a6-41 (ABOVE) | part (eligible) | no | left | 256.6 | 48.0 | 304.6 |
| 41 m2-41 (ABOVE) | part (eligible) | no | left | 250.0 | 64.0 | 314.0 |
| 41 a23-41, a6e-41, a5-41 | part / multi-anchor | yes | inside | - | - | 0 |
| 42 a13e-42 (ABOVE) | connector | no | left | 250.0 | 110.8 | 360.8 |
| 42 a19-42, a20-42, m2-42 | part | yes | inside | - | - | 0 |
| 47 a13e-47 (BELOW) | connector | no | right | 259.9 | 374.3 | 634.2 |
| 46 | no ABOVE/BELOW hint | - | - | - | - | 0 |

  The 47 value is note width plus a gap of 374.3 px: the note is parked far to the right of the content, so the distance, not the note width, is the larger share there.
- **Why the gate keeps the first layout.** 42 and 47: the second layout is never asked for (the note hangs on a connector, the note room covers part boxes only). 41: asked for with a6-41 and m2-41 reserved, rejected by the first criterion of `ibdGateVerdict` (misses 2 -> 3), the area criterion (1 478 050 -> 1 775 083, +20 %) is not reached.
- **Single-note candidates for 41 (Tesler).** Room for one note only, second layout forced: a6-41 gives misses 2 -> 3, H1 3, H2 618.6, area 1 903 224; m2-41 gives misses 2 -> 3, H1 3, H2 618.6, area 1 872 494. No new W001/W002, no note lost, but H2 does not shrink and misses and area grow: no candidate is Pareto better (the halves next to the entering connector are about 160 px wide, the notes 250 px). The test fails if a candidate ever becomes strictly better, so a subset loop in the gate would then be due. No production code changed; `IbdNoteRoomProbe` and `KumlSvgRenderer` are untouched, all vault examples and fixtures stay byte-identical.
- **Open question.** The area criterion of `ibdGateVerdict` (`b.area > a.area + 0.01`) weighs width against height equally; it has no effect here (41 already fails on misses). Not changed.
- **Follow-up wave candidate.** The connector anchors of 42 and 47 (the mid-label topic of Y6): H1 tests the anchor box, so room above the connector's end part would be a coincidence, not a repair.
- **Rejected.** Wrapping the notes to a narrower width (readability, byte-identity risk for all notes) and changing the gate measure (no PAL document would change).

### PAL Welle Y9: diagnosis of the 8 remaining E1 labels (no repair code added)

- **Measured (master df8fa9e1, `PalWelleY2EdgeLabelRepairGateTest`, clean build, no cache).** The 8 labels left after Y2 are unchanged: Doc 51 x3 (d = 0.6, 3.0, 3.0), Doc 50 x1 (d = 0.0), Doc 53 x1 (d = 3.7), Doc 58 x3 (d = 3.0, 3.0, 0.0), total E1 = 8, E2 = E3 = 0.
- **Levers tried (diagnosis only, DEBUG log `PAL-Y9 edge-gap`).** L1: positions along the whole line (64 steps, up to 0.5 of the length either side of the middle, offsets 6/8/10/14) with an arrowhead and node-border margin to both line ends (half the label extent along the line plus 8 px). L2: corner candidates on the outer bisector of each inner vertex (walked out until the rectangle is 6/8/10/14 px from the line; corners whose two segments are shorter than twice the margin and straight vertices are skipped). L3: L1 and L2 with the 12 px offset only. All three use the same band test (6 to 16 px) and the same hard-rule check as Y2 plus a rectangle-versus-every-edge crossing test.
- **Result.** L1, L2 and L3 find no free in-band position for any of the 8 labels (130 to 940 in-band candidates each, all blocked by foreign edges, nodes or other labels). Opposite-side placement was already covered by Y2. The margin at the line ends makes L1 a subset of the Y2 window except for the 12 px offset, which does not free any position either. All 8 stay geometrically blocked: foreign edges (Doc 51, Doc 50), nodes (Doc 53 Voralarm and Sicherheitsabschaltung, Doc 58 a1-58/a1e-58), and in Doc 58 T49a/T50a a mix of node, foreign edge T52a and the other label.
- **Not done on purpose.** Moving blocking labels or moving label pairs (Doc 58 T49a/T50a block each other, but not exclusively: a node and edge T52a also block) was not attempted; it is a candidate for a later wave.
- **Decision.** Per the abort rule no step was added to `StmEdgeGapRepair.repair`. All 96 vault and fixture SVGs hash identically to master (gate with `KUML_EDGEGAP_Y2_BASELINE_HASHES`). What stays: the candidate generators `y9AlongCandidates`, `y9ElbowCandidates`, `y9Candidates` and the diagnosis log, plus unit tests (`EdgeLabelGapGateTest`) and a log assertion in `PalWelleY2EdgeLabelRepairGateTest`.

### PAL Welle Y8: diagnosis of widened hint-side candidates for the hinted note a12-13 (no code change)

- **Measured (master d524de95, instrumented run of `PalWelleX6NoteObstacleGateTest`, instrumentation not kept).** Baseline: 33 diagrams with notes measured, 734 SVGs in the vault examples module; PAL doc 13 N1 = 1 (a12-13, `placement = BELOW`, winner at y 506, 1 foreign edge), PAL doc 11 N1 = 0.
- **Experiment.** A `widenHinted` step between the first plan and `improveByLanes` for a hinted note whose strict search found no slot: rectangles only on the wished side, 12 to 48 px away from the anchors' box in 4 px steps, in each ring centred first and then shifted alternately to both sides while the note still overlaps the box along the axis, with a new edge-tolerant hard check (`hitsHardObstacleIgnoringEdges`) and a Pareto filter (fewer foreign edges, anchor lines at most 1 px longer, K1/K2/K4 not higher, drawing not larger).
- **Result.** Candidates tried: 1130 (10 rings of 113). Minimum edge count reached: none, because every candidate was rejected before the edge count. Most frequent (here only) exclusion reason: `overlapsNote` 1130 of 1130, i.e. a part box, keep-out area or already placed note lies under every rectangle on the BELOW side within 48 px and across the whole range that still overlaps the anchor box. Length, extent, K and routing rules were never reached.
- **Decision.** Per the abort rule the code was not kept: `NotePlacer` and `ObstacleIndex` are unchanged, all 734 SVGs are byte-identical by construction. The wider candidate set cannot help on the hint side; a fix would have to move or resize the neighbouring boxes (layout), widen the distance beyond 48 px (the note then lies far from its anchor) or accept the mirrored side (rejected: Jobs/Raskin, the hint is a promise).
- **Tests.** `PalWelleX6NoteObstacleGateTest`: the disabled test for a12-13 carries the measured values in its comment. No behaviour change.

### PAL Welle Y7: C4 frame grows for a member note without an inside slot (measured first)

- **Measured (master a5dcafb8, `PalWelleX7C4FrameNoteGateTest`, PAL doc 36).** C1 = 1 (a13e-36 outside the frame although its anchor is a member), C2 = 0, C3 = 1, extraPx = 560.7, edgeHits = 0. The note found no slot inside the frame that its anchor line can reach (member nodes 20 px from the frame lines), so the placer put it outside. a2e-36 had the same cause and lay below the frame as well (the detector does not count it as C1 because no straight-line slot exists).
- **Rule (`C4NotePlacement`).** A note whose anchors are all members of a system boundary frame, without a placement hint, that the first pass placed strictly outside the frame makes the frame grow by one note strip on one side, never the top (the title stays put). Side order: ascending distance of the centre of the first anchor to the frame line, ties RIGHT, BOTTOM, LEFT. Shift = note size (width for left/right, height for bottom) + 12 + 12 px (`C4_FRAME_NOTE_GAP_PX`, `C4_FRAME_GROWTH_GAP_PX`), rounded up to the 4 px grid. Notes on the same frame and side share one strip of the largest shift. A side is skipped when its strip plus a 12 px keep-out beyond the new line touches a node, a group or a note outside the old frame (no cascade, no moving neighbours); with every side blocked, or when the second pass does not put each note inside its strip with 12 px clearance, the first-pass result is returned unchanged. The second pass places only the moved notes; every other node, edge and note is pinned. The canvas follows through the existing content-box refit.
- **Result.**

| Diagram | Before (master) | After |
|---|---|---|
| PAL 36 | C1 = 1, C2 = 0, C3 = 1, G1 = 0, extraPx = 560.7, SVG 1900.5 x 991.5 | C1 = 0, C2 = 0, C3 = 0, G1 = 0, extraPx = 292.3, SVG 1632.1 x 912, edgeHits = 0 (a13e-36 and a2e-36 share one bottom strip, frame 748 to 864 px high) |
| X7 fixture a (`c4-x7/a-inside`) | three of four notes outside the frame, extraPx = 580.5, SVG 1162 x 757 | all four notes inside the frame, 12 px clear, extraPx = 0.0, SVG 845.5 x 845 |

- **Byte identity.** Of the 734 SVGs of the vault examples module (all vault examples, X7 inputs, PAL documents, all gate fixtures) 732 have the same SHA-256 as on master; only the two rows above changed. PAL 35 and the other X7 inputs are byte-identical. The grow code runs only when a trigger note exists, otherwise the first-pass result is returned as the same object.
- **New detector G1** (`C4FrameNoteMetrics`): a node (no note, no frame) that meets a frame without lying completely inside it; touching a frame line counts. G1 = 0 for every X7 input.
- **Tests.** The X7 `xtest` is split into two active tests in the new `PalWelleY7C4FrameGrowthGateTest` (doc 36: no C1, C2, G1 and no edge through a note; not wider than the baseline of 548.7 px, now 292.3 px), plus the byte-identity test against recorded SHA-256 hashes (local only, the SVG text depends on the font metrics), a fixture a test and the G1 self-test. `C4FrameGrowthTest` (layout bridge, runs on CI) covers the nearest side, the tie order, a blocked side falling to the next, all sides blocked, the shared strip, hinted note, non-member anchor, no trigger and unchanged neighbours. The detector and placer constants are checked by the existing equality test (now including the growth gap).
- **Stays as it is.** No top growth, no symmetric growth, no moving of neighbours, hinted notes are not grown for, `note at` in the DSL stays deferred, the 12 px of X7 remain. `NotePlacer` is untouched.

### PAL Welle Y6: diagnosis of the hinted note on an edge (Doc 13, no code change)

- **Cause found (master 9bf86959, instrumented run, instrumentation not kept).** The assumption that `preferredPlan.accept` lacks an edge check is wrong: `hitsHardObstacle` already rejects every rectangle whose zone touches an `EDGE` or `ANCHOR_ROUTE` line. For a12-13 (`placement = BELOW`) `preferredPlan` finds no free slot (`hinted = null`), the fallback chain takes over, and `homePlan` returns the strip slot with the fewest foreign edges, which is still 1. W004 reports the hint as missed as before.
- **Tried and reverted.** A fallback for hinted notes that also runs `choosePlan` and takes it with strictly fewer foreign edges: `choosePlan` ends above the anchor (y 202) with 1 foreign edge as well, so Doc 13 stayed at N1 = 1 and all 33 measured diagrams were byte-identical (SHA-256 against master). No candidate of the placer is edge-free; a fix needs a wider candidate set, not another check.
- **Tests.** `PalWelleX6NoteObstacleGateTest`: baseline for pal/13 corrected from N1 = 3 to the measured 1, `xtest` comment updated with the cause. No behaviour change.

### PAL Welle Y5: lane-true note anchors and projection candidates for stage D (gated, Pareto)

- **Measured (master 09f901e3, `PalWelleY5LeaderLaneGateTest`).** K2 = anchor line crosses a swimlane border that does not hold its anchor, K4 = anchor line crosses a foreign edge, L = leader length. Every other diagram (all vault examples, PAL 41/42/46/47, STM fixtures 52/56, PAL 46/55) is byte-identical.

| Diagram | Before | After |
|---|---|---|
| PAL 62 (activity with swimlanes) | K2 = 2 (a5e-62, r23-62), L 821.9 | K2 = 1 (r23-62), L 630.9; a5e-62 now runs straight to its anchor along the lane |
| STM 50 / 51 / 53 / 54 / 57 / 58 | K4 = 4 / 3 / 1 / 1 / 2 / 9 (sum 20) | unchanged (sum 20) |

- **Mechanism.** `NotePlacer.improveByLanes` (lane mode only, no-op without lanes or when K2 is already 0) tries up to six rectangles at the two ends of the anchor's lane, outside the union of all lanes (`laneOuterGap`), in line with the anchor, so the anchor line runs along the lane. Hard rules: free of notes and nodes, clearance rule, lane invariant, a wished `ABOVE`/`BELOW` side stays honoured, a note inside its home lane is left alone, the line may be at most `2.0 * baseline + 48 px` long, and the drawing may only grow along the lane axis by the note's extent plus twice the outer gap. A candidate is taken only when its leader cost `LeaderCost(k1, k2, k4)` is Pareto better than the winner's (`ObstacleIndex.laneBorderCrossings` mirrors the K2 detector). Stage D (`improveByCrossings`) additionally tries projection rectangles (`projectionRects`: note centred on the anchor, 24 px outside each side of the content, at most 16, never growing the drawing); they are appended after the old candidates, accepted only with strictly fewer foreign edge crossings and a Pareto better cost, and may be up to `2.0 * baseline + 48 px` long.
- **Gate.** Per diagram every K component is at most the baseline of master 09f901e3; a changed SVG must be Pareto strictly better with L at most `2.0 * baseline + 48 px` per leader; a diagram whose baseline is all zero must stay byte-identical.
- **Rest.** PAL 62 K2 = 1: r23-62 (hint `ABOVE`, anchor in the middle of a lane) would need a 230 px line to the top lane end, the length limit is 198 px. STM K4 sum 20: the projection rectangles that stay inside the current extent lie on other notes or are not routable, the others would grow the drawing; the geometric minimum of the current layouts stands.

### PAL Welle Y4: note room for ABOVE/BELOW hints in the IBD layout (gated)

- **Measured (master f8e0b7b2, `PalWelleY4NoteRoomGateTest`).** Every IBD input rendered twice in one JVM, gate off (the layout as before) and gate on. H1 = honoured ABOVE/BELOW hints, H2 = width added by hinted notes (px), area = image width times height.

| Diagram | ABOVE/BELOW hints | H1 before / after | H2 before / after | Area before / after | Second layout | Kept |
|---|---|---|---|---|---|---|
| PAL 41 (`referenzbereich`: a6-41, m2-41) | 5 | 3 / 3 | 618.6 / 618.6 | 1 478 050 / 1 478 050 | asked for, 2 notes reserved: misses 2 -> 3, area +20 % | first layout (byte-identical) |
| PAL 42 (a13e-42 on connector I15) | 4 | 3 / 3 | 360.8 / 360.8 | 1 135 880 / 1 135 880 | not asked for (the missed note hangs on a connector) | first layout |
| PAL 46 (LEFT/RIGHT only, control) | 0 | 0 / 0 | 0 / 0 | 488 425 / 488 425 | not asked for | first layout |
| PAL 47 (a13e-47 on connector `I17 F`) | 1 | 0 / 0 | 634.2 / 634.2 | 723 408 / 723 408 | not asked for | first layout |
| all vault examples with an IBD | none | - | - | identical | not asked for | first layout |

- **Mechanism.** `LayoutNode.noteRoom` (`NoteRoom(top, bottom)`, default `null`, no serialization change) reserves space above or below a node. The ELK adapter keeps it free with an invisible outside node label per side (the label carries a placeholder text, ELK drops labels without text; the label is never reported in `NodeLayout.labels`). `IbdNoteRoom` decides which notes may reserve room: an `ABOVE`/`BELOW` note with exactly one anchor that is a top-level part box, at most two per side and 16 nodes per diagram, room = 24 px anchor gap + notes + 12 px between them + 16 px clearance, capped at 200 px (measured: 13 px of clearance fails, 17 px fits). Public API: `Sysml2LayoutBridge.ibdNoteRoomNoteIds/ibdNoteRooms`, `LayoutGraph.withNoteRooms`.
- **Gate.** `KumlSvgRenderer.toSvg(IbdDiagram, ..., relayout)` renders as before (run A). Only when an eligible note missed its hint there (`KUML-NOTE-W004`), the pipeline lays the graph out a second time with room for exactly those notes (run B). B is kept only when it has fewer note misses, a drawing that is not larger, no more port label findings (`KUML-IBD-W001/W002`) and no note that A drew and B drops; otherwise A is returned word for word. Both runs report to their own collector scopes, only the kept run's findings reach the surface; the layout findings of B are not reported. Without a `relayout` callback (library callers, WASM playground) nothing changes. `IbdNoteRoomProbe` switches the gate off or forces B for tests.
- **Wired surfaces.** CLI (SVG and PNG), Gradle plugin, web, desktop, AsciiDoc extension, the vault test renderer.
- **Result.** For the PAL fixtures the gate keeps the first layout everywhere, so they are byte-identical to master: a13e-42 and a13e-47 hang on connectors (room covers part boxes only), and a6-41 / m2-41 sit above `referenzbereich`, where a connector enters the box from above and splits the band into two halves of about 160 px (the notes are 250 px wide). The mechanism works where the band is free: `IbdNoteRoomGateTest` has a two-part IBD whose missed ABOVE note is honoured on a smaller drawing.
- **Rest, with reasons.** Notes on connectors (42, 47): room would have to come from the connector's centre label. Notes on ports and nested parts, notes with several anchors, a third note per side: general placement as before. Connectors that enter the box from the reserved side (41). An ABOVE band at the first layer collides with the owner frame title. SEQ row reservation (separate wave). The LaTeX renderer and the WASM playground (grid engine ignores `noteRoom`) do not use the gate.

### PAL Welle Y3: free-standing activity legend uses the free bottom-right corner inside the content box before falling back below the content

- **Measured (master a9912d38, `PalWelleY3LooseNoteCornerGateTest`, detector `LooseNoteCornerMetrics`).** Image area with the legend against the same source without it, L1 = legend outside the content box although a corner is free, L2 = legend really intersects a foreign element, L2b = gaps below 12 px (16 px to a lane border):

| Fixture | Area before | Area after | Without legend | L1 before / after | L2 | L2b |
|---|---|---|---|---|---|---|
| `legend-free-corner` (two lanes) | 406912 | 380800 | 380800 | 1 / 0 | 0 / 0 | 0 / 0 |
| `legend-no-lanes` | 958576 | 926800 | 926800 | 1 / 0 | 0 / 0 | 0 / 0 |
| `legend-dense-corner` | 362628 | 362628 | 326940.8 | 0 / 0 | 0 / 0 | 0 / 0 |
| `two-legends` (block does not fit) | 406912 | 406912 | 380800 | 0 / 0 | 0 / 0 | 0 / 0 |

- **Mechanism (`NotePlacer`, only with `looseNotesBelow`, i.e. activity diagrams).** The whole grid of free-standing notes is tried first in the bottom-right corner of the tight content box (nodes, groups, edge points, placed notes; not the canvas padding). Fixed candidate order: the corner, then alternately 8 px to the left and 8 px up, until half the grid has left the corner quadrant; no cost function, no diagonals. The first candidate whose whole rectangle keeps 12 px from nodes, edges, labels, titles, notes and anchor lines wins. With swimlanes (layout groups) it must also lie inside one lane, 16 px from its border (the corner then sits 16 px inside the lane). All or nothing: if the grid is wider or higher than half the content box, the work budget is spent or no candidate is free, every free-standing note keeps the former place below the content.
- **Byte identity.** Every vault example and fixture without a free-standing note, and the two fixtures without a free corner, render byte-identically to master (checked with `KUML_LOOSECORNER_BASELINE_HASHES`); non-activity diagrams never enter the new path. Unit tests in `NotePlacerLooseCornerTest` (free corner, node, edge, all blocked, too large, budget, block, lanes, determinism, non-activity).
- **Honesty note.** No existing vault example and none of the PAL documents 60 to 67 has a free-standing note in an activity diagram (the legend of PAL document 62 is anchored to the end node and never ran through this path), so the effect is proven on the synthetic fixtures only; the gate measures the real documents and reports zero free notes there.
- **What is left.** A legend in a dense corner still goes below the content (disabled test `the legend of the dense-corner fixture does not grow the image`, measured 362628 against 326940.8 without the note).

### PAL Welle Y2: local per-label repair of STM transition labels closer than 6 px to their own edge

- **Measured.** E1 (label rectangle closer than 5.5 px to its own edge) over the STM and BDD diagrams fell from 40 to 8: Doc 55 1 to 0, Doc 56 1 to 0, Doc 50 9 to 1, Doc 51 13 to 3, Doc 53 3 to 1, Doc 58 13 to 3. E2 and E3 stay 0.
- **Mechanism.** After the whole-diagram X1 gate, `StmEdgeGapRepair` moves each remaining E1 label on its own, to the first position on a 4 px raster along its line (offsets 6/8/10/14, up to 0.45 of the length) that is 6 to 16 px from its own line and breaks no hard rule of the label repair. Other labels, wraps, fonts and routes are not touched; the X1 path is unchanged. A result is kept per diagram only when it leaves fewer labels outside the band and nothing unclean, unresolved or overlapping is added. Work is bounded per label and overall.
- **`StmLabelRepair.repairCandidates`** takes raster step, maximum fraction, step and candidate caps as parameters; the defaults are the former constants, so every other caller is byte-identical.
- **Byte identity.** Only the six diagrams above change; every other vault diagram and X1 fixture renders byte-identically (checked against master hashes with `KUML_EDGEGAP_Y2_BASELINE_HASHES`).
- **What is left** has no free position in the band (another label, a node or a foreign edge blocks every one). `PalWelleY2EdgeLabelRepairGateTest` lists each as a disabled test with its blocker; the planner logs them at debug level (`PAL-Y2 edge-gap`). The intermediate 5 px and 4 px steps of the order were dropped: the detector counts everything below 5.5 px as E1, so they cannot lower it.

### PAL Welle Y1: duration constraint dimension line on the right of the lifeline

- **Dimension line moved right.** The duration-constraint dimension line now stands 14 px right of the lifeline axis (or of the outermost activation bar edge); its label starts 8 px right of the shaft (anchor `start`, opaque background). Before, the line stood 12 px left with a right-aligned label. The room reserved left of the first lifeline for it is gone (only time-observation labels still reserve left room).
- **Layout and frames follow.** The sequence layout reserves the label width on the right of the axis (maximum with self-message and activation-bar labels, no sum), keeps 12 px to the canvas edge for the rightmost lifeline, and combined-fragment frames covering the duration rows are pushed out to at least 8 px right of the label.
- **Only diagrams with a duration constraint change** (vault example 50, `sysml2-c4/seq-nested`, `sysml2-f2/seq-fragments-time`, PAL `76-schliessen-freigabe-seq`); every other sequence diagram renders byte-identically.
- **Gate.** `SeqFrameGeometryGateTest` now asserts I-12f (shaft position, label anchor, no collision with lifelines or foreign labels) at zero; `Sysml2PalWelleX2SeqTest` 12f is enabled.

### PAL Welle X8: parametric binding anchors clear the node frame (measured first)

- **Measured first.** New gate test `PalWelleX8ParAnchorGateTest` with detector `ParAnchorMetrics` (vault examples module, self-tested by `ParAnchorMetricsTest` on synthetic SVGs) measures on the rendered SVG (rectangles and polylines only, no glyph metrics): P1 a binding line runs along a frame side of its own end box or of the owner composite closer than 4 px over at least 24 px, P2 two edge labels closer than 6 px, P3 an edge label closer than 6 px to its own line.

| Baseline (master 96b06b9e) | P1 | P2 | P3 |
|---|---|---|---|
| vault 28 (Newton) | 0 | 0 | 3 |
| vault 51 (nested constraints) | 0 | 0 | 5 |
| vault 56 (note at a nested constraint) | 0 | 0 | 0 |
| pressure cascade script (`PalE2ParBindingLabelGapTest`) | 0 | 0 | 15 |
| PAL document 80 (one block) | 0 | 0 | 15 |

- **P1 and P2 not reproduced.** No binding line runs along a frame side (the lane plan keeps 12 px, the port contract puts the pins on the border on purpose) and no two labels are closer than 6 px (wave E2 keeps 8 px). No router change was made; the detector now guards both (bounds 0). Already covered by `PalE2ParBindingLabelGapTest`, `ParBindingLanesInvariantTest`, `IbdParArrowStraightRunTest` and `PortEdgeBorderContractTest`.
- **Fixed: P3.** Every binding label sat at the nearest candidate offset of `PAR_COSTS`, 4 px beside its own line. The nearest offset is now 6 px (`listOf(6, 8, 12, 16, 20, 24)`, as the BDD costs of wave X1 do), so a label keeps 6 px from its line. All other cost values and the 8 px label-to-label gap are unchanged. After: P3 = 0 on all inputs above; P1 = P2 = 0.
- **Tests.** Gate per input (P1 = P2 = P3 = 0 as regression guard), detector self-tests (positive, negative and limit cases 23.9 / 24.0 px, 3.9 / 4.0 px, 5.9 / 6.0 px). PAL document 80 is read from the local PAL workspace through a temp copy and skipped on CI.

### PAL Welle X7: C4 notes inside the boundary frame (measured first)

- **Measured first.** New gate test `PalWelleX7C4FrameNoteGateTest` with detector `C4FrameNoteMetrics` (vault examples module) measures on the rendered SVG (rectangles and polylines only, no glyph metrics): C1 a note whose anchors are all members of the system frame lies outside although a slot of its size exists inside (4 px grid, 12 px clear of nodes, edges, labels, other notes and the title strip, and reachable by a straight anchor line), C2 a note overlaps the title strip, crosses a frame line or lies inside closer than 12 px to it, C3 canvas width beyond content plus 2 x 24 px (a violation only when a C1 note causes it). The C4 renderer writes no ids on anchor lines, so the detector assigns them to notes by geometry.
- **Finding: 30 px title obstacle vs 34 px title ink.** The shared title obstacle (`COMPOSITE_TITLE_HEIGHT = 30`) is lower than the two-line frame title (baselines at y = 14 and 30). Notes inside a frame now keep 34 + 12 = 46 px from the frame top (`C4NotePlacement.C4_FRAME_TITLE_KEEP_OUT_PX`); the shared obstacle itself is unchanged.

| Baseline (master b59ccda5) | C1 | C2 | extra width |
|---|---|---|---|
| vault 02, 09, 23, 24, 25, 26, 58 (none has frame and notes) | 0 | 0 | unchanged |
| fixture `c4-x7/a-inside` | 0 | 3 | 509.5 px |
| fixture `c4-x7/b-outside` | 0 | 0 | 280.6 px |
| PAL 35 | 0 | 0 | 420.8 px |
| PAL 36 (9 notes) | 1 | 4 | 548.7 px |

- **Fixed: C2.** `C4NotePlacement` adds hard keep-out strips of 12 px on both sides of every system frame line (top strip down to the title ink), so no note lies on a frame line. A note whose anchors are all members of the frame (a node inside it) gets the frame interior as its home (first slot 46 px below the frame top, 12 px inside) and the hard clearance rule (12 px from nodes, edges, labels, other notes). A note anchored to the boundary itself, to an element outside, to a relationship or with mixed anchors has no home and stays outside as before. In such diagrams the other notes use the strict clearance rule too, so no edge runs through a note. New config fields `noteHomeClearance` and `noteHomeMaxCandidates` (defaults keep every other diagram unchanged; the shared cap of 600 stopped after 84 px of a wide frame).
- **Result.** PAL 36: C2 4 to 0, C1 1 to 1 (a13e-36 stays outside), no edge through a note. Fixture a: C2 3 to 0. Vault examples and fixture b are unchanged (they have no frame with member notes). Doc 36 and fixture a get wider than the baseline (PAL 36: +12 px extra width, fixture a: +71 px) because notes that straddled the frame line now keep 12 px clear of it; the width bound is enforced only for diagrams the wave leaves alone.
- **Not applied (measured, `xtest`).** `X7: needs frame growth (layout change)`: PAL 36 note a13e-36 has a free slot inside but none its anchor line can reach by the placer's routing, so C1 stays 1; removing the added width needs frame growth. An alternative without the strict rule put the remaining notes on edges (N1 = 5 on PAL 36), so it was not used.
- **Already fixed earlier (not touched).** E2: the C4 canvas keeps 24 px around the content (see the PAL wave E2 entry).
- **Tests.** Detector self-tests on synthetic SVGs, detector/placer constant equality, fixture a (a note at a member with room is inside, no note touches a frame line), fixture b (boundary, external and mixed anchors stay outside, note rectangles unchanged), per-diagram baseline gate, Doc 36 check when the PAL workspace exists (skipped on CI).

### PAL Welle X6: notes as obstacles for edge routing (measured, N1 fixed for requirement home strips)

- **Measured first.** New gate test `PalWelleX6NoteObstacleGateTest` with detector `NoteObstacleMetrics` (vault examples module) measures, on the rendered SVG (rectangles and polylines only, no glyph metrics), three violations per note: N1 a foreign edge runs through the note (the edge the note is anchored to and anchor lines are exempt), N2 the note overlaps a foreign node, composite, requirement group frame or swimlane without lying completely inside it, N3 the note box is smaller than its text needs (characters x 6.6 px + text inset + right padding; lines x 15 px + 16 px, at least 32 px). Inputs: every vault example, the PAL IBD, STM and ACT fixtures, and, when present locally, the PAL documents 10 to 15 (requirements) and 46, 55, 62 (read only, copied into a temp dir; skipped on CI). The values measured on master 30d65078 are the upper bounds per diagram.

| Baseline (33 diagrams with notes) | N1 | N2 | N3 |
|---|---|---|---|
| PAL 11 (a5-11) | 1 | 0 | 0 |
| PAL 13 (wichtig-13: 2, a12-13: 1) | 3 | 0 | 0 |
| PAL 10, 12, 14, 15 | 0 | 0 | 0 |
| all other diagrams (vault, PAL fixtures, PAL 46, 55, 62) | 0 | 0 | 0 |
| total | 4 | 0 | 0 |

- **Fixed: N1 in requirement home strips.** A note owned by one requirement group is placed in that group's note strip (`homePlan`). The strip choice only compared costs, so a note could sit on a drawn edge although another slot of the strip was free. `homePlan` now ranks the slots by the number of foreign drawn edges through the note first (new `ObstacleIndex.foreignEdgesHitting`, same 1 px shrink as the detector), then by the old cost. With equal counts nothing changes, so every diagram whose cheapest slot was already free is byte identical (verified for all baseline-zero diagrams). Measured after: Doc 11 N1 1 to 0, Doc 13 N1 3 to 1.
- **Not applied (measured).** Doc 13 note a12-13 (N1 = 1): it carries `placement = BELOW`, is placed by the hint path and not by the strip; this wave does not touch the hint path, the cause was not investigated further (`xtest` with the measured value). N2 and N3 measured 0 everywhere: no note overlaps a foreign node, composite, group frame or swimlane, and no note box is smaller than its text (the size comes from `NoteLayout.sizeOf`, which measures the same text). The planned changes to stage D and a stage E of `bestPlanWithClearance` were not built: no measured violation reaches stage D.
- **Already fixed earlier (not touched).** The dog-ear column (`DOG_EAR_SIZE`, `H_PAD_RIGHT_DOG_EAR`) and `MIN_H` of the note box: N3 measures 0.
- **Rest (later wave).** An explicit note position in the DSL (`note at`) was proposed (Kay) and is deferred.
- **Tests.** `PalWelleX6NoteObstacleGateTest` (baseline gate per diagram, byte identity via `KUML_NOTEOBST_BASELINE_HASHES`, detector self-test on a synthetic SVG, Doc 11 and Doc 13 checks when the PAL workspace exists, one `xtest`), `NotePlacerHomeEdgeTest` (regression guard for the strip choice and the edge counter).

### PAL Welle X5: note anchor lines (leaders) measured, shared anchor ends fanned out

- **Measured first.** New gate test `PalWelleX5LeaderGateTest` with detector `NoteLeaderMetrics` (vault examples module) measures, on the rendered SVG (rectangles and polylines only, no glyph metrics), five violations per note anchor line and the line length L: K1 foreign node or note crossed, K2 swimlane border crossed, K3 foreign edge label crossed or the label of the own connection touched (end point closer than 8 px), K4 foreign edge crossed, K5 two notes share an anchor end (closer than 4 px). Inputs: all vault examples, PAL fixtures 41, 42, 46, 47, the STM fixtures of waves X1 and J2 (Doc 51) and, locally, the PAL documents 46, 55 and 62. Baseline on master ef708be5: K1 = 0 and K3 = 0 everywhere, K4 = 20 (STM 50, 53, 54, 57, 58, 51), K2 = 2 (Doc 62: a5e-62, r23-62), K5 = 1 (Doc 41: a6-41 and m2-41 end in the same corner of `referenzbereich`).
- **Fixed: shared anchor end (K5).** `NotePlacer` remembers where the anchor lines of the notes placed so far end. Only when an end on a rectangle frame lies closer than 4 px to an earlier end, it moves 16 px along the frame (at least 8 px from a corner), the last bend follows so the line stays orthogonal, and the shortest variant that hits no node, note or label wins. No clash, no change: every other measured diagram is byte identical (SHA-256 checked against master). Doc 41: K5 1 -> 0, L +16 px (one offset).
- **Not applied (measured, nothing to fix or too risky).** Doc 46 K3: measured 0 (the anchor of a13-46 ends 20 px from the label of its connection), so the label clearance step was not built. Doc 62 K2 = 2 and the K4 counts of the STM diagrams (geometric minimum of the layouts, see `Doc51NoteAnchorCrossingsTest`): the cost vector for stage D (`improveByCrossings`) was not built; `xtest` red test with the measured values stays disabled. Doc 55 (A4-E, A9-E): geometric minimum, measured only.
- **Tests.** `PalWelleX5LeaderGateTest` (baseline gate, byte identity of unchanged diagrams, K5 = 0 for Doc 41, one `xtest`), `NotePlacerCoAnchorFanOutTest` (fan variants and the property that three notes on one node never share an end).

### PAL Welle X4: note placement ABOVE/BELOW (measured, W004 made strict, no layout change)

- **Measured first.** New gate test `PalWelleX4NoteHintGateTest` with detector `NoteHintClearance` (vault examples module) measures, on the rendered SVG (final layout, no glyph metrics), three values for notes with an ABOVE/BELOW hint: H1 share of honoured hints (the note lies on the wished side and overlaps the anchor box along the axis by at least 1 px; an anchor point must lie inside the note's range), H2 the width the hinted notes add (pixels, and diagram width divided by content width), H3 leader length of honoured notes (at most anchor to content edge + 12 + 24 px). Inputs: PAL IBD fixtures 41, 42, 46 (negative control, LEFT/RIGHT only) and 47, the activity fixture, all vault examples with such a hint (none today) and, when present locally, PAL documents 41, 42, 46, 47, 72, 74 (read only, skipped on CI). The measured values are the upper bounds of the gate.

| Baseline | ABOVE/BELOW hints | honoured (H1) | width added (H2) | width / content | long leaders (H3) |
|---|---|---|---|---|---|
| PAL 41 (a6-41, m2-41 miss) | 5 | 3 | 618.6 px | 1.664 | 3 |
| PAL 42 (a13e-42 misses) | 4 | 3 | 360.8 px | 1.457 | 3 |
| PAL 46 (negative control) | 0 | 0 | 0 px | 2.609 | 0 |
| PAL 47 (a13e-47 misses) | 1 | 0 | 634.2 px | 2.485 | 0 |

- **Already fixed earlier (not touched).** `SeqNotePlacer` honours ABOVE/BELOW by row clearance (`hintRowGap` 12 px, Nacharbeit 102); `NotePlacer.preferredPlan` filters its candidates with `onSide` (side only). Measured on Doc 74 with a BELOW hint added in memory: the note (61 px high) stands in the right margin column, 338 px right of its lifeline head; the gap between head and first message row is 64 px, the note plus the row gap needs 73 px. That is correct for sequence diagrams (the hint means "clear of the anchor row"), so the detector uses the row definition there.
- **`KUML-NOTE-W004` is strict (message only, every image byte identical).** The report now also fires when a note lies on the wished side but beside the anchor (no overlap along the axis): before, a13e-47 (BELOW, 600 px right of its anchor point) and a6-41 (ABOVE, left of its anchor) were silent. `placed` names the first side that also overlaps, else `NEAR`. `onSide` in the candidate search is unchanged on purpose. Result: the W004 count equals the number of not honoured hints in every measured diagram (41: 2, 42: 1, 46: 1, 47: 1), asserted by the gate.
- **ABOVE candidates stacked above the content: tried, rejected, reverted.** `withinWidthBudget` got three mirrored positions above the content for the hint ABOVE. Measured: 0 of the 3 missed ABOVE hints gained (H1 unchanged), Doc 41 only got 4 px narrower. The anchors lie inside the content and the leader would have to cross parts, so the candidate set is not the bottleneck. Not applied. BELOW is not loosened either: `plan.clean` and `edgeClearance` stay untouched.
- **Not built, disabled red tests with the measured values:** moving nodes (reserve note space in the ELK layer) so that all five missed hints (PAL 41, 42, 47: 3 notes widen the diagram by 618.6, 360.8 and 634.2 px) are honoured, and a sequence row reservation for BELOW. Restlisten-Haltepunkt: "Reserve note space in the ELK layer (moves nodes, needs its own wave with existing-diagram sign-off)".
- **Tests.** `PalWelleX4NoteHintGateTest` (two `xtest` red tests), `NotePlacementMissCollectorTest` (strict side, point anchor), `ErmNotePlacementHintTest` and `NoteUndrawnCliTest` adapted to the new W004 on purpose.

### PAL Welle X3: activity diagram remainders (o2 fixed, W012 extended, 10b, 11 and 19 not reproduced)

- **Measured first.** New gate test `PalWelleX3ActGeometryGateTest` with detector `ActGeometryClearance` (vault examples module) measures five invariants on the rendered SVG rectangles and polylines (no glyphs, no byte comparison) over the four ACT vault examples (07, 48, 49, 55), the three ACT fixtures, three include orders of a new combined fixture `sysml2-act-x3/62-67-kombiniert.kuml.kts` and, when present locally, PAL Docs 60 to 63 and 65 to 67 (copied into a temp dir, the workspace stays read only; skipped on CI). A1 = node gap below 8 px, A2 = flow runs 8 px or more through (or within 4 px of) a foreign node, A3 = object flow label farther than 16 px from its line or on a node, A4 = SVG size or PNG height off the viewBox ratio, A5 = free note closer than 12 px to node, flow, lane boundary or outside the canvas.

| Baseline (17 diagrams) | A1 | A2 | A3 | A4 | A5 |
|---|---|---|---|---|---|
| vault 48 (Signale, Regionen, Ausnahmen) | 0 | 1 | 0 | 0 | 0 |
| `sysml2-f2/act-all-2f` | 0 | 11 | 0 | 0 | 0 |
| combined 62/67 fixture (three include orders, each) | 0 | 1 | 0 | 0 | 0 |
| all others (vault 07, 49, 55, `act-lanes-16`, `sysml2-c2/act`, PAL 60 to 63, 65 to 67) | 0 | 0 | 0 | 0 | 0 |
| total | 0 | 15 | 0 | 0 | 0 |

- **o2 (fixed): an object flow through the action "Betroffene Tür sperren".** Reproduced on the combined fixture, identical in all three include orders (so it is not an order effect). Cause: `ActCorridorSeparation` pushed the later of two flows whose horizontal corridors lie closer than 12 px a fixed 12 px down; where the next layer's node starts right below, that put the corridor through the node. Fix: the pass now knows the node rectangles and the endpoints of every flow. A shift that would run the moved segment or its neighbours through a foreign node (5 px margin) is replaced by the shift to the other side of the segment it overlaps; if that is no better either, the segment stays. The fewest hits win, ties keep the old behaviour, so a flow without a node in its way moves exactly as before. The same cause explained 11 hits in `act-all-2f` and 1 in vault 48. Result: A2 = 15 to 0 in all 17 diagrams. Tests: `PalWelleX3ActCorridorTest` (new, geometry unit test), the gate (include-order invariance, A1 to A5 = 0).
- **Merge covers an action ("Merge überdeckt Fluchttüren benutzen"): not reproduced.** Doc 67 has no merge or decision at all (a chain of seven nodes) and the old combined version of Doc 62 does not exist. The synthesised fixture (decision, two branches, merge, objects flows, notes) gives A1 = 0 in all three include orders; the only defect found was o2 above. `ActMergeInputOrderTest` (merge input fan) stays as guard.
- **10c (fixed): `KUML-LAYOUT-W012` for more ignored options.** With swimlanes the columns and so the width are given by the lanes, so `maxWidth` and `aspectRatio` are ignored like `wrapColumns` (D2). Each of the three now gets one finding, in the fixed order wrapColumns, maxWidth, aspectRatio; the SVG is unchanged. Not reported: `direction` and `sameLayer` (honoured, `sameLayer` has `KUML-LAYOUT-W014`), `first` / `last` (pin layers, which the lane pass keeps) and `labelMaxWidth` (not a lane matter). No new code. None of the 17 inventory diagrams carries one of the options (guard in the gate), so no existing diagram gets a new finding. Tests: `PalWelleD2ActHintTest` (extended: once per option, order, three at once, negative cases for `direction`, `labelMaxWidth`, no option).
- **Note `placement` miss: already reported.** `NotePlacementMissCollector` records a miss per note (not a layout warning). Still open: one summary finding per diagram instead of one report per note.
- **Point 19 (object flow label): not reproduced.** A3 = 0 in all 17 diagrams (label never farther than 16 px, never on a node). `PalE2ActObjectFlowLabelTest` stays as guard. Note: the closeness bound there (at most 6 px) is stricter than A3.
- **Point 11 (PNG height): not reproduced.** A4 = 0: SVG `width` / `height` equal the viewBox and the PNG at 1200 px width has exactly the height the ratio demands, in all 17 diagrams.
- **10b (legend in the free lower right corner): not done.** All 17 diagrams have no free note at all (free notes = 0; the legend of Doc 62 is anchored to the final node, so `looseNotesBelow` does not apply to it). A candidate cannot be measured, and a change would move the notes of existing diagrams. Still open: a placement of free notes inside the lane frame, to be taken up once a diagram with a free note exists.
- **Still open:** one summary finding per diagram for missed note placements; free note placement (10b).
- **Tests.** `PalWelleX3ActGeometryGateTest`, `PalWelleX3ActCorridorTest`, `PalWelleD2ActHintTest`.

### PAL Welle X2: Sequence diagram fragment and duration fixes (12a fixed, 12b and 12f measured)

- **Measured first.** New gate test `SeqFrameGeometryGateTest` (vault examples module) measures four invariants on the rendered SVG rectangles and lines (no glyphs, no byte comparison) over the SEQ vault examples, the SEQ fixtures and, when present locally, PAL Docs 72, 75, 76, 77 and 78 (copied into a temp dir, the workspace stays read only; skipped on CI). Baseline over 10 diagrams: I-12a = 3, I-12b-1 = 2, I-12b-2 = 0, I-12f = 8.
- **12a (fixed).** Problem: the frame of a fragment ended 24 px right of the last covered lifeline box, so its right edge cut the label of a self message there (Doc 72 "Reaktionen" and "Ausgang", Doc 76 "Wartezeit Spuelzeit abwarten"). Fix: `fragmentRightPastSelfLabels` pushes a right edge that would cut or come closer than 4 px to such a label out past it (one indent more per nested level, so child frames stay inside their parent); next to a foreign lifeline the edge may come as close as 4 px instead of 12 px. Frames without an interfering label are unchanged: of the 10 measured diagrams only Docs 72 and 76 change, the rest stay byte-identical. I-12a = 3 to 0. Test: `Sysml2PalWelleX2SeqTest` (render test red before the fix, unit tests for the pass and its no-op cases) and the gate test.
- **12b (not reproduced for guards; one residual).** The case "label directly below the frame bottom edge, at least 4 px" is already fixed (Welle D2). I-12b-2 (guard rectangle against a lifeline axis or activation bar) = 0 in all diagrams, so no code was written. I-12b-1 = 2: the duration-constraint label of vault example 50 and `sysml2-c4/seq-nested` sits 2 px below the frame top edge. It belongs to the 12f label and is deferred with it.
- **12f (blocked: changes existing diagram 50, needs approval to update references).** Target geometry: dimension line 14 px right of the lifeline (or activation bar), label starting 8 px right of it. It was not applied because it redraws vault example 50, `sysml2-c4/seq-nested` and `sysml2-f2/seq-fragments-time`, contradicts the deliberate "12 px left" rule pinned by `Sysml2C3SeqSvgTest` and needs `seqSideTextNeeds` to reserve the room on the right. Red proof: the disabled test `12f: the duration dimension line stands 14 px right ...` in `Sysml2PalWelleX2SeqTest` fails on this tree with `expected:<116.0f> but was:<90.0f>` (line 12 px left of the axis).

### PAL Welle X1: STM and BDD edge labels keep 6 to 16 px from their own edge (Docs 31, 34, 50-58)

- **Measured first.** New detector `EdgeLabelClearance` on the rendered SVG: E1 = label rectangle closer than 6 px to its own line, E2 = further than 16 px, E3 = multiplicity text overlapping its arrowhead. Over 11 vault examples and 11 PAL fixtures (STM Docs 50 to 58, BDD Docs 31 and 34) the baseline was E1 = 104, E2 = 0, E3 = 4. E2 was never reproduced, so no code touches the upper bound.
- **STM transition labels.** The nearest offset is 3 px; a second plan with 6 px (`STM_COSTS_X1`) is made per diagram and kept only when the original plan has no unclean or unresolved label, the 6 px plan has none either, and it leaves strictly fewer labels outside 6 to 16 px. Crowded diagrams (Docs 50, 51, 53, 58 and parts of 55) keep their original plan byte for byte, as does the label plan used to place notes.
- **BDD edge labels.** Same gate with a 6 px nearest offset (`BDD_COSTS_X1`); Docs 31 and 34 go from E1 = 12 to 0.
- **Multiplicities.** A multiplicity at an end with an arrowhead slides away from the tip along the edge until its text box clears the arrowhead box by 2 px (Doc 31: E3 = 4 to 0). Ends without an arrowhead are unchanged.
- **Result.** E1 = 104 to 40, E2 = 0, E3 = 4 to 0. Still open: STM Docs 50, 51, 53, 58 and 55 (E1 = 13 + 9 + 3 + 13 + 1) and Doc 56 (1), where the 6 px plan would leave a label without a free spot.
- **Tests.** `PalWelleX1EdgeLabelClearanceInvariantTest`, `EdgeLabelGapGateTest`; new classpath fixtures `sysml2-stm-x1/` and `sysml2-bdd-x1/`.

### PAL Welle V: port labels keep 6 px clearance from foreign parts (Doc 41)

- **Problem.** In Doc 41 the two `stellsignal` port labels (FMCS 4.5 px, RLK 2.0 px) sat too close to foreign parts; Welle U had pinned them as known open.
- **Fix.** `LabelPlacer` gets a second placement pass that runs only for port labels violating the 6 px part clearance. It accepts a new position only if it has strictly fewer violations, so clean diagrams stay unchanged. The pass searches an extended raster (gaps and border distances up to 24 px), because the previous 12 px reach found no 6 px position for FMCS.
- **Tests.** `PortLabelPartClearanceTest` (new). Doc 41 C1 to C5 are all 0; the Welle U known-open entries are removed. The Welle S/U invariants follow the new 24 px reach.

### PAL Welle U: IBD label clearance measured, no layout change (one known open case in Doc 41)

- **Question.** Do connector, item flow and port labels of the PAL IBD fixtures keep enough room to parts, to other labels and to foreign connectors, and does the part spacing need a second pass for it?
- **Measurement.** New test detector `IbdLabelClearance` (test code only) on the final label plan of the production renderer (plan rectangles, no SVG glyphs, so font and platform independent). `PortLabelAudit.Snapshot` gained three additive fields (`labels`, `obstacles`, `lines`; defaults empty, recording only, placement and repair unchanged). Counters: C1 `KUML-IBD-W002`, C2 connector/flow label over a foreign part, C3 label over label, C4 label hit by a foreign connector, C5 label closer than 6.0 px to a foreign part (a part's owners and their ancestors are not foreign; overlaps above 0.5 px).

| Fixture | C1 | C2 | C3 | C4 | C5 |
|---|---|---|---|---|---|
| `pal-ibd/41-druckregelung-ibd` | 0 | 0 | 0 | 0 | 2 |
| `pal-ibd/42-erhitzer-ibd` | 0 | 0 | 0 | 0 | 0 |
| `pal-ibd/46-erhitzer-sicherheit-ibd` | 0 | 0 | 0 | 0 | 0 |
| `pal-ibd/47-erhitzer-stb-ibd` | 0 | 0 | 0 | 0 | 0 |
| `ibd-fixtures/IBD Box-in-Box 3 Ebenen` | 0 | 0 | 0 | 0 | 0 |

- **Result.** The Doc 41 finding of Welle S (`stellsignal` against `schleusenraum`, edge I8) stays at 0 collisions. `KUML-IBD-W002` remains the only IBD label warning; no new warning was added.
- **Known open (Doc 41, C5 = 2).** The port labels `stellsignal` of the FMCS (4.5 px below `schleusenraum`) and of the RLK (2.0 px below `vsr`) stand closer than 6 px to a foreign part. A part spacing pass cannot reach them: both labels sit beside their pin at the corner of a neighbouring part and the distance of the two parts along the label axis is already larger than the label, so moving parts apart does not change the label to part distance. No layout code was changed. The place for a fix is the port label clearance in `LabelPlacer` (2 px today). `PalWelleUIbdLabelClearanceInvariantTest` pins exactly these two entries; any other or additional close label fails it.
- **Tests.** `PalWelleUIbdLabelClearanceInvariantTest`: detector self test with synthetic plans (overlap, near, clean, label over label, foreign connector) and C1 to C5 on the five fixtures.

### PAL Welle T: IBD connector lanes (Doc 42 I13/I20) and `KUML-LAYOUT-W014` for `sameLayer`

- **Defect.** In Doc 42 (fixture `pal-ibd/42-erhitzer-ibd`) the connectors I13 (FMCS `stell` to erhitzer `stell`) and I20 (versorgung `leistung` to erhitzer `leistung`) ran over the corridor between the two rows of parts on one line: distance 0 px over about 32 px common length, both on their inner (horizontal) segment, not on an end stub. The IBD router sends every connector alone; only the STM path had a parallel lane spread.
- **Mechanism.** New `IbdLaneSpread` (called in `addIbdOwnerFrame` after the connectors are routed and before the canvas is sized, and at the end of `enrichIbdPortPositions` for diagrams without an owner frame) reuses `spreadParallelEdges` with three additions: `portAware` detection (`detectViolations(portAware = true)`: only two connectors that end at the *same port* are a bundle, the fan-out stem stays; two ports of one part are no exemption), `pinnedEndSegments` (an end segment never moves; an inner segment moves with its two bends and the stubs next to it get longer or shorter, never below `min(before, 12 px)`, inner neighbours never below 4 px, no direction change) and a guard per move (no new crossing, no more hits on port squares, an inner bend keeps `min(12 px, before)` from the frame; if the first push direction fails the other one is tried; violations are processed in a fixed order of the connector ids). Connectors through a gate of a nested frame never move but count as partners. A layout without a violation comes back as the same object; the existing STM and UML users pass the unchanged defaults.
- **Result on Doc 42 (measured on the SVG, `PalWelleTIbdLaneInvariantTest`):** I13/I20 distance 0 px, 31.9 px common length -> 24.5 px (I13 moves down 12.25 px, I20 up 12.25 px, end points unchanged); parallel violations 1 -> 0. The test also holds with part and port declaration order exchanged (the outcome may differ in bytes, the invariant is 0 violations) and is deterministic. Without the fix the same test shows the defect (switch `IbdLaneSpreadProbe.collecting(spread = false)`).
- **Inventory (`PalWelleTIbdInventoryTest`, all 9 IBD diagrams: vault examples, Box-in-Box, Welle-B fixtures, `pal-ibd/41, 42, 46, 47`, rendered with the fix off and on in one JVM):** only `pal-ibd/42-erhitzer-ibd` changes (1 -> 0 violations). All other diagrams are byte-identical and have identical port label rectangles; no new `KUML-IBD-W002`.
- **Not reachable, stated plainly:** if two connectors of different ports run side by side only as end stubs (both end segments), nothing moves: ports are fixed anchors (P-IBD-08). None of the nine measured diagrams has that case.
- **New finding `KUML-LAYOUT-W014` (`sameLayer` not honoured).** Whenever the members of a `sameLayer` group do not end up in one layer, the render reports the reason, checked in this order: an edge between two members, a `first()` / `last()` pin that moves one member alone, a directed path through other nodes, else the plain statement (`Remove sameLayer or remove/reverse the edge.`; for a pin: `Remove sameLayer or the pin.`). Until now an IBD (and every other kind that maps `sameLayer` to a layer index) said nothing, and state machines, UML state and block definition diagrams only logged a line; that line is now a debug message and the finding replaces it. The layout is never changed by the check. The finding is computed once per group and layout run on the finished layout (`SameLayerCheck`, shared band predicate `sharesLayerBand`); the connector is shown by its usage name (`I13`), other edges by id. Not checked: requirement and use case grids (own codes), activity swimlane columns, sequence diagrams. Groups that already get `KUML-LAYOUT-W001` are skipped. `kuml validate` does not run a layout and does not report it.
- **W014 inventory:** all vault examples, fixtures and Box-in-Box blocks: no W014 anywhere; a positive control (Doc 42 with `sameLayer(fmcs, erhitzer)`, connected by I13) reports exactly one.
- **Not done:** making `sameLayer` effective against an edge. The layered engine fixes the layers; forcing two connected parts into one layer would draw the connector backwards through parts, so the finding is the answer for now.

### PAL Welle S: IBD port labels keep clear of parts, edges and labels (Doc 41, 46, 47)

- **Defect.** The fixed ranking of a port label (four positions outside the part, four inside) treated the own part as free and counted a foreign part, an edge or a title only through the cost model, so with every position taken the cheapest error won. In Doc 41 the label `stellsignal` of the FMCS stood on the part `Schleusenraum`, and `einfrieren` sat on the anchor line of note `a5e-41`.
- **Mechanism.** New collision count `LabelPlacer.portViolations`, one per thing a label touches: a foreign part, pin, title or obstacle less than 2 px away (touching counts), another placed label (1 px), an edge or frame line less than 2 px away, and the border of the own part (outside labels end 2 px beyond the border line through the pin, inside labels 2 px before it, measured from the pin square, so it also holds on nested frames). Phase 1 is unchanged. Only when the ranked position has at least one collision, phase 2 searches a raster beside the pin (gap 4 / 8 / 12 px along the border times 2 / 6 / 10 / 14 px from it, 4 / 8 / 12 px straight out times three cross shifts, outside and inside), never further than 12 px (rectangle distance) from the pin. It picks by collisions, then outside before inside, then the `labelAt` side, then the cost model, then list order, and replaces the ranked position only for strictly fewer collisions. If the work budget does not cover the whole raster the ranked position stays. Switched on by `LabelCostModel.portRepair` (off by default; only the IBD planner sets it, so activity pins and every other diagram type are untouched).
- **New finding `KUML-IBD-W002` (port label without a free position).** A label with collisions left after the search is reported with the port id, the remaining count and what it touches (`kind id`, never label text); the SVG is unchanged. `PlacedLabel` carries `violations` and `blockers`. New read-only `PortLabelAudit` (test aid) records the finished plan.
- **Result on Doc 41 / 46 / 47 (plan rectangles, production pipeline, fixtures `pal-ibd/`):** Doc 41 port label collisions 2 -> 0 (both labels moved, within 12 px of their pins); Doc 46 and Doc 47 had no port label collision by this measure before and after. No `KUML-IBD-W002` anywhere.
- **Inventory (140 SVGs before and after, plus the plan-based `PalWelleSIbdInventoryTest` over all eight IBD diagrams):** besides Doc 41 the repair also moves one port label in each of the two Welle-B fixtures `sysml2-welle-b/ibd` (label touched the part title) and `sysml2-welle-b/ports` (label lay across the connector `c1`). Both are real collisions fixed on purpose, so the invariant is now: a diagram may change only where a label collided before. Measured by the test (collisions before -> after, distance to the pin): Doc 41 2 -> 0 (max 8.9 px), `sysml2-welle-b/ibd` 1 -> 0 (4.0 px), `sysml2-welle-b/ports` 1 -> 0 (8.9 px); all other IBD diagrams unchanged, no label gets worse, every moved label stays within 12 px of its pin.
- **Per-thread switch, budget hint.** The audit scope and the repair switch of `PortLabelAudit` are per thread (`ThreadLocal` on the JVM, like `NotePlacementMissCollector`), so a test scope never changes a render on another thread and production renders always repair. `KUML-IBD-W002` names a skipped repair search ("work budget exhausted") when the budget did not cover the raster.
- **Not done:** no layout exclusion zone (a label that has no position within 12 px stays reported, not forced), drawing order unchanged, edge labels are not repaired (they are only counted in the audit).

### PAL Welle R: lateral slide closes the last two W013 labels (Doc 51)

- **Doc 51 renders without `KUML-LAYOUT-W013`.** T12 (`Tür Korridor offen -> Wartezeit`) and T17 (`Tür Mixing offen -> Beide Türen offen`) sat in corridors of 55.6 px between parallel lines or beside a composite frame, narrower than the narrowest label variant. A route whose label still finds no position now has a long straight segment moved sideways (new `StmLateralSlide`, tried after the jog slide of Welle O, inside `stmJogSlideLayout`): step 8 px, at most 32 px, the anchor slides along the node side and keeps 12 px from the corners and 16 px from the other anchors of that node.
- **Which routes qualify.** A straight route (both ends move together) or a long / jog / long route (one long segment moves with its end point, the longer one first, the target segment on a tie; the jog keeps its side, stays at most 32 px and may shrink to nothing, which makes the route straight). Every other shape has no candidate. Gate: no additional crossing with routes or frames, no additional close parallel run, moved segments keep 16 px from foreign parallels (strict), 12 px from composite frame sides and from foreign nodes, end points of other routes (note anchors) stay on the route. The label plan decides as before (label clean, unresolved set shrinks, no other label gets worse); the budget (16 edges, 3 passes) is shared with the jog slide. Diagrams without an unresolved label are returned as the same instance.
- **Result on Doc 51 (measured on the production SVG path, fixture `sysml2-stm-j2/51-rueckluftklappe-stm`):** W013 2 -> 0; T12 target segment 408.97 -> 424.97 (+16, jog 4.17 -> 20.17), T17 ruled line 822.20 -> 806.20 (-16). The 8 px steps fail for both (83.97 and 63 px of room against 88.8 and 67.2 needed). `Doc51StmLabelInvariantsTest` no longer has a known-open set; it gains I4 (label 2 px clear of every state rectangle), I5 (2 px clear of every note rectangle) and a W013 count of 0 (the PNG path reports only the W013 of T17 and is not used for measuring).
- **Inventory (94 SVGs: all vault example blocks and every `sysml2-stm-*` fixture, hashes before and after):** only `sysml2-stm-j2/51-rueckluftklappe-stm` changed. Doc 55 and every clean diagram are byte-identical. One Welle O layout test (`StmJogSlideLayoutTest` case c) had to change: a foreign edge that blocks both jog positions no longer leaves the route untouched, because the lateral slide now frees that label by moving the target segment 8 px (jog 13.26 -> 5.26 px); the test now asserts that the jog stays where it was and that exactly this lateral move happens.
- **Open points, stated plainly:** (1) Kare's objection stays open: a five-line floor variant for T17 (`T17:` / `ANNAHME:` / `Tür` / `Korridor` / `geöffnet`) would leave the word `Tür` as an orphan line; it was not built, the lateral slide makes it unnecessary here. (2) The slide is a repair pass for the route, not label-aware spreading in the layout; a label taller than the whole channel still needs room reserved by the layout. (3) The note `a4e-51` stays where it is.

### PAL Welle P: STM edges keep 12 px clear of composite frames (Doc 51, F1)

- **New detector `detectFrameViolations` (`FrameClearance.kt`, public view `StmFrameClearance`).** F1: a route segment that runs parallel to a side of a composite frame, over at least 8 px, closer than 12 px (inside or outside; the first and last 12 px of a route are exempt). F2: a horizontal or diagonal stretch of a route inside the header band (a vertical piercing is fine). `detectViolations` and its count are unchanged; F3 is the existing parallel-edge count.
- **Standoff pass `StmFrameStandoff` (STM and UML state, runs inside the clearance gate, only for layouts that already had a wave-J violation).** Interior segments of orthogonal routes that hug a frame side move to lanes 16, 32 and 48 px outside that side (lane order chosen by trying all permutations of up to 5 segments, fewest crossings first); the bends move with the segment, end points stay. A side is changed only when it adds no crossing and no edge/node violation and stays on the canvas; the whole pass is kept only when no component of (clearance count, F1, F2) rises and one falls. A layout without an F1 violation is returned as the same instance.
- **Doc 51 (measured on the production layout, real fixture `sysml2-stm-j2/51-rueckluftklappe-stm`):** F1 3 -> 0 (T10, T11 and T15 ran 8 px above the frame and 10 px beside it), F2 0 -> 0, F3 0 -> 0, F5 (note anchors crossing transitions, measured on the SVG) 3 -> 3.
- **Inventory (129 SVGs: all vault example blocks, sysml2-stm-* fixtures and example scripts, rendered with the CLI before and after, hashes compared):** only `sysml2-stm-j2/51-rueckluftklappe-stm` (the target) changed; Doc 55 and everything else is byte-identical. `sysml2-stm-d2a/density` has the same defect (three transitions 8 px above a composite frame) but is deliberately left alone: it has no wave-J violation, and moving its edges makes the label `in1` touch its own line (`Sysml2StmLabelInvariantTest`), so the pass does not run on layouts the gate did not fire for.
- **Not reached / not done, stated plainly:** F2 and F3 were already 0 on master for Doc 51 (the design spec expected header runs; the layout shows the horizontals 8 px *above* the frame, which F1 catches). F5 stays at 3: the note placer was not changed, the three crossings of note anchors (A4-E, A9-E) with transition lines remain. F4 (labels over a foreign frame line) was not changed; the existing J2 invariant (labels never straddle a frame) holds. Edge segments that touch their own source or target (end segments) are not moved.

### PAL Welle O: STM jog slide, name-alone label variant (Doc 55)

- **Doc 55 is clean.** T55 and T56 now get a free label position and the render no longer reports `KUML-LAYOUT-W013` for them. The cause was not (only) the edge routing: with `labelMaxWidth = 130` the narrowest regular wrap variant is already clamped at the longest word, so its wrap width was below the floor width and the name-alone variant of Welle N (`T55:` on its own line, 70.8 x 90 px) was never offered. `StmLabelWrap.variantWraps` now also offers it in that case (`floorVariantWidth` itself is unchanged); the planner still requires a strictly narrower box and a height that fits the longest segment, so diagrams where the name-alone wrap gains nothing keep their variants.
- **Jog slide for labels that still find no position (new `StmJogSlide`).** A route of the shape long / jog / long (two waypoints, jog of at most 32 px) whose label is unresolved gets its jog moved inside the channel, to 12 px before the target or, second, 12 px behind the source, so the own straight segment grows (Doc 55 T55: 90 px to 123 px). Source and target never move, no second layout run is needed, and the slid route is the one the label plan, the note placement, W013 and the drawing all see. A position is taken only when the geometry gate passes (crossings, parallel distance of at least 16 px for the new jog, edge-to-node distance and end points of other routes on the old route do not get worse), the route transform lands exactly on the candidate without touching any other route, the label becomes clean, and no other label gets worse. At most 16 edges and 3 passes per render. Diagrams without an unresolved label are returned unchanged. In Doc 55 the first change already resolves both labels, so the slide does not take effect there; it is covered by its own unit and renderer tests.
- **Inventory:** all 136 vault examples, fixtures and example blocks were rendered before and after; only Doc 55 changed (the only baseline W013 diagrams are Doc 51 and Doc 55). Doc 51 is unchanged: T12 and T17 stay reported (their corridor lies between a composite frame and a parallel line, not at a short jog).
- **Doc 55 note anchors (consequence, deliberate):** the narrow T55 label (70.8 x 90 px) fills the corridor beside the lower segment of T55, so the A4-E anchor can no longer keep 20 px from the label and the node; its note now sits on the left (L-shaped anchor, end 8 px or more from the label) and A4 moves with it. `Doc55NoteAnchorInvariantsTest` was adapted with this justification (T1 8 px for that one anchor, L-shaped anchors are parsed, T4 measures all segments, other anchor positions updated); T2, T3, T4 are unchanged. Known limitation: the L-shaped anchor is not forced by the relaxed rules; it crosses its own target transition once and runs about 64 px at 6.4 px beside it, because the placer does not yet end an anchor at its first contact with its own edge (pinned by a "known limitation" test, to be fixed in a later wave). So "only Doc 55 changed" holds, but the Welle K positions in Doc 55 did move.
- Known limit: a label taller than the whole channel still needs room reserved by the layout (ELK edge labels / label dummy nodes), which is the next step if it comes up.

### PAL Welle N: narrowest STM label variant, W013 once per label

- STM transition labels get a narrowest fallback wrap, tried last: its width comes from the longest word (the transition name counts as a word, `/ effect` as one unit). Only in this variant the name (`T55:`) may stand alone on the first line; a word is never split. Labels that were already placed keep their position and wrap.
- `KUML-LAYOUT-W013` is reported once per label and render (it was logged up to four times because the plan runs several times: normal, narrower retry, note preplan).

### PAL Welle K: note anchor lines on transitions (STM)

- **Attach point keeps clear of transition labels.** The point where a note's anchor line meets a transition now keeps at least 20 px from every transition label rectangle (as drawn) and 12 px from nodes and from the ends of the transition (new `NotePlacementConfig.anchorLabelClearance` / `StrictNotePolicy.anchorLabelClearance`, on for state machines only; `0` keeps the previous choice, so every other diagram type is bit-identical). A point that already satisfies the rule never moves; otherwise the nearest admissible point along the transition is taken (candidates every 3 px, capped at 200), and when none exists the previous point is kept (debug log). On the real doc 55 the anchor of the note on `Verzögerung Freigabe ausstehend -> Eingefroren PAL` no longer runs as an underline of the transition label (label distance 15.8 px -> 21 px); the other anchor lines and all note positions are unchanged.
- **Not done:** the attach point is chosen before the note position is known, so crossings of foreign edges are not minimised (doc 55 has two crossings, which is the topological minimum there), and the point is checked against the preliminary label plan, not re-checked after the final transition label placement.

### PAL Welle J: edge clearance for STM (J1, partial)

- **Shared clearance detector.** `EdgeClearance.kt` gains `edgeNodeGap`, `trimEnds`, `parallelOverlap`, `detectViolations` and `needsRelayout`: parallel segments of different edges closer than 16 px (common run of at least 8 px, no node between them), and edges closer than 12 px to a foreign node, to the inside of a composite frame or to its header band. The first and last 12 px of a route belong to its own attachment and are exempt. Edges that leave or enter the same node on one line, and pairs at a pseudo node too small for two lanes, are not reported. Hostile-input caps (512 routes, 64 points per route) apply. Public view for tools: `StmClearance.violationCount` / `describe`.
- **Gated second run (STM and UML state only).** `LayoutSpecRunner` lays a state machine out once more, only when the first result has a violation, with roomier edge spacing and at least 24 px composite padding on the sides and the bottom. The result is taken only when it has fewer violations. A clean layout is never touched (the result stays identical). `LayoutSpecRunner.layout(clearanceGate = false)` switches the gate off for comparison tests.
- **Lane spread.** `spreadParallelEdges` moves the close parallel segments of a violating pair apart (target 24 px, minimum 16 px), symmetrically; an end segment slides along the side of its node and stays inside it. A move is kept only when the number of violations of the whole layout goes down.
- **Label wrap.** A transition name such as `T19:` sticks to the first word of the following part and never stands alone on a line; the wrap width of a part is widened (up to the default 220 px) so every line inside a part holds at least three words.
- **Effect on existing diagrams.** Inventory over all 14 STM vault examples and fixtures: two diagrams had a violation and are changed by the gate (`53 SysML 2 STM - Notiz an einer Transition`, `sysml2-stm-a1/choice-junction`, parallel edges at a 24 px / 28 px pseudo node); the other twelve are unchanged. `44 ... History und Junction` still has two edges 4 px apart at a 12 px junction; that cannot be separated at the node and is not reported.
- **Transition label repair (J2).** The labels of a state machine are still placed greedily; afterwards `StmLabelRepair` takes exactly the labels that ended up on another label or a foreign line (and the label they collide with) and puts them back with hard exclusions (new `LabelCostModel.hardExclusions`, on for `STM_COSTS` only, so every other diagram type is bit-identical). Candidates in a fixed order: the middle of the line, then the fractions 0.35 / 0.65 / 0.25 / 0.75 and every 8 px up to 0.45 of the length either side; at each position offsets 3 / 6 / 10 / 14 px, right of the direction of travel before the left, beside a horizontal segment before a vertical one; at most 400 candidates and the existing work budget. A candidate that touches a node, an arrow head, a composite title, another label (2 px), a foreign line (4 px) or the own line, lies further than 14 px from the own line or sits at least as close to a foreign edge as to the own one is never taken. Labels that were already clean never move; labels that were clean but collided take their old position back when it is free; the others go most-constrained first, with one rip-up round that may displace up to two labels repaired in the same pass (rolled back when they find no place). A label without a free position keeps its best compromise and is reported as the new `KUML-LAYOUT-W013` (log warning; `Sysml2LabelPlanResult.unresolved`). On the real doc 51 the collision of T16 and T19 is gone.
- **Still open (J2):** in doc 51 the labels of T12 and T17 have no free position (the corridor between the neighbouring lines or the composite frame is narrower than the narrowest wrap), T12 still straddles the composite frame; closing them needs label-aware route spreading. W013 reaches the CLI only as a log warning on stderr, not as a layout finding (the plan runs inside the SVG renderer).
- **Not done in this wave:** the `LaneSpread` extraction from `BddHubFan`, an edge-to-node spacing above the engine default (the hint is not available per run), and a per-composite second run (the second run changes the spacing of the whole diagram). The original model of the PAL document 51 is not part of the repository; `Doc51Fixture` is a reconstruction from its description and does not reproduce the reported overlap, so the document itself is not verified.

### PAL Welle I: edge routing for STM and ACT (partial)

- **STM header band in every flow direction (point 3).** `avoidCompositeHeaderBand` no longer returns early for non-vertical flow; additionally a horizontal run that enters a composite through its side at the height of the header band is lifted to band bottom + 12 px with a jog outside the frame (`clampHorizontalEntryBelowBand`). Invariant test parametrised over line height, action rows, direction and entry side.
- **ACT merge input order (point 4).** The inputs of a merge take the slot order with the fewest route crossings (all permutations up to four inputs, otherwise an approach-coordinate heuristic); adopted only if the crossing count strictly drops. A merge where the obstacle detour itself causes a crossing keeps one crossing (test fixture documents 3 -> 1).
- **Initial transition label (point 2, label part).** The label of a transition that leaves a small pseudo-state keeps 16 px from the arrowhead and may stand beside the initial circle.
- **Not done in this wave:** parallel-edge lane separation and label clearance for doc 51 (point 1), note anchor line routing (point 2 anchor part) and anchor lines across foreign swimlanes (point 5).
- Shared helpers `EdgeClearance.kt` (`countCrossings`, `parallelGap`, clearance constants).

### PAL Welle H: prefix/kind check (KUML-NOTE-W006)

- **New warning `KUML-NOTE-W006` (point 22, opt-in).** A note whose text starts with a configured prefix word but whose `NoteKind` differs from the one the table expects is reported (`Notiz <id>: Präfix '<key>' erwartet Art <KIND>, die Notiz hat Art <KIND>`). The message names the table key, never the note text. This replaces the "point 22 is undefined" remark of Welle F.
- **Configuration.** New marker section `[note-prefixes]` in `.kuml-workspace.toml` (`PREFIX = "KIND"`, kind names case-insensitive, unknown names ignored, last duplicate wins). The section name has no dot because the marker parser only accepts `[A-Za-z0-9_-]+` section names; keys may now contain Unicode letters (`ÄNDERUNG`). No marker section, no check: output without a table is unchanged.
- **Matching.** Exact, case-insensitive comparison of the first word of the text (terminated by `:` or whitespace) with the table, so `ANNAHMEN` and `ANNAHME-3:` do not match `ANNAHME`. Bounded: only the first 64 characters are inspected, at most 64 table entries, keys up to 40 characters; no regular expression touches note text.
- **Where.** Workspace mode only: `kuml workspace validate --evaluate`, `kuml workspace render`, and the desktop MCP tools `kuml_desktop_workspace_validate` (`evaluate=true`) and `kuml_desktop_workspace_render_all`. Single-file `render`/`validate`, the editor preview and the PDF export have no marker and do not check (later wave). SysML 2, BPMN, ERM and UML notes are checked; C4 and Service Blueprint notes carry no kind and are skipped. It is a warning, never an error, and `--strict` does not promote it.
- **API.** `NotePrefixKinds` (core-model), `WorkspaceMarker.notePrefixKinds` (additive, last parameter with default), `WorkspaceScanner.readMarker`, `NoteChecks.of(extracted, prefixKinds = EMPTY)`; `RenderPipeline.run`, `WorkspaceRenderer.render` and `WorkspaceBlockEvaluator` take an optional `prefixKinds`.
- **Tests.** `NotePrefixKindsTest`, `WorkspaceMarkerParserTest`, `NoteChecksPrefixKindTest`, `WorkspaceCommandTest` (exit code unchanged, `--strict` not promoting), `DesktopMcpWorkspaceWelleFTest` (real ports).
- **Snippet for the PAL marker** (to be added by hand to the PAL `.kuml-workspace.toml`; adjust the kinds to the table in `index.md`):

  ```toml
  [note-prefixes]
  ANNAHME = "ASSUMPTION"
  OFFEN = "QUESTION"
  WIDERSPRUCH = "WARNING"
  MODELLHILFE = "INFO"
  QUELLE = "INFO"
  WICHTIG = "IMPORTANT"
  SICHERHEIT = "WARNING"
  RISIKO = "RISK"
  ENTSCHEIDUNG = "DECISION"
  LEGENDE = "INFO"
  ```

### PAL Welle F: note statistics for workspace validate/render_all, MCP regression guards

- **Declared-note statistics (21c).** `kuml_desktop_workspace_render_all` always, and `kuml_desktop_workspace_validate` with `evaluate=true`, now return an additive `noteStats {declared, blocks, scope, byKind}`: the notes DECLARED in the first diagram of each kuml block, by `NoteKind` (zero kinds omitted). Not a count of drawn notes; C4 and Service Blueprint notes have no kind and count as `NOTE`. Backed by `NoteChecks.statsOf`, `NoteChecks.NoteStats`, `WorkspaceBlockEvaluator.evaluateDocumentsWithStats` and `WorkspaceRenderer.RenderReport.noteStats` (default empty, so existing ports/mocks compile unchanged).
- **Regression guards without a fix (20, 21a, 21b).** `DesktopMcpWorkspaceWelleFTest` runs the real default ports: `set_document` with `baseRevision` already works for `index.md`, `articles/` and `glossary/` documents (REVISION_CONFLICT on a stale revision); `render_all` already reports `KUML-NOTE-W001` through the real render pipeline; `validate` without `evaluate` already carries its explanatory `note`. Tool descriptions of `set_document`, `validate` and `render_all` were extended accordingly.
- Not changed: layout-dependent note hints (`KUML-NOTE-W004` placement) are still reported by `render_all` only, not by `validate evaluate=true`; the "comment convention" check (point 22) was undefined at that time and is implemented in Welle H as `KUML-NOTE-W006`.

### PAL Welle E2: C4 type label, C4 canvas margin, regression guards for ACT/PAR/wrapColumns

- **`typeLabel` (16a).** New DSL property `typeLabel` on `person { }` and `softwareSystem { }` (metamodel fields `C4Person.typeLabel`, `C4SoftwareSystem.typeLabel`, default `null`, additive). A non-blank value replaces the bracketed type tag (`typeLabel = "Dokument"` renders `[Dokument]`, no `External` prefix), is trimmed and capped at 80 characters (`C4_TYPE_LABEL_MAX_LENGTH`). Persons draw the tag line when the label is set (as external persons did before); the size provider mirrors it. `C4DslPrinter` prints the property. The derived tag was already correct (`[External Software System]` for `external = true`); internal persons still draw no tag without a label.
- **C4 canvas margin (16b, outer margin only).** `KumlSvgRenderer.toSvg(C4Diagram)` now fits the canvas to the tight content box (nodes, notes, groups, edges, planned labels) and uses a canvas padding of 24 px, so viewBox minus content box is 48 px per axis (was 16 px per side plus uneven layout offsets, e.g. 43 px vertical in PAL document 35). Visible effect: every C4 SVG is slightly larger and evenly framed.
- **Regression guards without a fix.** `PalE2WrapColumnsRightTest` (wrapColumns = 2 with `direction = Right` holds: at most two nodes per column), `PalE2ActObjectFlowLabelTest` (object flow labels sit within 6 px of their own line), `PalE2ParBindingLabelGapTest` (PAL document 80: no two edge labels closer than 8 px). The reported defects could not be reproduced on master.
- **Not fixed.** 16b notes inside the boundary frame (the frame is not grown for notes; a post-layout "home" search covered the frame title and found no room for most notes, so it was dropped), 17a (derived enum attribute-type edge), 17b (multiplicity `1`, needs a decision and probably a metamodel flag), 17c (edgeless classes first-fit), 19b (fork inflows), PAR constraint anchors along the outer edge, W005 for one PAR binding label without a free spot. 19a is no renderer defect: use `blueprintDiagram(name, labels = BlueprintLabels.GERMAN)`.

### PAL Welle B: IBD owner tab, port label hint `labelAt`, connector label bends

- **Owner tab (point 6).** The tab `ibd [part] <owner>` was cut at 40 characters with an ellipsis (document 46: `ibd [part] Teilsystem E-Erhitzer-Strömu…`). `Sysml2LayoutBridge.ibdTabTitle` is now the full text; new `ibdTabLines` / `ibdTabHeight` wrap it onto at most two lines when the tab would exceed 360 px (line 1 = `ibd [part]` plus whole words, split at spaces only, never at `-`; a single over-long word stays unbroken and the frame grows). Layout, frame SVG, note obstacle and owner-port start use the same height. Tests: `Sysml2IbdTabTitleTest`. Document 42 (`Innenstruktur E-Erhitzer-Regelung`, tab `ibd [part] E-Erhitzer-Regelung`, 30 characters) was never cut; the ellipsis occurred for names above 40 characters (documents 46, 47 before the fix).
- **`labelAt` (point 5 e).** New DSL parameter `port(..., labelAt = PortLabelAt.Auto | Before | After)` (enum `dev.kuml.sysml2.PortLabelAt`, no inside value): `Before` = above the connector (east/west ports) or left of the square (north/south), `After` = below / right. `PortUsage.labelAt` (default `Auto`, optional, no schema version change), printed by `Sysml2DslPrinter`, carried through `PortLabelSpec.preferredTangent` into `LabelPlacer` (a candidate on the other side costs `LabelCostModel.hintMiss`). A hint the planner cannot honour falls back to the free side and is reported as `KUML-IBD-W001` with the script line of the `port(` call (new code family). Tests: `PortLabelAtHintTest`, `PortLabelAtCliTest`, `Sysml2DslPrinterTest`.
- **Connector labels at bends (point 7).** `LabelCostModel.knickClearance` (IBD only, 6 px): the connector label block (item flow with direction sign above, connection name below) is penalised within 6 px of a bend of its line. Test: `EdgeLabelKnickClearanceTest`.
- **Not fixed.** Point 5 (c): the gap between parts does not grow with the port label extent; a port label can still touch a neighbouring part box in dense layouts (document 41, `stellsignal : 0-10 V` at the FMCS bottom port touches the Schleusenraum box by about 4 px). Point 7: parallel segments of different edges closer than 8 px (I13/I20 in document 42), and the `sameLayer` conflict warning. Port declaration order already feeds `LayoutPort.order` (`ibdPortDeclarationOrder`); not changed.

### PAL Welle A: note findings print the script line (`kuml render`)

- **Why.** `kuml render` printed `(line N)` for `KUML-NOTE-W002` and `KUML-NOTE-W004`, but not for the structural note findings (`KUML-NOTE-W001`, unknown anchor, and the other findings of `NoteChecks.of`), although the finding carried the line. The PAL documents have several multi-line `comment(...)` calls, so the line is the quickest way to the note.
- **Changed.** `RenderPipeline` prints the line for all note findings, with the same text as before otherwise (the message still names note ids only, never the note text).
- **Tests.** `NoteUndrawnCliTest`: captured stderr contains `(line 9)` for W001 and `(line 8)` for W002; a missed `BELOW` hint on the PAL document 46 IBD (resource `notes/hint-miss.kuml.kts`) is reported as W004 with the line of the `comment(` call.
- **Checked, already fixed on master (regression covered by existing tests):** owner-frame and nested-part anchors are drawn or reported (`Sysml2NoteAnchorsRenderTest`, `NoteUndrawnCliTest`), dog-ear and minimum height of all note kinds (`NoteGeometryN45Test`), anchor of an edge note not on the edge label (document 46, I16 E).
- **Not fixed.** `BELOW`/`ABOVE` of a note at an IBD edge when the free gap is smaller than the note (document 46: 75 px between edge and part, the note needs 78 px with clearance); sequence diagrams with six lifelines stay about 4:1 wide (the notes are not the cause, the lifelines are); an anchor line across a foreign swimlane in activity diagrams when the only clean position lies outside the lanes (document 62, `a5e-62`); edge routing around placed notes (REQ `satisfy`/`contains`).

### Nacharbeit 133: hinted notes avoid the drawn label (SysML 2 REQ, PKG, STM)

- **Why.** Requirement, package and state machine diagrams draw their edge labels with their own placers (on-line placer for REQ and PKG, wrapped label blocks for STM), while the note placer avoided only an estimate at the polyline midpoint (see Nacharbeit 124 and 131). A note could therefore sit on the label that was actually drawn.
- **Changed.** `Sysml2EdgeRenderer.planLabelsOnLine` is split out of `emitLabelsOnLine` (same wrapping, sizes and placer, shared through private helpers, so plan and drawing cannot diverge). `KumlSvgRenderer.onLineLabelPlan` (REQ, PKG) and `stmLabelPlan` (STM) plan the labels on the layout without notes and pass the rectangles, in layout coordinates, as `placedLabels` to `placeSysml2Notes`; the STM plan runs with the real padding (the plan has an absolute top frame) and subtracts it again, REQ excludes the suppressed satisfy siblings, and `stmRouteTransform` is created once and shared. Both plans return an empty map when the model has no notes, so note-free diagrams do not touch the new code. Design choice: the pre-plan runs without the notes, so the final label may still move, because the notes and their anchor lines are obstacles of the final run (the circularity of Nacharbeit 124 e); the note avoids the rectangle the renderer would draw without notes. Byte-identity: all 931 files of the vault examples run (SVG, TeX and index) are identical before and after; no vault example changed.
- **Tests.** New `Sysml2NotesLabelPlanTest` (kuml-io-svg, real ELK layout, fixed note measure): REQ (label at the source end differs from the polyline midpoint, notes do not overlap the planned rectangle), PKG, STM (wrapped label block, notes avoid it), empty plans for a model without edges and without notes, and `planLabelsOnLine` returns the rectangles `emitLabelsOnLine` writes as `data-label-rect`. Regression: `Sysml2NotesSvgTest`, `Sysml2StmNotesBesideAnchorTest`, `Sysml2ActNotesClearanceTest`, `Sysml2StructuralNotesClearanceTest`. `./gradlew clean check` plus the vault examples tests: green.
- **Not fixed.** Activity diagrams keep the estimate: their labels come from `Sysml2DiagramLabelPlan.planActLabels` after the note placement and the canvas widening, from pin-anchored and clipped final routes, shifted bounds, pin, title and lane rectangles; a pre-plan would build the whole activity draw pipeline twice. The final label may still move (see Changed). The LaTeX backend has its own `placeSysml2Notes` call and is unchanged. Label sizes keep the 6.2 px per character estimate the renderer itself uses. REQ, PKG and STM draw no end labels.
- **Not verified.** Windows; whether the STM left-overhang shift and canvas growth behave in every edge case beyond the tests; a GitHub CI run (nothing is pushed).

### Nacharbeit 132: self-loops on top and bottom

- **Why.** Since Nacharbeit 129 a self-loop moves from the right to the left side when another edge occupies the right-hand band. If both vertical sides were busy, or the left side had no room (`left - 32 < 0`), the loop fell back to the right and crossed the foreign edge there.
- **Changed.** `SelfLoopSide` has two new values, `TOP` and `BOTTOM` (order of preference: right, left, top, bottom). `SelfLoopRouter.chooseSide` tries right, then left (only if `left - 32 >= 0`), then top (only if `top - 32 >= 0` and the 32 px strip above the node, the node's width wide and inset 1 px, is free), then bottom (the canvas grows, so no room check); if all four are busy it stays on the right (and crosses). A loop above or below has its legs at 30 % and 70 % of the node width, the source leg on the left, and reaches 32 px beyond the border, corner radius 6 as before; the right and left routes are byte-identical to before. The one intended behaviour change: "right busy and no room on the left" used to fall back to the right, it now goes above or below. `SelfLoopRouter.verticalInterior` returns the pocket between the legs. SVG: `widenCanvasForSelfLoops` (ERM Martin, Bachman, IDEF1X) grows the canvas downward for a loop below and shifts everything down once when a loop above or its labels would leave the coordinate space (`shiftLayout` now shifts y as well); class and object diagrams got the same step (`umlWidenForVerticalSelfLoops`, only active when a vertical loop exists). The label planners treat the pocket as an obstacle, and in the UML plan the multiplicity and role labels of a vertical loop are kept outside the legs (source left, target right, stacked further along the leg if needed; new optional `LabelRequest.outsideX`, `null` for every other label). LaTeX: `ErmLatexRenderer.appendSelfLoopLabels` and `ErmLatexLabelPlan.selfLoopLabelRects` place the name centred beyond the outer line (`anchor=south` above, `anchor=north` below) and the roles beside the legs (`south east`/`south west`, `north east`/`north west`), with matching plan rectangles. Handbook `erm-dsl.adoc` and `uml-dsl.adoc` updated. Byte-identity: all 931 output files of the vault examples (SVG, TeX and the other renderings of `kuml-vault-examples-tests`) are identical before and after (`diff -r`).
- **Tests.** `SelfLoopSideTest` (all four sides, order of preference, `top - 32 < 0` skipped, exact TOP and BOTTOM geometry, one-pixel inset, determinism, finite coordinates; the two tests that encoded the old fallback were changed to the new result), `ErmSelfLoopSideSvgTest` and `UmlSelfLoopSideSvgTest` (loop above and below, roles outside the legs, nothing at a negative y, viewBox grows), `ErmLatexSelfReferenceTest` (Martin, Bachman, IDEF1X: TikZ coordinates and anchors parsed, plan rectangles equal the renderer geometry, label rectangles disjoint), new pdflatex fixture `erm-martin-selfref-top` in `LatexStandaloneAllFamiliesTest` (floor in `scripts/ci/check_latex_tests.py` 23 to 24).
- **Not fixed.** Several loops on one node still lie on top of each other on the same side. Neighbour nodes within the 32 px do not count as occupied (only edges do). With all four sides busy the loop stays on the right and crosses. UML loops on the left can still have labels clipped at the left edge, and the UML canvas is not widened for a right-hand loop at the right edge (as before). The UML canvas step covers class and object diagrams only. Spline routes are checked through their control polygon.
- **Not verified.** A real GitHub CI run (nothing is pushed); C4 and activity diagrams only through the shared router; Windows and MiKTeX.

### Nacharbeit 131: hinted notes avoid the real centre label (UML, ERM)

- **Why.** Since Nacharbeit 120 a hinted note avoided the centre label of an edge (UML stereotype header and name, ERM relationship name) at an estimate: a rectangle sized by `Sysml2LabelSizing` and centred on the polyline midpoint. The drawn label is placed by the label planner and can sit elsewhere, so a note was kept away from a spot where no label is drawn, and could touch the label where it really is.
- **Changed.** `UmlNotePlacement.place` and `ErmNotePlacement.place` take an additional last parameter `centreLabelRects: (LayoutResult) -> Map<String, Rect?>` (default `{ emptyMap() }`, so existing callers compile and behave as before). Three states per edge id: a rectangle is the real centre label and replaces the estimate as obstacle; `null` means the edge is planned and has no centre label (no obstacle at all, the phantom estimate is gone); an absent key means the edge is not planned and the old estimate applies. `KumlSvgRenderer` supplies it through the new `umlCentreLabelRects` and `ermCentreLabelRects`, computed from the same label plan the renderer draws with, on the layout without the hinted notes and with padding 0 (the same layout the placer measures against; the rectangle already contains the label padding, none is added). UML component diagrams (no association label plan) pass an empty map and keep the estimate; ERM Chen passes an empty map (its name sits in the middle node, already a node obstacle). Diagrams without a hinted note are not touched.
- **Tests.** New `NoteCentreLabelRectTest` (kuml-io-svg, real ELK layout): stubbed real rectangle is avoided on all four sides for UML and ERM Martin; a `null` entry equals the same diagram without a label; no label gives the same result with and without the callback; component diagram yields no rectangles and the same placement as before; coordinate tests for one UML and one ERM edge (plan rectangle centre plus `paddingPx` equals the x of the drawn label text, tolerance 0.5 px). Handbook `uml-dsl.adoc` and `erm-dsl.adoc` updated.
- **Not fixed.** UML component diagrams keep the estimate. `umlEndLabelRects` (Nacharbeit 124) still returns plan rectangles for component diagrams, which the renderer does not draw there (pre-existing, left alone because fixing it changes component output). Chen unchanged. Nacharbeit 124 (e), recomputing the final label plan with the placed notes, stays open. The rectangle size is still a character-width estimate (6.6 px per character); only the position is now the planned one. SysML 2 BDD, IBD, UC and PAR already pass planned labels; REQ, PKG, STM and ACT draw the label at the longest-segment midpoint (`Sysml2EdgeRenderer`) while the note placer estimates at the polyline midpoint; that difference was not examined or changed.
- **Not verified.** Windows and Linux rendering; a GitHub CI run (nothing is pushed). Byte-identity was checked on the vault examples: all 431 SVG and 60 TeX outputs are identical before and after (no vault example has a hinted note next to a centre label that moves); the PNG, APNG, WebP and MP4 rasters differed between the two runs although their SVG sources are identical, so rasters were not used as evidence.

### Nacharbeit 130: ERM LaTeX edge labels avoid collisions

- **Why.** Since Nacharbeit 123 the ERM LaTeX output placed relationship names at the middle of the route and role labels at a fixed distance (30 px along, 9 px aside) from the entity border. Where several relationships leave the same side of an entity close together, those fixed spots land on neighbouring labels, foreign lines and cardinality glyphs. The SVG output avoids this with the shared label planner since the PAL waves.
- **Changed.** `ErmEdgeLabelPlan` (with `ErmEdgeLabelSpec`, `ErmLabelKeys`) moved from `kuml-io-svg` to `kuml-layout-bridge` (package `dev.kuml.layout.bridge.label`, public API); the SVG output is unchanged (byte-identical on all SVG samples of `kuml-io-svg` and the vault examples, compared before and after the move). It gained an optional `fixedObstacles` parameter (rectangles the labels avoid and that are not moved; empty by default, so the SVG plan is unchanged) and `sourceTangent`/`targetTangent`, a copy of the tangent rules of `EdgeLabelGeometry` (which the bridge cannot depend on); a drift test in `kuml-io-svg` compares both. `ErmLatexRenderer` plans all names and role labels of Martin, Bachman and IDEF1X once per diagram (`ErmLatexLabelPlan`) and draws them centred (`anchor=center`) at the planned rectangle; a label missing from the plan falls back to the old fixed positions. Entities, notes, category circles, the lines of all edges and the cardinality glyphs are obstacles; the IDEF1X cardinality letter stays beside the dot and the planned labels avoid its glyph box. Self-reference labels keep their own layout (Nacharbeit 127/129) and are passed as fixed obstacles. As a consequence, self-loop label positions in SVG (planned) and LaTeX (fixed layout, obstacles) differ by design. Because the plan decides every label, the TeX coordinates and anchors of collision-free labels in existing diagrams change too (`anchor=south` name nodes become `anchor=center` at a possibly different point).
- **Tests.** New `ErmLatexLabelPlanTest` (Martin labels drawn at the plan coordinates; a crowded fixture where the old fixed positions overlap and the planned labels are pairwise disjoint from entities, glyph boxes, each other and foreign lines; IDEF1X letter unchanged and avoided; self-reference with a neighbour edge; fallback to the old positions), `ErmEdgeLabelPlanFixedObstacleTest` (layout bridge), `ErmEdgeLabelTangentDriftTest` (SVG module), a new pdflatex test `pdflatex compiles ERM Martin with crowded edge labels` with fixture `erm-martin-crowded` (floor of `LatexStandaloneAllFamiliesTest` in `scripts/ci/check_latex_tests.py` 22 to 23). Handbook `erm-dsl.adoc` updated.
- **Not fixed.** Chen has no LaTeX output (`KumlLatexRenderer.toLatex` refuses it), so the label problem does not exist there. Hinted notes in LaTeX do not avoid end labels yet (`ErmNotePlacement` gets no end-label rectangles in the LaTeX path; a behaviour change of its own). The rectangles use the SVG metrics (6.6 and 6 px per character), conservative because the `\footnotesize`/`\scriptsize` TeX text is narrower, so a label may sit slightly further from its line than necessary. The self-loop obstacles are estimates from the SVG geometry and may differ from the real TeX lines by a few points.
- **Not verified.** pdflatex was run on macOS only; TeX Live 2023 on the CI runners was not run and nothing is pushed, so there is no GitHub CI result.

### Nacharbeit 129: choose the side of a self-loop so it avoids other edges

- **Why.** The C-loop of a self-reference or self-association (`SelfLoopRouter`) was always drawn on the right of the node. When another edge ended on the right side of that node the loop lay on top of it: with a left-to-right layout a UML self-association crossed the neighbour edge, and an ERM self-reference put its name and roles on the foreign line.
- **Changed.** `SelfLoopRouter` has a new decision, `chooseSide`: a self-loop stays on the right unless a segment of another (non-loop) edge intersects the right-hand band (the node's height, from 1 px inside the right border to 32 px beyond it). It then moves to the left if the mirrored band is free and `left - 32 >= 0`; otherwise it stays on the right. No weighting, no randomness. `planAll` makes the decision once per layout and returns, per self-loop edge, the route and its side (`SelfLoopPlacement`, `SelfLoopSide`); `selfLoopRoute` takes an optional side (right is byte-identical to before), `adjust` an optional plan and edge id (named parameters before the trailing `nodeLookup` lambda, so existing calls compile unchanged). `KumlSvgRenderer` (UML and C4 edge loop, association-class tether, UML label plan, ERM Martin, Bachman and IDEF1X including the label plan, the end-label rectangles for notes and `ermLabelGeometry`) and `ErmLatexRenderer` read the same plan; labels and loop therefore always agree on the side. An ERM diagram whose left loop or labels would leave the canvas is shifted to the right once, before anything is planned or drawn; the canvas grows by that amount. A diagram without a conflict renders byte-identically to before (checked on the 85 vault example blocks, see below).
- **Tests.** New `SelfLoopSideTest` (band geometry, one-pixel inset, both sides busy, no room on the left, spline control points, determinism and independence of route order, plan ignores other loops, `adjust` with and without a plan), `ErmSelfLoopSideSvgTest` (Martin, Bachman, IDEF1X: labels left of the entity for a busy right side, right for a free one, nothing at a negative x), `UmlSelfLoopSideSvgTest` (label plan and drawn loop on the same side), additions to `ErmLatexSelfReferenceTest` (`anchor=east`, `south east`, `north east`, x left of the border; right-hand output unchanged) and a new pdflatex fixture `erm-martin-selfref-left` in `LatexStandaloneAllFamiliesTest` (floor in `scripts/ci/check_latex_tests.py` 21 to 22; the fixture also has a test that it really draws on the left).
- **Not fixed.** No top or bottom placement. Neighbour nodes within the 32 px do not count as occupied (only edges do). Several self-loops on one node still lie on top of each other on the same side. If both sides are busy the loop stays on the right and keeps crossing there. The UML SVG does not widen the canvas to the left for labels: the loop itself is protected by `left >= 32`, its labels may be clipped at the left edge. Spline routes are approximated conservatively by their control points. The canvas of a UML self-association at the right edge is still not widened to the right (as before).
- **Not verified.** A real GitHub CI run (nothing is pushed); the rule for C4, activity and other families that use the router was exercised only through the shared code path, not with a dedicated test per family; Windows and MiKTeX.

### Nacharbeit 128: LaTeX output in the web playground for every supported family

- **Why.** The web playground (`kuml-web`) produced LaTeX for UML, C4 and SysML 2 only. For ERM it answered with the stale text "not yet supported (planned for a post-V3.4 wave)" although Martin, Bachman and IDEF1X have LaTeX output in the CLI since Nacharbeit 123/126; BPMN and Blueprint had no `latex` branch at all and answered "(svg, png supported)". The LaTeX button was enabled for every diagram and a refusal only showed after the click.
- **Added.** `LatexExportSupport` in `kuml-io-latex` (metamodel types only, no scripting dependency): `ermReason`, `sysml2Reason`, `bpmnReason` and the two BPMN refusal texts as constants. It is the single source of the "has LaTeX output" rules and texts; `LatexExportService.unsupportedReason` in the CLI now delegates to it (strings unchanged). `WebRenderPipeline` renders `latex` for ERM (Martin, Bachman, IDEF1X, with the layout of the SVG path), BPMN process and collaboration and Service Blueprint (both layout-free, like the CLI; Blueprint without theme and watermark). `standaloneTex` is passed through for these families. `RenderResponse` has two new optional fields, `latexSupported` and `latexUnsupportedReason`, set on SVG responses only. The playground disables the LaTeX button and the standalone checkbox for a diagram without LaTeX output and shows the reason as a muted hint; the checkbox is labelled "Standalone document", the download blob is `text/x-tex;charset=utf-8`.
- **Changed.** ERM `latex` with an unsupported effective notation (Chen, also via the `notation` request field) is refused before any layout work with the CLI's text. BPMN choreography and conversation diagrams and SysML 2 package diagrams are refused with the CLI's texts. The "Unsupported format" messages of ERM, BPMN and Blueprint now say `(supported: svg, png, latex)`. `kuml-web/README.adoc` has a new section "Web playground output formats". The old test "ERM latex format returns WebRenderResult.Error" was rewritten (it encoded the stale behaviour).
- **Tests.** `LatexExportSupportTest` (rules and texts); `WebRenderPipelineLatexFamiliesTest` (TikZ and standalone document for UML, C4, SysML 2 BDD, BPMN process, Blueprint, ERM Martin/Bachman/IDEF1X; exact refusal texts for Chen, package, choreography, conversation; notation override both ways and an unknown notation; the SVG metadata per family; a 60-class diagram yields complete output); `WebRenderPipelineLatexHostileTest` (hostile names and notes with `\input{...}`, `\write18{...}`, `\immediate`, `%`, `#`, `{}`, `_`, `^`, `~`, `&` and a line break in UML, ERM Martin, C4 and BPMN reach the output only behind `\textbackslash{}`; a 10000 character label is escaped completely; no renderer gap was found); `ApiRoutesLatexTest` (SVG metadata, 422 with the reason, PNG/LaTeX/error leave the fields empty, LaTeX travels as JSON without `Content-Disposition`). The existing CLI `LatexExportServiceTest` runs unchanged as regression proof of the delegation.
- **Not fixed.** No notation selector in the UI (the `notation` field exists in the API only). No dedicated file-download endpoint with `Content-Type`/`Content-Disposition` (delivery stays a JSON field and a client-side blob). No response size limit and no render timeout for any web format (documented, not introduced). ERM Chen, SysML 2 package diagrams and BPMN choreography/conversation diagrams still have no LaTeX output. The server compiles no TeX. `kuml-wasm-playground` and kuml.dev were not changed. The sentence "web playground `latex` is still unsupported" in the Nacharbeit 123 and 126 entries is history and stays: it only applied to ERM, UML, C4 and SysML 2 had LaTeX in the web since v2.0.36.
- **Not verified.** TeX compilation of the web output (only the CLI fixtures are compiled with pdflatex; the web tests are structural); a click-through of the new UI in a real browser (the Vite bundle builds, the page logic is not exercised by any automated test); a real GitHub CI run (nothing is pushed); an agent review of the README text before publication (not run in this session).

### Nacharbeit 127: ERM self-references in LaTeX

- **Why.** Nacharbeit 126 left one gap: a self-referencing relationship (`Employee manages Employee`) was drawn in LaTeX with ELK's raw route, a ~10 px U-shape hugging the left side of the box. The name node (white background) and the role boxes covered the line and the two cardinality glyphs were crowded. The SVG output had the wide right-hand loop of `SelfLoopRouter` since V3.4.x. Reproduced with a baseline CLI built from `master` (Martin, Bachman, IDEF1X rendered to SVG, PNG and pdflatex PDF).
- **Changed.** `SelfLoopRouter` moved unchanged from `kuml-io-svg` (internal) to `kuml-layout-bridge` (public, package `dev.kuml.layout.bridge`), so the LaTeX and SVG exporters share one router (constants 32 px extent, anchors at 0.30h and 0.70h, corner radius 6 are byte-identical). `ErmLatexRenderer` runs every relationship route through `SelfLoopRouter.adjust`; for a self-reference the name goes to the right of the loop (no white background, so the line stays uninterrupted), the source role above and the target role below the loop ends, both outside the box. All other edges keep their positions (`routeMidPoint`, `ROLE_ALONG`, `ROLE_ASIDE`) and their output.
- **Fixed (SVG, found during reproduction).** The SVG canvas was sized by ELK for its own ~10 px loop, so for an entity at the right edge the right-hand loop and its labels were clipped by the frame (viewBox 257 px wide for a loop reaching x = 273). `KumlSvgRenderer` now widens the canvas of Martin, Bachman and IDEF1X diagrams to hold the self-loops and their planned role and name labels; diagrams without a self-reference are unchanged.
- **Tests.** `ErmLatexSelfReferenceTest` (Martin, Bachman, IDEF1X; structural and font independent: loop on the right edge, 2 rounded corners, waypoints at R + 32, anchors 0.4h apart, glyph boxes disjoint, role and name positions parsed from the TikZ, name without `fill=white`, no west-anchored name node without a self-reference); `SelfLoopRouterTest` moved to the layout bridge with an `ErmRelationship` case; a Chen layout test asserting no edge loops on one node; three `pdflatex compiles ...` fixtures (`erm-martin-selfref`, `erm-bachman-selfref`, `erm-idef1x-selfref`), `LatexStandaloneAllFamiliesTest` now 21 pdflatex tests, floor in `scripts/ci/check_latex_tests.py` 18 to 21. Handbook `erm-dsl.adoc` updated.
- **Not fixed.** LaTeX still has no collision planning for other edges and no `LabelPlacer` port (deferred). The loop is always on the right side, even when other edges run there. The 4 px gap between glyph tip and loop stays (the loop extent of 32 px is shared with UML). Chen is not affected: the relationship is a diamond node with two separate edges, no edge has source equal to target, so nothing changed. The two glyph boxes (16 px high) stay disjoint because the anchors sit at 0.30h and 0.70h of an entity that is at least 80 px high (`DEFAULT_H`), i.e. 32 px apart; an entity box of 38 px, as once assumed, does not occur. The web playground, kuml.dev and the README were not changed (no statement contradicts); no release.

### Nacharbeit 126: ERM LaTeX/TikZ export for Bachman and IDEF1X

- **Why.** Nacharbeit 123 gave ERM a LaTeX export for the Martin notation only; Bachman and IDEF1X were refused although they share the Martin layout graph (IDEF1X adds category nodes). Only Chen needs a different graph.
- **Added.** `BachmanTikz` (filled triangle with the apex on the border for "many", open or filled circle behind it, same offsets as `ErmBachmanEdgeSvg`), `Idef1xTikz` (child dot, optional-parent diamond, letters Z/1/P, rounded corners 8pt for dependent entities with a 5pt inner border for weak ones, category circle with one or two completeness bars and the discriminator label, plain solid connector lines) and `ErmTikz` (the notation-neutral end-direction and point helpers, moved out of `CrowFootTikz`; Martin output is byte-identical). `KumlLatexRenderer.ermLatexNotations` and `ermLatexSupports`.
- **Changed.** The refusal message is now `ERM notation CHEN is not supported in LaTeX yet (supported: MARTIN, BACHMAN, IDEF1X)` (the old `(supported: MARTIN)` would be false); the CLI pipeline, `LatexExportService.unsupportedReason`/`familyOf` and the desktop (through `unsupportedReason`) gate on `ermLatexSupports`. The folder and workspace fixture `latex-folder/erm.kuml.kts` is now a Chen diagram (the "ERM without LaTeX output" case); the four `latex-golden/engineering-*.txt` goldens carry the new SKIP line. Handbook (`erm-dsl.adoc`, `cli.adoc`, `desktop.adoc`, `uml-dsl.adoc`, `architecture.adoc`) updated.
- **Tests.** `ErmBachmanLatexTest` and `ErmIdef1xLatexTest` (structural, no TeX needed: exact glyph coordinates, rounded corners exactly on weak/identifying-target/subtype entities, bars, discriminator, unknown category node skipped, a table test of the letter mapping as parity guard for the duplicated helper); CLI pipeline tests for Bachman/IDEF1X and the `--notation` overrides; `unsupportedReason`/`familyOf` tests; a desktop test of `latexCapable` per notation; fixtures `latex/erm-bachman.kuml.kts` and `latex/erm-idef1x.kuml.kts`; `LatexStandaloneAllFamiliesTest` now 18 pdflatex tests, floor in `scripts/ci/check_latex_tests.py` 16 to 18.
- **Verification.** `./gradlew clean :kuml-io:kuml-io-latex:test :kuml-cli:test --no-build-cache -Pkuml.latex.require=true` on macOS (MacTeX 2026): 370 and 914 tests, 0 failed, 0 skipped (BUILD SUCCESSFUL in 5m18s). Docker `ubuntu:24.04` (colima), the CI package list without recommends (TeX Live 2023): `erm-martin`, `erm-bachman`, `erm-idef1x` standalone and the folder export of `kuml-cli/src/test/resources/latex` (18 figures) all exit 0 with a PDF and 0 `mktexpk` lines. Bachman and IDEF1X PDFs compared with the SVG of the same fixture: same glyphs, triangle direction, filled/open circles, diamonds, letters, rounded corners and category circle with two bars.
- **Not fixed.** Chen has no LaTeX output (different layout graph with expanded attributes). The web playground `latex` is still unsupported. Self-referencing relationships used the raw route in both new notations (fixed in Nacharbeit 127). Edge labels, roles and the IDEF1X cardinality letters have no collision planning and are not obstacles for hinted notes (Nacharbeit 124 (d)); the letters can overlap the line, as in the SVG. The IDEF1X helpers are duplicated from the SVG module and guarded by tests only, not shared. `VaultExampleRenderer` still produces LaTeX for Martin only. kuml.dev and the README were not changed (no ERM-LaTeX statement there that this contradicts; old release notes stay as history).
- **Not verified.** A real GitHub CI run (nothing is pushed); MiKTeX/Windows; TeX distributions other than TeX Live 2023 and MacTeX.

### Nacharbeit 125: LSP quick fix for OKF alias types

- **Why.** The Desktop could rewrite an OKF alias `type:` value to its canonical id in one click, but the language server could not; the handbook said so.
- **Change.** `kuml-language-server` now publishes an `OKF-I-001` information diagnostic (source `kuml-okf`) for markdown buffers (`.md`, `.markdown`) in-process, without the CLI, and offers the quick fix "Replace alias with canonical type" through `textDocument/codeAction` (kind `quickfix` only). The edit is a single `TextEdit` on the `type:` value, derived from the same locator as `OkfAliasFix.canonicalizeType` (`OkfAliasFix.typeValueSpan`, new). The canonical id is always recomputed from the current document text; stale diagnostics (shifted line, changed value, removed frontmatter, mismatching `data`) and lone-`\r` files yield no action. `OkfValidator.aliasFinding` was extracted so the message matches the CLI. Handbook, architecture page and the stale "not offered yet" sentence updated.
- **Tests.** New `OkfAliasQuickFixTest` (offered, byte-identical to `canonicalizeType` for plain, quoted, CRLF and non-ASCII input, idempotent, foreign diagnostics, stale/forged data), service-level markdown publish/clear/close, boot test for `codeActionProvider` (quickfix only), `typeValueSpan` and `aliasFinding` tests.
- **Not fixed.** The VS Code extension still selects only `kuml` documents, so markdown never reaches the server there (separate repository `kuml-vscode`). No versioned edit (the range and text check is the guard). No fix-all or source-level action.

### Nacharbeit 124: hinted notes avoid the labels at the edge ends

- **Why.** Since Nacharbeit 120 a hinted note avoided the centre label of an edge, but not the multiplicity and role labels (UML) or the roles and cardinality glyphs (ERM) at the edge ends. A note put on the wished side of a class could therefore sit exactly where the final label plan then placed a multiplicity.
- **Fixed.** The note placer now treats the planned end labels as obstacles. `Sysml2NotePlacement.obstaclesOf` takes `endLabels` (edge id to rectangles, one `EDGE_LABEL` obstacle each; the estimated centre label stays). `UmlNotePlacement.place` and `ErmNotePlacement.place` take `endLabelRects: (LayoutResult) -> Map<String, List<Rect>>`, called once on the layout without the notes the placer takes over, and only when a hinted note exists. The SVG renderer supplies the real plan: for UML `UmlAssociationLabelPlan` (multiplicities and roles, no padding, same self-loop adjustment), for ERM Martin, Bachman and IDEF1X the role labels from `ErmEdgeLabelPlan` plus the box of the cardinality glyph at each end (`ErmEdgeLabelPlan.glyphRect`, taken directly because the plan returns no glyphs). The callback layout still contains ELK-placed notes and their links, which is exactly the view the placer measures against. Without a hinted note the callback is never called and nothing changes.
- **Tests.** Bridge level (`NoteEndLabelsTest`): end label on the wished side is avoided (guarded against a vacuous test), several labels, labels on another side leave the note unchanged, a fully blocked side falls back and is reported as `KUML-NOTE-W004`, callback only called with a hinted note and then on the layout without the taken note, `obstaclesOf` with empty `endLabels` equal to the former list and with `endLabels` one `EDGE_LABEL` rect each. Renderer level (`NoteEndLabelsSvgTest`, real ELK, all four sides): no end label of the final UML plan and no role or glyph box of the ERM Martin plan lies on a hinted note.
- **Not fixed.** (a) The centre label stays an estimate at the edge midpoint (replacing it would move existing note positions; later wave). (b) Chen notation has no end labels in this sense (cardinalities sit at the middle node) and passes no callback. (c) The IDEF1X cardinality letters are drawn at a fixed offset beyond the dot and are not part of the glyph box. (d) The LaTeX renderers keep the old behaviour. (e) The final label plan is recomputed with the placed notes as obstacles, not frozen: a label may end up slightly different from the one the note was placed against.

### Nacharbeit 123c: folder-export preamble really loads lmodern on TeX Live 2023

- **Why.** After Nacharbeit 123b the standalone documents compiled on the CI runner, but `LatexFolderPdfBuildTest` still failed with `Font ecsx0800 at 525 not found`. The 123b entry claimed the folder export was verified in Docker; that was wrong for the folder export (the real `kuml workspace export --format latex` output was not what had been compiled).
- **Cause.** The shared preamble `kuml-preamble.tex` loaded `lmodern` only when `\ifx\rmdefault\kumlcmr` held. `\rmdefault`, `\sfdefault` and `\ttdefault` are `\long` macros in TeX Live 2023 (ubuntu-24.04), so `\ifx` against a plain `\def` was false, `lmodern` was never loaded and T1 fell back to the EC bitmap fonts. On the developer Mac (MacTeX 2026) the comparison happens to hold, which is why local runs were green.
- **Change.** The three defaults are compared as `\edef`-expanded text (`\edef\kumlrm{\rmdefault}` and so on). The behaviour for a host document with its own font (libertine, palatino) is unchanged: `lmodern` is still skipped there.
- **Verification.** Reproduced in Docker (`ubuntu:24.04`, the CI package list without recommends, TeX Live 2023) with the real folder export of `kuml-cli/src/test/resources/latex`: before, exit 1 with 21 `mktexpk` lines; after, exit 0, no `mktexpk`, `main.pdf` with 13 pages. `SharedPreambleTest` asserts the `\edef` form without TeX.
- **Not verified.** A real GitHub CI run (until pushed); MiKTeX/Windows.

### Nacharbeit 123b: LaTeX standalone preamble loads lmodern (CI pdflatex failure)

- **Why.** The `LaTeX PDF build` CI job failed for the ERM fixture with `Font ecsx0800 at 525 not found`. The standalone preamble loaded `fontenc[T1]` but not `lmodern`. T1 then selects the EC bitmap fonts, and a TeX Live without `cm-super` (the apt set of the CI job) falls back to `mktexpk`/Metafont, which fails at odd sizes. The ERM renderer sets `\sffamily\scriptsize\bfseries`, which hits exactly that case. Other families triggered the same fallback silently (it succeeded there, but generated bitmap fonts).
- **Change.** `\usepackage{lmodern}` directly after `\usepackage[T1]{fontenc}` in the standalone preamble and in `kuml-preamble.tex` of the folder export. In the shared preamble it is loaded only while `\rmdefault`, `\sfdefault` and `\ttdefault` are still the Computer Modern defaults, so a host document that chose its own font (libertine, palatino, ...) keeps it. Five standalone goldens changed by that one line. The pdflatex tests (`LatexStandaloneAllFamiliesTest`, `LatexFolderPdfBuildTest`) now also fail when the log contains `mktexpk`. Visible effect: Latin Modern sans instead of Computer Modern sans, near-identical.
- **Tests.** `SharedPreambleTest` and `ErmLatexRendererTest` assert `lmodern` after `fontenc` without TeX.
- **Verification.** Docker `ubuntu:24.04`, the CI package list with `--no-install-recommends` (no `cm-super`), TeX Live 2023. Before: `erm-martin` exit 1 (9 `mktexpk` lines), the folder export exit 1 (6); `blueprint` 12, `bpmn-collaboration` 12, `sysml2-act` 6, `c4-context`, `sysml2-bdd`, `sysml2-req` 3 each (exit 0, bitmap fonts generated); the other eight families 0. Minimal file: `\sffamily\scriptsize\bfseries` alone fails (exit 1). After: all 16 family documents and the folder export exit 0, PDF present, 0 `mktexpk` lines.
- **Not verified.** A real GitHub CI run (until pushed); MiKTeX/Windows; TeX distributions other than TeX Live 2023 and MacTeX; the folder export was checked with the 16 test fixtures only.

### Nacharbeit 123: ERM LaTeX/TikZ export (Martin notation)

- **Added.** `kuml render --format latex` (and the folder, workspace and Desktop LaTeX exports) draws ERM diagrams in Martin notation: entity boxes with PK/FK/unique markers, types and defaults, double border for weak entities, view boxes, crow's-foot glyphs (one, zero-or-one, one-or-many, zero-or-many), dashed non-identifying relationships, relationship names and roles, and notes with their anchor lines. Boxes and routes come from the same layout as the SVG output; notes with a side hint go through `ErmNotePlacement` like in SVG. New `LatexFamily.ERM`, `KumlLatexRenderer.toLatex(ErmModel, ErmDiagram, LayoutResult, ...)` and `KumlLatexRenderer.ermUnsupportedNotationMessage`.
- **Changed.** The refusal "ERM LaTeX export is not yet supported" is replaced by a notation check on the effective notation (the `--notation` override included): Bachman, Chen and IDEF1X fail with `ERM notation <NAME> is not supported in LaTeX yet (supported: MARTIN)` before any layout work; folder and workspace exports `SKIP` them. The Desktop LaTeX button is enabled for Martin ERM diagrams.
- **Tests.** Structural renderer tests (markers, escaping, glyph positions per end, weak border, dashed lines, notes and hints, variants, determinism, shared preamble), CLI pipeline and `LatexExportService` tests, and a pdflatex compile test for an ERM fixture (`LatexStandaloneAllFamiliesTest`, floor in `scripts/ci/check_latex_tests.py` raised to 16).
- **Not fixed.** Bachman, Chen and IDEF1X LaTeX output; the web playground (`WebRenderPipeline`) still answers "ERM LaTeX export is not yet supported" for `latex`; self-referencing relationships use the raw layout route (no `SelfLoopRouter`), and edge labels have no collision planning; kuml.dev and README mentions of LaTeX families were not updated in this wave.
- **Not verified.** lualatex/xelatex; pdflatex on Windows and Linux (checked on macOS MacTeX only, unless CI confirms); themes other than plain (LaTeX uses no theme); schemas with 20 or more entities.

### Nacharbeit 122b: Desktop one-click alias change

- **Added.** The `OKF-I-001` finding of the open document in the Desktop Knowledge Workspace has a "Change to <canonical id>" button. It applies `OkfAliasFix` to the editor buffer only (no disk write), marks the buffer dirty, and is one undoable step in edit mode. If the type is no longer an alias, a notice is shown and nothing changes.
- **Closes for the Desktop.** The 122a item "No Desktop action ...".
- **Still open.** The language-server code action.
- **Not verified.** The window was not clicked through (kuml-desktop MCP server unreachable, no GUI automation). Real Ctrl+Z against a live editor is not verified either; the undo wiring reuses the existing `replaceAllUndoable`. In edit mode the text coming back through the editor may differ in line endings, as for every other edit.

### Nacharbeit 122a: OKF alias repair in the CLI, real type line in findings

- **Why.** The "Not fixed" items of Nacharbeit 114: alias `type:` ids could not be repaired by a command, and `OKF-I-001` always reported line 1.
- **Change.**
  - `kuml workspace validate <dir> --fix-aliases [--dry-run]` rewrites alias `type:` values (`OKF-I-001`) to their canonical ids in `.md` documents. Only the alias bytes change (CRLF, BOM, quotes and the body are preserved), the write is atomic and keeps POSIX permissions, symbolic links, paths outside the root, non-UTF-8 files and files changed on disk meanwhile are skipped. `--dry-run` lists the changes without writing; `-o json` adds a `fixes` array. Exit codes: 5 on validation errors (fixes applied first), 4 if a file was skipped, else 0. Plain `validate` never writes.
  - `OKF-I-001` and `OKF-W-002` now report the real `type:` line (new `OkfDocument.typeLine`, additive). The validator is shared, so the Desktop banner and the Desktop MCP tool show the real line too.
  - New `OkfAliasRewriter` in `kuml-workspace`; the atomic write is now shared (`AtomicFileWrite`) with the Desktop save without changing its behaviour.
- **Verification.** `OkfDocumentParserTest`, `OkfValidatorTest`, `OkfAliasRewriterTest` (byte preservation, symlink escapes, concurrent change, dry run, permissions), `WorkspaceFixAliasesCommandTest`, `WorkspaceOkfLineTest`; `OkfDocumentWriterTest` guards the refactor.
- **Not verified.** Windows, Intel Mac.
- **Not fixed.**
  - No Desktop action and no language-server code action yet.
  - `OKF-E-003` still uses line 1, because a missing block has no certain line.
  - The race between the last re-check and the rename is narrowed but not closed (no file locks).
  - An atomic replace breaks hard links and keeps only POSIX permissions (not owner, ACLs or extended attributes).
  - Files that are not valid UTF-8 are skipped.
  - The findings printed with `--fix-aliases` show the state before the fix.

### Nacharbeit 122c: duplicate Service Blueprint step ids drawn as separate cards

- **Why.** Duplicate step ids (only possible through JSON or OKF imports, `KUML-BP-W001`) used to be keyed by id inside the grid geometry, so the second card replaced the first one's entry: one card was lost, the other could end up in the wrong cell, and the warning said "only one step is drawn".
- **Change.** Every step gets its own card, keyed by cell and position instead of by id. References (connections, note anchors) bind to the first step with that id in model order; if that step's phase or layer is hidden the reference is not drawn and never falls through to a later duplicate. The 2nd and later cards get the SVG element id `<id>.dup<n>`, the first card keeps `<id>` (no byte change for valid models). LaTeX node names use the positional step index instead of `indexOf`, so data-class-equal steps no longer collide. The `KUML-BP-W001` text now reads "each step is drawn, references to <id> bind to the first"; code, severity and once-per-id reporting are unchanged.
- **Verification.** New `BlueprintDuplicateStepCardsTest` (same-cell and cross-cell duplicates, connection and note binding, element ids, hidden first occurrence) and LaTeX cases for equal steps; sample `blueprint-duplicate-step-ids`.
- **Not fixed.** No visual duplicate marker (a separate wave if wanted). The binding is not view-dependent. `KUML-BP-W001` stays a warning and model ids are untouched. A real step id that equals a generated `<id>.dup<n>` would still produce a duplicate DOM id (deterministic, accepted). Quoted old W001 text elsewhere (kuml.dev) is not checked in this repo.

### Nacharbeit 121d: cross-kind id collisions in Service Blueprints

- **Why.** The "Not fixed" line of Nacharbeit 111: ids shared between a step and a phase or actor were not checked, although anchors, notes and imports resolve by id.
- **Change.** New warning `KUML-BP-W002`, reported once per id with all element kinds that use it (actor, channel, touchpoint, phase, step, connection, in that fixed order), through the shared note-findings path: visible in `kuml validate` (category `blueprint`) and as a render warning. The message names only the id and the kind names. Warning only, not promoted by `--strict`; drawing, `KUML-BP-W001` semantics, persistence and metamodel are unchanged.
- **Verification.** New cases in `BlueprintDuplicateIdsTest`, a CLI test `BlueprintCrossKindIdCliTest` (including `--strict`), and a vault-example invariant test asserting that no blueprint example triggers it.
- **Not fixed.** The DSL cannot produce collisions (distinct auto-id prefixes), so this concerns JSON and OKF imports. Note ids are a separate namespace and are not compared. Duplicates within one non-step kind are not reported (`KUML-BP-W001` covers steps only).

### Nacharbeit 121c: PAR443 for nested binding paths

- **Why.** The "Not fixed" line of Nacharbeit 116 named nested binding paths (`Part::sub::attr`): they were never checked, so a mistyped segment went unnoticed.
- **Change.** `Sysml2ParChecker` now resolves nested paths segment by segment: part usages (including `refPart`) are followed through their part definition, generalisations contribute features. An unknown segment gives `PAR443` (warning) naming the segment and the part it was looked up on. Flat paths (`Part::attr`) behave and read exactly as before. Checker only; no metamodel, persistence or renderer change.
- **Verification.** New cases in `Sysml2ParAttributeCheckerTest` (unknown last and middle segment, three-level chain, generalisation, ref part, silent cases) and a CLI test in `ValidationServiceTest` (one `PAR443`, exit 0 also with `--strict`, none for the correct path).
- **Not fixed.** External elements, expressions, parts outside the diagram, redefinition and subsetting, paths deeper than 16 segments, features owned by attribute definitions, and constraint-parameter paths (still `PAR441`) are not checked and stay silent. Nested paths are not drawn differently: the edge still docks to the border of the first segment's box, so the warning means the path cannot be attached to a row.

### Nacharbeit 121b: near-duplicate C4 relationships as a warning

Why: the "Not fixed" list of Nacharbeit 113 named relationships that differ only in letter case or whitespace; they were not detected.

- New warning `KUML-C4-W002` (own code, so `KUML-C4-W001` messages, tests and docs stay unchanged). A normalised key (trim, collapse whitespace, lowercase) over label, technology and description is used for detection only; source, target, direction and the bidirectional flag must match exactly. Groups with at least two distinct exact variants are reported once with all ids; purely identical groups stay `KUML-C4-W001`. The message never contains the description. Warning only, not promoted by `--strict`; no rendering, persistence or metamodel change.
- Not fixed: hierarchy-aware duplicates (a relationship to a container and another to a component inside it) are deliberately not detected, because they are different statements in C4 and a check would give false positives. No automatic de-duplication, no source line. `null` versus blank technology or description are treated as different; different spellings of a technology (for example `REST` versus `REST/JSON`) are not detected.
- Tests: `C4NearDuplicateRelationshipsTest` (case, whitespace, technology, description, negatives, mixed groups, ordering, message hygiene), new cases in `C4DuplicateRelationshipCliTest` and fixture `near-duplicate-relationship-c4.kuml.kts`.

### Nacharbeit 121a: remaining activity degree rules as warnings

- **Why.** "Not fixed" of Nacharbeit 112: initial and final nodes, call-behavior and send-signal nodes, and decisions or merges with a single branch were not checked.
- **Change.** New activity warnings `ACT322` (initial node with an incoming flow), `ACT323` (activity-final or flow-final node with an outgoing flow), `ACT324` (call-behavior or send-signal node with more than one outgoing flow, an implicit fork; `ACT321` stays exclusive to plain actions), `ACT325` (decision with exactly one outgoing flow) and `ACT326` (merge with exactly one incoming flow). All are warnings, so `kuml validate --strict` does not promote them. `ACT322` to `ACT324` count flows between nodes of the diagram only and ignore self-loops and interrupting flows in the outgoing degree. `ACT325` and `ACT326` are deliberately narrow: they also count branches that leave the diagram, ignore self-loops and interrupting flows, and stay silent when the node has no branch at all (unfinished or partial diagram). Decision: initial nodes with several outgoing flows are not reported, because UML 2.5 treats them as an implicit fork. No rendering, persistence or metamodel change.
- **Verification.** `Sysml2C2ActTest` (failing and passing case per rule, severity, interrupting flows, self-loops, branches leaving the diagram), `ValidateCommandActTest` (CLI output, exit status 0, `--strict` stays at 0) and `Sysml2ActDegreeInvariantTest` (no `ACT322` to `ACT326` finding and no activity error on any vault activity example).
- **Not verified.** Intel Mac, Windows.
- **Not fixed.** Initial nodes with several outgoing flows (intentional). Decisions and merges without any branch, and branches leaving the diagram for `ACT322` to `ACT324`, are not checked. Incoming degree of final nodes, and fork or join nodes with fewer than two branches, are not checked.

### Nacharbeit 120: notes avoid edge labels (UML, ERM), BPMN notes stay in their lane

- **Why.** A note with a placement hint could sit on top of the centre label of an edge (UML, ERM), and a BPMN text annotation could leave its lane for a neighbouring lane or pool whenever the wished side was free there. Both were listed as "Not fixed" in Nacharbeit 99, 100 and 103.
- **Change (UML, ERM).** Hinted notes treat the centre label of an edge as a hard obstacle, exactly like C4 notes: the stereotype header and name of a UML edge, the name of an ERM relationship. The label rectangle is estimated at the edge midpoint (notes are placed before the labels are planned). A label that blocks the wished side makes the next free position win, or `KUML-NOTE-W004`; a note is never dropped.
- **Change (BPMN).** A hinted annotation first looks for a free position inside its home lane (innermost lane or pool of its anchor; smallest area, ties to the first declared). Only when none exists it may land in another lane or outside the pools, and `KUML-NOTE-W004` then ends with `, outside the lane or pool of its anchor`. One warning per note, decided per note. `StrictNotePolicy.homeLanes` and `NotePlacementConfig.homeLanes` (default empty) carry the rule; `PlacementHintMiss.outsideHomeLane` (default `false`) marks the variant.
- **Unchanged.** Notes without a placement hint, `NEAR`, and diagrams without notes stay byte-identical (all 86 vault example SVGs compared before and after: no change). No vault example uses a placement hint next to a centre label or inside a lane, so the effect is covered by font-independent geometry tests.
- **Tests.** `UmlNotePlacementHintTest`, `ErmNotePlacementHintTest`, `BpmnNotePlacementHintTest`, `NotePlacerLaneTest`, new `UmlNoteLabelEndToEndTest` (real ELK layout).
- **Not fixed.** UML multiplicity and role labels and ERM cardinalities and roles are not yet obstacles. Notes without a placement hint still ignore labels and lanes. Lanes and pools do not grow for a note.

### Nacharbeit 119: layer hints in groups with nested groups

- **Why.** Since Nacharbeit 107/115, `wrapColumns`, `sameLayer`, `first` and `last` act inside a self-contained package or deployment node, but any group that contained a nested group was reported with `KUML-LAYOUT-W001` ("it contains nested groups"), even when nothing crossed a border.
- **Change.** A group honours the hints when its whole subtree is self-contained: no relationship crosses its border or the border of any group nested in it, at any depth (new `LayoutGraph.blockingEdgeInSubtree`, `blockingEdgeInSubtreeDetailed`, `descendantGroups` in `kuml-layout-api`; `crossingEdgeOf` is unchanged). The engine then lays out the group and every nested compound separately (`SEPARATE_CHILDREN`, options copied by a shared helper), so nested groups stay closed boxes and get their own rows when the options name their members. `KUML-LAYOUT-W001` now says `relationship 'x' crosses the border of nested group 'N1'` when the nested border is crossed. `CompoundLayerScope` gained `crossingGroup` (default empty).
- **Verification.** Spike `NestedGroupLayerHintsSpikeTest` (ELK: partitions honoured with separately laid out nested compounds, two levels, three levels, hinted child under an un-hinted parent; an edge across a separately laid out nested border yields a degenerate route, which justifies the subtree rule). New `BlockingEdgeInSubtreeTest`, `CompoundLayerNestedHintsTest` (deployment nesting: wrapColumns, both levels hinted, hints only in the nested node, three levels, nested and outer crossing, group-id hint, no-spec, bridge/engine drift), updated `GroupLayerHintsTest` and `CompoundLayerHintsAllKindsTest`; sample `deployment-nested-node-wrap-columns` inspected as PNG. The 86 vault example SVGs are byte-identical before and after.
- **Not fixed.** (1) Class, component and package diagrams still flatten sub-packages into sibling groups, so real package nesting is untouched. (2) Hints that address the id of a nested group are not supported. (3) The W001 text says "package" also for deployment nodes. (4) State frames, SysML 2 packages and C4 still report W001. (5) A relationship across a nested border is never honoured, only reported.

### Nacharbeit 118: LaTeX placement hints, what is and is not evaluated

- **Why.** The "Not fixed" lines of Nacharbeit 104/105 and the 0.58.0 highlight said the SysML 2 sequence LaTeX fallback cannot evaluate a placement hint. That is wrong: the fallback already places its notes through the shared placer, it was only untested. The opposite gap was silent: a note of a UML sequence diagram vanished from the LaTeX output without any message.
- **Change.** `kuml render --format latex` of a UML sequence diagram now reports every note it does not draw as `KUML-NOTE-W002` (reason: the LaTeX output has no sequence diagram renderer; the hint is therefore not evaluated), and a hinted note that is in the layout as `KUML-NOTE-W004` (placed NEAR). The LaTeX output itself is unchanged. The handbook (UML, SysML 2, ERM, BPMN, validate) now states what the LaTeX export evaluates and what not.
- **Verification.** New `SeqNoteHintLatexTest` (SysML 2 sequence fallback: ABOVE, LEFT and RIGHT placed outside the lifelines without a warning, an impossible hint reported with its line and without the note text, NEAR and no hint byte-identical); `NotePlacementHintLatexTest` extended for UML sequence (W004, W002, output unchanged); real `kuml render --format latex` run on a UML sequence script with a hinted note.
- **Not fixed.** (1) UML sequence and ERM still have no LaTeX renderer: UML sequence notes are not drawn and are reported (W002), ERM fails the LaTeX export with an explicit message. (2) The BPMN process view does not avoid neighbours inside the flow; a `LEFT`/`RIGHT` column can meet the tier above for very tall notes. (3) The SysML 2 sequence LaTeX fallback draws lifeline rectangles only (no messages), so a hint is evaluated against that reduced picture. (4) The 0.58.0 release notes keep their old sentence on the SysML 2 sequence fallback; this entry corrects it.

### Documentation: SDKMAN! installation is live

- **Why.** The README and the handbook still said the SDKMAN! channel was "not live yet" (vendor onboarding pending), although the candidate `kuml` has been published since 0.58.0 (default version 0.58.0).
- **Change.** `README.adoc` and `docs/handbook/modules/ROOT/pages/install.adoc` now describe `sdk install kuml` (Java 21+ required, `sdk install java` as the simple way to get one). The kuml.dev quickstart (EN and DE) shows the same block; its features, comparison and about pages no longer list SDKMAN! as planned.
- **Not verified.** The candidate is verified through the SDKMAN! API (default version, download redirect to the universal archive), but an end-to-end `sdk install kuml` was not run on any platform; Windows via WSL or Git Bash is untested.

### Nacharbeit 117: desktop MCP tool kuml_desktop_workspace_open

- **Why.** An agent could only work in a workspace the user had already opened by hand; without one every `kuml_desktop_workspace_*` tool answered `NO_WORKSPACE_OPEN`.
- **Change.** New tool `kuml_desktop_workspace_open` (`path` absolute, optional `mode`, optional `replace`). The path is checked by the new `WorkspaceRootPolicy` (empty, too long, control characters, UNC, device, relative and `~` paths, missing, not a directory, file system root, home folder) and canonicalised with the same function as the trust list. New `WorkspaceOpener` is the single decision path for the File menu, New Workspace and the tool; the pending trust and mode dialogs moved from `MainWindow` state to `AppState.pendingWorkspaceOpen`. The trust dialog shows an extra line when an MCP client asked. Opening refuses with `DOCUMENT_DIRTY` for unsaved changes, `WORKSPACE_ALREADY_OPEN` unless `replace:true`, `UI_BUSY` while a dialog or simulation is active, and reports `alreadyOpen` for the open root. A status notice tells the user what was opened.
- **Security.** The tool never grants trust and never opens an untrusted folder (the UI has no trust checks of its own: the first click on a document would otherwise evaluate untrusted kuml code). An untrusted folder only raises the user's trust dialog and answers `awaitingUserTrust:true`; a declined request is not repeated in this session. Trust is granted only by `WorkspaceOpener.grantTrustFromUi` from the dialog; a test scans the `mcp` package for it. Errors and logs never contain the path or scanner messages (`WORKSPACE_TOO_LARGE`, `IO_ERROR`).
- **Docs.** `authoring-mcp.adoc` (tool table, errors, security), `CLAUDE.md`. Tool count is now 19.
- **Verification.** New `DesktopMcpWorkspaceOpenTest`, `WorkspaceRootPolicyTest`, `WorkspaceOpenerTest`; existing workspace tool tests adjusted for the new tool.
- **Not fixed.** `openWorkspaceDirectory` in the menu still lets a scan failure (more than 20,000 Markdown files) escape the coroutine; the MCP path maps it to `WORKSPACE_TOO_LARGE`.

### Nacharbeit 116: PAR443 warns about unknown attribute names in parametric bindings

- **Why.** A binding endpoint `Part::attr` with a mistyped attribute name silently ended on the part box border (PAR441 only covered constraint parameters), so the typo was invisible.
- **Change.** `Sysml2ParChecker` reports the new warning `PAR443` when a binding endpoint resolves (longest prefix over visible constraints and parts, as the renderer does; a constraint wins a tie) to a part whose features, attribute usages and features inherited through resolvable generalizations do not contain the name. The message names the part and the attribute, the hint lists the known names. `ValidationService` maps it automatically, `kuml validate` and the desktop show it; exit code stays 0.
- **Docs.** `sysml2.adoc` (binding paragraph, code table).
- **Verification.** New `Sysml2ParAttributeCheckerTest` (typo, valid name, external prefix, part outside the diagram, whole-part endpoint, nested path, unknown generalization, inherited attribute, no diagram, 441/443 do not overlap) and `ValidationServiceTest` (service, CLI output, `--strict` exit code).
- **Not fixed.** Nested paths `Part::sub::attr`, parts not in the diagram, external elements and expressions are not checked. Rendering is unchanged (the edge still ends on the border). No `--strict` promotion, no source line.

### Nacharbeit 115: layer hints inside self-contained packages of class, component and deployment diagrams

- **Why.** Nacharbeit 107 made `wrapColumns`, `sameLayer`, `first` and `last` act on the members of a self-contained package, but only for UML package diagrams; class, component and deployment diagrams with packages or nodes still reported `KUML-LAYOUT-W001` although they build the same kind of compound group.
- **Change.** `LayoutEffectMatrix.honouredInSelfContainedCompound` now lists `UML_PACKAGE`, `UML_CLASS`, `UML_COMPONENT` and `UML_DEPLOYMENT` (both options). No change in the bridge, the layout engine or the ELK mapper: the verification showed that all four kinds emit a flat `LayoutGroup(layoutAsCompound = true)` with `groupId` members, which is the shape `CompoundLayerScope` expects. W001 and W009 codes and texts are reused unchanged. A package or deployment node whose member has a relationship to an element outside it (including an association class, which is drawn outside the package), a deployment node with nested nodes, and a `sameLayer` group that mixes scopes keep reporting `KUML-LAYOUT-W001`. Diagrams without `wrapColumns`, `sameLayer`, `first` or `last` are laid out exactly as before (`withMemberLayerHints` returns the identical graph).
- **Docs.** `layout.adoc` (note 3, hint list), `uml-dsl.adoc` (layout of package diagrams).
- **Verification.** New `CompoundLayerBaselineTest` (geometry without hints, recorded before the change and unchanged after it), `CompoundLayerHintsAllKindsTest` (per kind: wrapColumns rows, sameLayer, first/last, members inside the frame, crossing relationship, nested deployment node, sub-package, association class, mixed-scope sameLayer, `validate`), shared `CompoundLayerFixtures`. `LayoutEffectMatrixTest` pins the four kinds. All 86 vault example SVGs were compared before and after the change and are byte-identical; a hand-made class and a deployment diagram with `wrapColumns = 2` were rendered through the CLI and show three rows of two.
- **Not fixed.** Nested packages and nodes are not honoured (a deployment node with nested nodes keeps W001); class and component diagrams flatten a sub-package into a sibling group, so it does not block the outer package. State frames, SysML 2 packages and C4 keep W001. The W001 text says "package" also for a deployment node.

### Nacharbeit 114: OKF alias to canonical id

- **Why.** `OKF-I-001` told users that a `type:` value is an alias but carried no machine-readable canonical id, and no way to migrate existed.
- **Change.** `OKF-I-001` findings (and the `workspace validate` JSON) now carry `canonicalId`; the suggestion names the replacement. New pure helper `OkfAliasFix.canonicalizeType` rewrites only the alias value of the `type:` line and preserves all other bytes, including CRLF; it is a no-op for canonical or unknown ids. Rendering is unchanged.
- **Verification.** `OkfAliasFixTest` (alias, canonical, unknown, no frontmatter, byte and CRLF preservation, quotes, body-only occurrence, idempotence, code fence), `OkfValidatorTest` and `WorkspaceCommandTest` (JSON shape).
- **Not fixed.** No automatic rewrite, CLI `--fix`, LSP code action or desktop action was added, because no OKF quick-fix mechanism exists yet; the helper is not wired anywhere. The finding line stays `1`.

### Nacharbeit 113: C4 warns about duplicate relationships

- **Why.** The C4 DSL accepts identical parallel relationships (they only get distinct ids), so a pasted duplicate drew two identical edges without any hint.
- **Change.** New warning `KUML-C4-W001`, reported once per group of relationships with the same source, target, direction, label, technology, bidirectional flag and description, with the occurrence count and the relationship ids, through the shared note-findings path: visible in `kuml validate` (category `c4`) and as a render warning. The drawing is unchanged; exit codes are unchanged (warning only, `--strict` does not promote it). No persistence or metamodel change.
- **Verification.** `C4DuplicateRelationshipsTest` (two, three, several groups, different label, technology, direction or description, empty, message without the description) and `C4DuplicateRelationshipCliTest` (validate finding and severity, clean and reversed models, script-built duplicates through the DSL, `validate` output and `--strict` exit status).
- **Not verified.** Intel Mac, Windows.
- **Not fixed.** Relationships that differ only in id or metadata count as duplicates; no automatic de-duplication; no source line (the model does not carry one); near-duplicates (case or whitespace differences) and hierarchy-aware duplicates (a relationship to a child versus its parent) are not detected.

### Nacharbeit 112: remaining activity degree rules as warnings

- **Why.** "Not fixed" of Nacharbeit 70: activity models that break the usual node degrees (a join that fans out, a decision with several inputs, a merge that fans out, an action with several outputs) rendered without any hint.
- **Change.** New activity warnings `ACT318` (join with more than one outgoing flow), `ACT319` (decision with more than one incoming flow), `ACT320` (merge with more than one outgoing flow) and `ACT321` (action with more than one outgoing flow, an implicit fork). They are warnings, so `kuml validate --strict` does not promote them, like `ACT316` and `ACT317`. Object and control flows both count; self-loops, flows leaving the diagram and interrupting flows (alternative abort edges) are ignored in the outgoing degree. No rendering, persistence or metamodel change.
- **Verification.** `Sysml2C2ActTest` (failing and passing case per rule, severity, element id, self-loops and out-of-diagram flows) and `ValidateCommandActTest` (CLI output, exit status 0, `--strict` stays at 0).
- **Not verified.** Intel Mac, Windows.
- **Not fixed.** Outgoing degree of call-behavior and send-signal nodes, degree of initial and final nodes, and decisions or merges with fewer than two outgoing or incoming flows are not checked. `ACT321` covers plain actions only.

### Nacharbeit 111: Service Blueprint warns about duplicate step ids

- **Why.** Duplicate step ids from JSON or OKF imports collapsed silently into one card in the blueprint geometry ("Not fixed" of Nacharbeit 80).
- **Change.** New warning `KUML-BP-W001`, reported once per duplicated id with the occurrence count, through the shared note-findings path: visible in `kuml validate` (category `blueprint`) and as a render warning. The drawing and the default output are unchanged; exit codes are unchanged (warning only). No persistence or metamodel change.
- **Verification.** `BlueprintDuplicateIdsTest` (two, three, several duplicated ids, clean, empty, message, cross-kind ids) and `BlueprintDuplicateStepIdCliTest` (validate finding, severity, no step name in the message, clean model, script-built model).
- **Not verified.** Intel Mac, Windows.
- **Not fixed.** The duplicate steps are still drawn as one card; no automatic id repair; the source line is unknown for imports; ids shared between a step and a phase or actor are not checked.

### Nacharbeit 110: AI editing tools mark an explicit multiplicity

- **Why.** `add_association` built association ends without the explicit-multiplicity flag, so a `1` set by the AI was silently not drawn ("Not fixed" of Nacharbeit 79).
- **Change.** An end is marked explicit if and only if the tool argument is non-blank; no argument or a blank one stays unlabelled. The code generation tool's `uses` association is unchanged (its `1..1` is a programmatic default). No metamodel or persistence change; older documents load unchanged.

### Nacharbeit 109: SysML 2 DSL printer keeps attribute defaults

- **Why.** The SysML 2 DSL printer wrote a `// TODO` comment and dropped `AttributeUsage.defaultExpression`, so the desktop round trip and AI patches lost attribute defaults ("Not fixed" of Nacharbeit 72).
- **Change.** The printer emits the default as a named argument after `multiplicity` and before `derived`: the literal flag or a free-text expression prints as `defaultLiteral = "..."`; `<n>[<symbol>]` prints as `default = dev.kuml.sysml2.units.UnitValue(...)` (fully qualified, so no imports and no clash with `kotlin.Unit`); a canonical numeric prints as `default = <Double>` (`NaN` and infinities as `Double.NaN` etc.). Only text that round-trips through `Double.toString()` is printed numerically. Free text gains the literal flag on reparse (documented in the class KDoc). Output without defaults is unchanged. All strings go through the escaping `quote()`. No persistence or metamodel change.
- **Verification.** New printer tests (unit and numeric forms, `km/h`, `°C`, unknown unit symbol with quote, escaping and injection attempt, derived order, NaN, free text, no-default model) and `Sysml2AttributeDefaultRoundTripTest` (print, reparse, compare `defaultExpression` and metadata, render, check text).
- **Not verified.** Intel Mac, Windows, a real desktop run.
- **Not fixed.** The printed unit form is verbose; `5.Pa` with imports was not chosen.

### Nacharbeit 108: desktop ERM preview and OKF vocabulary 1.1

- **Why.** The desktop workspace preview refused ERM documents with a "not yet supported" message, and a document whose `type:` the vocabulary did not know (short SysML 2 names, C4 landscape/deployment/dynamic) showed up as unknown although its diagram rendered.
- **ERM preview.** ERM renders in the desktop workspace preview for all four notations. The notation-specific layout graph, size provider, spacing hints and constraint check now live in one shared `ErmRenderPlan` (layout bridge); the CLI `renderErm` uses it too, so both paths cannot drift. The `previewErmUnsupported` string and the preview short-circuit are removed.
- **OKF vocabulary 1.1.** Three new types: `C4DeploymentDiagram`, `C4DynamicDiagram`, `C4LandscapeDiagram` (since `1.1`; `kuml workspace convert --to okf` now maps these C4 kinds instead of reporting `OKF-C-003`). New `aliases` field per type (JSON contract and `OkfType`): `Sysml2Bdd`, `Sysml2Ibd`, `Sysml2InternalBlockDiagram`, `Sysml2Stm`, `Sysml2Act`, `Sysml2Seq`, `Sysml2Uc`, `Sysml2Req`, `Sysml2Par`, `UmlInteractionOverview`, `UserJourney` resolve to their canonical type when read. New `OkfSeverity.INFO` and finding `OKF-I-001` for an alias (no auto-rewrite, never an error under `strictVocabulary`).
- **Desktop.** The tree tooltip names the diagram type (the canonical id also for an alias) and quotes the raw value of an unknown type; the type dropdown shows the canonical id for an alias and offers only canonical ids.
- **Verification.** 17 fixtures (every alias, the new C4 types, three ERM notations incl. a note with a placement hint) are scanned, typed and rendered through the desktop pipeline (`WorkspaceTypeFixturesRenderTest`); `ErmRenderPlanTest`; vocabulary contract tests for aliases; validator tests for `OKF-I-001`.
- **Not fixed.** An alias in the file is not offered a one-click "normalise to canonical id". ERM has no LaTeX export, so the desktop LaTeX button stays off for ERM.

## [0.58.0] — 2026-11-18

### Highlights

- **Steerable note placement.** A note's `placement` hint (ABOVE, BELOW, LEFT, RIGHT, NEAR) is honoured in UML, C4, SysML 2, ERM, sequence diagrams, BPMN annotations and Service Blueprint, in SVG and in the LaTeX/TikZ export of UML, C4, SysML 2, BPMN and Service Blueprint. Anchor lines of notes in Service Blueprint and sequence diagrams are drawn; note tone colours can be overridden per theme. A hint that cannot be met gives the default position and `KUML-NOTE-W004`. LaTeX does not cover UML sequence or ERM (no LaTeX renderer there) or the SysML 2 sequence fallback; in the BPMN process view hints are honoured only outside the flow. The hint is not part of exchange formats (BPMN XML).
- **Hierarchical layout per group.** A self-contained group can get its own flow direction (`boundaryDirection`, pilot: C4 boundary) and its own layer hints (`wrapColumns`, `sameLayer`, `first`, `last`, pilot: UML package diagram). `boundaryDirection` acts only in C4 container and component diagrams and only when no relationship crosses the boundary; otherwise the picture is unchanged and `KUML-LAYOUT-W009` (system context: `KUML-LAYOUT-W001`) says so. The layer hints work only for UML package diagrams whose members have no relationship crossing the package border and no nested packages (`first`/`last` count within the package); other compound groups keep `KUML-LAYOUT-W001`. Default output without hints is unchanged.
- **Layout hints reported honestly.** `wrapColumns` and `sameLayer` change nothing for members of a C4 boundary or of a package/node/frame in UML class, component, deployment, state and SysML 2 package diagrams; they are now reported as `KUML-LAYOUT-W001` instead of being dropped silently (the UML package pilot above is the exception). Block definition diagrams: `wrapColumns` and `direction = Up` already worked and are now covered by tests. Hub edges of block definition diagrams are drawn as an orthogonal fan.
- **UML class diagrams.** Behaviour change: the general class of a generalisation is now drawn above its specialisations by default (before, it was below), so existing diagrams can look different. The visibility mark default and the opt-in enumeration type edge (`attributeTypeEdges = true`) are now documented and tested. PAR binding lanes get readable spacing.
- **Documentation.** The layout-effect table in the handbook is kept in sync with the code by a test; the `sameLayer`, `first` and `last` block keywords are documented.
- **kUML Desktop for Windows.** The MSI installer is part of this release and carries the real version number `0.58.0`. Upgrade note: anyone who installed an earlier kUML Desktop MSI (shown as version `56.0.0`) has to uninstall it once, because Windows treats `0.58.0` as older than `56.0.0`. The MSI is not code-signed, so Windows SmartScreen may show a warning. The WinGet and Chocolatey desktop packages follow after the release.
- **Release size.** Breaking for JS/Wasm consumers: `dev.kuml:*-js` and `*-wasm-js` artifacts are no longer published to Maven Central. This cuts a release from about 2,880 to about 2,200 files; the target of about 1,400 was missed.

Details per change follow below.

### Nacharbeit 107: layer hints inside self-contained packages (pilot: UML package diagram)

- **Why.** Wave 1 (Nacharbeit 106) gave a self-contained compound group its own direction. `wrapColumns` and `sameLayer` still did nothing for the members of a package and were reported as `KUML-LAYOUT-W001`, because ELK ignores layer hints below an `INCLUDE_CHILDREN` root.
- **Spike.** In a compound with `HIERARCHY_HANDLING = SEPARATE_CHILDREN` ELK 0.12.0 honours partitions (wrap, sameLayer) and layer constraints (first, last): rows are ordered, members and edges stay inside the frame, edge ends sit on the node borders, an outside-node-to-anchor edge works, root partitioning still works beside a separate compound, a crossing edge still throws. Pinned by `GroupLayerHintsSpikeTest`.
- **Change.** `LayoutGroup.memberLayerHints` (default `false`, output unchanged). `crossingEdgeOf` (layout API) is the shared self-containment test. `HintsMapper.applyCompoundLayerStrategy` lets a flagged, self-contained group without nested groups lay out its children separately (direction, edge routing, label spacing and model order are copied, partitioning is switched on) and the warning `hint.ignored.layerInCompound` disappears for it. The bridge flags groups from the user's spec only (`withMemberLayerHints`), so the automatic aspect iteration never changes default output. `LayoutEffectMatrix.honouredInSelfContainedCompound` (UML_PACKAGE: wrapColumns, sameLayer). `CompoundLayerScope` lets `validate`, `kuml validate` and `kuml render` report W001 only for a package that has a crossing relationship or nested packages (the message names the package and the relationship), or for a `sameLayer` group that mixes scopes.
- **Fix (review).** `wrapColumns` rows are counted per package (the members of a self-contained package form their own layering), not over the whole diagram, so a class declared before the package no longer shifts its rows. A `sameLayer` group with an unknown id no longer reports the mixed-scope `W001`.
- **Docs.** `layout.adoc` (note 3, hint list), `uml-dsl.adoc` (Layout of package diagrams).
- **Verification.** New `GroupLayerHintsSpikeTest`, `GroupLayerHintsTest` (engine), `UmlPackageLayerHintsTest` (bridge, end to end), matrix and `ValidationServiceTest` cases. Existing pin tests (`CompoundLayoutOptionsTest`, `ElkPortsAndLayerHintsTest`, `C4ContainerLayoutOptionsTest`) are unchanged.
- **Not fixed.** Only UML package diagrams (extended to class, component and deployment diagrams in Nacharbeit 115); state frames, SysML 2 and C4 keep W001. Nested groups are not honoured. `first`/`last` count within the package. The direction path of Nacharbeit 106 does not copy the root edge options onto separate compounds (possible follow-up).

### Nacharbeit 106: own flow direction of a group (pilot: C4 boundary)

- **Why.** A group (boundary) always followed the diagram direction. Wanted: a component view laid out left to right inside a boundary while the diagram flows top to bottom.
- **Spike.** ELK 0.12.0 honours a compound's own `DIRECTION` when that compound sets `HIERARCHY_HANDLING = SEPARATE_CHILDREN` while the root uses `INCLUDE_CHILDREN`: members flow in the group direction, edges and members stay inside the frame, a `minSize` re-layout still meets the size. An edge crossing the group border (or ending at the group anchor itself) makes ELK throw `UnsupportedGraphException`, so the property is never set for such a group. Pinned by `GroupDirectionSpikeTest`.
- **Added.** `LayoutGroup.direction` (default `null`, output unchanged); `HintsMapper` sets the direction only for a self-contained compound group and otherwise reports `group.direction.crossEdges` (first crossing edge in declaration order). DSL `layout { boundaryDirection = Right }` (`LayoutSpec.boundaryDirection`, `LayoutOption.BOUNDARY_DIRECTION`) for C4 container and component diagrams; the engine warning is reported to the user as `KUML-LAYOUT-W009` (once). A system context diagram has no boundary and reports `KUML-LAYOUT-W001`. When a relationship crosses the boundary the picture is identical to the one without the keyword.
- **Docs.** `layout.adoc` (C4 note, W009), `c4-dsl.adoc`.
- **Verification.** New `GroupDirectionSpikeTest`, `GroupDirectionTest` (members ordered, inside the frame, `minSize`, crossing edges identical to no direction, anchor edge, no direction = no change) and `C4BoundaryDirectionTest` (component diagram end to end, crossing container diagram identical with one W009, system context W001, validate).
- **Not fixed.** Only C4 uses the group direction; other compound kinds (UML package, state frame) could follow. The direction needs a self-contained group; mixed groups keep the diagram direction.

### Nacharbeit 105: the LaTeX BPMN renderer honours the placement hint

- **Why.** Not fixed of Nacharbeit 104a: the BPMN LaTeX output (process and collaboration) ignored `placement`.
- **Change (collaboration).** `BpmnNoteLayoutBridge` builds a synthetic `LayoutResult` from the `BpmnCollaborationLayout` plan (groups per pool and lane, flow node boxes, sequence flows, the default note rows as fixed obstacles) and runs the SVG rule `BpmnNotePlacement.placeCollaboration` on it, so hinted notes (side hint, drawn flow node as target) sit inside the lane of the anchor or outside all pools. The placer reports `KUML-NOTE-W004` itself (once, with the script line). Placed notes are drawn at absolute coordinates with a dotted line to the target; every other note keeps its row below the pools. Band widths (25/20 pt against 30/24 px) and node widths are estimates and only make the placer more conservative.
- **Change (process).** The process view has no geometry, so a hint is honoured outside the flow by TikZ anchors: ABOVE (and no hint, NEAR) is the existing tier above, BELOW a mirrored tier under the flow, LEFT/RIGHT columns beside it, vertically centred on the first drawn anchor. The base coordinates of all used sides are taken before any note is drawn. A side hint without a drawn anchor, or a stack cut by the size limit, is reported as `KUML-NOTE-W004` through `NotePlacementMissCollector`. Output without a hint, with NEAR, and with ABOVE is byte-identical to before.
- **Docs.** `bpmn-dsl.adoc` (hint paragraph, LaTeX collaboration section), `uml-dsl.adoc` (table row; the false remark that BPMN collaborations have no association line is removed).
- **Verification.** New `BpmnNoteHintTikzTest` (process: ABOVE/NEAR byte-identical, BELOW descending stack, LEFT/RIGHT columns, anchorless side hint reports one miss without note body, size-limit truncation reports; collaboration: NEAR identical, ABOVE above the pools, BELOW below the anchor, LEFT/RIGHT at most one miss, undrawn target keeps the row without a warning). `NotePlacementHintLatexTest` gained UML and SysML 2 cases (honoured hint silent, blocked hint reaches the collector). New `NotePlacementHintLatexCliTest` (CLI latex path: W004 for an anchorless LEFT hint, none for honoured hints and NEAR). A PDF build test compiles hinted BPMN process and collaboration documents with pdflatex.
- **Not fixed.** The process view does not avoid neighbours inside the flow (hints are honoured outside it only), and a LEFT/RIGHT column can in theory meet the tier above for very tall notes. The SysML 2 sequence LaTeX fallback (plain rectangles) cannot evaluate a hint. UML sequence and ERM have no LaTeX renderer.

### Nacharbeit 104a: the LaTeX Service Blueprint renderer honours the placement hint

- **Why.** Several "Not fixed" lines say the LaTeX renderer does not evaluate the placement hint. UML, C4 and SysML 2 LaTeX already go through the shared placers (and so report `KUML-NOTE-W004`); Service Blueprint LaTeX did not.
- **Change.** The Blueprint column rule moved from `BlueprintGeometry` (SVG) into the shared, unit-neutral `ColumnNoteHint` (layout bridge); the SVG renderer calls it, output unchanged. `BlueprintNoteTikz.place` uses it too: an ABOVE/BELOW hint puts the note next to its first drawn anchor card (never above the stack bottom), RIGHT always holds, LEFT and an impossible side are reported through `NotePlacementMissCollector` as `KUML-NOTE-W004` (`placed` RIGHT for LEFT). Notes without a hint or with `NEAR` take the old stacking (byte-identical).
- **Verification.** New `NotePlacementHintLatexTest` (Blueprint: BELOW honoured, RIGHT unchanged, LEFT/ABOVE miss without note body, NEAR equals no hint; C4 LaTeX: honoured hint silent, impossible hint reaches the collector). Existing SVG Blueprint, layout-bridge and LaTeX suites unchanged and green.
- **Not fixed.** BPMN LaTeX (process and collaboration) still ignored the hint here; resolved in Nacharbeit 105. The SysML 2 sequence LaTeX fallback (plain rectangles) cannot evaluate a hint. UML sequence and ERM have no LaTeX renderer.

### Nacharbeit 103: BPMN text annotations honour the placement hint

- **Why.** Not fixed of Nacharbeit 102: BPMN text annotations accepted `placement` but ignored it and reported `KUML-NOTE-W005`.
- **Change.** New `BpmnNotePlacement` (layout bridge). A text annotation with a side hint (ABOVE/BELOW/LEFT/RIGHT) and a resolvable anchor is taken out of the ELK result together with its association edges and placed by `NotePlacer` with the strict lane rules: inside one lane (leaf lane, pool without lanes, or outermost expanded sub-process in a process diagram), 16 px from its border and clear of the pool/lane title band, or outside all pools, 24 px away. Obstacles: nodes (events and gateways extended by their external label), group frames, title bands (left band for horizontal pools, top band for vertical ones), edges and earlier notes; pool phantom nodes are no obstacles. Pool anchors are resolved through the pool rectangle. A hint that no position satisfies gives the default placement and `KUML-NOTE-W004` with the script line. `Sysml2NotePlacement.obstaclesOf` got an optional `groupTitle` parameter (default: unchanged). Wired into `KumlSvgRenderer` for process and collaboration diagrams. `NoteChecks.placementIgnored` is removed: `KUML-NOTE-W005` stays defined but is no longer emitted. Annotations without a hint (or NEAR) leave the layout unchanged (byte-identical output). Handbook: `uml-dsl.adoc`, `validate.adoc`, `bpmn-dsl.adoc`.
- **Verification.** New `BpmnNotePlacementHintTest` (hand-built layouts, no fonts: each side in a process, BELOW outside the pools, RIGHT inside a pool clear of the title band, impossible ABOVE gives one miss with source line, pool anchor, NEAR/no hint unchanged, determinism); `NotePlacementHintCliTest`: BPMN process and collaboration moved to the evaluating families (no W005, NEAR byte-identical to no hint, a side hint moves the note).
- **Not fixed.** A note can land in another lane or pool than its anchor when the requested side is free there. Lanes and pools do not grow for a note. Nested expanded sub-processes can be crossed. Vertical pools are handled through the top band without tests of their own. The LaTeX renderer does not evaluate the hint. Choreography and conversation diagrams draw no notes.

### Nacharbeit 102: sequence diagram notes honour the placement hint

- **Why.** Not fixed of Nacharbeit 101: notes in SysML 2 and UML sequence diagrams accepted `placement` but ignored it and reported `KUML-NOTE-W005`.
- **Change.** `SeqNotePlacer` runs the hint as a filter in front of its unchanged search. LEFT/RIGHT restrict the columns (one anchor: inner column then margin on that side, overriding the sticky side of a sibling note; several anchors: that margin only). ABOVE/BELOW keep all columns but one vertical direction, in a window that starts at the smallest shift clearing the anchor row (the whole anchor span for BELOW) by the new `SeqNotePolicy.hintRowGap` (12 px, smaller than the 16 px clearance because a lifeline anchor line needs 6 px of stem at both ends), so tall notes still fit. The hint is evaluated on the final plan; a miss goes to `NotePlacementResult.hintNotHonoured` and is reported as `KUML-NOTE-W004` (SysML 2 with source line, `placed` ABOVE/BELOW only if the note really clears the row, otherwise NEAR). A note without a resolvable anchor sits in the right margin: RIGHT counts as honoured. `NoteChecks` reports `KUML-NOTE-W005` for BPMN only. Notes without a hint (or NEAR) take exactly the old code path. Handbook: `uml-dsl.adoc`, `validate.adoc`, `sysml2.adoc`.
- **Verification.** New `SeqNoteHintTest` (columns, sticky override, crossings, ABOVE/BELOW, tall notes, several anchors, impossible hint, determinism, NEAR equals no hint); SEQ and UML sequence moved to the evaluating families of `NotePlacementHintCliTest` (NEAR byte-identical to no hint, no W005, one W004 for ABOVE on a message note); existing SEQ tests unchanged.
- **Not fixed.** BPMN keeps W005. ABOVE on a message anchor and ABOVE with anchors at different heights can never be honoured (no anchor line from above): W004. ABOVE/BELOW are not searched beyond the existing 3-row window (counted from the minimum shift). UML sequence misses have no source line (`UmlComment` carries none). The LaTeX renderer does not evaluate the hint.

### Nacharbeit 101: Service Blueprint notes honour the placement hint

- **Why.** Not fixed of Nacharbeit 100: Service Blueprint notes (`note(...)`) accepted `placement` but ignored it and reported `KUML-NOTE-W005`.
- **Change.** The blueprint grid has no free space beside the cards, so the hint is evaluated inside the note column against the first anchor card (`BlueprintGeometry`): ABOVE puts the note entirely above that card, BELOW entirely below it, RIGHT and NEAR keep the default. LEFT can never be honoured; ABOVE fails when earlier notes or the top of the grid leave no room. A miss gives the default or pushed-down placement and `KUML-NOTE-W004` (with source line). Free-standing notes and output without a side hint are unchanged. `NoteChecks` no longer reports W005 for Service Blueprint. Handbook: `blueprint-notes.adoc`, `uml-dsl.adoc` (table), `validate.adoc`.
- **Verification.** New `BlueprintNotePlacementHintTest`; Service Blueprint moved to the evaluating families of `NotePlacementHintCliTest`.
- **Not fixed.** SEQ (SysML 2 and UML) and BPMN still ignore the hint (W005). SEQ followed in Nacharbeit 102.

### Nacharbeit 100: ERM notes honour the placement hint

- **Why.** Not fixed of Nacharbeit 99: ERM notes (`note(...)`) accepted `placement` but ignored it and reported `KUML-NOTE-W005`.
- **Change.** New `ErmNotePlacement` (layout bridge). ERM notes are ELK nodes; a note with a side hint (ABOVE/BELOW/LEFT/RIGHT) and at least one resolvable anchor is taken out of the ELK result together with its note-link edges and placed by `NotePlacer` against the finished layout, like C4, SysML 2 and UML notes. For Chen the link targets are mapped to the prefixed layout nodes (`chen-entity::` / `chen-view::`). A hint no free position can satisfy gives the default placement and `KUML-NOTE-W004` (with source line). Notes without a hint (or `NEAR`) and notes without a resolvable anchor are untouched, so output without a side hint is byte-identical. Wired once into `KumlSvgRenderer.toSvg` (ERM) for all four notations; `NoteChecks` no longer reports W005 for ERM. Handbook: `erm-dsl.adoc`, `uml-dsl.adoc` (table), `validate.adoc`.
- **Verification.** New `ErmNotePlacementHintTest` (hand-built layouts, no fonts). Added ERM note SVG tests and an ERM case in `NotePlacementHintCliTest`. `./gradlew clean check detekt ktlintCheck` (see the run notes of the branch).
- **Not fixed.** SEQ (SysML 2 and UML), Blueprint and BPMN still ignore the hint (W005). There is no LaTeX ERM renderer. The hint is not part of any exchange format. Edge labels are not obstacles for ERM notes.

### Nacharbeit 99: UML notes honour the placement hint

- **Why.** Not fixed of Nacharbeit 98: UML notes (`comment(...)`) accepted `placement` but ignored it and reported `KUML-NOTE-W005`.
- **Change.** New `UmlNotePlacement` (layout bridge). UML notes are ELK nodes; a note with a side hint (ABOVE/BELOW/LEFT/RIGHT) and at least one resolvable anchor is now taken out of the ELK result together with its comment-link edges and placed by `NotePlacer` against the finished layout, like C4 and SysML 2 notes. A hint no free position can satisfy gives the default placement and `KUML-NOTE-W004`. Notes without a hint (or with `NEAR`), without a resolvable anchor, and every UML sequence diagram are untouched, so output without a side hint is byte-identical. Wired into `KumlSvgRenderer.toSvg` and `KumlLatexRenderer.toLatex`. `NoteChecks` now reports W005 for UML only for sequence diagrams. Handbook: `uml-dsl.adoc` table, `validate.adoc` W005 family.
- **Verification.** New `UmlNotePlacementHintTest` (hand-built layout, no fonts: each side, no-hint/NEAR unchanged, unresolvable anchor, W004 once, sequence untouched, determinism). `NotePlacementHintCliTest`: UML class diagram moved to the evaluating families (no W005, `NEAR` byte-identical, ABOVE differs from BELOW); the ignoring "UML" family is now the UML sequence diagram.
- **Not fixed.** SEQ (SysML 2 and UML), Blueprint, BPMN and ERM still ignore the hint (W005). Edge labels are not obstacles for UML notes (no label estimate), so a note can sit on a label.

### Nacharbeit 98: C4 notes honour the placement hint

- **Why.** `note(..., placement = NotePlacement.X)` was accepted in C4 but ignored, and a side hint was reported as `KUML-NOTE-W005` (Not fixed (1) of Nacharbeit 90: the C4 placer would accept it with little work).
- **Change.** `C4NotePlacement` passes `placement` of the model note to `NotePlacer` and reports hints that could not be honoured as `KUML-NOTE-W004` (source line from `model.notes`, via `NotePlacementMissCollector`), like the SysML 2 placer. `NoteChecks.placementIgnored` no longer lists C4, so neither `validate` nor `render` report W005 for C4; it now reads "SysML 2 (except SEQ) and C4 evaluate the hint; SEQ, BLUEPRINT, BPMN, ERM and UML ignore it". Handbook: `c4-dsl.adoc`, `uml-dsl.adoc` (table) and `validate.adoc` (W005 family list). The DSL needed no change. LaTeX and SVG output of C4 diagrams with a side hint may change; diagrams without a hint or with `NEAR` are byte-identical.
- **Verification.** New `C4NotePlacementHintTest` (layout bridge, hand-built layout, no fonts): each side lands on its side with no miss; a blocked side gives the default placement and exactly one W004 with note id and source line; two runs are equal; `NEAR` and no hint give the same layout; one W004 per missed note. `NotePlacementHintCliTest`: C4 moved from the ignoring family list to its own test (no W005, `NEAR` byte-identical to no hint, a side hint moves the note and keeps the SVG valid).
- **Not fixed.** SEQ, Blueprint, BPMN, ERM and UML still ignore the hint (W005). This closes Nacharbeit 90 Not fixed (1) for C4 only.

### Nacharbeit 97: wrapColumns and sameLayer inside compound groups of UML and SysML 2 package diagrams

- **Why.** Not fixed (2) of Nacharbeit 96: UML package diagrams and other arts that draw members inside a compound group were not checked, so `wrapColumns` and `sameLayer` could still be ignored without a warning there.
- **Change.** Measured first, then the rule of Nacharbeit 96 was widened. `LayoutEffectMatrix.ignoredInsideCompound` now lists `wrapColumns` and `sameLayer` for `UML_CLASS`, `UML_PACKAGE`, `UML_COMPONENT`, `UML_DEPLOYMENT`, `UML_STATE` and `SYSML2_PKG` (besides `C4`). `LayoutSpecRunner` and `ValidationService` needed no logic change (the lookup was already per kind; `kuml validate` builds the same layout graph as the render); only the message wording says "package, node or system boundary" instead of "system boundary". Layout and hints are unchanged, so every drawing stays byte-identical. Handbook: note 3 under the keyword table (rows UML and SysML 2 point to it), a sentence next to the layer-hint rules.
- **Finding.** A/B probe with the real ELK engine, six members in the group, `wrapColumns = 2` and `sameLayer` of the first and last member, fixed node sizes (member bounds with versus without the option): UML class with package, UML package, UML component with package, UML deployment with a nested node, UML state machine, SysML 2 package diagram all give identical member positions for both options (dead, now W001). Elements outside the package still move (they are root-level nodes). A control graph without a package changes under `wrapColumns = 2`. The handbook claim that UML state machines centre `sameLayer` members does not show in the layer assignment either; for the states of one machine both options are dead.
- **Verification.** `./gradlew clean :kuml-renderer:kuml-layout-bridge:check :kuml-cli:check detekt ktlintCheck --no-build-cache --rerun-tasks` BUILD SUCCESSFUL in 5m 7s; `kuml-layout-bridge` 898 tests, `kuml-cli` 851 tests, 0 failed, 0 skipped (result XMLs), detekt and ktlint clean. New `CompoundLayoutOptionsTest` (6 kinds times 3 tests plus control and matrix checks), `C4ContainerLayoutOptionsTest` (the "keyed on C4 only" test now keys per kind), `LayoutEffectMatrixTest`, `ValidationServiceTest` (package script: W001 once per option, none without package or option), `LayoutBlockConformanceTest` (SysML 2 package script now expects the wrapColumns W001).
- **Not fixed.** (1) A real fix needs a hierarchical per-group layout, a feature of its own. (2) Arts that draw compounds but were not measured (UML object, composite structure, profile, activity, BPMN, SysML 2 IBD) are not in the rule; SysML 2 requirement groups, the use-case system boundary and activity lanes use a grid of their own and have no W001, but no positive test was added for them in this wave. (3) The engine-side `hint.ignored.layerInCompound` remains a separate warning of the engine. (4) Nacharbeit 96 "Not fixed (2)" (UML package diagrams) is done by this entry; its text is left as written.

### Nacharbeit 96: wrapColumns and sameLayer in C4 container diagrams

- **Why.** Not fixed of Nacharbeit 87: the effect matrix and the handbook said `acts` for C4, but in a container diagram `wrapColumns` and `sameLayer` changed nothing inside the system boundary and gave no warning.
- **Change.** Honest variant, no layout change. `LayoutEffectMatrix.ignoredInsideCompound` (C4: `wrapColumns`, `sameLayer`) records the knowledge once; `LayoutSpecRunner.ignoredOptions`, `noEffectFindings` and `validate` take `compoundMembers` (default `false`) and report `KUML-LAYOUT-W001` for these two options when the diagram has nodes inside a compound group. The render path derives it from the graph (`hasCompoundMembers`), `kuml validate` (`ValidationService`) passes it from the same graph. The matrix cells and the handbook table cells are unchanged (system context diagrams still honour both); handbook note 1 now says what acts where. Hints and the engine input are untouched, so existing output is byte-identical.
- **Finding.** Cause (read from code): the bridge puts the containers into one `layoutAsCompound` group; `withSpec` writes `layerIndex` on all nodes, but `HintsMapper.applyLayerStrategy` only activates partitioning on the root and counts root children, so the layer index of compound members is dead, and ELK layered with `INCLUDE_CHILDREN` (needed to route edges to the boundary) does not apply layer constraints to nested nodes. Measured: containers keep identical bounds with and without `wrapColumns` or `sameLayer`; an external system outside the boundary can move (root-level node with a layer index), so the wording is "elements inside the system boundary", not "whole diagram". The 45-minute spike of enabling partitioning on the compound was not run: it needs `SEPARATE_CHILDREN`, which loses the routing to the boundary that V11.x introduced.
- **Verification.** `./gradlew clean :kuml-renderer:kuml-layout-bridge:check detekt ktlintCheck --no-build-cache` (counts below). New `C4ContainerLayoutOptionsTest` (real ELK engine, fixed node sizes, geometry only): one W001 per option, two for both, none for `first`/`last`/`direction`, system context `wrapColumns` adds rows and is not reported, containers unchanged by the options, no findings without options, determinism, `validate` with and without `compoundMembers`, rule keyed on C4 only. `LayoutEffectMatrixTest` gained a subset check for `ignoredInsideCompound`.
- **Not fixed.** (1) A real fix needs a hierarchical per-group layout (like the requirement group grid), a feature of its own. (2) UML package diagrams also use compound groups; whether `wrapColumns` acts there was not checked and the rule is keyed on C4 only.

### Nacharbeit 95: block definition diagrams with direction = Up

- **Why.** `Up` is the natural direction for inheritance in a block definition diagram (the general block below its specialisations). Check the generalisation bus, the hub fan (hub as source and as target) and the allocation docking with `direction = Up`.
- **Finding.** The passes already handle `Up` (`BottomToTop`): no probe failed. **No production code was changed**; this entry adds tests and one handbook sentence only. The effect matrix needed no change.
- **Verification.** New `BddDirectionUpTest` (geometry only, no fonts): hub as source with 8 edges crosses no foreign box and stays inside the diagram plus 30 px; the edges start at the hub top and end at the block bottoms; hub as target with 6 edges ends on the hub top or bottom, at least 6 px apart; parallel segments keep 6 px apart (the bus shares its trunk by design); the generalisation bus with 5 children puts the general block below, ends the trunk at its top and the child ends at the child bottoms; `wrapColumns = 3` with 8 blocks gives at least 3 rows without crossings; two runs are identical; `BddAllocationDocking` returns the result unchanged for `Up` and `Down` and changes the edge for `LeftToRight`; a Down bus keeps its geometry. Command `./gradlew clean :kuml-renderer:kuml-layout-bridge:check detekt ktlintCheck --no-build-cache`: 866 tests in the module, 0 failed, 0 skipped (9 of them new).
- **Not fixed.** (1) The allocation docking is a no-op for `Up` and `Down` by design (the edges keep the engine route); a vertical docking would be a feature of its own. (2) A rotated aspect candidate (`BottomToTop` becomes `RightToLeft`) was not tested separately for `Up`. (3) The allocation probe uses a hand-built graph, not a DSL model.

### Nacharbeit 94: wrapColumns for block definition diagrams (wide hub fans)

- **Why.** Check whether `wrapColumns` gives a usable result on a block definition diagram where one block has many edges (hub fan), after the hub-fan pass of Nacharbeit 86.
- **Finding.** The effect matrix (`SYSML2_BDD` takes every option) and the handbook table already say `acts`; no cell and no W001 rule needed a change. `wrapColumns` reaches the layered engine as explicit layer indices and the hub-fan pass then draws the edges to the later rows through the gaps between columns. **No production code was changed**; this entry adds tests and one handbook sentence only.
- **Verification.** New `BddHubFanWrapColumnsTest` (geometry only): 8 children with `wrapColumns = 3` give at least 3 rows of at most 3 blocks and no edge crosses a foreign box; `wrapColumns = 1` gives 8 rows, no crossings and parallel segments at least 6 px apart; all four directions with `wrapColumns = 3` stay crossing free and inside the diagram plus 30 px; two runs are identical; a hub that is the target ends every edge on the hub with ends 6 px apart; the spec check reports `wrapColumns` as ignored only for sequence diagrams. Without `wrapColumns`, and with `wrapColumns` of 8 or 12 for 8 children, edges and node bounds equal the unwrapped layout. `./gradlew clean :kuml-renderer:kuml-layout-bridge:jvmTest --tests '*BddHubFan*' --tests '*LayoutEffectMatrix*' --no-build-cache`: green. Module gate `./gradlew clean :kuml-renderer:kuml-layout-bridge:check detekt ktlintCheck --no-build-cache --rerun-tasks`: BUILD SUCCESSFUL in 16 s, 857 test cases in the module's result files, 0 failures, 0 skipped (ktlint found style findings in the new test first, fixed with `ktlintFormat`). Other modules were not built, because no production code changed.
- **Not fixed.** (1) `wrapColumns` at or above the child count does not produce one row: the engine's aspect-ratio wrap (5 + 3 for 8 children) still applies; `maxWidth` or a smaller `n` is needed. (2) For a hub that is the target of the edges (hub below all rows), the engine's edges run in an outer corridor slightly more than 30 px beyond the boxes; the bounds check is therefore not asserted there. (3) `direction = Up` was checked only through the generic crossing test of all four directions, not visually. (4) Edge labels are still placed by the renderer; no PNG was rendered for this change.

### Nacharbeit 93: layout-effect table in the handbook kept in sync by a test

- **Why.** The table `Keyword by diagram family` in `layout.adoc` was maintained by hand next to `LayoutEffectMatrix`; the KDoc said "no test compares them".
- **Change.** New `LayoutEffectMatrixDocSyncTest` in `kuml-layout-bridge`: it parses the table, maps each family row to its `SpecDiagramKind`s (the UML and SysML 2 "all except" rows are derived from the enum, so a new kind lands there automatically) and lists every row/column cell that differs from the matrix. A second test checks that every diagram art is covered by exactly one row and that the doc rows equal the test's family list. KDoc of `LayoutEffectMatrix` adjusted. No change to `layout.adoc` was needed: doc and matrix agreed.
- **Verification.** `./gradlew clean :kuml-renderer:kuml-layout-bridge:jvmTest --tests '*LayoutEffectMatrix*' --no-build-cache --rerun-tasks`: BUILD SUCCESSFUL, DocSync 2 tests and `LayoutEffectMatrixTest` 6 tests, 0 skipped, 0 failures. Mutation probe (one `W001` cell of the sequence row changed to `acts`, then reverted): the test failed with the differing cell named. `:kuml-renderer:kuml-layout-bridge:ktlintCheck detekt`: BUILD SUCCESSFUL (a full `clean check` was not run for this small wave).
- **Not fixed.** `labelMaxWidth`, `showSubjectEdges` and `actorSide` are not in the table and not checked; per-kind additions (e.g. `SYSML2_STM` with `labelMaxWidth`) are not represented; notes 1 and 2 in the doc are not checked; the family-to-kind mapping in the test is maintained by hand (a new kind is caught by the "all except" derivation or the coverage test).

### Nacharbeit 92: anchor lines of notes in Service Blueprint and sequence diagrams

- **Why.** Remaining list PAL wave 3, section A, N3: anchor lines that run through foreign shapes. Measured first with the freshly built CLI on neutral scratch examples (a Blueprint with 4 lanes-times-cards and 4 notes, two SEQ diagrams with 4 to 5 lifelines), then fixed where the numbers showed a defect.
- **Measurement (before, after).** K1 = anchor-line segments through a foreign card (Blueprint) or lifeline (SEQ), 1 px inside counts; K2 = smallest distance of parallel anchor-line stretches that overlap by more than 2 px; K3 = anchor-line segments through a label text box (estimated at 6 px per character, logged only). Blueprint: K1 3 -> 0, K2 0.0 -> 6.0 px (0.0 both times if the shared note gutter is included, see below), K3 19 -> 16. SEQ with a note on the second of four lifelines (`seq2`): K1 3 -> 2 (each of the two notes now crosses one lifeline instead of two). SEQ `seq1` (a note on two lifelines two apart, one on a stem): K1 4 -> 4, unchanged: a multi-anchor note must cross the lifelines between its anchors from either margin. The Blueprint vault examples 33, 59, 65 and the SEQ example 19 measure K1 = 0 after the change.
- **Change, Blueprint (`BlueprintNoteRouter`).** When the four tracks below a lane's cards are taken, a line used the outer channel below the whole grid and then ran straight up to its card, through every card below it in the same column (and two lines to cards in one column lay on top of each other). Now such a line leaves the outer channel through the gap beside the card (between the card and its neighbour column, 8 px assumed at the edge of the grid), runs up the gap, and ends on the card's side edge at its middle; lines in one gap keep 6 px (offsets 0, +6, -6). The straight entry stays when it hits no card, and in a router call without cards, so every layout without a fourth anchor into one lane is unchanged. No constant changed (`TRACK_SPACING`, `EXIT_SPACING`, `GUTTER_STEP`, `TRACK_RASTER`, `TRACK_CLEARANCE`).
- **Change, SEQ (`SeqNotePlacer.choose`).** The search returned the plan of the first column that had any admissible position, even with crossings; a later column with fewer crossings was never looked at (a note on a lifeline in the left half took the right margin and crossed all lifelines to its right). Now every column is searched, a later column replaces the best plan only with strictly fewer crossings, and a plan without crossings still ends the search at once. A tie keeps the old column order (sticky side, inner right, inner left, right margin, left margin), so a scene without a better column gives the old result. Search distance, gaps and steps are unchanged; `placement` is still not evaluated (W005).
- **Verification.** New `BlueprintNoteAnchorLinesN3Test` (no segment 1 px inside a card, parallel stretches left of the gutter at least 6 px apart, every line ends on a card) and `SeqNoteAnchorCrossingTest` (left margin with 1 crossing instead of the right one with 2; right margin for the third lifeline; a tie keeps the right margin; a free anchor keeps the inner column with 0 crossings). Both fail without the change (Blueprint: 2 of 3, SEQ: 1 of 4) and pass with it. LaTeX/TikZ output has its own simple note rule (`BlueprintNoteTikz`) and does not read these routes, so it is untouched. Full gate `./gradlew clean check detekt ktlintCheck ktlintKotlinScriptCheck :kuml-cli:installDist --no-build-cache --rerun-tasks --continue`: 21 min 28 s, 11032 test cases in the result files, 0 failures, 5 skipped (unchanged environment skips); the run reported only ktlint style findings in the new files and a heap-space error of `detektMain` in `kuml-runtime-tokenflow` (unrelated module), both fixed or repeated green afterwards (`ktlintFormat`, then `ktlintCheck` and `detekt` for the touched modules and `kuml-runtime-tokenflow`).
- **Not fixed.** (1) Anchor-line verticals of different Blueprint notes can still lie on top of each other in the shared gutter right of the lanes (K2 = 0.0 px over about 10 px in the example): the gutter slot is chosen per note, a diagram-wide slot assignment needs a wider gutter and changes the layout of every Blueprint with notes. (2) Labels are no obstacle to the Blueprint router (K3 = 16 estimated hits in the example, by text-box estimate, not measured on the font). (3) Blueprint router and SEQ placer have separate obstacle models; a common one is a larger change. (4) A SEQ note anchored to several lifelines still crosses the lifelines between them (K1 unchanged). (5) `placement` is still ignored in SEQ and Blueprint (W005, unchanged). (6) A message-anchored SEQ note was checked only in synthetic scenes, not in a rendered example (the DSL `comment` takes no message there).

### Nacharbeit 91: fewer files per Maven Central release

- **Why.** Maven Central caps a project at 1,000 files per release; a release had 2,884 files (limit request to Sonatype pending). Every multiplatform module published a root component plus `-jvm`, `-js` and `-wasm-js` components, each with jar, sources, javadoc, pom, module and signatures.
- **Change.** The `js` and `wasmJs` publications of all 16 multiplatform modules are switched off in the root `build.gradle.kts` (publish and sign tasks disabled; the targets still build). `kuml-wasm-playground` joins `nonPublishedModules` (kuml.dev builds it from source). Release probe in `release.yml` checks only the `jvm` leg. Docs adjusted (`docs/release.md`, handbook `architecture.adoc`, readiness note marked historical). New `scripts/verify-central-file-count.sh` builds into a throw-away repo and fails if a `-js`/`-wasm-js` artifact is published again. **Breaking for JS/Wasm consumers:** the `dev.kuml:*-js` and `*-wasm-js` coordinates are no longer published from the next release on. `kuml-workspace` and `kuml-workspace-pdf` stay published because the published `kuml-workspace-latex` depends on them.
- **Javadoc.** Checked at https://central.sonatype.org/publish/requirements/: a `-javadoc.jar` and `-sources.jar` per main JAR are required, placeholder jars are allowed; the empty javadoc jar stays.
- **Verification.** `publishToMavenLocal` into a throw-away repository: 715 files and 140 artifacts before, 555 files and 108 artifacts after (local, without `.asc`/`.md5`/`.sha1`; times four this is about 2,860 before and 2,220 after, matching the 2,884 seen on Central). A JVM-only consumer project resolves `dev.kuml:kuml-core-dsl:0.57.0` against the after-repository and compiles.
- **Not fixed.** The target of about 1,400 files is missed, about 2,200 remain; further options (workspace-latex, plugin modules, merging modules) need a decision. The root `.module` file still lists the js/wasm variants with `available-at` links to the missing components; JVM consumers never select them, but whether Central accepts that metadata only shows at the real upload. Signing tasks for the disabled publications could only be checked without a key.

### Nacharbeit 90: steerable note placement

- **Why.** A note was always placed by the cost model, the author had no way to say "put this one above the pump" (remaining list PAL wave 3, section A, N2).
- **Change.** New enum `NotePlacement { ABOVE, BELOW, LEFT, RIGHT, NEAR }` and an optional `placement = NotePlacement.X` argument on every note verb (UML `comment`, SysML 2 `comment`/`note`, C4 `note` in the model and the six diagram builders, Service Blueprint `note`, ERM `note`, BPMN `textAnnotation`/`note`); stored in `KumlNote` and `UmlComment` (null is not serialised, NEAR is), printed by all DSL printers, imported by default in scripts, accepted by the DSL interpreter. `NotePlacer` tries the wished side first (half plane against the box around all anchors, centred position before the diagonal ones, margin strips last) and takes the first position that obeys every hard rule (no overlap, edge clearance, lanes, frame bands, routable anchor lines); only then the unchanged default search runs. New codes: `KUML-NOTE-W004` (hint could not be honoured, `wanted ABOVE, placed LEFT`; render, Desktop; new `NotePlacementMissCollector` next to `NoteUndrawnCollector`, with sinks for JVM, JS and wasm) and `KUML-NOTE-W005` (hint ignored in this diagram type: SEQ, C4, BLUEPRINT, BPMN, ERM, UML; decidable without a layout, so `validate` and workspace validation report it too). Handbook: new section "Note placement hint" in `uml-dsl.adoc`, cross-references in `sysml2.adoc`, `c4-dsl.adoc`, `blueprint-notes.adoc`, two rows in `validate.adoc`.
- **Verification.** Without a hint or with `NEAR` the placement path is unchanged: `NotePlacementHintTest` (layout bridge), `NotePlacementHintCliTest` (rendered SVG of BDD, IBD, use case, state machine and requirement diagrams equal with and without `NEAR`; SEQ, C4, ERM, Blueprint, BPMN and UML SVGs equal with and without an ignored hint). Side hints: each side on a free anchor lands on that side, centred, in the first ring; several anchors use the union box; a blocked wished side gives the default result plus exactly one W004; edge clearance (state machine, 5 hint variants in `Sysml2StmNotesNoEdgeOverlapTest`), lanes (`Sysml2ActNotesClearanceTest`), requirement frame bands (`ReqNacharbeit55Test`) and a keep-out band stay hard. JSON round trip, DSL printer round trips (UML, C4, SysML 2, Blueprint, ERM), interpreter errors (wrong qualifier, unknown value) and the Kotlin script import are tested. Real render with the freshly built CLI (`kuml-cli/build/install/kuml/bin/kuml`) of a BDD with `ABOVE`, `BELOW`, `LEFT`, `RIGHT`, `NEAR`: `ABOVE` note bottom 24 px above the anchor box and centred on it, `LEFT` note right edge left of the anchor at the anchor's height, `BELOW` note below the anchor (the centred spot was taken by the next block, so the free spot beside it was used), `RIGHT` and `NEAR` equal to the default. Full gate `./gradlew clean check detekt ktlintCheck ktlintKotlinScriptCheck :kuml-cli:installDist --no-build-cache --rerun-tasks --continue`: BUILD SUCCESSFUL in 18 min 55 s, 11025 test cases in the result files, 0 failures, 5 skipped (unchanged environment skips).
- **Not fixed.** (1) SEQ, C4, Blueprint, BPMN, ERM and UML comments do not evaluate the hint (W005) (C4 done in Nacharbeit 98); SEQ needs its own semantics for LEFT/RIGHT/ABOVE/BELOW. (2) A free-standing note (no resolvable anchor) has no side to relate to and ignores the hint silently (the cause is already reported as W001/W002). (3) The hint is not written to BPMN XML (only `kuml:kind` is); it is kept in the JSON model and the DSL. (4) N3 (obstacles, long anchor lines) is not part of this change. (5) The hint is not in the MCP reference text (it names no `NoteKind` either).

### Nacharbeit 89: note tone colours overridable per theme

- **Why.** The tone colours of kinded notes (symbol, accent stripe, bracket) were fixed in `NoteSymbols` and could not be set by a theme (remaining list PAL wave 3, section A, N1).
- **Change.** Six optional fields at the end of `KumlColors`: `noteInfo`, `noteHint`, `noteSuccess`, `noteWarning`, `noteDanger`, `noteImportant` (default `null` = built-in colour). `NoteTones.colorOf` uses a set token first, then the light or dark palette; the 3:1 contrast check against the node fill still applies to every result. `NOTE` and `DEPRECATED` (NEUTRAL) have no token and keep using `muted`. Handbook: new section "Note tone colours" in `themes.adoc`, cross-reference in `blueprint-notes.adoc`.
- **Verification.** New `NoteToneTokensTest`: tokens set to the built-in defaults give byte-identical tone CSS to unset tokens (plain and dark theme); an override reaches every kind of its tone and leaves the other tones' CSS unchanged; an override works in a dark theme; an override below 3:1 falls back to the foreground. `SerializationRoundTripTest`: JSON without the tokens decodes with all six `null` and does not emit them; a set token round-trips. `NoteGeometryN45Test`: dog-ear cases already covered every kind and four body shapes; a bracket-frame variant (text inset, `MIN_H`) was added. No golden file changed. 3200 px render (`kuml render -f png -w 3200`, plain theme, notes `WARNING`, `ASSUMPTION`, `A1-E`, `M2`): SVG width 640, factor 5; the notes are 140 wide, the fold line lies at x = 126 (630 px), the text limit is 118 (590 px); estimated right text edges (6.6 px per character) are 76, 96, 56 and 21, so the closest line (`ASSUMPTION`) keeps about 22 px (110 px at 3200) from the limit; no overlap with the fold, no defect found. Full `./gradlew clean check detekt ktlintCheck ktlintKotlinScriptCheck :kuml-cli:installDist --no-build-cache` run, see commit.
- **Not fixed.** (1) `DEFAULT_W` 140 stays: lowering it would move node sizes, anchors and goldens in all diagram types and the vault and playground SVGs; it belongs to N2/N3 with before/after renders. (2) LaTeX/TikZ output has no theme tokens (`NoteTikz` has no theme model, colours stay at `LIGHT_RGB`). (3) Note placement is unchanged (N2/N3). (4) NEUTRAL has deliberately no token.

### Nacharbeit 88: BDD hub edges drawn as an orthogonal fan (P-BDD-01/02)

- **Why.** A block with many `refPart`/`part` edges was drawn with a tight bundle of lanes about 10 px apart, and edges to blocks of a later row ran around the outside of the whole diagram.
- **Change.** New layout pass `BddHubFan` for block definition diagrams: a block with 4 or more plain edges to one side gets own ends on the facing side, lanes at least 7 px (normally 16 px) apart, and edges to a later row drop through a gap between two columns instead of around the canvas. Works for all four directions and for hubs that are the target of the edges. Generalisations and anchored allocations are untouched.
- **Verification.** `BddHubFanTest` (13 geometry tests: no edge crosses a foreign box or leaves the diagram, lane spacing, determinism); full `clean check --no-build-cache --rerun-tasks` green.
- **Not fixed.** Edge labels are still placed by the renderer, not by this pass.

### Nacharbeit 87: layout block keywords documented (sameLayer, first, last)

- **Why.** Restliste K (d): `sameLayer` works but had no handbook example and there was no per-family overview of which `layout { }` keyword acts where.
- **Change.** Handbook only, no behaviour change. `layout.adoc` gains the table "Keyword by diagram family", the `sameLayer` section with a class diagram example (rendered live), a bundled `first` / `last` / `KUML-LAYOUT-W008` paragraph, and the statement that the centring and edge-between-members handling of `sameLayer` exists only in SysML 2 state machines, UML state machines and SysML 2 block definition diagrams. `uml-dsl.adoc` links to it. The KDoc of `LayoutEffectMatrix` no longer claims a test compares the table with the matrix (none does).
- **Verification.** The example was rendered with `kuml-cli` (`installDist`) with and without the `layout` line and the positions compared; the C4 statements come from A/B renders (SVG compared); keyword table checked against `LayoutEffectMatrix` and `LayoutSpecRunner`; independent review; full gate green.
- **Not fixed.** In C4 container diagrams (containers inside the system boundary) `wrapColumns` and `sameLayer` change nothing and report no warning, although `LayoutEffectMatrix` lists them as acting for C4; they do act in system context diagrams. Documented as a caveat, the matrix or the renderer needs its own wave. The BPMN diagram builders have no `layout { }` block yet. No test compares the handbook table with `LayoutEffectMatrix`. README and kuml.dev were not changed in this wave.

### Nacharbeit 86: UML class diagram, visibility mark default and enumeration type edge

- **Why.** Restliste K (f): attributes without an explicit visibility show `-`; (e): an attribute typed with an enumeration gets no edge to it.
- **Change.** No behaviour change. The default is deliberate (UML attribute convention, pinned by `ClassBuilderTest`; `Visibility` in the metamodel is not nullable) and is now documented in the handbook. `attributeTypeEdges = true` (existing, off by default) draws the edge to enumerations too; this is documented as the remedy.
- **Verification.** New `UmlVisibilitySvgTest` (all four levels for attributes and operations, default `-` / `+` without explicit visibility); `Wave2GaDslTest` enumeration cases (edge with the flag, none without); full `./gradlew clean check detekt ktlintCheck ktlintKotlinScriptCheck :kuml-cli:installDist --no-build-cache` green.
- **Not fixed.** (f) There is still no "no visibility" state: making `visibility` nullable (no mark when unset) needs a metamodel, JSON and golden-file change and is its own wave. `ClassDiagramBuilder.showVisibility` / `visibilityFilter` are stored in the diagram config but no renderer evaluates them, so they hide nothing; this is not documented as a remedy. (e) Enumerations stay unconnected by default; an automatic edge would change the layout of every existing diagram, so it stays opt-in.

### Nacharbeit 85: UML class diagram, general class on top

- **Why.** In a UML class diagram the general class of a generalisation was drawn *below* its specialisations, with `direction = Down`, with `wrapColumns` and even without any layout block (reproduced with an abstract base and 3, 6 and 9 subclasses). The generalisation edges run specific to general and the engine layers a source above its target. `direction = Up` put the base on top, but with a mirrored row order and many bends.
- **Change.** `LayoutSpecRunner.layoutUmlClass` gives the engine the `gen::` edges reversed (general to specific) and turns their routes back afterwards, so the arrowhead stays on the general class; `UmlWrapGrid`, the auto wrap and `wrapColumns` layer hints work on that orientation unchanged. `LayerPinCheck.edgeDegrees` counts generalisations the same way, so `kuml validate` and `kuml render` agree on `KUML-LAYOUT-W008`: `last(Sub)` and `first(Super)` no longer conflict, `last(Super)` and `first(Sub)` do. Behaviour change: the default direction of every UML class diagram with a generalisation changes (general class on top instead of at the bottom), so existing diagrams, Vault examples and renders can look different. Other relationships and other diagram families (SysML 2 BDD) are untouched.
- **Verification.** `UmlGeneralizationOrientationTest` (10 tests: 3, 6 and 9 subclasses with `wrapColumns = 4`, default, `Up`, route ends, multi-level, mixed with an association, route flip, pin counting), plus the existing layout, SVG and Vault example suites.
- **Not fixed.** (d) leaves far from their general class, (e) the enumeration type edge, (f) visibility `-`.

### Nacharbeit 84: PAR binding lanes get readable spacing

- **Why.** Lanes of nested parametric bindings sat 8 px apart while the label text is 13 px high, so the label of one binding lay on its neighbour's line (up to three `KUML-LAYOUT-W005` in example 51), and the stub in front of a child pin was shorter than an arrowhead.
- **Change.** `LANE_PITCH` is replaced by `LANE_PITCH_X` (12 px, vertical columns) and `LANE_PITCH_Y` (16 px, horizontal lanes); `APPROACH` is 16 px from the pin centre (a 12 px visible stub). The gap between sibling blocks is sized for short lanes (from the left block) and approach columns (from the right block) so every column pair keeps 12 px. Boxes and zones of parametric diagrams grow accordingly.
- **Verification.** New `Sysml2ParLanePitchSvgTest` (pitch 12/16 px, stub at inner pins, one label per binding); layout-bridge, SVG and vault-example tests green.
- **Not fixed.** No channel router with label slots (own wave). Example 51 still reports up to three `KUML-LAYOUT-W005` for nested bindings (tolerance stays 3, not raised). Labels of nested bindings can still sit closer than 4 px to a block edge. The stub at the owner pin end and at the source side of sibling short lanes is unchanged (8 px).

## [0.57.0] — 2026-11-12

### Highlights

- **Layout and label quality across the diagram families.** Notes stay clear of lines, labels and frames in UML, SysML 2, C4, BPMN and Service Blueprint; an explicit `aspectRatio` / `maxWidth` is measured on the finished image and, for state machines, block definition diagrams and use cases, may rotate the flow; long names wrap (action names, lifeline heads, Blueprint actor names); initial and final nodes are drawn as in the standard; label and edge routing was reworked for activity, state machine, sequence, parametric, requirement and internal block diagrams.
- **Fewer silent losses.** Several `relationship()` calls between the same two C4 elements are all drawn (before, only the last survived); an explicit `multiplicity("1")` is drawn; notes that cannot be drawn are reported (`KUML-NOTE-W002`); new findings `ACT316`/`ACT317` (fork and accept degrees), `PAR442`, `KUML-LAYOUT-W008` (`first()`/`last()` against the edges) and `OKF-W-009` (same `reqId` with different text).
- **LaTeX/TikZ export everywhere.** `--latex-standalone` for every diagram family, LaTeX export of workspaces from the CLI (`kuml workspace export --format latex`) and from kUML Desktop, a shared preamble, and a CI job that builds the exported LaTeX with a real TeX.
- **Linux packages.** kUML Desktop as DEB, RPM and AppImage; a signed APT repository (`apt.kuml.dev`) and a signed RPM repository (`rpm.kuml.dev`); the DEB packages are built on Ubuntu 22.04 and install on Ubuntu 22.04 and 24.04 and Debian 12 (tested in clean containers); `kuml` is on the `PATH` after `apt install kuml` (the RPM does not create the link yet). Linux packages are x86_64 / amd64 only.
- **Desktop and MCP.** The Desktop MSI carries the real version number; separate remembered directories for open and export dialogs; `kuml_desktop_workspace_get_document` reads large documents in line sections (`offset`, `limit`, `lineCount`, `hasMore`); OKF vocabulary lists `Sysml2PackageDiagram` and write-path findings carry the right severity.
- **Upgrade note (Windows).** Anyone who installed an earlier kUML Desktop MSI (its version was shown as `56.0.0`) has to uninstall it once before installing this one: Windows treats `0.57.0` as older than `56.0.0`. This is a one-time break before 1.0.
- **Infrastructure.** The CI skips builds that only change documentation, replaces a run that a newer push has superseded, and the release build is not repeated when the CI already passed for the tagged commit.
- **Linux packages.** The desktop DEB now installs on systems without a desktop menu directory (servers, containers); before, the package script aborted with "No writable system menu directory found". The desktop DEB carries the version epoch `1:` (so `1:0.57.0`), because the earlier jpackage-mapped version `56.0.0` sorted above `0.57.0` and apt would never have offered the new package. Existing installations upgrade normally.
- **Known limits.** The Windows MSI is not code-signed, so Windows SmartScreen may show a warning. For the RPM repository only Fedora was tested; RHEL-compatible distributions are untested. There are no arm64 Linux packages for the desktop app.

The detailed entries below are written per work wave and keep their original wave names.

### Nacharbeit 83: BDD aspectRatio finding measured on the final image

**Why.** The handbook said `KUML-LAYOUT-W003` is measured on the final image for state machines and block definition diagrams. For block definition diagrams it was not: the CLI used the plain layout runner, so the reported ratio came from the engine canvas, without the renderer padding and the edge-label overhang. The reported "actual" therefore differed from the drawn SVG (for a hub with eight `refPart`s and `aspectRatio = 1.0`: reported 1.35, drawn 1.34; with an explicit `direction`: reported 1.63, drawn 1.61).

**Change.**
- `bddAspectFinding(...)` in `LayoutSpecRunner.kt` builds the W003 finding from the final canvas, with the same direction hint as for state machines.
- `KumlSvgRenderer`: the planning block of `toSvg(BdDiagram)` (edge adapter, labels, notes, second label pass) is extracted into a private `bddPlan(...)`, and the new `bddFinalCanvas(...)` returns the widened canvas plus padding, mirroring `ucFinalCanvas`.
- `RenderPipeline`: for a BDD with an explicit `aspectRatio` the runner's W003 is replaced by the measurement on the final canvas. Without `aspectRatio` nothing changes.
- Handbook `layout.adoc` states the label overhang for BDD.

**Verification.** Reproduced on a generic model (hub with 8 `refPart`s typed by `P1..P8`, a 6-subtype fan) with the locally built CLI: before the change W003 said 1.35 (viewBox 1373x1028 = 1.336) and 1.63 with `direction = Down` (viewBox 1585x984 = 1.611); after, 1.34 and 1.61. The SVGs before and after are byte-identical (`cmp`), so the extraction is pure. Without options and with `aspectRatio = 3.0` no W003 appears. New tests: `BddFinalAspectCliTest` (actual equals the viewBox ratio, direction hint, unchanged without `aspectRatio`, edge labels) and `BddFinalAspectFindingTest`.

**Not verified.** Linux and Windows, the PNG path, the MCP, Desktop and Gradle-plugin front ends.

**Not fixed.** Trying the other direction (part 2 of the request) was already done by Nacharbeit 60 (`BddAspectRotationTest`). Label crossing with `direction = Right`, parallel spacing (P-LAY-01), the N-BDD items, `maxWidth` alone producing a tall picture, and the watermark band (not included in the measurement, as for use case diagrams).

### Nacharbeit 82: workspace_get_document reads large documents in line sections

**Why.** `kuml_desktop_workspace_get_document` always returned the whole document as one result, so a 62-78 KB document exceeded the
token limit of MCP clients and could not be read at all.

**Change.**
- New optional integer arguments `offset` (1-based first line, default 1) and `limit` (1-2000 lines, default 500 when paging).
- The result always has the new field `lineCount` (a trailing newline does not count as an extra line; 0 for an empty document).
- With `offset` and/or `limit`, `content` is that section of lines with line terminators kept (`\r` is preserved), so consecutive
  sections concatenate to the original text. The result then also has `offset`, `limit`, `returnedLines` and `hasMore`. An `offset`
  beyond `lineCount` gives empty content, `returnedLines` 0 and `hasMore` false (not an error).
- `revision`, `dirty` and `diskRevision` always describe the full document (or the full unsaved buffer), so `revision` stays
  usable as `baseRevision` for `set_document`. Without parameters the result is unchanged apart from `lineCount`.
- Tool description and handbook (`authoring-mcp.adoc`) updated.

**Tests.** `DesktopMcpWorkspaceToolsTest`: backward compatibility plus `lineCount`, a 78 KB document read in 500-line pages and
reassembled losslessly, boundaries (offset beyond the end, no trailing newline, empty document, offset only), invalid
`offset`/`limit` values refused with INVALID_ARGUMENT, dirty buffer sliced with the revision of the full buffer. Existing tests unchanged.

**Verification.** Full local check (`clean check detekt ktlintCheck`, no build cache) green, LaTeX skip guard passed. Not verified: the real desktop MCP server was not reachable
(ECONNREFUSED), so there was no live client check; unit tests only.

**Not fixed / not changed.** No `section` (heading) parameter: it needs heading parsing that skips fenced code and frontmatter;
offset/limit already make sections readable. The MCP transport still renders results as compact one-line JSON (a transport-level
change affecting all tools); each response is now small instead. N-WS-B is untouched. There is no CLI or other front end for this tool.

### Nacharbeit 81: OKF vocabulary lists Sysml2PackageDiagram, write-path findings no longer carry a wrong severity

**Why.** (a) `Sysml2PackageDiagram` was missing from the OKF `type:` vocabulary although the diagram kind exists, so such
documents got an unknown-type finding. (b) The write path (`OkfDocumentWriter.write`/`create`, used by the desktop editor
and the MCP tool `kuml_desktop_workspace_set_document`) validated with strict vocabulary, so an unknown `type:` came back in
`warnings` with severity ERROR although it never blocks a save. (c) A link to a document that is created in the next call
came back as an OKF-E-005 ERROR in `warnings`. (d) The handbook said OKF-W-002 blocks a save; code, KDoc and tests say it does not.

**Change.**
- `OkfType`/`kuml-okf-vocabulary.json`: added `Sysml2PackageDiagram` (since `1.0`, requires a kuml block); 30 entries. The
  handbook count and SysML 2 table are updated.
- `OkfDocumentWriter.write`/`create` now validate with `strictVocabulary = false`, so an unknown type is OKF-W-002 at WARNING.
- New opt-in `deferLinks` on `OkfValidator.validate`/`validateDocument` (default `false`): OKF-E-005 keeps its code but is
  reported at WARNING. The write path uses it; the MCP tool `kuml_desktop_workspace_validate` has a new optional boolean
  `deferLinks`. `kuml workspace validate` and CI behave as before (a broken link is an ERROR, exit 5).
- MCP description of `kuml_desktop_workspace_set_document` points to the vocabulary and states the warning behaviour.
- Handbook: OKF-W-002 "Blocks a Desktop save?" corrected to No; OKF-E-005 row explains the downgrade; note on the exact ids
  `UmlStateMachine` / `Sysml2StateMachine`.

**Tests.** `OkfDocumentWriterTest` (Sysml2PackageDiagram without warning, unknown type at WARNING on create and write, link to
a missing document is a WARNING and gone after creating the target), `OkfValidatorTest` (ERROR by default, WARNING with
`deferLinks`), `OkfVocabularyContractTest` (both ids present), `DesktopMcpWorkspaceToolsTest` (validate with/without
`deferLinks`, set_document warnings serialised as `warning`). Existing tests were not changed.

**Verification.** `./gradlew clean check --no-build-cache` on macOS: BUILD SUCCESSFUL in 20m 47s (2060 tasks, 1951 executed); `detekt`/`ktlintCheck` for `kuml-docs:kuml-workspace` and `kuml-desktop` clean; `check_latex_tests.py` passed. Suites: OkfDocumentWriterTest 12, OkfValidatorTest 9, OkfVocabularyContractTest 4, DesktopMcpWorkspaceToolsTest 33, none skipped or failed. The real desktop MCP server was not reachable
(ECONNREFUSED), so the MCP behaviour was checked at unit level only. The CI result of the pushed commit is not yet seen.

**Not fixed / not changed.** N-WS-A (`workspace_get_document` offset/limit/lineCount for large documents) and N-WS-B
(unconfirmed layout instability, see P-IBD-06) are not touched. No CLI `--defer-links` flag. The editor banner
(`WorkspaceState.revalidate`) keeps `strictVocabulary = true` and ERROR for OKF-E-005. `UmlStateMachine` was already
documented; only a pointer was added.

### Nacharbeit 80: long actor names wrap in the Blueprint card footer; same-cell stacking and labels are covered by tests

**Why.** (a) The actor name in a Service Blueprint card footer was cut to one line (about 20 characters, the full name
only in the tooltip), so long names were unreadable. (b) A fixed English lane/line label was reported; (c) a second card
on the same lane and phase was reported as dropped.

**Change.**
* (a) The actor name wraps to at most three lines; a longer name ends in an ellipsis on line 3 (tooltip keeps the full
  name). The footer grows only when needed (`BlueprintGridConstants.footerHeight(lineCount)`; one line stays 22 px, so
  cards with short names are unchanged). New shared API in `BlueprintGridConstants`: `MAX_ACTOR_NAME_LINES`,
  `ACTOR_LINE_HEIGHT`, `ACTOR_FONT_SIZE`, `footerBadgeSlots`, `actorNameLines`, `footerHeight`, and
  `cardHeight(step, actorName, badgeCount)` (defaults keep old callers unchanged). `layerHeights` and `stackedCards`
  resolve the actor name and the count of resolvable touchpoints themselves, so the SVG renderer, the layout bridge
  and the LaTeX cell geometry agree on heights; icon, badges and the "+n" chip stay aligned to line 1.
* (b) No code change: `BlueprintLabels` (`blueprintDiagram(labels = BlueprintLabels.GERMAN)`) already reaches lane and
  line labels through the CLI. New SVG test asserts the German labels appear and the English defaults are absent.
* (c) No code change: two steps of one cell are both drawn and stacked with the 14 px gap. New SVG test asserts it.
* Handbook `blueprint.adoc`: sentence on actor-name wrapping.
* Tests: new `BlueprintActorNameWrapTest` (kuml-io-svg: wrapped text equals full name, card height, XML escaping of
  `<` and `&`, same-cell stacking, German labels); four new cases in `BlueprintGridConstantsTest`. Changed:
  `BlueprintWave2GcInvariantTest` (vault examples, "crowded" case) assumed a fixed 22 px footer and read the actor name from
  a single text node; it now takes the footer height from `footerHeight(actorNameLines(...))`, counts only the title's
  tspans and reads the widest actor-name tspan. No golden needed a change.

**Verification.** Reproduced with the CLI (`installDist`, `which kuml` pointing at the local build): a 43-character
actor name with two touchpoints renders on three lines in the PNG, German labels and both same-cell cards appear. SVG of
vault example 33 before and after the change is byte-identical.

**Not verified.** Other operating systems and fonts; PDF/PNG pixel output outside the tests.

**Not fixed.** (d) Note anchor lines running vertically through cards. A `--lang`/locale-driven language choice across
all diagram families needs its own i18n design. Duplicate step ids from non-DSL imports (JSON/OKF) would collapse
silently in `BlueprintGeometry` (the DSL cannot produce them).

### Nacharbeit 79: an explicit `multiplicity("1")` is drawn; `first()` / `last()` against the edges is reported

**Why.** (a) `Multiplicity()` defaults to `1..1`, and the renderers hid every `1..1`. An author who wrote
`multiplicity("1")` could not get the label, because the model could not tell an explicit `1` from the default.
(b) `layout { last(x) }` on a node that has outgoing edges (or `first(x)` on one with incoming edges) makes the engine
draw those edges against the flow direction, and nothing said so.

**Change.**
* (a) `UmlAssociationEnd` has a new last parameter `multiplicityExplicit: Boolean = false`. In the DSL,
  `multiplicity("...")` and assigning the `multiplicity` property set it; an end that is not touched stays implicit.
  One shared function (`UmlAssociationEnd.multiplicityLabel()`, `dev.kuml.uml`) replaces the two copies of the label rule
  (SVG `Multiplicity.toLabel()`, LaTeX `UmlEdgeLabels.multiplicityLabel`); an explicit `1` gives "1", an implicit one
  none, all other values as before. Ends built outside the DSL (reverse engineering, EMF import, direct constructor calls)
  stay implicit, so their output does not change. The JSON field is omitted when `false`; older documents load unchanged.
* (b) New warning `KUML-LAYOUT-W008` (`LayoutCodes.LAYER_PIN_CONFLICT`), raised by `kuml validate` and by the render. One
  place (`LayerPinCheck` in `kuml-layout-bridge`) counts edges per node in the engine's source-to-target orientation
  (self-loops and edges to non-nodes are not counted); validate and render both use it. The pin is **kept**: it is
  not dropped and the layer index is untouched.
* The DSL printer (`UmlModelDslPrinter`) now writes `multiplicity("1")` for an explicit `1`, so print and re-parse keep the flag.
* Handbook: `layout.adoc` (W008, explicit `1`).

**Deviation from the plan, on purpose.** The plan said W008 should drop the pin ("ignored"). The repro did not
support that: with `association(A, B)` and `last(A)` or `first(B)`, and with a generalization and `last(Sub)`, the render
does not abort; ELK honours the pin by reversing the edge. Dropping the pin would silently change existing diagrams, so
W008 only warns and says what the engine does.

**Verification.** Repro with the local CLI (`which kuml` was the `kuml-cli/build/install` path): (a) `A`, `B` with both
ends `multiplicity("1")` show a `1` at each end in the PNG; (b) `layout { last(a) }` and `layout { first(b) }` print
W008 in `kuml validate`, `kuml render` exits 0 with an image. New tests: `MultiplicityExplicitTest`, `AssociationBuilderTest`
(explicit via `multiplicity("1")` and via the property), `UmlExplicitMultiplicitySvgTest` (two "1" labels near the two
ends, none for implicit ends, mixed "2" case), `UmlEdgeLabelLatexRendererTest` (explicit and implicit), `LayerPinCheckTest`
(truth table, degree counting, validate with and without degrees), `LayoutBlockTest` (render W008 for last and first,
generalization orientation, valid pins give none and are applied), `ValidationServiceTest` (W008 via `kuml validate`).
One existing test changed: `LabelGeometryInvariantTest` (vault example 64, dense hub) allows 4 instead of 3 role labels
crossing a neighbouring edge, because the example's four `multiplicity("1")` ends are now drawn and crowd the node face.
The example source was not edited. The "no label covers a node or another label" part of the test is unchanged.

**Not verified.** Windows and the desktop UI path (the desktop validate calls `ValidationService.findingsOf`, so it gets
W008 without a code change, but it was not opened). Hub classes with many edges and an explicit `1` at a converging end
were not drawn.

**Not fixed.** (c) `wrapColumns` with generalizations; (d) leaves far from their superclass; (e) an enum attribute without a
type edge; (f) the default visibility marker; the model redesign towards a nullable multiplicity (the flag is a
compatible stand-in); a layer-index mechanism that keeps conflicting pins without reversing edges. Association ends built by the AI editing
tools (`UmlEditingTools`) are not marked explicit, so an AI-given "1" is still not drawn.

### Nacharbeit 78: the desktop MSI carries the real project version

**Why.** `versionForJpackage` maps `0.x.y` to `x.y.0` because macOS needs a first number of at least 1. The Windows MSI
used the same mapping, so release 0.56.0 shipped an MSI that Windows and WinGet show as `56.0.0`. WinGet cannot match
that to the package version `0.56.0`, and the scheme would break at 1.0.0 (`1.0.0` is lower than `99.0.0`).

**Change.** `kuml-desktop/build.gradle.kts`: `windows { msiPackageVersion = project.version.toString() }`. macOS keeps
the mapping.

**Verification.** A manual Windows run (`test-msi-version.yml`, `windows-latest`) built the MSI with the change applied
on the runner: the MSI property `ProductVersion` is `0.56.0`, a silent `msiexec /qn` install succeeds, and "Apps and
features" shows `kuml-desktop 0.56.0`. The product code differs from the one of the `56.0.0` MSI.

**Upgrade note.** Anyone who installed a desktop MSI older than this change (version `56.0.0` or lower numbers like
`55.x.y`) must uninstall it once before installing the new one: Windows sees `0.57.0` as older than `56.0.0` and refuses to
upgrade. This is a one-time break before 1.0.0.

**Not verified.** An upgrade over an installed older MSI was not run; the refusal is derived from the MSI version
ordering. The unchanged macOS DMG was not built.

**Not fixed.** The Linux DEB/RPM already use the real version (Nacharbeit 75). The WinGet manifest of the staging repo
still carries the old `56.0.0` entry for the existing 0.56.0 MSI.

### Nacharbeit 77: AppImage of the desktop app (Linux x86_64) in the release pipeline

**Why.** Linux users had only DEB/RPM; there was no distro-independent desktop package.

**Change.** New job `build-appimage` in `release-installers.yml` (runs in parallel to `build-linux`, also via
`workflow_dispatch` for an existing tag). It builds `:kuml-desktop:createDistributable`, wraps the result with
`kuml-packaging/src/main/appimage/` (`AppRun`, `.desktop` template, `build-appimage.sh`, `smoke-appimage.sh`), runs a
smoke test and attaches `kuml-desktop-<version>-x86_64.AppImage` to the release. appimagetool 1.9.1 and the
type2-runtime 20251108 are pinned by URL and SHA-256 (the runtime is passed with `--runtime-file`, so nothing is
downloaded unpinned). A second sparse checkout of the workflow's own commit supplies the scripts when an old tag is
dispatched. README and install handbook document it.

**Verification.** Run locally: `./gradlew clean check --no-build-cache --rerun-tasks` (BUILD SUCCESSFUL in 20m 1s, 1994 tasks executed), `actionlint` on the workflow (clean), `shellcheck` on all scripts (clean), a stub dry
run of `build-appimage.sh` with a fake appimagetool (AppDir layout, `@VERSION@` substitution, `--runtime-file` and
`ARCH=x86_64` arguments, AppRun mode 755; versions `v1.2.3` and `1.2.3;rm` and a missing launcher are rejected).

**Not verified.** The AppImage was not built or started on this macOS machine; `desktop-file-validate` did not run
locally. The GUI smoke runs only in CI and proves only that the process is still alive after 20 s. The real proof
is the GitHub Actions run after the push (`workflow_dispatch` with the tag input), which the maintainer triggers.
Not tested on real distributions (glibc range unknown).

**Not fixed.** No arm64, no zsync/update information, no AppStream metainfo, no `StartupWMClass`, no GPG signature
for the AppImage, no menu integration. The `tag` input is still interpolated directly in `build-linux`.

### Nacharbeit 76: parallel C4 relationships are all drawn, `note()` scope hint

**Why.** Several `relationship(a, b)` calls between the same two elements all got the id `rel::a->b`. Every ID-keyed
lookup (layout bridge, SVG and LaTeX renderers) then collapsed them, so only the last one was drawn. Reproduced with
three relationships "One"/"Two"/"Three" between a person and a system: the diagram showed a single edge "Three".
Separately, `note(...)` inside a `softwareSystem { }` block fails with the K2 receiver-scope message and gave no hint.

**Change.**
- `C4ModelBuilder.relationship()`: the id is disambiguated against the existing relationship ids. The first keeps
  `rel::a->b` unchanged, later ones get `~2`, `~3`. No new DSL parameter.
- `ScriptProblem`: new hint for `RECEIVER_SCOPE` on `note`: "Declare notes at model level after the softwareSystem
  block, or call `this@c4Model.note(...)` inside it." (the `this@c4Model.note(...)` form was compiled in a repro).
- Tests: `C4ModelBuilderTest` (distinct ids, first id unchanged, single relationship unchanged), `C4DslPrinterTest`
  (three parallel relationships printed in order), `C4LayoutBridgeTest` (3 edges), `KumlSvgRendererTest` (3 edges and
  3 labels, no byte comparison), `ScriptProblemsTest` (note hint).
- Handbook `c4-dsl.adoc`: parallel relationships, note hint, handle visibility.

**Verification.** Before/after PNG of the repro (3 edges drawn 24 px apart after the fix, 1 edge before), the touched
module tests, detekt, ktlint and `./gradlew clean check --no-build-cache` (see the commit for the result).

**Not verified.** The LaTeX renderer was not run on a duplicate pair; it keys on the same relationship id, which is now
unique, and no LaTeX code was changed. The labels of the first two edges ("One", "Two") sit close together in the PNG
(not overlapping).

**Not fixed.** No validate warning for exact duplicate relationships: there is no C4 model check in the validate path
(it only covers style and layout), and building one is out of scope. A container handle used outside its
`softwareSystem { }` block gives a generic diagnostic (for example "Expression expected, but package name found" or an
argument type mismatch) that is not mapped to a hint; redesigning handle visibility is out of scope. Also not touched:
container-diagram layout hints, system-context direction layouts, spacing for 6+ parallel edges.

### Nacharbeit 75: Linux desktop DEB/RPM, kuml on PATH after apt install

**Why.** The Linux release job built only the CLI DEB/RPM; the desktop app had no Linux package, and after
`apt install kuml` the command was not on the `PATH` (the package installs to `/opt/kuml/bin/kuml`, nothing links it).

**Change.**
- `release-installers.yml`: builds `:kuml-desktop:packageDeb` and `packageRpm`, uploads and attaches them with the CLI
  packages (attach step fails unless at least 2 DEB and 2 RPM exist), and runs an install smoke step (both DEBs side
  by side, `command -v kuml`, `kuml --version`, `.desktop` file listed in `kuml-desktop`).
- `kuml-packaging`: `packageDeb` passes `--resource-dir src/main/linux-resources/deb` with a `postinst`
  (`ln -sf /opt/kuml/bin/kuml /usr/bin/kuml` on configure) and `prerm` (removes it on remove/deconfigure, not on
  upgrade). New `LinuxResourcesTest`.
- `kuml-desktop` `linux {}`: `shortcut = true`, `appCategory = "Development"`, `debPackageVersion` and
  `rpmPackageVersion` set to the project version (was the jpackage mapping `57.0.0`; property existence checked with
  `javap` on compose-gradle-plugin 1.12.1).
- README, handbook install page: APT section and the DEB/RPM wording.

**Verification.** `actionlint` on the workflow, `javap` on `LinuxPlatformSettings`, `:kuml-desktop:tasks --all` (packageDeb/packageRpm present),
`:kuml-packaging:packageDeb --dry-run`, new `LinuxResourcesTest`, and `./gradlew clean check --no-build-cache
--rerun-tasks --max-workers=2` (BUILD SUCCESSFUL in 27m 3s, includes detekt and ktlint), all on macOS.

**Not verified.** The Linux packages were not built or installed on this macOS machine. jpackage/Compose Linux
packaging, dpkg/rpm install, the symlink, the `.desktop` launcher in the system menu and apt resolution are proven
only by the DEB smoke step of "Release Installers" on the next release tag push (the smoke step is skipped on a
manual `workflow_dispatch`, because existing tags up to v0.56.0 lack these changes; a dispatch only backfills DEB/RPM
to that tag's release with `--clobber`) and by `apt update && apt install kuml kuml-desktop` on a clean Debian/Ubuntu amd64 machine after the
apt repository rebuild. The exact desktop file names are assumed from the Compose naming scheme. RPM install was not
tested at all.

**Not fixed.** The CLI RPM has no `/usr/bin/kuml` link (overriding the RPM spec needs the jpackage default template,
which is not available on this machine); no arm64 packages; the desktop Linux packages are not signed.

### Nacharbeit 74: use case aspectRatio measured on the final image (item c; item a already fixed; b, d not fixed)

**Why.** Item (a), reproduced with a generic fixture (actor `Operator`, six use cases in one subject frame, one `extend`
with a 51-character condition; default wrap, `wrapColumns = 1`, `wrapColumns = 2`): in all three PNGs the label lies
inside the frame, so (a) is already fixed by Nacharbeit 54 and only gets a regression test. Item (c): the use case
branch of the runner measured the engine canvas without renderer padding or label overhang, in one direction only, and
a user-set `wrapColumns` silently beat `aspectRatio`. With `aspectRatio = 1.0` the fixture reported `actual 1.39` while
the image is 620.8 x 456 (1.36).

**Change.**
- `ucAspectFinding` in `LayoutSpecRunner.kt` (both directions, same tolerance as ACT/STM) and
  `KumlSvgRenderer.ucFinalCanvas` (the label/note plan of `toSvg` moved into a shared private helper, no change to
  the drawing).
- `RenderPipeline` (SysML 2 `UcDiagram` only): when `layout.aspectRatio` is explicit, the runner's
  `KUML-LAYOUT-W003` is replaced by one measured on the final image, with a hint when `wrapColumns` is set explicitly.
  Without an explicit `aspectRatio` nothing changes. No layout, grid, routing, wrap threshold or halo change.

**Verification.** `UcExtendLongConditionInFrameTest` (3), `UcFinalAspectFindingTest` (5) and `UcFinalAspectCliTest` (3)
pass; the CLI test compares the reported `actual` with the SVG viewBox ratio within 0.01. Manual: the fixture now
reports `actual 1.36`, equal to the viewBox ratio.

**Not verified.** The watermark band (opt-in) is not part of the measured height. No Windows/Linux font check.

**Not fixed.** (b) `actorSide = Both` collinear lines; (d) shared end segments; frame growth so a label does not sit on
its own line; truncation of conditions over 84 characters; a label crossing a foreign use case (visible in the fixture
at default wrap); the column choice without explicit `aspectRatio`; UML use case diagrams; `DesktopRenderPipeline` and
`ValidationService` keep their own measurement.

### Nacharbeit 73: state machine aspectRatio measured on the final image (item a; b1, b2, e not fixed)

**Why.** Reproduced with a generic 4-state cycle (`direction = Down`, `aspectRatio = 1.0`): the image was 405 x 614
(0.66) but `KUML-LAYOUT-W003` said `actual 0.57`, because the runner measures the engine canvas, which the renderer then
pads by 64 px on each side (16 px for UML state machines).

**Change.** `stmAspectFinding(...)` in `LayoutSpecRunner.kt` (shares one private helper with `actAspectFinding`, so the
tolerance cannot drift). `RenderPipeline` drops the runner's `ASPECT_UNREACHED` for SysML 2 state machines and UML state
diagrams and re-measures on engine canvas + renderer padding. With an explicit `direction` the message ends with
"(direction is set explicitly; remove it to allow the flow to rotate)". The Nacharbeit 58 rotation is unchanged.
Handbook: `layout.adoc`.

**Verification.** New tests `StmFinalAspectFindingTest` (tolerance, one finding, hint, degenerate input) and
`StmFinalAspectCliTest` (reported `actual` equals the SVG viewBox ratio within 0.01, for a SysML 2 and a UML state
machine; geometry only). Manual: the 4-state cycle now reports `actual 0.66`.

**Not verified.** The PAL source diagram with the 2.5:1 and 2.65:1 figures was not available; no full vault-example
comparison was needed because no route or layout changed.

**Not fixed.**
- (b1) Side lane for back edges (2 bends instead of up to 4; measured: the back edge of a 5-state cycle has 4 bends). Not
  built: it changes every back-edge route and needs label re-anchoring and arrowhead handling, which does not fit a small
  post-pass.
- (b2) sameLayer on a cycle: not reproduced. A 5-state cycle with `aspectRatio = 1.0` measured 0.42 without and 1.15 with
  `sameLayer("C", "D")`, so `sameLayer` did not worsen it. No code change.
- (b3) Frame inner padding: not changed.
- (e) Composite header crossing: not reproduced. With `direction = Right` an edge into a non-first child arrives from the
  side and crosses nothing. UML composites (4 fixtures) let edges enter through the header band but none crossed the title
  text. `UmlLayoutBridge` still sets no `headerTextWidths`, so `avoidCompositeHeaderBand` stays inert for UML.
- Ring/circle layout for cycles, initials inside composites, edges ending on the frame, history edges, overriding an
  explicit direction.

### Nacharbeit 72: BDD compact enum literals, derived marker, external block stereotype (items b, g1, g2; e and g3 not fixed)

**Why.** Reproduced with a generic fixture (partDef with attributes typed by a not-included enumeration, an included one, a
derived attribute, an external block, an attribute definition with unit). (b) An attribute typed by an enumeration whose box
is not in the diagram showed only the type name, the reader could not see the possible values. (g1) There was no way to mark
an attribute as derived (`/name`). (g2) There was no way to mark a block as external. (e) range type and (g3) parametrizable
attribute are gaps in the metamodel (see Not fixed).

**Change.** (b) `BddProjection.drawnDefinitionIds` (the ids of `diagram.elementIds`); `sysml2BddBoxContent` appends
` {A | B | C}` after the type when the type is an enumeration with literals that is not drawn: at most 4 literals, then
`| +N`, each literal clipped to 16 characters, order `name : Type {..} [mult] = default`. Pure helper
`compactLiteralSuffix`. No projection (no diagram) means no literals. The layout bridge already measures
`featureLines`, so the box widens automatically. (g1) `attribute(..., derived = true)` on all three overloads stores the
metadata flag `kuml.derived`; the BDD line starts with `/`; `Sysml2DslPrinter` prints `derived = true`. (g2)
`partDef(..., external = true)` stores `kuml.external`; the stereotype is `<<part def, external>>`; shared function
`bddStereotype` is used by the SVG renderer, the layout bridge width, and the LaTeX renderer, so they cannot drift;
`Sysml2DslPrinter` prints `external = true`. Handbook: `sysml2.adoc` (block definition diagrams). Reserved notation for a
future range type: `{0..10 V}` after the type (never `[ ]`, which is the multiplicity).

**Verification.** New tests: `BddEnumLiteralDisplayTest` (literal display, included enum, no projection, `+N`, empty enum,
default and multiplicity order, `compactLiteralSuffix`, stereotype, printer output, JSON round trip of both flags),
`Sysml2BddValueWidthTest` (box width covers the literal line and the external stereotype),
`Sysml2BddExternalStereotypeTest` (SVG text). Text and width relations only, no pixel comparison. Full local check (`clean check detekt ktlintCheck`,
no build cache) green, LaTeX skip guard passed.

**Not verified.** Intel Mac, Windows, a real desktop MCP run. Evaluating a printed script back into a model (only the
printed text is checked, plus the JSON round trip). Other places that draw `<<part def>>` (REQ compact box, IBD) were not
touched and do not show `external`.

**Not fixed.** (e) range type: `AttributeDefinition` has only `unit`; a real fix needs a metamodel field, DSL parameter,
printer, validation and serialization. Workaround: two attributes or prose. (g3) parametrizable attribute: no notation in
SysML 2 / UML, semantics unclear. Drawing enumeration or value type boxes that are not `include`d (projection change, per
design decision). The printer still dropped `default` / `defaultLiteral` of attributes (closed by Nacharbeit 109). The presentation
repo SVG copy was not run.

### Nacharbeit 71: activity diagrams: aspect-ratio report measured on the final image, note dog-ear proven (items i, j)

**Why.** Reproduced with a generic fixture (3 lanes, 6 actions, 3 notes including a `NoteKind.WARNING`, `layout { aspectRatio = 1.6 }`)
and the local installDist CLI, PNG at 1600 and 3200 px inspected. (i) The warning was wrong, not missing:
`KUML-LAYOUT-W003` said "actual 0.28" while the drawn image is 1212 x 764 (1.59, target met). The runner measures the
engine canvas; swimlane columns, orthogonal re-routing and note columns are added afterwards by the activity post-pass
and the note placement, so the reported ratio had nothing to do with the image. The aspect target also has no effect on
the final ACT image (same viewBox with and without it). (j) No note line touches or enters the fold of the dog-ear
(WARNING note, all-caps line, wrapped long text all clear in the PNGs); this was already fixed by the earlier note
waves (`H_PAD_RIGHT_DOG_EAR`, `NoteGeometryN45Test`).

**Change.** (i) For activity diagrams the CLI drops the runner's `ASPECT_UNREACHED` and re-measures on the final image:
`KumlSvgRenderer.actFinalCanvas` runs the same post-pass, note placement and label widening as `toSvg` (one shared
helper) and returns size and a note flag; `actAspectFinding` (layout bridge) yields exactly one W003 only if the final
ratio is off target by more than the tolerance on either side. With notes present the message ends with "(note columns
beside the swimlanes widen the diagram)". Other diagram types keep their W003 text and measurement. (j) Test only.

**Verification.** New tests: `ActAspectFindingTest` (one finding with target, actual value and hint; no hint without
notes; target met emits nothing; too tall; degenerate input; dog-ear geometry for the three activity note bodies),
`Sysml2ActFinalCanvasTest` (final canvas equals the drawn viewBox, note flag). CLI repro: target 1.6 now silent (1.59),
target 3.0 gives one W003 "actual 1.59" with the hint. See the commit body for the suite results.

**Not verified.** Intel Mac, Windows, a real desktop MCP run (kuml-desktop was not reachable, ECONNREFUSED).

**Not fixed.** Reaching an aspect target in activity diagrams: it is not reachable while notes sit as columns beside the
swimlanes and lanes are columns; the fix (notes placed inside the lane of their anchor, obstacle model P-COM-02/-03) is a
larger redesign. The W003 message is now honest about it. Only the CLI path reports this; other front ends that call the
runner for activity diagrams still see the engine-canvas ratio.

### Nacharbeit 70: activity diagrams: validation of fork and accept degrees (ACT316/317), final nodes entered from the side (items g, h)

**Why.** Reproduced with generic fixtures and the local installDist CLI. (g) `kuml validate` accepted a fork with two
incoming flows and an accept or accept-time event with two outgoing flows (which fires both, an implicit fork), without a
word. (h) In a swimlane layout every flow into an activity final arrived at the top centre of the 24 px circle, so two
arrowheads from different lanes piled up on one point (PNG inspected).

**Change.** (g) `Sysml2ActChecker` gets two warnings, counted over object and control flows between nodes of the diagram,
self-loops ignored: `ACT316` (fork with more than one incoming flow) and `ACT317` (accept-event or accept-time-event
with more than one outgoing flow). Both are warnings, so `kuml validate` still exits 0. Handbook: `sysml2.adoc`
(structural checks). (h) `ActOrthogonalRouter`: for a final or flow-final with two or more incoming forward flows, at
most one flow per side (the one whose source lies furthest down, ties by id) enters at the left or right tip of the
circle at centre height instead of the top, only if the source lies clearly beside the circle and above its centre.
The side route is kept only if it has strictly fewer collisions with foreign nodes, or equal collisions and fewer bends,
than the top route; otherwise the flow keeps the top entry. The remaining flows share the top edge with the reduced count.

**Verification.** New tests: `Sysml2C2ActTest` (fork with two incoming flows, fork with one in and two out, accept and
accept-time with two out, one out, self-loops, flows leaving the diagram), `ValidateCommandActTest` (CLI: `ACT316`,
warning severity, exit code 0, text and JSON), `Sysml2AjFinalEntryTest` (side entry on the circle edge, a foreign node
between source and final bypassed with at most 3 bends and no crossing, the top entry kept when the side approach is
blocked, single incoming flow unchanged). PNGs before and after viewed. Result of the existing suites: see the commit body.

**Not verified.** Windows and Linux rendering, pixel-exact PNG.

**Not fixed.** The other degree rules (join with more than one outgoing flow, decision with more than one incoming flow,
merge with more than one outgoing flow, actions with more than one outgoing flow). Layouts without lanes are routed as
before; a shared trunk or one final per lane was rejected. (e), (i), (j) are out of scope.

### Nacharbeit 69: activity diagrams: wrapped and hard-broken action names, guard labels avoid lane borders (items b, d)

**Why.** Reproduced with generic fixtures and the local installDist CLI (PNGs inspected; Nacharbeit 61/62 had listed
(b), (d), (e) as not fixed and the PNGs confirm it). (d) An action name with `\n` lost the break in the SVG
(`Hold damper,suspend ...`), and a long name was one unwrapped line (8.4 px per character, box height fixed at 60 px), so
the lane grew very wide. (b) A guard on an edge that leaves a decision into another lane was centred on a short
segment: with a long guard the label was drawn outside the image (clipped at the left edge) and crossed the lane
border; the label plan knew neither lane borders nor the image edge. The name of a decision (`showName = true`) always
sat on the right, even where an edge leaves to the right.

**Change.** (d) `ActTextWrap.breakLines` splits at `\n` / `\r\n` / `\r` first (empty paragraphs dropped), new
`ActTextWrap.actionNameLines` (about 24 characters per line, at most 4 lines, then the width grows) is used by the
size provider (`actContentAwareSizeProvider`: width from the longest line, height `max(60, lines * 16 + 28)`, plus 14 px
with a body line), by `renderRegularAction` (one `<text class="kuml-title">` per line, `data-line` on multi-line names)
and by the title rectangles that the label plan avoids. One-line names keep their size and baseline. (b) `planActLabels`
gets `laneBorders` (closed polylines, line obstacles with an owner id that never equals an edge id), `laneHeaders`
(title obstacles) and `canvasBounds` (the area outside the image is covered several times, so leaving the image costs
more than crossing a node and an edge). New `ActControlNamePlacement` puts the name of a decision, merge, fork or join on
the first free side (diamonds: right, left, top, bottom; bars: left first), judged against all routes of the diagram,
and the chosen rectangle goes into the label plan as an obstacle. Handbook: `sysml2.adoc`, section "Long names and
guards".

**Verification.** New tests: `ActTextWrapTest` (forced break, empty paragraphs, CR LF, a name of only breaks, 100 000
character names stay at 12 lines, side choice), `Sysml2ActNacharbeit69Test` (full pipeline: `Hold damper,` stays apart,
60-character name in 3 lines with a box of at most 248 px and a lane narrower than one line of 8.4 px per character, guard
inside the image and clear of lane borders and lines, control name touches no edge). PNGs before and after viewed. Result
of the existing suites: see the commit body.

**Not verified.** Windows and Linux rendering, pixel-exact PNG.

**Not fixed.** (e) / N-COM-A (a note anchored to an `action(...)` line of a part definition, all diagram types: needs its
own wave with drawn-versus-declared note reconciliation and `KUML-NOTE-W002` with the comment line). A guard that fits
nowhere without touching a line (a very long guard in a tight layout, e.g. 40 characters between two close lines) is now
drawn inside the image with its halo but can still sit on a line; a label-aware layout or wrapping to the lane width is
not built. The control-node name is still cut at 40 characters, the action body at 30 characters. Items (a), (c), (f) to
(j) are out of scope ((a), (c), (f) were done in waves AA and AB).

### Nacharbeit 68: sequence diagrams: empty guard `[]`, time observation on a message row, notes on one anchor

**Why.** Reproduced with a generic fixture and the local installDist CLI (PNG inspected). (f) A guard written as `[]` or
`[ ]` passed the idempotent bracket rule and was drawn as `[]`; the SysML left padding reserved width for it. (h) A
`timeObservation` with the same seqNo as a message put its label baseline 4 px below the arrow line, touching the
message label. (i) The second note on one anchor found no free spot within the short inner-column search range and fell
to the opposite side of the stem.

**Change.** (f) New `seqGuardDisplay` (`SeqGuardText.kt`) used by the UML and SysML 2 sequence renderers, the SysML
operand left-padding and the fragment-name width: null, blank and bracketed-empty guards draw no text, the divider stays.
(h) `renderTimeObservation` gets `belowLine` (label baseline y + 14 instead of y + 4), set by the new
`timeObservationSharesRow` at both call sites (`KumlSvgRenderer` and the blocker scene in `SeqNoteScenes`); rows without a
message are unchanged. (i) `SeqNotePlacer` remembers the inner column (right or left) of the first note on a single
anchor and tries it first for later notes on the same anchor, with the same doubled vertical search range the margin
columns have; multi-anchor notes, margin columns and notes without a sibling are unchanged. Handbook pages updated
(`sysml2.adoc`, `uml-dsl.adoc`).

**Verification.** New tests: `SeqGuardTextTest`, guard cases in `Sysml2SeqNamesSvgTest` and `UmlSeqBlankGuardSvgTest`, time
observation cases in `Sysml2C3SeqSvgTest` (shared row, free row, self message), `SeqNoteStickySideTest` (fails without the
fix). PNGs viewed after the fix.

**Not verified.** Windows, CI (no push in this wave), PNGs viewed on macOS only.

**Not fixed.** Author control over the side of a note (a `notePlacement` or layout block, a DSL/API redesign); "always below
the line" for time observations (only rows with a message change); guard brackets on edges in other diagram types; the
sticky side does not apply to notes spanning several anchors.

### Nacharbeit 67: SysML 2 sequence diagrams: clearance after a self message, loop nested in `par`

**Why.** Reproduced with a generic fixture (self message at seqNo 1, next message at seqNo 2, rendered to PNG): the label
background of the next message started 1 px below the loop's arrowhead, so label and arrowhead nearly touched. Item (g),
a `loop` nested in an operand of `par` (operand 1 and operand 2), was rendered and inspected: no defect.

**Change.** `SeqRowOffsets.of` adds `SYSML2_SELF_CALL_FOLLOW_GAP` (12 px) after a self-message row when a message exists at
`seqNo + 1` and no fragment starts there; it combines with the existing fragment rules via `max`, never adds. No gap
when the next message has a seqNo gap. Handbook (`reference/pages/sysml2.adoc`) documents both points.

**Verification.** New `Sysml2SeqSelfCallGapSvgTest` (font independent geometry: label clearance, seqNo gap, row-offset unit
test, fragment-start unchanged, loop in `par` operands inset/containment). `:kuml-io:kuml-io-svg:jvmTest` green. Not
verified: Windows, CI (no push in this wave), PNGs viewed on macOS only.

**Not fixed.** Items (f), (h), (i); several messages in the same seqNo row as a self call; a self call on an active
execution bar (loop starts at the lifeline axis, not at the bar edge); width-aware spacing; other diagram types; UML
sequence path if separate; stale ref numbers in the handbook ("48 px high frame", "Following rows move down by 16 px"
versus `SYSML2_REF_HEIGHT` 28 and `SYSML2_REF_EXTRA_HEIGHT` 0) left for a later wave.

### Nacharbeit 66: sequence diagrams: lifeline head wrapping, labels across foreign execution bars

**Why.** Reproduced with a generic fixture and the local installDist CLI: a long lifeline name widened its head column
without limit, and a newline in a name was not a line break. A message label centred between two lifelines was drawn
with an opaque white background over the execution bar of a lifeline in between.

**Change.**
- `seqHeadLines` / `seqHeadWidth` (kuml-layout-bridge, new `SeqHeadText.kt`), shared by the width providers and the
  renderers: the first `"\n"` is a hard break; names over 24 characters wrap at a space or after `-` / `/` (no camel-case
  splitting, a single long word stays whole); at most two lines, an overflowing second line is cut to 23 characters plus
  an ellipsis; head width capped at 240 px. Applies to the SysML provider (`seqContentAwareSizeProvider`) and to the UML
  sequence width in `UmlLayoutBridge`.
- SysML and UML heads draw two name lines (y 17 / 33) when wrapped; the `«lifeline»` / `«actor»` keyword is dropped
  in every head of the diagram when any head wraps (the one-line name then sits at y 25). A `<title>` with the full name
  is added only to heads that were wrapped, broken or cut; the head height stays 40 px. Unchanged heads are byte-identical.
- SysML only (the UML sequence path has no execution bars): a message, create or destroy label that would cross the bar
  of a lifeline strictly between source and target is moved to the nearest free stretch (6 px clearance to each bar);
  if none fits the full background, the label stays and its background rect is split so the bar remains uncovered
  (`drawSeqLabelWithWhiteBackground` got `excludeXRanges`; default output unchanged). Self-calls and fragment guards are
  not touched.
- LaTeX: no sequence renderer exists there, so it is not affected.
- Handbook: `sysml2.adoc` (SEQ) and `gallery/sequence-diagrams.adoc` describe the rules.
- Tests: `SeqHeadTextTest` (bridge: normalisation, wrap points, cap, ellipsis, provider agreement),
  `Sysml2SeqHeadWrapSvgTest` (c1-c3, d1, d2), `UmlSeqHeadWrapSvgTest`; structural, font independent.

**Verification.** See the final run recorded with the commit; PNGs of c1 and d2 inspected by eye.

**Not verified.** Goldens and renders on other operating systems.

**Not fixed.**
- A layout block with `rowSpacing`, `aspectRatio` and `notePlacement` (redesign, own wave).
- Note columns left and right widening the image to 3.4:1 to 4.5:1.
- Head height above 40 px, or more than two head lines.
- Items (e), (g), (h), (i) and other diagram types.
- A name that is one unbreakable word over about 28 characters is capped at 240 px and may still overflow its head.

### Nacharbeit 65: parametric diagrams: lane clearance of 12 px, part-attribute bindings end at the attribute row

**Why.** Measured on a generic fixture (outer constraint with two inner constraints, a part with attributes) with the
local installDist CLI: nested-binding lanes ran 6 px from the inner edge of the owner box and 8 px from the sibling they
leave; bindings to `Part::attr` ended at the top or bottom edge of the part box, up to 60 px away from the row.

**Change.**
- `ParCompositeLayout.PAR_LANE_CLEARANCE = 12f`; `LANE_X0` uses it, so owner corridors keep 12 px to the owner frame, and
  the short lane between two sibling constraints starts 12 px from the child it leaves. Gaps between siblings grow by 4 px
  where lane slots decide the gap. `LANE_PITCH` (8 px), `APPROACH` (8 px) and the label planning are unchanged.
- Part attributes: a binding that names `Part::attr` ends at the row centre of that attribute on a side edge of the part
  box (West when the other end is an `in` pin, East otherwise). The bridge adds one invisible anchor port per referenced
  attribute (`<part>::attr::<name>`, size 0, no pin drawn); parts without attribute bindings get no port, so those
  diagrams are unchanged. Endpoints without `::attr`, with an unknown attribute name, or on a part without that row
  keep the old behaviour.
- `BddBoxGeometry` (kuml-metamodel-sysml2) holds the vertical geometry of a BDD-style box; `Sysml2DefSvg.renderBox` and the
  bridge both use it, so the anchor row and the drawn row cannot drift apart. Values are the previous literals.
- `ParEnd.attributeIndex` and an optional `partAttributes` argument of `parResolveEnd`.
- Handbook (`sysml2.adoc`): clearance and attribute docking described.
- Tests: `Sysml2ParAttributeAnchorSvgTest` (new: end at row centre +-2 px on the correct side, three distinct rows,
  no ports for whole-part or unknown-attribute bindings, no ports without attribute bindings, owner-lane clearance >= 12 px
  and sibling-lane clearance >= 12 px); font independent.

**Effect on other renderers.** `KumlLatexRenderer` uses only `ParEdgeAdapter`, not `toLayoutGraph`, `parResolveEnd` or
`parEnrich`: the LaTeX PAR renderer is not affected. `check_latex_tests.py` passes.

**Verification.** `./gradlew clean check --no-build-cache --continue` (25 min, 10026 tests aggregated over all modules, 0
failures, 5 skipped); the only failing task of that run was a ktlint line length in the new test, fixed, ktlint, detekt and
`Sysml2Par*` tests re-run green afterwards. Repro with the local CLI on vault examples 28 and 51: ends sit at the row
centre; 51 measured before/after: lane to owner frame 6 -> 12 px, lane to sibling 8 -> 12 px. Vault-examples tests
(including examples 28, 51, 56) pass unchanged; no golden had to change (they are invariant checks, no byte goldens). Sizes of
PAR boxes with nested constraints change (outer box 4-6 px wider).

**Not verified.** Real pdflatex build; Windows; the full `clean check` was not repeated as a single green run after the
ktlint line fix (targeted re-run only).

**Not fixed.** Approach columns in front of inner pins still run 8 px from the child block (`APPROACH` untouched by plan);
top/bottom lane of the channel keeps 8 px below the owner's text; the anchor side follows the first binding of an
attribute (one port per attribute); endpoint markers on parts, a validate warning for unknown attribute names, bundle pitch
and the remaining N-PAR-A items; labels of nested bindings still get `KUML-LAYOUT-W005` in example 51.

### Nacharbeit 64: parametric diagrams: bindings inside a nested constraint carry their names, `kuml render` prints `PAR442`

**Why.** Found with the local CLI on a generic fixture: in a `parDiagram` with nested constraints, the bindings between
an owner and its inner constraints (and between siblings) were drawn without a name, while all other bindings had one.
The cause was a deliberate suppression in `ParEdgeAdapter` (`isInner`), not a loss in layout or label planning. Second,
`include(attributeDef)` in a `parDiagram` is reported as `PAR442` by `kuml validate` (since 323773ab), but `kuml render`
stayed silent.

**Change.**
- `ParEdgeAdapter` no longer suppresses the label of inner bindings: the label is the binding name (anonymous: `src = tgt`).
  Unused helpers removed; the `diagram` constructor parameter is kept for API stability.
- `RenderPipeline` prints `[kuml] WARNING [PAR442] ... Hint: ...` for a `ParDiagram` (only this finding, once per render;
  exit code and output unchanged). The desktop already shows it through `ValidationService`.
- Handbook (`sysml2.adoc`, English only, no German copy exists): nested bindings are labelled, `kuml render` prints `PAR442`.
- Tests: `Sysml2ParNestedBindLabelSvgTest` (new, each nested name exactly once as edge label), `ParEdgeAdapterTest`
  (nested named and anonymous), `RenderParIncludeWarningTest` (new, `[PAR442]` once, SVG written),
  `Sysml2ParLabelInvariantTest` example 51: the nested names must now be drawn; for these five labels only the 2 px
  box-clearance check is relaxed, and up to three `KUML-LAYOUT-W005` (label without a free spot) are accepted for this
  example only (see Not fixed).

**Effect on other renderers.** `KumlLatexRenderer` and the PNG path use the same adapter, so nested labels also appear in
LaTeX output (placement there is not the planner's).

**Verification.** Repro with the installDist CLI (not Homebrew): labels of all bindings drawn, `[PAR442]` printed once.
Tests green: kuml-metamodel-sysml2 jvmTest, kuml-io-svg jvmTest, kuml-cli test, kuml-io-latex test, vault-examples-tests.
Not verified: real pdflatex build of nested labels; Windows.

**Not fixed.** Halo colour on a constraint fill (the halo uses the canvas colour); label anchor near the inner pin; three nested-binding labels of vault example 51 get `KUML-LAYOUT-W005` (no clean spot, drawn on the line); labels of
nested bindings can sit closer than 2 px to a box edge or on a vertical line (e.g. `v_to_drag` in vault example 51);
the other N-PAR-A items (lines near the inner block edge, part-attribute bindings ending at the block top edge, bundles at
10 px pitch); `kuml render` prints only `PAR442`, no other structure findings.

### Nacharbeit 63: sequence diagram: names of activations, fragments and `ref` frames are drawn, blank UML guards stay empty

**Why.** Found with the local CLI on a generic fixture: `executionSpec(name = ...)` and `combinedFragment(name = ...)`
were never drawn, and `interactionUse` showed only `refersTo`, although `name` is a required argument of all three.
The UML sequence renderer drew `[]` for a blank guard (the SysML 2 renderer had been fixed in Wave 2F, item (f) there
needed no change).

**Change.** New `explicitSeqName` (blank, or equal to the element id, shows nothing). Activation bar: name in
`kuml-stereotype` above the bar's top edge, right of it, clipped to 16 characters and to the room left before the next
lifeline axis. Combined fragment: name right-aligned on the tag row, clipped so it never reaches the first guard.
`interactionUse`: `name : refersTo` when the name differs from `refersTo`. Every drawn name also gets a `<title>` with
the full name; a name too long to fit keeps only the `<title>`. UML `UmlSequenceSvg` skips blank guards like SysML 2.
`drawSeqLabelWithWhiteBackground` is now `internal` (output unchanged). Handbook (sysml2 sequence section) updated.

**Verification.** `Sysml2SeqNamesSvgTest` (14 structural tests incl. escaping of `<script>&`, no byte goldens),
`UmlSeqBlankGuardSvgTest` (fails without the fix). Fixture PNGs viewed with the local CLI build.

**Not verified.** Windows and Linux rendering, PNG renderer beyond the viewed fixtures, LaTeX (the LaTeX renderer has
no sequence diagram, unchanged).

**Not fixed.** Other SEQ items (c), (d), (e), (g), (h), (i); an activation name can still touch a message label when the
previous row carries a self call; node ids that contain markup are escaped twice in `<g id>` (pre-existing,
`xmlEscapeAttr` plus the builder); copying the changed SVGs to the presentation repo is a follow-up.

### Nacharbeit 62: activity diagram: the final node is drawn filled, accept-time-events show their name

**Why.** Two symbol defects found with the local CLI on a generic fixture. The inner disc of `finalNode()` was hollow:
`.kuml-class { fill: ... }` beats the presentation attribute `fill="currentColor"` (same cause as the initial node in
Nacharbeit 61). `acceptTimeEvent(name, time)` never drew its name, because the renderer and the layout bridge both used
`timeExpression ?: name`, although `time` is required.

**Change.** The inner disc of the final node uses the class `kuml-pseudo-filled` (as the initial node). New
`ActTextWrap.timeEventLines(name, time)`: name block (at most 2 lines) first, then the time block; a name equal to the time
expression after `trim()` is shown once. Renderer and layout bridge use the same list, so node height grows by one line
height (13 px per line) when a distinct name is present. Name and time lines carry `data-part="name"` / `"time"`. A flow
final needed no change (hollow circle with X is the correct notation). Handbook row for `acceptTimeEvent` updated.

**Verification.** `Sysml2ActSvgTest` (3 new structural tests, no byte goldens), `Sysml2C2ActLayoutTest` (height with name is
exactly one line larger, `timeEventLines` unit test). Fixture PNG before and after with the local CLI.
`check_latex_tests.py` and `./gradlew clean check --no-build-cache` as listed in the hand-over.

**Not verified.** Windows and Linux rendering, PNG/LaTeX renderers (LaTeX lists ACT nodes as text).

**Not fixed.** `forkNode`/`joinNode` bar is drawn with `kuml-class` and `fill="currentColor"` (node fill, not solid black;
seen in the PNG, left as is); the dead `fill="white"` attributes on the outer circle of the final node and the flow final;
other ACT items (b), (d), (e), (g), (h), (i), (j); other diagram types; LaTeX.

### Nacharbeit 61: activity diagram: several unnamed flow finals stay separate nodes, the initial node is drawn filled

**Why.** Two unnamed `flowFinalNode()` calls both received the id `FlowFinal`. The layout bridge resolves nodes by id, so both
merged into one symbol that sat outside its lane and read as a join with two converging edges. Separately, the initial node
was drawn as an empty circle: the stylesheet rule `.kuml-class { fill: ... }` beats the presentation attribute
`fill="currentColor"` that the renderer set.

**Change.** `flowFinalNode` takes `id: String? = null`. If omitted, the id is derived from `name`; the first node keeps it
unchanged, later ones get `-2`, `-3`, ... (first free number), the name is not changed. An explicit `id` that is already used by
an `ActionDefinition` throws `IllegalArgumentException("duplicate activity node id 'X' (flowFinalNode)")`. The initial node
now uses the existing class `kuml-pseudo-filled` (as the state-machine markers do), size unchanged. Both defects were
reproduced with the local CLI first: the unfixed fixture (two lanes, one flow final each) showed one symbol at the lane
boundary; with explicit ids the layout was already correct, so the merge was an id problem, not a layout problem. The
existing documentation of vault example 07 already says "filled circle"; the render now matches it.

**Verification.** `Sysml2DslTest` (2 new tests: id suffixes, explicit duplicate and collision with an auto id throw),
`Sysml2ActSvgTest` (new filled-dot test, new full-pipeline geometry test: DSL, ELK layout bridge, renderer; two groups
`FlowFinal` / `FlowFinal-2`, each centre inside its own lane, centre distance at least two radii; the old
`currentColor` assertion was rewritten to the new class contract). PNG before and after with the local CLI.
`check_latex_tests.py` and `./gradlew clean check --no-build-cache` as listed in the Nacharbeit 61 hand-over.

**Not verified.** LaTeX ACT renderer is not affected (it lists activity nodes as text and draws no symbols). Vault examples
07, 48 and `sysml2-c2/act` were not re-rendered as PNG. Windows and Linux runs.

**Not fixed.**
- `renderFinalNode` has the same hollow defect on its inner disc (`fill="currentColor"` together with `kuml-class`,
  `Sysml2ActivitySvg.kt`, inner circle of `renderFinalNode`).
- No global duplicate-id guard across all node kinds (language change, rejected).
- `initialNode` and `finalNode` have the same default-id collision risk (follow-up).
- Visible change: every ACT example with an `initialNode` (vault examples 07 and 48, `sysml2-c2/act`) now shows a filled
  dot; the sources are untouched. No golden file was changed.

### Nacharbeit 60: block definition diagram: explicit aspectRatio / maxWidth may rotate the flow, the generalisation bus follows the chosen direction

**Why.** In a BDD, `aspectRatio` / `maxWidth` only re-wrapped over-wide layers. A hub with many parts or a generalisation fan
that wrapping cannot bring near the target stayed as it was (P-BDD-06). In addition, `LayoutSpecRunner.layout` applied the
generalisation bus and the allocation docking with the direction taken from the spec, not from the layout that was chosen.

**Change.** `LayoutSpecRunner.layoutInner` now runs the one-more-run rotation of Nacharbeit 58 for `SYSML2_BDD` as well, under
the same conditions (explicit `aspectRatio` / `maxWidth`, no explicit `direction`, target missed after wrapping, adopted only
when `closerToTarget`). The bus and docking moved from `layout()` into `layoutInner` and are applied once, to the chosen
candidate, with that candidate's direction. `KUML-LAYOUT-W002` / `W003` now measure the result after the bus. Candidates are still
compared before the bus, so no existing choice changes. Handbook sentence added in `layout.adoc`.

**Verification.** New `BddAspectRotationTest` (7 tests, geometry only): hub with 8 `refPart` children, fan rotation and bus
end points on the sides facing the flow, explicit `direction` Down and Right never rotated, `maxWidth`, no findings without
options. Rendered a hub (8 parts) and a 6-subtype fan with the local CLI before and after: without options and with
`aspectRatio = 3.0` the SVGs are byte-identical; fan with `aspectRatio = 1.0` went from 912x449 (W003, actual 1.77) to 679x768
without a finding. `check_latex_tests.py`: no change in `kuml-io-latex`, only its geometry input changes with explicit options.

**Not verified.** Linux and Windows runs.

**Not fixed.**
- `maxWidth` alone can now rotate a hub to a tall, narrow picture (hub, `maxWidth = 900`: 949x738 with W002 became 722x1028)
  and then reports `KUML-LAYOUT-W003` for the implicit aspect target 2.5 that the author never set (pre-existing reporting
  rule, also true for state machines).
- Label crossing with `direction = Right` in a BDD, P-LAY-01 parallel spacing, N-BDD-A..C.
- The rotated generalisation bus has no shared trunk: the lines run side by side into the base box.

### Nacharbeit 59: requirement diagram: «satisfy» label sits at the satisfier and never covers box text

**Why.** In a bundle of `satisfy` edges the label was centred on the longest segment, i.e. far from the satisfier, and
a label that crossed two foreign lines (+40) lost against one that covered the title of a requirement box (+10), so box
text could be hidden (PAL-FB-054).

**Change.** `Sysml2LabelPlacement.placeAll` has a new opt-in parameter `preferSourceEnd` (default `false`, so use-case,
activity, parametric and package diagrams are unchanged). With it, candidates start at the source end of the label's own
line, node overlap costs 400 instead of 10, and a small distance term (0.05 per px) pulls the label towards the satisfier;
frame strips stay hard obstacles and a label is never dropped. Only `toSvg(ReqDiagram)` switches it on
(`reqLabelPolicy`). Handbook sentence added in `sysml2.adoc`.

**Verification.** New `Sysml2ReqSatisfyLabelPolicyTest` (source end, no box overlap, off frame strips) and
`Sysml2LabelPlacementSourceEndTest` (pure geometry, never dropped, default identical). Rendered a requirement diagram with
two satisfiers and two groups before and after with the local CLI: both labels moved to the satisfier end.

**Not verified.** Linux and Windows runs.

**Not fixed.**
- Parallel `satisfy` bundles across frames and notes: they come from node placement; changing `PITCH_PX` or `ReqEdgeBands`
  would move goldens and vault examples.
- The partDef column far from its requirements (column assignment in `ReqGroupGrid`, own wave).
- Contains bundles across note text (routing-caused, not touched).
- "Parent below children": not reproducible. Contains edges are already fed parent to child into the layout, and the
  reproduction fixture drew the parent above its children, so no orientation fix applies.
- No golden or vault example changed.

### Nacharbeit 58: state machine: explicit aspectRatio / maxWidth may rotate the flow, edges into composite children avoid the header texts

**Why.** Three findings from the design team's generic state-machine fixtures: (a) `aspectRatio` / `maxWidth` had no effect on a chain or cycle (one state per layer, so wrapping has nothing to wrap), (b) a cycle Off -> Running -> Stopped -> Off drawn with the flow reversed and the start at the bottom, (e) an edge into a child of a composite state ran straight through the composite's title and its `entry` / `exit` / invariant lines.

**Change.**
- (a) `LayoutSpecRunner.layout`: for SysML 2 STM and UML state machines with an explicit `aspectRatio` or `maxWidth` and **no explicit `direction`**, when wrapping still misses the target, one extra engine run uses the orthogonal flow direction; it is adopted only if clearly closer (new `closerToTarget`, direction independent). `aligned` now takes the direction of the run so `sameLayer` centring and initial pinning use the rotated axis. An explicit `direction` is never overridden; `KUML-LAYOUT-W003` / `W002` report the real value of the chosen result.
- (e) New `StmCompositeHeaderAvoidance.kt` (`LayoutResult.avoidCompositeHeaderBand`, called in `aligned` after `pinInitialsToTargets`), top-to-bottom flow only: a vertical edge segment that crosses the title or action lines of a SysML 2 composite and enters a child from above is moved to the nearest free x beside the texts. With room below the band the edge returns to the child's x (end point unchanged); when the child touches the band (the usual case, the frame padding ends where the child starts) the edge enters the same top edge of the child at the free x. New optional `LayoutGroup.headerTextWidths` (estimated title / action widths, font independent) is set by `Sysml2LayoutBridge`.
- (b) No code change, see below.

**Verification.**
- Real SVG (`kuml render`, generic fixture Start -> Off -> Running -> Stopped -> Off): `aspectRatio = 3.0` without direction: 0.57 -> rotated, W003 "actual 8.78" (before: unchanged 0.57, identical output for 1.0 / 3.0 / `maxWidth`); `aspectRatio = 1.0` stays vertical (0.57 is closer than the rotated flow); explicit `direction = Down` unchanged. Composite fixture (Active with invariant, entry, exit; Prepare -> Warm), direction Down: the edge now runs beside the title and lines instead of through them; direction Right unchanged (entry from the side).
- (b) Reproduced: with an initial pseudo-state the cycle already draws Off above Running above Stopped with only Stopped -> Off as the back edge (`withForwardEdgePriority`, Nacharbeit 56/57 state); a UML state machine without an initial already orders y(Off) < y(Running) < y(Stopped) as well. Already fixed, nothing built. `StmCycleBreakingTest` pins both cases.
- New tests: `StmAspectRotationTest` (4), `StmCycleBreakingTest` (4), `StmCompositeHeaderAvoidanceTest` (2, geometry with estimated text rectangles; includes the no-free-x case that leaves the route unchanged).
- LaTeX STM renderer: code unchanged, geometry input may differ in cases a and e. `python3 -I scripts/ci/check_latex_tests.py` passes after the full check.
- Handbook `layout.adoc`: one sentence for (a).

**Not verified.** Linux/Windows runs; OCCT tests are skipped on macOS (Linux-only).

**Not fixed / not covered.**
1. Layout of snake / circle shaped cycles, `sameLayer` deterioration and the length of the long back-edge arc.
2. Header-band avoidance only for top-to-bottom flow and SysML 2 composites (UML composite states carry no header widths); edges from initial nodes inside the composite, edges ending on the frame, the history edge, side entry and title / text alignment (proposal rejected, it would change goldens) are not touched. The title width is an estimate (13 px bold, 8.9 px per character).
3. N-STM-A (c) and (d) are outside this wave.

### Nacharbeit 57: use-case grid measures an explicit aspectRatio / maxWidth with the real geometry, `actorSide = Both` follows the use cases

**Why.** Two findings from the design team's generic fixture (4 actors, 8 use cases in one subject frame, 11 associations, one include): (c) an explicit `aspectRatio` in a use-case diagram missed its target badly (`Right` with `aspectRatio = 1.0` gave 0.47, `aspectRatio = 3.0` gave 1.65), because the shared column estimate (`ReqGroupGrid.chooseColumns`) packs with the default 40 px gutter instead of the 72 px row gutter of this grid and ignores the height of the actor stacks; (b) `actorSide = Both` split the actors by declaration order, so an actor whose use cases all stand in the right column could land on the left and draw a long line across the whole grid.

**Change.**
- `UcFrameGrid.chooseUcColumns`: with an explicit `aspectRatio` or `maxWidth` (and no `wrapColumns`), the column count is chosen with the real geometry (row gutter 72 px, frame padding, actor columns, taller actor stack); `maxWidth` stays a hard limit with the narrowest count as fallback. Without them the shared estimate is called unchanged. `ReqGroupGrid.chooseColumns` is not touched (other diagram types use it).
- `actorSide = Both` only: the layout is placed once in declaration order, the actors are then ranked by the mean x of the use cases they touch (ties and actors without lines by declaration order), the first `ceil(n / 2)` go left, the rest right, and the grid is placed again if the sets differ (at most two passes). `Auto`, `Left` and `Right` take the first pass only.

**Verification.**
- Real SVG (`kuml render`, same fixture): `Right` with `aspectRatio = 1.0`: 0.47 -> 1.25 (2 columns), `aspectRatio = 3.0`: 1.65 -> 3.04. `Both` with 1.0 / 3.0 stays 0.57 / 2.32 (the old pick was already the nearest of the candidates there). Default `Both` 1.44 and `Right` 1.25 are unchanged.
- Declaration order Auditor, Payment Service, Customer, Clerk with `Both`: before, the two actors with right-column use cases stood on the left with lines across the frame; now Customer and Clerk stand left, the others right (same clean picture as the natural order).
- New tests in `UcFrameGridTest`: closest-to-target column count against all `wrapColumns` references, `aspectRatio = 3.0`, `maxWidth`, regression of the default column count, `Both` side assignment and no left-actor line ending in the right column, `Auto` / `Left` / `Right` keep declaration order. Geometry only (font independent).
- Vault examples 05, 16 and 47 rendered with the CLI before and after: byte-identical (47 compared against a build of the unchanged source).
- LaTeX: no change to the TikZ renderer; the use-case LaTeX output only moves through layout positions for an explicit `Both` / `aspectRatio`. `python3 -I scripts/ci/check_latex_tests.py` passes.
- `KUML-LAYOUT-W003` for a use-case diagram fires when the picture is too wide for the target (e.g. `Right`, `aspectRatio = 1.0`: "actual 1.27"). It stays silent when the picture is too narrow (`Both`, 1.0 -> 0.57), because the use-case call keeps `bothSides = false`; not widened here.

**Not fixed.**
1. Lines from actors to use cases on both sides of the grid still cross it (the default fixture's Customer to Use Case 2, Payment Service to Use Case 5): needs a bipartite placement of the use cases by actor (redesign). The planned half-gutter lanes (left-actor wires in the upper, right-actor wires in the lower half of a row gutter) were not implemented: they need changes inside the slot logic of `UcEdgeLanes.separate`, which is too risky for this wave.
2. The default path (no explicit `aspectRatio` / `maxWidth`) still estimates with the 40 px gutter and an over-wide corridor; protected by vault examples 05 / 16 / 47 and the goldens.
3. Notes in the side columns of a subject frame are not part of the column choice (belongs to the notes-hindrance work, P-COM-02/03).

### Nacharbeit 56: the same requirement reqId with different text in different documents is reported (OKF-W-009)

#### Why

P-REQ-03. `REQUC218` compares requirements of one script only; two documents of a workspace could declare `R-1` with different statements and nothing noticed. Reproduction before the fix (generic fixtures, local CLI): `kuml workspace validate <dir> --evaluate` with `a.md` and `b.md` declaring `R-1` with different text gave no finding.

#### Change

- `WorkspaceBlockEvaluator.evaluateBlock` extracts the diagram once and now also returns the requirements of a SysML 2 model (`BlockEvaluation.requirements`; non-empty `reqId` and text, external stubs skipped). `evaluateDocuments` aggregates them across the evaluated documents (`reqIdConflictFindings`) and reports `OKF-W-009` (WARNING, not promoted by `--strict`) on every later document whose whitespace-normalised, case-sensitive text differs from the first declaration (documents in path order). One finding per reqId and document, capped at 100 plus a summary finding. The message names the reqId and both documents, never requirement text or names; the line is the opening fence of the block (the model has no per-requirement source position).
- Only with `--evaluate` (CLI) or `evaluate:true` (MCP), because `reqId` and text live in the script. Hints in the CLI and the MCP note name the new check. Handbook `knowledge-workspaces.adoc` and `authoring-mcp.adoc` updated.
- New tests: three `WorkspaceCommandTest` cases (conflict, JSON, `--strict`, `--document` scope, silent cases, three documents) and `ReqIdConflictFindingsTest` (empty text/reqId, single document, case, cap).

#### Verification

`./gradlew clean check --no-build-cache --rerun-tasks` was BUILD SUCCESSFUL in 19m 17s (10,672 test cases in the result XMLs, 5 skipped, 0 failed; detekt, ktlint and the LaTeX tests are part of `check`). `python3 -I scripts/ci/check_latex_tests.py` passed. The first run failed once on a test assertion of mine (the plain-validate hint names the code), fixed before the commit. Local CLI reproduction after the fix: the conflict warns, identical text and a single document stay silent.

#### Not fixed

Only the evaluate path (no check without scripts); a block without a renderable diagram contributes no requirements; conflicts with documents outside a scoped call are not seen; the same reqId with different text inside one document is `REQUC218`'s job; P-REQ-04, REQ layout and all other items untouched.

#### Not verified

Windows, real customer workspaces, and the Desktop UI display of the new code. The Desktop MCP port is stubbed in `DesktopMcpWorkspaceToolsTest`; the MCP path shares `evaluateDocuments` and was verified through that function only.

### Nacharbeit 55: REQ group frames keep notes off their lines, notes owned by one group get room inside it, duplicate membership is reported

#### Why

N-REQ-A items (e) and (g); (f) was tried and reverted (see Not fixed). Reproduction with the local CLI and neutral fixtures (three groups of three requirements, `wrapColumns = 3`, notes anchored to one card, to two cards of one group and to cards of two groups; nested groups with a requirement `include`d twice):

- (e) the note placer sees a group frame only as a soft 2000-cost line, so with the cards filling the frame a note could sit on the frame line, and a note about one group's cards had no room inside that group.
- (g) the bridge already gives every node one group (the first in declaration order), so frames of the grid path cannot overlap or enclose a stranger (checked by the new geometry test on nested groups). The second membership was dropped silently.

#### Change

- `ObstacleKind.KEEP_OUT`: a hard obstacle for note rectangles (`overlapsNote`), ignored by anchor-line routing. `Sysml2NotePlacement.place` adds an 8 px strip on each side of every requirement-group frame line (REQ diagrams only; `obstaclesOf`, which all diagram types share, is unchanged). It sits in `Sysml2NotePlacement`, so the SVG and the LaTeX renderer share it.
- `ReqNoteRoom` (new): group membership and the notes a single group owns (all anchors are requirements of that group). `LayoutGroup.noteStrip` (new, default `null`): the bridge sets it; `ReqGroupGrid.packGroup` grows the frame by that strip below the cards (notes side by side, widths plus 12 px gaps).
- `NotePlacementConfig.noteHomes` (new): the placer first searches the owning group's strip (6 px grid, at most 600 candidates) for the cheapest position whose anchor lines can be routed; otherwise the general search runs as before.
- `LayoutGraph.ignoredMemberships` (new, default empty) and `LayoutCodes.DUPLICATE_GROUP_MEMBERSHIP` = `KUML-LAYOUT-W007`: a requirement listed in two groups stands in the first one and the layout warns.
- Handbook `layout.adoc` (group grid section, warning table) and `sysml2.adoc`. Vault example sources were not edited.
- New tests: `ReqNacharbeit55Test` (sibling and child frames, no stranger in a frame, duplicate membership with finding, 8 px band, owned notes inside their frame without covering cards, two-group note reserves nothing).

#### Verification

`./gradlew clean check --no-build-cache --rerun-tasks` was BUILD SUCCESSFUL in 19m 24s (10,665 test cases in the result XMLs, 5 skipped, 0 failed; detekt, ktlint, the vault example tests and the LaTeX tests are part of `check`). `python3 -I scripts/ci/check_latex_tests.py` passed. Neutral fixtures were rendered to PNG with the local CLI and looked at: owned notes stand inside their frame, the two-group note stays outside, no note sits on a frame line.

**Not verified:** GitHub CI, Linux/Windows font differences, LaTeX output visually (it shares the same placement code and bridge layout).

**Not fixed:**

- (f) separating the diagram `wrapColumns` from the cards inside a group was implemented and reverted: it changes the picture of the fixtures `sysml2-e2a/req-grid`, `req-grid-right` and `req-grid-subject` (all use groups with a diagram `wrapColumns = 2`), and `Sysml2ReqLayoutInvariantTest` ("no two parallel segments ... closer than 6 px") then fails on `req-grid-right` (`satisfy:Platform::Logging` / `satisfy:Platform::LocalDeadline`, 5 px apart). It passes again without the change. A separate `groupColumns` option (proposal of Alan Kay) is the safer route.
- A note owned by one group goes into the strip only if its anchor lines can be routed from there; otherwise it lands wherever the general search puts it (possibly outside the frame), and the reserved strip stays empty. The strip is always below the cards, also for `direction = Right`.
- Notes anchored in several groups (P-COM-02), free choice of note side or position, edge bundles (P-REQ-04), P-REQ-03, items (a) to (d).
- Diagrams without any `wrapColumns`/`aspectRatio`/`maxWidth`/`sameLayer` (ELK path): group frames come from ELK and were not changed; frames and strips only exist in the grid path. The duplicate-membership warning applies to both paths.

### Nacharbeit 54: extend labels stay inside the subject frame, actor boxes grow with their lines

#### Why

UC items (a) and (d). Reproduction with the local CLI and a neutral fixture (`Operator`, eight use cases `Process Order` ... `Merge Orders`, `wrapColumns = 1`, `actorSide = Right`, an `extend` with a 56-character condition that runs as a C):

- (a) the label was 272 x 49 px and, because the frame is only about 207 px wide with the spur 17 px from the border, no free spot existed inside it; the placer took the least bad one, outside the frame (a group border is a `FRAGMENT` line with cost 20000, so crossing it was tolerated).
- (d) `planAttachments` spreads line ends over `height - 24` px, so eight lines on the 100 px actor gave 9.5 px, and the lane planner fell back to 8 px.

#### Change

- `Sysml2EdgeMetadata.labelWrapChars` (new, default `null`); `extend` conditions longer than 38 characters (40 with brackets) wrap at 23 characters; shorter ones keep the default wrap, so existing one-line labels do not change (a general 23-character wrap made `uc-grid` labels taller and a foreign actor line then crossed one). `drawnLabelLines` honours it, so size and drawing stay in sync. The 84-character display cap is unchanged.
- `LabelRequest.extraCandidates`; new `FrameKeeper`; `Sysml2DiagramLabelPlan.compute(keepInsideFrames)` (default `false`, so all other diagram types are unchanged). With the flag the owner frame is the group that contains both ends of the line; the label may only take the frame deflated by 4 px (hard `avoid` half planes), extra candidates beside every segment are clamped into it, and a final guard clamps the chosen rectangle in. A label that then sits on its own line gets the halo and is marked not clean. A label wider than the frame is marked not clean. Only the UC path passes `true`.
- `UcFrameGrid.actorHeight(lines)`: 14 px per line end plus 24, never below 100, at most 212. The corridor between actor column and frame uses 14 px per line. `UcEdgeLanes.plan(actorIds)`: corridors that lead to an actor use 14 px only; the pitch order is 14, 12, 8 px. Deviation from the brief ("no fallback to 8 px"): a group that cannot get 14 px stayed unmoved in `UcPersonalschleuseInvariantTest` (two association lines 1.5 px apart), which is worse than 8 px, so 8 px stays as the last resort.
- `Sysml2ActorSvg`: the figure keeps its 100 px size and is centred in a taller box; a 100 px box renders as before.
- `UcEdgeLanes.nudgeEnds`: when a conflict consists only of fixed end segments (the taller actor box moved ports so that two lines ended 1.5 px apart in `usecase-personalschleuse`), the end segment at a use case slides along the ellipse side by 8 px.
- Changed test: `Sysml2Wave2EbRenderTest.foreignLines` takes the nearest `include`/`extend` line (not any line) as the owner of a label; in the `uc-grid` example the label sits on its own dashed line (the row gutter has two actor lines 3 px apart below it), and an association line was nearer to its centre. Nothing else in that test was relaxed.
- Handbook `sysml2.adoc` (UC section). Tests: `UcExtendLabelInFrameTest`, `Sysml2UcNacharbeit54Test`, additions to `UcFrameGridTest` and `UcEdgeLanesTest`. Vault example sources were not edited.

#### Verification

`./gradlew clean check --no-build-cache --rerun-tasks` was BUILD SUCCESSFUL in 19m 34s (10,659 test cases in the result XMLs, 5 skipped, 0 failed; detekt, ktlint and the vault example tests are part of `check`). `scripts/ci/check_latex_tests.py` passed. The reproduction fixture was rendered with the local CLI before and after and inspected as PNG: the label is inside the frame; the eight actor lines run in separate lanes.

**Not verified:** no Windows run, no Intel Mac, LaTeX output was not compared visually (taller actor box and routes follow the layout automatically). The `KUML-LAYOUT-W005` report for UC diagrams was not wired: the flag `clean = false` is set, but only the PAR path reports it.

**Not fixed:**

- In the narrow-frame repro the label still sits on its own C line (with halo), because the frame leaves no room beside it; fixing that needs frame growth, which was out of scope.
- A single word wider than the frame cannot be kept inside.
- The 84-character cut of long conditions contradicts "nothing is cut"; left as is (locked by `Sysml2Wave2EbTest`).
- The label of an adjacent extend with `wrapColumns = 2` can sit on a foreign line.
- More than 13 lines on one actor: the pitch shrinks below 14 px (cap of the box).

**Not covered:** (b) `actorSide = Both`, (c) `aspectRatio`, frame growth, other sections, release and tag.

### Nacharbeit 53: refPart type validated, typed attributes get no edge (locked), attribute default text pinned

#### Why

N-BDD parts (c), (d) and P-BDD-05. Reproduction used neutral fixtures (`Controller`, `Druck`, `Temperatur`, `Mode`) rendered with the local CLI.

- P-BDD-05: a `refPart` whose `typeId` matches no part definition (typo, or a custom `id`) was dropped from the diagram without any message, because the BDD projection skips an unresolved reference edge.
- (d) reproduced: `default = -5.0` and `default = 5.Pa` both show `-5 Pa` / `5 Pa` with a non-breaking space, `defaultLiteral = "-5"` shows `-5` verbatim (by contract), an attribute without default shows no unit. No renderer defect. The only way to lose the unit is a type id mismatch: `formatFeature` finds the unit by `it.id == f.typeId`, so `attribute(..., typeId = "Temperatur")` on `attributeDef("Temperatur", id = "tmp")` shows `= 3` without unit. That is a model error, not a renderer bug.
- (c) decided: no edge from a block to a value or enumeration type; the attribute line already shows type, value and unit.

#### Change

- New check `SYSML2_REFPART_TYPE_UNKNOWN` in `Sysml2AnalysisChecker` (error, element id is the refPart usage id, reported by `kuml validate` through the existing BD branch; no CLI wiring change). It fires when the target is missing or no `PartDefinition`; the hint names the id when a part definition with that name exists under a different id. Owner detection reuses the projection rule (`<owner>::<name>`, no further `::`). Diagrams that exclude the owner produce no finding.
- (c) No code change; `BddTypedAttributeNoEdgeTest` locks that no edge targets an included attribute or enumeration definition and that the attribute lines stay.
- (d) No code change; the same test file pins `-5 Pa`, `-5` (literal), no unit without default, and the custom-id lookup behaviour on the string level.
- Handbook `sysml2.adoc`: types need no `include`, numeric default vs `defaultLiteral`, id lookup of the unit, forward references of `refPart` and the new error.
- New tests: `Sysml2RefPartCheckerTest`, `BddTypedAttributeNoEdgeTest`, `ValidationServiceTest` (refPart case), `ValidateCommandRefPartTest`. Vault example sources were not edited.

#### Verification

`./gradlew clean check --no-build-cache --rerun-tasks` was BUILD SUCCESSFUL in 19m 56s (about 10,646 test cases in the result XMLs, 5 skipped, 0 failed; detekt, ktlint and the vault example tests are part of `check`, no example or golden changed). `scripts/ci/check_latex_tests.py` passed; `kuml-io-latex` does not reference the BDD projection (grep), so it is unaffected. The reproduction fixture was rendered with the local CLI and inspected as PNG.

**Not verified:** no Windows run, no Intel Mac.

**Not fixed:**

- (c) the `TypedBy` edge. Needs a new `BddEdgeKind.TypedBy` (dashed line, open arrowhead, no role/multiplicity labels) in projection, SVG/PNG renderer, layout bridge and legend. Composition was rejected because it reads as decomposition and would move `= value Unit` out of the attribute line. The empty-space part belongs to P-BDD-06/P-LAY-01.
- (d) a unit without a default (`druck : Druck (Pa)`): `[..]` is the multiplicity suffix, so a new suffix syntax would be needed.
- (d) a custom attribute definition `id` makes the unit lookup fail silently; reported only, no renderer workaround.
- Attribute type validation (built-in types like `Real` have no definitions, so it would raise false positives).

**Not covered:** (a), (b), (e), (f), (g), (h); P-BDD-06; layout of floating type boxes; all other sections; release and tag.

### Nacharbeit 52: BDD edge multiplicity 1 drawn, flow port listed once, unit symbols documented as fixed

#### Why

N-BDD-B/C parts (a), (f), (h). Reproduction used generic fixtures (`Door`, `DoorLock`, `Pump`, `FuelPort`).

- (h): `Sysml2BddProjection` suppressed the end label when the multiplicity was `1`, so some edges showed a multiplicity and some did not.
- (f): a port whose definition carries flow properties was drawn twice, as a port row and as a flow line.
- (a): kUML builds no plural anywhere; `formatAttributeValue` prints `<number><NBSP><unit>` with the unit exactly as given (`unitSymbol` of the attribute definition or the `[..]` suffix). A plural such as `Türen` therefore comes from the symbol the model author wrote.

#### Change

- (h) Composition and reference edges always carry their multiplicity as end label, `1` included. Analysis-case compositions and `«subject»` edges still have none. Text feature lines do not show `[1]` (unchanged).
- (f) For a port with at least one flow property, the port row is dropped (the port id joins `hiddenFeatureIds`) and the flow lines now read `<dir> <port>.<flow> : <Type>`, e.g. `in fuelIn.fuel : Mass`. Ports without flow properties keep their row. The conjugation sign `~` is no longer shown for such a port (deliberate, the effective direction of the flow line already reflects it).
- (a) No code change: the unit symbol stays verbatim. Pinned by a test; handbook states that `unitSymbol` is never inflected.
- Handbook `sysml2.adoc`: unit symbol sentence, port flow line format, always-visible edge multiplicity.
- Changed tests: `Sysml2Wave2EbTest` (composition with multiplicity 1 now has end label `"1"`), `PortsFlowsProjectionTest` (flow line format, hidden port ids). Vault example sources were not edited.

#### Verification

See the commit message for the build and test results. New tests: projection level (`PortsFlowsProjectionTest`), SVG text nodes (`Sysml2BddSvgTest`), `formatAttributeValue` (`Sysml2Wave2EbTest`).

#### Not verified

- Real glyph width; Intel Mac and Windows.
- LaTeX BDD: `kuml-io-latex` does not use `BddProjection`, so it is unaffected by (f) and (h) and still shows the old double port line and no edge labels. Not changed, not in scope.

#### Not fixed

- `unitPlural` or any singular/plural distinction for units (would need a new DSL, metamodel, JSON and printer field).
- Placement of edge labels beyond (h); flow lines of a hidden port are still capped by `MAX_COMPARTMENT_LINES`.
- N-BDD-B/C (b), (c), (d), (e), (g) and P-BDD-04 to 06.
- Vault examples whose render changed (a BDD composition of multiplicity 1 now shows a `1`): see the build result in the commit message.

### Nacharbeit 51: BDD box width includes the attribute value, `defaultLiteral` shown verbatim

#### Why

N-BDD-A, reproduced first with a generic fixture (enumeration literal `nicht in diesem Abschnitt`, a `partDef` with `defaultLiteral = "nicht in diesem Abschnitt"`, `defaultLiteral = "1.0"` and `default = 1.0`; `which kuml` pointed at the local build):

- Width: reproduced. The bridge measured `widthProbe` (feature lines without ` = value`) while the SVG draws the lines with the value, so a long default ran out of the box on the right.
- Literal: reproduced. `defaultLiteral = "1.0"` was drawn as `= 1`, because `defaultLiteral` and the numeric `default` both end up in `defaultExpression` and the formatter could not tell them apart.

#### Change

- `Sysml2LayoutBridge.bddContentAwareSizeProvider` measures `BddBoxContent.featureLines` (the lines that are drawn). `BddBoxContent.widthProbe` is removed (its only user was the bridge). Formula, 220 px floor and edge puffer are unchanged; no truncation, wrapping or upper limit.
- `attribute(..., defaultLiteral = ...)` marks the `AttributeUsage` with the metadata flag `kuml.defaultLiteral` (`DEFAULT_LITERAL_META_KEY`). `toFeature` copies only that one key to `KermlFeature.metadata`. The numeric and unit overloads are untouched, so models without `defaultLiteral` serialise as before.
- `formatAttributeValue(raw, typeUnit, isLiteral = false)` returns the text unchanged when `isLiteral` is set (no `.0` trimming, no unit, no quotes). The BDD (`formatFeature`) and the IBD attribute compartment (`Sysml2IbdAttributes.line`) pass the flag.
- Behaviour change in the IBD and BDD: a `defaultLiteral` that looks like a number with a unit (`"20.0[°C]"`) is no longer normalised to `20 °C`; use the numeric `default` plus the unit of the attribute type for that. Two existing assertions (`Sysml2IbdWaveMTest` in `kuml-metamodel-sysml2` and in `kuml-io-svg`) that expected the old normalisation were adjusted.
- Handbook: `sysml2.adoc` (enumerations: verbatim literal versus normalised numeric default, width includes the value).

#### Verification

- New `Sysml2BddValueWidthTest` (layout-bridge, font independent: every feature line fits the provider width, long default widens the box, `1.0` literal versus `1` numeric, IBD `-5<NBSP>Pa` versus verbatim literal, JSON round trip and unchanged JSON without the flag) and a new case in `Sysml2BddSvgTest` (SVG text).
- `./gradlew clean check --no-build-cache --rerun-tasks`: BUILD SUCCESSFUL in 19 min 40 s, 10627 tests, 0 failures, 5 skipped (not touched by this change). Vault-examples tests ran and are unchanged. `scripts/ci/check_latex_tests.py`: LaTeX skip guard passed.
- Repro rendered to PNG before and after with the local CLI: the box now holds the full value, `= 1.0` for the literal, `= 1` for the number.

#### Not verified

- Real glyph width for capital-heavy text (the estimate stays at 6.6 px per character).
- LaTeX: `Sysml2DefLatexRenderer.formatBdd` writes `= $it` raw and does not use the formatter, so its value text is unaffected; box size follows the bridge width and is covered only by the existing LaTeX tests (green), not looked at as a PDF.

#### Not fixed

- A width limit with line wrapping for very long values (a redesign).
- N-BDD-B/C and P-BDD-04 to 06.
- No vault example or golden needed a change; none was edited.

### Nacharbeit 50: STM label wrap without mid-word hyphens, bare name without colon

#### Why

Two STM items (N-STM-A c and d), reproduced first with a generic fixture (`layout { labelMaxWidth = 150 }`, `which kuml` pointed at the build). The width does reach `StmLabelWrap.wrap` (150 px gives 20 characters), so the cause was not a wrongly passed width but the wrap itself:

- c: reproduced. A word of 23 characters such as `Zulauf.schliessen(` was cut in the middle and got a `-` inserted (`schli-` / `essen(`); `Kuehlung.freigeben()` (21 characters with the `/ ` prefix) left a lone `)` on its own line; `Auf-/Zulauf` was not a break opportunity. The report of `Spannungsau-` at 12 characters did not reproduce with this width; a single word of 16 characters stays whole.
- d: reproduced. `showName = true` without trigger, guard and effect drew `init:` with a dangling colon.

#### Change

- c: `StmLabelWrap` break order inside a part: at spaces; before `&&` and `||`; after `-`, `/` and `,`; after `(` only for an atom that is still too long; hard break last. `)`, `]`, `,` and `;` never start a line. A glued `/ effect` that does not fit as a whole is un-glued (the `/` stays, the effect wraps on). The hard break adds no hyphen and cuts pieces of `maxChars`, so the pieces concatenated give the word. The limit stays hard, `boxSize` is unchanged.
- API change: `StmLabelLine.hyphenated` is renamed to `StmLabelLine.brokenInWord` (the line ends in the middle of a word; no character was added). No binary-compatibility dump exists in the repo.
- d: `Sysml2EdgeAdapter.transitionLabelParts` adds the colon only when trigger, timer, guard or effect follows; otherwise the bare name. `formatTransitionLabel` and `metadata.label` (LaTeX) follow.
- Handbook: `sysml2.adoc` (transition labels: break order, no inserted hyphen, bare name).

#### Verification

- New `StmLabelWrapTest` (8 cases, layout-bridge, font independent). `StmLabelPlacerTest` adjusted: the hard-break case now expects `brokenInWord` and no `-`, `glued` no longer drops a hyphen, `hyphenated` renamed. New case in `Sysml2StmShowNameTest` (name only gives `init`, name plus trigger gives `init:`, `tick`).
- Looked at as PNG with the local CLI before and after (`scratch/stm-wrap.kuml.kts`, not committed).

#### Not verified

- No run against the real PAL source.
- LaTeX: (c) does not apply (the LaTeX renderer does not use `StmLabelWrap`); (d) reaches it through `metadata.label`. Not looked at as a PDF.

#### Not fixed

- N-STM-A (a), (b) and (e).
- `maxChars` and `CHAR_W` are unchanged on purpose (they size the layer gap).
- A group of arguments that cannot be broken at a separator or after `(` is still cut inside a word as the last resort.

### Nacharbeit 49: REQ subject edges, group-local wrapColumns, derive/trace labels, empty part def height

#### Why

Four REQ items (N-REQ-A a to d), reproduced first with generic models (`which kuml` pointed at the build):

- a: not reproduced as a bug. With `showSubjectEdges = true` the bridge and the SVG draw the «subject» edge (`subject:Watchdog::Platform` in the `req-grid-subject` fixture). The edges the author expected were missing because the pair already had a `satisfy` edge (suppressed by design) or because the subject was not in the diagram. `subjectRef` is an id; the DSL default id equals the name, so name versus id was not the cause.
- b: missing feature. `group { layout { wrapColumns } }` did not exist (the REQ builder `layout` cannot be called inside a group).
- c: reproduced for edges between one pair whose labels land on the same spot (routes closer than a label height). With well separated routes the labels did not collide.
- d: the height does not come from a connection buffer (the REQ path has none). `reqContentAwareSizeProvider` had no `PartDefinition` branch, so every block got the 280 x 120 default.

#### Change

- b: `RequirementGroup.wrapColumns` (default `null`), group-scope `layout { wrapColumns = n }` (new receiver `GroupLayoutScope`, offers `wrapColumns` only), `groupById(..., wrapColumns)`, printer round trip, `LayoutGroup.wrapColumns` (public field with default, no binary-compatibility dump exists in the repo). The group grid uses the local value for the members of exactly that group; a local value alone (no diagram `layout`) switches the grid on (`ReqGroupGrid.applies`, `LayoutSpecRunner`). Range 1..32 like the diagram value: check `LAYOUT444` (error).
- a: no behaviour change. New warning `LAYOUT443`: `showSubjectEdges = true` and the subject of a requirement is not in the diagram. Handbook explains the satisfy suppression.
- c: `Sysml2LabelPlacement.stackSamePairLabels`: labels of edges between the same pair of node boxes that collide are stacked across the edge direction (derive, trace, then by id, 4 px gap). Routes unchanged, no collision means no change.
- d: an empty `partDef` (no features, constraints, performs, exhibits) is `16 + 18 + 16 = 50` px high and at least 100 px wide in a REQ diagram. A block with more than two attached edges (satisfy, verify, refine, trace, opt-in subject) keeps the old 280 x 120 box.
- Handbook: `layout.adoc` (group-local value, label stack, checks 443 and 444), `sysml2.adoc` (satisfy suppression, invisible subject).

#### Verification

- New: `ReqNacharbeit49Test` (9 cases, layout-bridge: local columns give 2 and 3 rows, no engine call, local wins only in its group, `applies`, empty part sizes, hub keeps default, subject edge versus satisfy), `Sysml2Nacharbeit49Test` (5 cases: DSL, scope offers `wrapColumns` only, printer, 444, 443), `Sysml2LabelStackTest` (3 cases, font independent, rectangles only), one SVG case in `Sysml2ReqEdgeLabelSvgTest` («subject» edge id and label).
- Looked at as PNG with the local CLI: `req-grid-subject` (subject edge drawn for the unsatisfied subject only), a generic 6-member group with `wrapColumns = 3` (2 rows, stacked derive/trace labels, compact block).
- Vault examples: the first full run failed `Sysml2ReqLayoutInvariantTest` (parallel segments under 6 px) after shrinking hub blocks; hubs now keep the default box and the test is green. Fixtures and goldens were not changed.

#### Not verified

- LaTeX: the LaTeX REQ renderer has its own label placement, so (c) does not apply; (d) reaches it only through the layout sizes. Not looked at as a PDF.
- Windows and Linux were not run.
- The PNGs of the vault examples were not looked at one by one.

#### Not fixed

- N-REQ-A (e), (f), (g), P-REQ-03 and P-REQ-04 (rail placement of blocks far from the requirements); arrangement of groups relative to each other.
- A compact block with few edges can still sit far from its requirements (rail placement, not height).
- The label stack is not re-checked against group frame strips.
- The route bands are sensitive to small box size changes (a hub 8 px lower already produced two parallel segments 5 px apart); that is why hubs keep the old size. A real fix belongs to the routing.

### Nacharbeit 48: IBD port order, owner port side, port flow glyph, item-flow label

#### Why

Four IBD items (N-IBD-F d, e, f, g), reproduced first with a generic Source / Sink / Frame model (`which kuml` pointed at the build):

- d: not reproduced as a wrong order. In the fixture the ports followed their route coordinates, which differ. The code did, however, resolve equal coordinates by the port id (owner ports: always by id), not by declaration.
- e: reproduced. With the default flow (down) the `in` owner ports sat on the right frame side and the `out` port on the left; the side came only from the position of the connected part port.
- f: reproduced. A port whose direction comes only from the `flowProperty` of its `portDef` (no `direction =`) drew no triangle; `inout` never drew one.
- g: not reproduced as an overlap in a PNG. Read from the code: the item-flow text of a mid-line arrow was drawn by `emitMidArrows` at fixed offsets, outside the label plan, so the planned connection label did not know it.

#### Change

- d: `ibdSpreadPorts` / `ibdSpreadPortsInFrames` take a `declarationIndex` (default empty, existing callers unchanged). Order along a side: coordinate (compared at 1 px), then declaration order (`ibdPortDeclarationOrder`: position of the port usage in `model.usages`), then the key. Both part port sites (`enrichIbdPortPositions`, `ibdContentFrame`) pass it. Owner ports are processed in declaration order instead of id order, so ports at the same coordinate keep it. Where a side is too short, the existing even distribution still wins over the declaration order.
- e: `ibdPreferredOwnerSide(direction, flow)`: `in` on the entering side, `out` on the leaving side (down: top / bottom, right: left / right, left: right / left, up: bottom / top; `inout` and undirected ports keep the old placement). `placeOwnerPort` has a `prefer` parameter; the preferred side is used unless it is the excluded one (the connector would have to cross the part), then the nearest side as before. The diagram flow comes from `IbdDiagram.layout.direction` (default down).
- f: `PortUsage.effectivePortDirection(model)` (declared direction wins; otherwise from the flow properties of the port definition with conjugation; different directions give `inout`; none gives `null`). Part ports and owner ports draw the glyph from it: the existing triangle for `in` / `out`, two triangles base to base for `inout`. The triangles carry `data-flow="in|out|inout"` and the class `kuml-ibd-port-flow` next to `kuml-sysml2-port-dir`.
- g: `drawnLabelLines` appends the item-flow labels (one line per mid-line arrow, declaration order, after the connection label), so the label plan reserves one rectangle for both and the planned label draws both in one `data-label-rect` block. `emitMidArrows` draws only the arrows for a planned edge; without a plan (legacy path) it still draws the text at the arrow. `midArrows[].label` is unchanged (tests, LaTeX).
- Handbook: `sysml2.adoc` (port glyph and owner port side).

#### Verification

- New: `EffectivePortDirectionTest` (5 cases, `kuml-metamodel-sysml2`), `Sysml2IbdPortOrderTest` (5 cases, `kuml-layout-bridge`: tie by declaration, coordinate first, declaration index, side table, preferred side and the excluded fallback), `Sysml2IbdPortOrderAndFlowSvgTest` (4 cases, `kuml-io-svg`, full ELK pipeline: glyph counts per `data-flow` including conjugation, `inout` and a plain port without glyph; owner port sides for down and right; owner ports at one coordinate in declaration order; item label in the one label block and nowhere else). The owner order test fails with the old `sortedBy { it.id }` (checked by reverting the line once).
- Looked at as PNG with the local CLI before and after (fixture in the session scratchpad, not committed): in ports on top and out port at the bottom, triangles on the flow-property-only ports, `kb : Line` and `Water` in one block.
- Changed expectation (intended): `Sysml2WelleBRenderTest` "ports" (vault-examples tests): the port `telemetry` has no declared direction, but its port definition has flow properties in both directions, so it now draws the `inout` glyph; the assertion counts the glyphs by `data-flow` instead of three triangles. No sample or golden file was edited.
- Kotest note for test names: a name starting with `f:` or `x:` is a focus or disable prefix and silently skips the other tests of the spec.

#### Not verified

- Windows and Linux were not run (the worker-pool tests are flaky under load on Windows).
- LaTeX: the LaTeX IBD renderer draws neither ports nor owner frames, so e and f do not apply there; g and the part port order share only the edge adapter. Parity for the flow glyph is a gap.
- The effect of (d) on the vault examples is only what the full test runs showed; the PNGs of the examples were not looked at one by one.

#### Not fixed

- `side =` on a port (the author choosing the side) and binding a port to a side: new DSL API with builder, printer, round trip, LaTeX and handbook; not part of this wave. Part ports keep the side of the route.
- Unconnected ports are not drawn at all (ports come from the wires), so their placement in declaration order has nothing to order.
- No fallback for an owner port whose forced side makes the connector cross the owner frame. The only check is the part it connects to (excluded side). The routes of the forced ports can be long (an `in` port on the top frame side wired to a part below another part runs around it).
- The 1 px tolerance only joins coordinates that round to the same pixel; ports on one side with distinct coordinates keep the order of the routes, not of the declaration. On a side that is too short the even distribution overrides the declaration order.
- Item-flow labels now sit below the connection label (not at the arrows); two flows of the same item type give two identical lines.
- Collisions of a label block with foreign edges, ports and part titles, duplicate labels with fan-out, collinear neighbour edges, P-IBD-08 (all need a real placement model).

### Nacharbeit 47: IBD attribute values, connection direction, flow double edge, owner frame

#### Why

Four IBD defects (N-IBD-C, F a, F b, F c). Reproduced by comparing the vault-examples render output of `master` with the branch (see below) and by the new tests; not reproduced as a PNG with the local CLI for F a and F b (read from the code: `IbdEdgeAdapter` hard-coded no head, and a flow without `via` was always an own line).

#### Change

- N-IBD-C: the IBD attribute compartment formats a numeric default like the BDD (`formatAttributeValue`, unit from the attribute type): `messwert : Raumdruck = -5 Pa` (non-breaking space) instead of `-5.0`, `20 °C` instead of `20.0[°C]`. The master render of `ibd-box-in-box-3-ebenen` showed `weight : Mass = 12.0[kg]` before.
- N-IBD-F a: `ConnectionUsage.direction` (`ConnectionDirection.NONE` default, `FORWARD`), parameter `direction` on `connect(...)`, printed only when not `NONE` (print round trip). `IbdEdgeAdapter` gives `FORWARD` an open head at the target end. The SVG head is drawn in the line colour of the `connectionDef` (new `strokeColor` parameter of `renderInlineArrow`) and carries no dash pattern (it is its own element). LaTeX shows the head through the existing `OpenAngle` composition (new test). Old JSON without the field still decodes.
- N-IBD-F b: `IbdProjection.carrierOf` (flow id to connection id). A flow with `via` naming a visible connection is carried by it; a flow without `via` is carried by the one visible connection that joins the same two ends (same node and owner port, either direction). With none or several matching connections the flow keeps its own line, no warning. `IbdEdgeAdapter` uses `carrierOf` instead of `viaConnectionId`.
- N-IBD-F c: `showFrame` is true whenever the owner resolves; the owner frame with its title tab is always drawn. An unresolvable owner still gives no frame.
- Handbook: `sysml2.adoc` (attribute display form, connection direction, carrier rule with the hint to give `via`, owner frame).

#### Verification

- New: `Sysml2IbdWaveMTest` in `kuml-metamodel-sysml2` (carrierOf: via, derived, none, ambiguous; frame; direction JSON/printer round trip; nested projection wire keeps `direction`; attribute display form), `Sysml2IbdWaveMTest` in `kuml-io-svg` (full ELK pipeline: IBD and BDD values, head colour and no dash on the head, NONE has no head, one edge instead of two, own line without or with ambiguous connections, frame), one case in `Sysml2IbdLatexTest`.
- Changed expectations (intended): `PortsFlowsProjectionTest` (portless IBD now has `showFrame`), `Sysml2IbdNestingSvgTest` (frame always drawn), `Sysml2WelleBBridgeTest` (portless IBD gets a frame; the second fixture flow now joins ends that no connection joins, so it stays an own line).
- Render output compared before/after (`kuml-vault-examples-tests` sample output, `master` vs branch, both `clean` and `--no-build-cache`). Changed SVGs:
  - F c, owner frame now always drawn (canvas grows): `27 SysML 2 IBD - Hybrid Vehicle Wiring` in all themes, `arrow-straight-run/syn-*`, `port-edge-border/ibd27` and `ibdSynthetic*`.
  - C, value display form: `ibd-box-in-box-3-ebenen`.
  - F b: no example changed (same edge ids and mid-arrow counts).
  - Unchanged: `54 SysML 2 IBD - Notizen an Port, Verbindung und Owner`, `sysml2-welle-b/ibd`, `13 UML Composite Structure`.

#### Not verified

- F a and F b were not looked at as PNG with the local CLI; only the SVG structure is asserted.
- Windows and Linux were not run.
- LaTeX: C and F c do not apply (no attribute compartment, no frame); F a and F b share the edge adapter.

#### Not fixed

- Vault examples are not edited; the ones listed above render differently (frame, value format). Whether they are adapted is a separate decision.
- An owner port makes the layout wider (remainder of N-IBD-C).
- N-IBD-F d to g.
- No warning when several connections could carry a flow.
- `BACKWARD` and `BOTH` directions; `headAtSource` in LaTeX.

### Nacharbeit 46: IBD nesting, connections declared in nested definitions, port and attribute of one name, connection definitions of one name

#### Why

Four IBD defects with box-in-box models. Reproduced with the local CLI (`which kuml` pointed at the build) before the fix, on a generic Anlage > Steuerung > Logik model: the title of a visible part with nested parts was missing (hidden under the child frames), and the connections declared inside the definition of the nested part (`Logik::l1`) were not drawn at all.

#### Change

- N-IBD-A: `renderUsageBox` puts the title of a part with nested frames in its head (same baseline as with an attribute compartment) instead of the middle of the box. The head height stays 50 px (`LEVEL1_HEADER_H = 40` from the spec was not introduced: the head already holds two lines, and 40 would have moved every nested box and golden).
- N-IBD-B: `sysml2IbdProjection` adds one synthetic wire per instance and per connection declared directly in the definition of a nested part (level 2 and deeper): id `<instance path>::<name>`, ends rewritten from the definition to the instance path, at most 512 wires (`MAX_NESTED_WIRES`). `IbdEdgeAdapter` also indexes these wires, so style and label are the same as for an owner connection.
- N-IBD-D: `Sysml2PathResolver` looks up parts, ports and flow properties by role (`structuralUsage`), so an attribute with the id of a port (`Def::name`) no longer shadows it; the projection checks use the part role too. New warning `IBD502`.
- N-IBD-E: `connectionDef(name = ...)` without `id` derives a unique id (`Name#2`) when the id is taken, so edges find their own definition (style) instead of the first one of that name. The label shows the definition name (`connDef.name`), not the id. New warning `IBD503`.
- Handbook: `sysml2.adoc` (IBD findings, IBD frame).

#### Verification

- New: `Sysml2NestedConnectionsTest` (projection, resolver with attribute first and port first, checker 502/503, edge adapter), `Sysml2IbdNestingSvgTest` (full ELK pipeline: title y above the child frames, both nested edges with their own dash style, port label with type next to an attribute of the same name, definition used twice), one case in `Sysml2IbdLatexTest` (dash class per definition).
- Looked at as PNG with the local CLI before and after (title visible, `l1`/`l2` drawn, dashed edge only for the dashed definition).
- No existing golden or expectation had to change (see the final check run in the commit message).

#### Not verified

- Windows and Linux were not run.
- The LaTeX picture of nested parts and ports: LaTeX IBD never drew nested frames or ports (UML class fallback), so N-IBD-A, -B and -D are not shared there; only the edge style (E) is.
- A connection whose end is not visible is skipped without a warning.

#### Not fixed

- No warning for a connection declared twice (in the owner by path and in the definition); both are drawn.
- Connections declared in the definition of the visible level-1 part are still not drawn (open question: same defect, but it can change existing diagrams).
- Flows and bindings declared in nested definitions.
- N-IBD-C and N-IBD-F.
- The same id collision of port and attribute in `BddBoxContent` (BDD).
- A note cannot attach to a synthetic nested connection.
- Two ports on one nested frame can be drawn on the same point (seen in the PNG with `ein` and `stellsignal` of one part; the same with the owner-declared path form, so not new).

### Nacharbeit 45: notes not drawn are reported (KUML-NOTE-W002), note line numbers, owner note on the IBD frame, note box geometry

#### Why

PAL 3.A "Notizen und Validierung". A note a diagram declares could vanish without a word: `Sysml2NotePlacement` filtered notes by `AnchorGeometryResolver.canResolve` before placing them, so a note on a nested part or on a row of a compartment simply was not drawn and no warning said so. Findings had no line, the workspace path put every finding on the fence line. Looked at as PNG: a note on the owner of a frame-less IBD ended its line on a child part (also in the shipped example 54). The text of a dog-ear note could run under the folded corner, and a one-line note was 60 px high.

#### Change

- `KUML-NOTE-W002` now means "note not drawn": `note not drawn: <noteId>, anchor <anchorId> (<reason>)`, reasons `nested`, `row-only`, `other-level`, `kind-unsupported` (`KumlNoteCodes.NoteNotDrawnReason`). One function decides it for every SysML 2 diagram kind (`Sysml2NoteDrawCheck`: declared minus drawn, computed against the unfiltered model; unknown anchors stay W001 only; a drawn note is never W002). `NotePlacementResult.undrawn` carries it, `C4NotePlacement.undrawnNotes` does the same for C4. The text of the old W001 message is unchanged; the old German W002 text ("nicht darstellbar") is replaced.
- Transport: `NoteUndrawnCollector.collecting { ... }` (thread-local on the JVM, expect/actual with a plain variable on JS and wasm) gathers the reports of the placers during one render. `kuml render` (stderr and `RenderOutcome.noteFindings`, so `workspace render` too) and Desktop render (and with it MCP render) wrap their render call in it; `NoteChecks.undrawn` turns the result into findings and drops notes that W001/W002 already reported (one warning per note). This replaces the planned field on `SvgRenderOptions`: the placers are called from a dozen render paths that have no options object.
- Line numbers: `KumlNote.sourceLine` (optional, serialised only when set, ignored by `equals`), filled by `callerScriptLine()` at `comment(...)`/`note(...)` time from the `.kts` frame of the stack. `KumlNoteIssue.sourceLine` and `NoteChecks.Finding.sourceLine` carry it; `ValidationService` fills `Finding.line`; `WorkspaceBlockEvaluator.noteFinding` reports `block.startLine + blockLine` and adds `(block line N)` to the message. The line survives `ExtractedDiagramCodec` and the sandboxed worker.
- IBD: a note on the owner makes the projection show the owner frame (`Sysml2IbdProjection`), and the note line ends on that frame instead of on the lowest child part.
- `Sysml2NoteAnchors.kindOf` looks at the typed usage first. Before, every part, port or action declared inside a definition was classified `OTHER`.
- Note boxes (`NoteLayout`): `H_PAD_LEFT` 8, `H_PAD_RIGHT_DOG_EAR` 22, `H_PAD_RIGHT_BRACKET` 8, `horizontalPadding(frame)` (30 dog-ear, 24 bracket, which includes the 8 px bracket gap); `sizeOf` and `NoteSvg`/`NoteTikz` wrap at the same frame-aware width, so the text rectangle never meets the fold. `DEFAULT_H` (60) is replaced by `MIN_H` (32). `H_PADDING` is now 30 (the dog-ear value).

#### Verification

- `./gradlew clean` then tests with `--no-build-cache`: `:kuml-core:kuml-core-model:jvmTest`, `:kuml-core:kuml-core-script:test` (round trip and `WorkerPool` test for the line), `:kuml-renderer:kuml-layout-bridge:jvmTest`, `:kuml-metamodel:*:jvmTest` (sysml2, bpmn, erm), `:kuml-io:kuml-io-svg:jvmTest` (664 tests), `:kuml-io:kuml-io-latex:test` and `:kuml-cli:test` (together 1112 tests, 0 failed), Desktop render pipeline and MCP tests.
- New: `Sysml2NotesUndrawnSvgTest` (owner note ends on `kuml-ibd-frame` within 0.5 px, nested and row-only reports, SEQ end x equals the lifeline x), `NoteGeometryN45Test` (every `NoteKind` x four bodies, text right edge left of the fold column, `MIN_H`), `NoteUndrawnCollectorTest`, `NoteUndrawnCliTest` (reason, line, no note body in messages), a workspace test for the block line, a Desktop render test.
- Goldens and expected values changed: `NoteSvgFormatTest` reference (height 60 to 32), `c4-context-with-note.tex` (note height 32, centred), `NoteLayoutTest`/`NoteKindLayoutTest` (height, inset constants), `Sysml2NoteAnchorsRenderTest` (the STM note text now wraps one word earlier), existing W002 assertions (new message text). No other golden changed.
- Looked at as PNG with the local CLI (`which kuml` pointed at the build, not Homebrew): IBD owner note before and after, SEQ note on the far side, example 54.

#### Not verified

- `workspace validate --evaluate` still only evaluates; it reports W001 with the line but not W002, because W002 needs a layout. Use `workspace render` or `render`.
- The LaTeX renderer calls the same placers, so a collecting scope would see its reports, but no surface wraps a LaTeX run in one.
- Windows and Linux were not run.

#### Not fixed

- Families without a W002 check: UML class and statechart, BPMN, ERM, Service Blueprint (their notes are layout nodes, so a note is not dropped silently, but a note with an unresolvable anchor is only W001), UML sequence comments, and a C4 render test for undrawn notes (pure function tested only).
- No SEQ defect was reproduced: the anchor line ends on the anchor lifeline stem even when it crosses a foreign stem (tolerated). Only a regression assertion was added.
- Partial loss: a drawn note with several anchors where one line is missing is not reported.
- Theme token for note colours, `NotePlacement.Above/Below/Left/Right/Near` and the obstacle model (P-COM-02/-03), placing a SEQ note on the anchor's side, reducing the minimum width (140), a check at 3200 px.
- The IBD change shows an owner frame for every IBD with an owner note (example 54 now has one).

### Nacharbeit 44: BPMN task-type marker and association lines (LaTeX), collaboration SVG measured

#### Why

Looked at as PDF and PNG (vault example "BPMN Collaboration - Customer und Supplier"): the LaTeX output wrote the task type as `{\tiny User}` text in front of the label, and notes in the collaboration view had no line to their target (a constant comment only).

#### Change

- `BpmnLatexRenderer`: the task type is a marker in the top-left corner (letters U, S, R, M, B, `\#` for script, a TikZ gear for service, nothing for none) instead of a text prefix. New style `kuml-bpmn-tasktype`; `kuml-bpmn-task` gets `inner ysep=10pt` so the marker never touches the label. Subprocess and call activity inherit the padding. The SVG output is unchanged.
- `BpmnNoteTikz.appendCollaborationNotes`: notes are ordered by the x position of their first drawn target (others last, declaration order) and a dotted association line (`kuml-note-assoc`, same as the process view) runs from the top centre of the note to every drawn target. A target outside the view keeps the constant comment, a note cut by the height limit gets no line.

#### Verification

- New `BpmnTaskTypeMarkerLatexTest`, `BpmnTaskTypePdfBuildTest` (strict pdflatex run, registered in `scripts/ci/check_latex_tests.py`), `BpmnCollaborationNoteAnchorTest`; `BpmnLatexRendererTest` and `BpmnNoteTikzTest` adjusted.
- Goldens changed (all 15 `golden/no-notes/*.tex`): preamble only (task style line and the new `kuml-bpmn-tasktype` line); no node or note output changed.
- Example rendered with the local CLI as SVG, PNG and PDF and looked at.
- `:kuml-io:kuml-io-latex:test` 301 tests, 0 skipped, 0 failed; ktlint and detekt of the module green; strict run `-Pkuml.latex.require=true -Pkuml.latex.only=true` green.

#### Finding, collaboration SVG (measured, not fixed)

Example "Customer und Supplier" as PNG: pools do not overlap and flow nodes lie inside their lanes (I1, I2 hold). Defects seen: the label "Pickup Request" overlaps the label "Goods Shipped"; the message flow from "Place Order" runs around the whole frame and its label is cut at the right frame edge; the black-box pool "Spedition" is much narrower than the other pools and the lane columns leave a wide empty band right of the nodes. No geometric invariant tests were written in this wave.

#### Not verified

- Other OS, GitHub CI (nothing pushed), real BPMN icons, documents other than the checked example.

#### Not fixed

- Collaboration SVG layout (label overlap, outer message-flow route, pool widths), crossing optimisation, whitespace heuristic, real icons, notes next to their target. Handbook pages `bpmn-xml.adoc` and `bpmn-uml-bridge.adoc` checked, unchanged. kuml.dev not touched.

### Nacharbeit 42: use case diagram anchors, actor corridors and corner bumps (SVG)

#### Why

Looked at as PNG before the change (`usecase-personalschleuse` fixture, 5 actors, 13 use cases, 11 notes): note lines ended on the corner of a use case's bounding box or in free space next to the ellipse, the lines of one actor ran in shared vertical corridors (up to three on one x, no pitch), every actor line carried a half circle bump after its 12 px stub, and the `extend` line between two use cases of one column detoured with up to eight bends around the use case in between.

Causes found in the code: `AnchorGeometryResolver` returned the bounding box for every node, so the note anchor snapped to the box border; `ReqGroupGrid.routeBetween` kept the stub point as a waypoint although it lies on the line between port and track, and `EdgePathBuilder` drew a clamped arc (a half circle) at such a collinear point; the grid routed every edge alone, so nothing separated shared corridors afterwards; attachment points were spread over the whole box side instead of the ellipse part that is close to the box.

#### Change

- `AnchorGeometry.Ellipse` and `EllipseGeometry` (new, `kuml-layout-bridge`, note package): note anchors at a use case end on the ellipse outline. The placer tries the horizontal and the vertical projection of the note exit first (the last segment stays axis-parallel) and the point on the ray from the centre second; the last segment must leave the outline outward. The SVG renderer hands the use case ellipses in through the existing `extras` map; every other anchor kind is unchanged.
- `UcEdgeLanes` (new, `kuml-layout-bridge`): post-routing passes of the use case grid. `collapseJogs` straightens jogs shorter than 16 px (a jog that cannot be moved gets sharp corners), `separate` moves overlapping parallel segments of different edges to 12 px lanes (8 px fallback; crossing-minimising order, edge id as last key, obstacle and stub checks, a monotone slot assignment by dynamic programming), `clipToEllipses` moves line ends at a use case from the box side onto the outline. First and last segment of a line never move. Skipped above 2000 segments.
- `UcFrameGrid`: attachment points at a use case stay in the middle 60 percent of a side; the gap between actor column and frame grows with the number of lines of the actors on that side (at least 120 px); a line between two use cases of one column with another use case in between runs as a C along the column on the free side (two bends). Lines of one row keep their U below the row.
- `ReqGroupGrid.routeBetween` tests collinearity including the end points, so the stub point no longer becomes a waypoint (also in the requirement grid, where it only removes the bump).
- `EdgePathBuilder`: a collinear waypoint is no corner and is drawn as a straight line instead of a clamped arc (all diagram types; only affects paths with a collinear waypoint).

#### Verification

- `EllipseGeometryTest`, `NotePlacerEllipseAnchorTest` (ellipse anchor ends on the outline and arrives from outside; a rectangle anchor is unchanged), `UcEdgeLanesTest` (12 px lanes, order independence, ports stay, obstacle side, jog collapse, sharp-corner fallback, clip, segment cap).
- `UcPersonalschleuseInvariantTest` (real pipeline, SVG geometry only, no fonts): note anchors and association ends at a use case lie on the ellipse (residual at most 1.5 px), notes overlap no ellipse, actor or note and keep 8 px from each other, no two edges share a collinear piece or run closer than 7.5 px, no half circle and no S jog, the extend line has two bends. Counts: 13 ellipses, 11 notes, 5 actors, 18 edges, 15 anchors.
- Fixture rendered with the local CLI before and after and looked at as PNG.
- `./gradlew :kuml-renderer:kuml-layout-bridge:jvmTest :kuml-io:kuml-io-svg:jvmTest :kuml-tests:kuml-vault-examples-tests:test` green; detekt and ktlint of the three modules green.

#### Not verified

- LaTeX/TikZ: `KumlLatexRenderer.toLatex(UcDiagram)` shares the grid layout (new corridors and ellipse-side attachment points apply there too) but draws no notes and was not rendered for this fixture.
- Use case diagrams without a subject frame (layered engine) get the ellipse note anchors from the renderer but not the lane separation.

#### Not fixed

- Notes still sit outside the subject frame for crowded diagrams (reserving room next to the use cases inside the frame is a layout-API change, planned as wave H2); the anchor lines are therefore long. The invariant test reports the lengths and does not assert them.
- No line jumps at real crossings; perpendicular crossings stay unmarked.
- No generic collinear nudger for other diagram types; `UcEdgeLanes` is use case only and not shared with `ParLanePlan`.
- The router still treats a use case as its bounding box (ellipses are not obstacles).
- UML use case diagrams: comment placement and anchors are ELK based and unchanged.
- Follow-up: copy the vault-example SVGs to `presentation-de/diagrams/` (renderer update routine); not part of this commit. README and kuml.dev are not affected (no release).

### Nacharbeit 41: separate lanes for bindings in nested parametric constraints (SVG)

#### Why

Bindings inside a composite constraint ran on shared lines. Looked at as PNG before the change (`par-binding-lanes`, `par-binding-channel7` fixtures): all bindings to one child pin side shared one vertical column and overlapped, owner corridors from the third pin on shared one column at 4 px pitch, channel lanes were 5 px apart and wrapped after five bindings (seven bindings drew two on one line), and the box did not grow with the bindings.

#### Change

- `ParLanePlan` (new, `kuml-layout-bridge`, `Sysml2ParLanes.kt`): a pure planning pass over model and nesting, no coordinates. It ranks channel lanes (per owner, 0..n-1), owner corridor columns, child approach columns and short sibling columns, and computes a 1 to 4 px shift for bindings that share a pin. All orderings end in the binding id, so the declaration order of the bindings does not change a pixel.
- Rules (derived and checked by crossing counts, not copied from the spec): the topmost pin takes the nearest approach column and the innermost corridor column (the spec's "furthest column for the upper pin" is geometrically inverted and was not used); channel lanes put the target that is farthest from the corridor on top.
- Pitch 8 px everywhere (`LANE_PITCH`, replaces `LANE_STEP` 4 px). `ParCompositeLayout.box` now sizes from the plan: channel height `max(30, 16 + 8n)`, side zones from the corridor and approach column counts, per-gap gutters from the approach and short-route columns.
- `ParConstraintGeometry.paramTextIndent(model, constraint)`: the parameter text of an owner box moves right (at least 18 px) so corridor columns do not cross it. SVG renderer, size provider and label geometry use it.
- Pin sharing is applied after the pin clamp (the clamp snaps ends to the pin centre) and only to horizontal end segments.

#### Verification

- `ParLanePlanTest` (bridge): lanes 0..6 for seven bindings, unique corridor and approach ranks, topmost pin innermost/nearest, order independence, no shift without sharing.
- `ParBindingLanesInvariantTest` (real ELK, polylines after `parEnrich`, no fonts): axis-parallel segments, no collinear overlap of different connectors, parallel neighbours at least 8 px apart (except the 2 px pin-share bundle), end points at least 2 px apart, seven distinct channel heights 8 px apart with the child below the lowest lane, determinism under reversed binding order, crossing bound (7 crossings on the fixture, bound 9).
- Both fixtures rendered with the local CLI before and after and looked at as PNG: the shared verticals and the wrap are gone.

#### Not verified

- LaTeX: `KumlLatexRenderer` has no reference to `ParNesting` or `parEnrich`; nested bindings were not rendered there.
- The east corridor side is not given extra text indent (parameter text is left-aligned).

#### Not fixed

- No generic post-pass separating collinear segments across diagram types; the check lives in the test only.
- Bindings routed by ELK (outside the composite) are untouched; more than 5 bindings on one pin get a shrinking shift (still within the 8 px pin).
- Owner-to-grandchild bindings and bindings that name a missing parameter keep the old straight-line fallback.
- Crossings are minimised by the ordering rules only, right-angle crossings remain.
- Follow-up: copy the vault-example SVGs to `presentation-de/diagrams/` (renderer update routine); not part of this commit.

### Nacharbeit 43: port labels off part titles and back edge labels beside their line (SVG)

#### Why

Two leftovers of Nacharbeit 40, reproduced with the local CLI as PNG before changing code:

- IBD: a part box without nested frames reported no title obstacle, so a port label that fell back to the inside of the box was drawn through its stereotype and name (hub with three ports, each wired to its own source).
- STM: in a crowded layout the label of a back edge (`retreat [retryCount < maxRetries && !aborted] / reset()`, 200 px wide) fitted nowhere beside its line. The placer took the least bad spot, which crossed the label's own line, and still reported it `clean`, because the own-line penalty (10 000) is below the clean limit (20 000).

#### Change

- `ibdTitleObstacles` (new, `Sysml2LayoutBridge`) = `ibdTitleRects` plus a full-width title band per part box without nested frames (`partTitleBands`, header height from `STEREOTYPE_LINE_H`, `NAME_LINE_H` and a 4 px margin). The IBD renderer plans labels against it. The band has no owner id, so it is a hard obstacle for every label.
- `LabelCostModel.foreignLineClearance` (default = `lineClearance`) and `ownCrossUnclean` (default `false`). Only `STM_COSTS` sets them (4 px to foreign edges; a label that crosses its own line is `clean = false`). All other cost models are unchanged.
- STM renderer: a label that is not clean is wrapped at 0.6 of the normal width and the plan is run again; the second plan is kept only if it leaves fewer unclean labels.

#### Deviations from the design

- `onLine` stays an ordinary last resort with the existing 5 000 penalty; no extra penalty for edges with a counter edge. The on-line candidate is drawn with a halo and is readable, while a candidate that crosses its own line is not, so penalising `onLine` above `ownEdge` would have made the result worse. The "between the two edges" penalty was not added either: `foreignCloserPenalty` and `foreignNearPenalty` already cover a label that sits closer to the counter edge than to its own.
- The title band is not `COMPOSITE_TITLE_HEIGHT` based; it is the drawn header height plus 4 px.

#### Verification

- `PortLabelTitleBandTest` (bridge, real ELK): no port label covers a title band for a hub and a two-part chain, deterministic, a negative test showing the old title list lets a label cover a title, and a 3 000-box diagram that finishes inside the work budget.
- `Sysml2StmBackEdgeLabelTest` (svg, fixed routes of the crowded case): no label, widened by 1 px, touches its own line, the counter edge or any other edge; no label covers a state or another label; deterministic. With the wrap factor set to 1.0 the test fails ("label transition:Beta::Alpha touches the line of transition:Beta::Alpha"), so it guards the fix.
- `StmBackEdgeLabelTest` (bridge): cost model facts, 4 px foreign clearance, own-line rule, crowded label not clean and a narrower one clean. `Sysml2IbdLabelCollisionTest` extended with the hub.
- PNG before/after with the local CLI: the STM back edge label moved from across its line (left edge over the vertical segment) to beside it, wrapped in 4 short lines; the 3-port hub labels are outside the box.
- Goldens: none changed. `Sysml2StmEdgeLabelSvgTest` used a 140 px gap that is narrower than its label (the label sat on both states); the new rule wraps such a label narrower, so the test's states moved apart to keep asserting the one-line structure.

#### Not verified

- No box with nested frames was added to the title-band test (only the exemption by construction).
- LaTeX output was not checked for either defect.
- The original I19/I7 models were not available.

#### Not fixed

- IBD with crowded ports: in a dense diagram (8 parts, 14 connectors) and in a hub with four long port names every candidate of a port label is hard-blocked (neighbouring labels, port squares, lines); the label still lands inside the box over the title, as before. It needs more port label candidates, which this wave did not touch.
- Defect (c): node-over-node overlap and edges through nodes were not reproduced in the dense IBD fixture (no overlap, no edge through a box). A dense BDD was not rendered. No change was made.
- I19/I7: no original model, so nothing is claimed verified.

#### Surfaces checked

`layout.adoc` (Labels and notes) updated; README, kuml.dev What's New (no release in this wave) and the CLAUDE.md sizing section not changed, as they do not describe this behaviour.

### Nacharbeit 40: room for transition labels in SysML 2 state machines (SVG)

#### Why

A transition label such as `T21 [supplyVoltage > 11.5 && !emergency] / switchLights('green'); notifyController()` on a left-to-right state machine was wider than the gap between two states. ELK is not told about labels (they are placed after the layout), so the label sat on a state. Looked at as PNG before the change: `T22` overlapped state `Gelb`, `T23` ran over its border.

#### Change

- `StmLabelWrap` (new, `kuml-layout-bridge`) holds the transition label wrap and box size that lived in the SVG module's `StmLabelPlacer`; `StmLabelPlacer` and `StmLabelLine` now delegate. The layout and the renderer measure the same label.
- `StmLabelLayerGap` (new): `layoutHintsFor` sets `layerToLayer` for state machines to the widest label extent along the flow direction plus 8 px per side (only when that exceeds the engine default of 90 base px). The whole diagram gets the wider gap; ELK layered has no per-gap spacing.
- `Sysml2LabelSizing.CHAR_PX_EDGE_LABEL` (7.2) is the one constant for STM edge labels. `CHAR_PX` (6.6, PAR/ACT/notes) is deliberately unchanged: the renders showed the STM estimate is already generous (about 5.4 px drawn), so raising 6.6 to 7.2 globally would only enlarge PAR/ACT/note boxes. No golden changed.
- `LabelPlacer` already treats label/label, label/node and label/port overlap as hard cost and reports `PlacedLabel.clean`; no second resolver was added.
- Handbook `layout.adoc` (Spacing, Labels and notes) and the CLAUDE.md sizing section updated.

#### Verification

- New `Sysml2StmLabelRoomTest` (bridge, real ELK): hint present for Right with long labels and absent for Down and short labels; gap between neighbouring columns at least widest label + 16 px; no label covers a state or another label for Right and Down; deterministic plan; one character constant.
- New `Sysml2IbdLabelCollisionTest` (svg): no two labels overlap in a three-flow IBD, deterministic.
- Fixtures rendered with the local CLI before and after: Right gap grew (canvas 983 to 1189 px), `T22` and `T23` now sit in the gaps.
- detekt and ktlint clean for `kuml-layout-bridge` and `kuml-io-svg`; `scripts/ci/check_latex_tests.py` passes; see the final report for the full `clean check --no-build-cache` result.

#### Not verified

- The original I19/I7 IBD model was not available; the IBD test uses a stand-in. It passes on the old code too, so it is a guard, not a proven fix.
- `Down` flow was rendered but its gap was never too small, so it is unchanged by design.
- LaTeX output was not checked for the same defect.

#### Not fixed

- IBD: a port label can still sit over the title of a part box (titles of boxes without nested frames are no obstacles), and a flow label can sit on its own connector line.
- STM: a label on a long back edge (`T21` here) can still be struck through by its own line.
- Node overlap in general, edges through nodes, long detours, UML bridge (6.6 px), parametric binding lines and note placement.

### Nacharbeit 39: strictly collision-free notes in UML and SysML 2 sequence diagrams (SVG)

#### Why

Notes in sequence diagrams were placed against stems, head boxes and message lines only (SysML 2) or by ELK as free nodes (UML). They could sit on activation bars, fragment frames, operator tags, guards, operand separators, `ref` frames or message labels, and notes anchored to a message were not visible at all (message ids were no resolvable anchors). In UML, comment edges in the ELK graph could also move the lifelines.

#### Change

- New `SeqNotePlacer` (`kuml-layout-bridge`, `note/SeqNotePlacer.kt`) with `SeqNoteScene` and `SeqNotePolicy`. Fixed, bounded candidate order: inner column right of the anchor, inner column left, right margin, left margin; vertical search from the anchor height up to 3 message rows (6 rows in the margin columns). Hard rules: 16 px clearance to stems, heads, activation bars, `ref` frames, fragment frames and tags, guards, operand separators, message lines and labels, and to other notes; 6 px to earlier anchor lines. Anchor lines: horizontal onto the stem (participant), or a corridor 8 px below the message line and then up onto it (message), or one vertical line from a note below the message. A line never crosses a foreign note, head, bar, tag, guard, label or operand separator and never runs along a message, frame edge or stem; crossings of foreign stems, messages and frame edges are counted and minimised (`NotePlacementResult.crossings`). A note across several lifelines goes to the margin of the side of its outermost lifeline. When no column is admissible the note goes into the right margin as a last resort and is reported in `NotePlacementResult.degraded`; a note rectangle never overlaps anything.
- The scene is not re-derived: `SeqSceneCapture` / `SeqNoteScenes` run the real draw functions (fragments, execution bars, `ref` frames, duration constraints, time observations, messages, UML guards) into a scratch builder and read their primitives back, so the obstacles are exactly what is drawn (only text widths are estimated, 7.2 px per character).
- SysML 2: `KumlSvgRenderer.placeSeqNotes` uses the placer; message ids are anchors now.
- UML: `UmlLayoutBridge` keeps `UmlComment` and `UmlCommentLink` out of the ELK graph of a sequence diagram (lifelines no longer depend on notes); `renderUmlSequence` places the notes after the layout with the same placer (anchors: lifeline ids and message ids). UML sequence has no activation bars; the activation-bar rule applies to SysML 2 only.
- `NotePlacementResult` got `degraded` and `crossings` (defaults keep all other callers unchanged).
- Handbook: `layout.adoc` (section Sequence notes).

#### Verification

- New `SeqNotesCollisionTest` (12 tests, real ELK layout for SysML 2, hand-made lifeline layout for UML). The oracle parses the final SVG: no note comes within 15 px of any drawn rectangle, text, line or stem, notes do not touch each other, stay inside the canvas, and no anchor line passes through a foreign note, head or activation bar. Fixtures: 15 notes on messages, participant notes, a note across lifelines, alt inside loop plus opt with 15 notes, activation bars (SysML 2), a wide note in a narrow diagram plus a free-standing and an unresolved anchor, determinism.
- `./gradlew --no-build-cache --rerun-tasks :kuml-renderer:kuml-layout-bridge:check :kuml-io:kuml-io-svg:check` and `./gradlew clean check --no-build-cache` (see the final report of the wave for the numbers); detekt and ktlint clean.
- Rendered and looked at as PNG: SysML 2 (a), (d), (f) and UML (d).

#### Not verified

- Anchor-line crossings of foreign stems and messages are only counted, not asserted. The `degraded` fallback does not validate its lane route against frames and messages.
- UML sequence diagrams through ELK with comments were not rendered as a full CLI run; the UML fixtures use a hand-made lifeline layout.
- `kuml render` with the local CLI build on all fixtures was not run.

#### Not fixed

- Dense diagrams: with one note per message the notes stack in the margin column, far below their messages, with long anchor lines (visible in the 15-note fixtures, the canvas grows tall) and the degraded fallback lane can run along frame edges. Inner columns are rarely free because every message spans its gap. Gap widening (making room between lifelines) was not implemented.
- Notes across several lifelines get one horizontal line per anchor, no inserted time row.
- LaTeX: SysML 2 sequence diagrams use the generic note placement and probably have the same defect (not checked); UML sequence is not rendered in LaTeX.
- The geometry of frames, guards and so on is read back from the draw output instead of shared geometry functions; `ObstacleIndex`/`StrictNotePolicy` were not extended, the sequence placer is separate from `NotePlacer` (deviation from the plan, to keep other diagram families untouched).
- SMIL animation, Desktop, CLI, Web and Asciidoc go through `KumlSvgRenderer`; not looked at separately. kuml.dev needs no change (no DSL change).

### Nacharbeit 38: strict note placement in BDD, BDD with allocations, IBD and SysML 2 use case diagrams

#### Why

Notes in the structural SysML 2 diagrams still used the old soft cost model: a note could sit within a few pixels of an edge (BDD: `comment-2` 16 px from the `Engine`/`Vehicle` generalisation, `comment-3` against the `Engine` box), on a port label, or across a frame border. The state machine and activity diagrams already had the strict rules (Nacharbeit 25, 26, 29).

#### Change

- `StrictNotePolicy` / `NotePlacementConfig` got three neutral-by-default fields: `flow` (`FlowAxis.NONE | HORIZONTAL | VERTICAL`), `offAxisPenaltyPx` (40 px of extra anchor length) and `anchorNearPenalty` (soft cost for an anchor line 6 to 12 px past a foreign node or port; the hard 6 px limit is unchanged). State machines and activity diagrams keep their old values and placement.
- `NotePlacer`: a note beside its anchor along the flow axis pays `offAxisPenaltyPx`; with a flow axis the side columns and the ring positions compete on cost (before, a clean column always won). The preference is soft: a short anchor line can outweigh it, the hard rules (clearance, lanes) never are.
- New `hardAnchorLines` option (on for the structural diagrams only): a note rectangle keeps 6 px from the anchor lines of notes placed before it. Without it the vault example `sysml2-bdd` had an anchor line running through another note once the flow preference was active (caught by `NotePlacementInvariantTest`).
- `KumlSvgRenderer.structuralStrictNotePolicy` is the one policy factory for the structural diagrams: BDD (flow from `layout { direction }`, also the BDD with `allocate` edges, which is the same renderer path), IBD (flow plus the owner frame as a lane: a note lies fully inside or fully outside the frame) and use case (subject frames as lanes, no flow axis).
- Handbook: `layout.adoc`, `sysml2.adoc`.

#### Verification

- New `Sysml2StructuralNotesClearanceTest` (real ELK layout, fixed note measure): BDD with allocations and IBD for `Right` and `Down`, use case with a subject frame, a crowded fixture with 8 notes, axis preference. Shared checker `NoteGeometryAssertions` (16 px note clearance to edges, nodes, ports, labels and notes; 6 px for anchor lines; frame invariant; nothing truncated). With the policy switched off the BDD `Right` fixture fails with the two violations named above.
- New `NotePlacerFlowAxisTest`: preference for both axes, softness, `FlowAxis.NONE` equals the old placement.
- Rendered and looked at (PNG): BDD `Right` and `Down`, IBD `Right`.

#### Not verified

- The IBD `Down` and the use case with notes were not looked at as PNG, only the geometry tests cover them. Notes placed by the soft fallback outside the content bounds were not checked against the viewBox beyond the existing renderer behaviour.

#### Not fixed

- UML class and UML use case diagrams: their `UmlComment` nodes are ELK nodes, so the strict placer would need a note pipeline without ELK nodes (an adapter, a resolver and a changed layout input). Left untouched.
- The bumps on crossing lines: no line-jump code exists in the renderers (`EdgePathBuilder`, `Sysml2EdgeRenderer`, `UmlEdgesSvg` draw straight segments with optional rounded corners; the SysML 2 use case example renders without any arc). The diagram that shows them was not available, so nothing was changed; a source script is needed.
- The nearest-free-side fallback outside the diagram bounds is the existing one (side columns, then the strip below the content); no new rule was added.

### Nacharbeit 37: separate remembered directories for open and export dialogs (kUML Desktop)

#### Why

The desktop app remembered a single directory (`lastDir`) for all file dialogs. Opening a script and exporting an image or PDF are different places, so opening something reset the export start directory and vice versa.

#### Change

- `AppSettings` has two persisted values, `lastOpenDir` and `lastExportDir`. The legacy `lastDir` is read once on load (`migratedDirs()`: it seeds whichever new value is missing, new values are never overwritten) and no longer written. Additive, no `schemaVersion` bump. Downgrading to an older build loses the remembered directory once.
- Open family (`lastOpenDir`): Open, Save, Save As, Open Workspace and the parent folder of New Workspace. Open Workspace stores the parent of the chosen folder, like New Workspace.
- Export family (`lastExportDir`): SVG/PNG export, LaTeX export, PDF export (file and target directory) and the workspace LaTeX export directory. Export file choices store the file's parent; directory choices store the chosen directory itself (the folder just used is reused). Only an approved choice is stored; cancelling changes nothing.
- New `DialogDirs.resolve`: a stored directory that no longer exists falls back to the home directory.
- `AppSettingsBinding` now watches both values so they are saved without waiting for quit.
- Handbook: `desktop.adoc`.

#### Verification

- New `DialogDirsTest`; extended `AppSettingsTest`, `AppSettingsStoreTest` (legacy migration through `load()`) and `AppStateTest` (open and export tracked separately).

#### Not verified

- The real `JFileChooser` dialogs were not clicked in a running app, and Windows and Linux paths were not tried.

### Nacharbeit 36: initial pseudo-state at the start of the flow, SysML 2 relations in LaTeX

#### Why

In a state machine the initial pseudo-state could end up beside or behind its first state, with its edge running across other edges (a two-state machine with a back edge: the dot sat on the `openCmd` line). The SysML 2 LaTeX output drew the initial as a box with the words "initial pseudo-state", and the BDD relations lost the multiplicity / role name at the target end and drew open V heads as filled heads.

#### Change

- Cause: the layered engine reverses the edge that closes a cycle; for `initial -> A, A -> B, B -> A` it reversed `A -> B`, so `B` came first. Layer hints cannot fix this (they need a layout block, and are ignored inside the compound frame of a UML state machine).
- New `EdgeHints.keepDirection` and `withForwardEdgePriority` (layout bridge): a depth-first walk starting at the initials marks every edge that does not close a cycle; ELK gets `priority.direction = 1` for them, so the closing edge is reversed. Applies to SysML 2 STM and UML state machines. New `NodeHints.initialState` (set by both bridges).
- `StmInitialPinning`: three-step placement, first clear spot wins: in front of everything (all nodes and edge bends), directly in front of the target, engine position. Straight edge; clear means 8 px to every other node and edge (strict) for step 1. Now also for UML (`UML_STATE`). The UML state-machine frame is refitted at the flow start; the canvas keeps the engine margins instead of leaving the old initial slot as an empty band. At most 64 initials are placed. Initials inside a composite state or region are left to the engine.
- Layer indices of initials also apply when a layout block is present (they were recomputed without the initials in the runner pass before). With no layout block nothing is hinted: a try with partition hints changed the node placement of the whole diagram and moved labels in vault example 42.
- STM `edgeToEdgeBetweenLayers` 16 -> 40: with the correct layer order vault example 42 (Timer) has two horizontal edge segments 20 px apart, where the label planner found no free spot and drew a label across its own line. Existing STM renders get a little taller.
- LaTeX (SysML 2): the initial is a filled circle (`% initial pseudo-state` comment, no node text), the node name stays as an empty anchor node for edges.
- LaTeX (SysML 2 BDD and other `Sysml2EdgeLatexRenderer` edges): the end label (multiplicity / role name) is drawn next to the target end like in the SVG; `OpenAngle` heads (reference part, UC include / extend, requirement relations, allocation, subject) are open V heads (`Straight Barb`) instead of filled `Stealth`, composed from the existing styles so the shared preamble is unchanged.
- Handbook: `layout.adoc`, `sysml2.adoc`.

#### Verification

- Reproduced first with the local CLI (SysML 2 and UML, two states, back edge, note on the initial), SVG and PNG; after the change the dot sits above the first state with a straight edge, the note anchor follows. Rasterised LaTeX (pdflatex, pdftoppm) of the same STM and of a BDD with composition, reference part and association compared with the SVG.
- New tests: `StmInitialPositionTest` (initial before every state in all four directions, SysML 2 and UML, UML frame contains the dot, no hints without a layout block, first/last keeps the layer pin, a blocked spot), `Sysml2StmLatexTest` (filled dot, no node text, PDF build), `Sysml2AssociationLatexTest`.
- Gates run locally with `--no-build-cache`: see the commit; strict LaTeX job command with `-Pkuml.latex.require=true -Pkuml.latex.only=true` and `scripts/ci/check_latex_tests.py` (guard passed, NoteTikzPdfBuildTest 7/0/0, BpmnCollaborationPdfBuildTest 2/0/0, LatexKnowledgePdfBuildTest 1/0/0, LatexFolderPdfBuildTest 1/0/0, WorkspaceLatexKnowledgePdfBuildTest 1/0/0, LatexStandaloneAllFamiliesTest 15/0/0).

#### Not verified

Initials inside composite states and regions (left to the engine), the UML activity initial node, the final state and the other pseudo-states in LaTeX (still boxes), UML state machines in LaTeX (the output has no state nodes at all, pre-existing), edge labels in the placement check (they are placed later), diamond proportions in LaTeX versus SVG (the LaTeX diamond is smaller, meaning is the same), navigability variants of associations (the SysML 2 BDD model has none), the GitHub run of the strict LaTeX job, other platforms.

### Nacharbeit 35: BPMN collaboration LaTeX output compiles

#### Why

The LaTeX output of a BPMN collaboration did not compile (`Package pgf Error: No shape named 'p_customer_start_1' is known`). Two causes: (1) the renderer drew only pools, lanes and headers, never the flow nodes of the referenced processes, so a message flow to a node had nothing to attach to; (2) the fixture, the handbook example, the Desktop sample and the vault example used element ids that the DSL never generates (`p_customer_task_1`, `p_supplier_end_1`: the id counter is shared by all node kinds, so the first task after a start event is `_2`). The SVG renderer silently ignores such flows; the LaTeX source check correctly flagged them.

#### Change

- New `BpmnCollaborationLayout` (kuml-io-latex): deterministic absolute layout. Equal-width pools stacked with a 20pt gap, one band per leaf lane, nested lanes wrap their children (this also fixes lanes that used to overlap), flow nodes of every referenced process placed left to right in their lane band, no new TikZ library. Lengths are capped far below TeX's 16383pt limit (a 200-node process is cut with a comment).
- `BpmnLatexRenderer`: draws the flow nodes and sequence flows inside the pools; message flows end at the node anchors (`.south`/`.north`), and at a pool or lane on its facing border, straight above or below the node. Pool-to-pool flows are unchanged. A message flow endpoint that is not drawn is still written as is, so `LatexSourceCheck` keeps flagging dangling flows and the export keeps such a figure out of `main.tex`.
- Name hygiene: pool, lane and node names are claimed once (pools, lanes, nodes); duplicates and ids that sanitise to nothing are renamed (structure) or left out with a comment (nodes); a process referenced by two pools is drawn once.
- `BpmnNoteTikz`: reserved note names now include all pool, lane and node names; the height budget uses the real pool height. Association lines to inner nodes are not drawn (still a constant comment).
- Corrected the ids in `bpmn-collaboration.kuml.kts`, the Desktop render sample, the repo copy of vault example 32, the knowledge fixture `zusammenarbeit.md` and the handbook (`bpmn-dsl.adoc`, plus a sentence on the shared id counter).
- Tests: `LatexStandaloneAllFamiliesTest` no longer has a known-defect list (15/15 families compile). The dangling-flow tests use a new fixture `latex-dangling/bpmn-collaboration-dangling.kuml.kts`; new tests for lanes, name clashes, hostile text, size caps (`BpmnCollaborationLatexTest`, `BpmnCollaborationPdfBuildTest`). Goldens regenerated: `golden/no-notes/bpmn-collaboration.tex` and `latex-golden/knowledge-*.txt` (the knowledge export now has 4 figures, 0 excluded).
- `scripts/ci/check_latex_tests.py` is stricter: the `[known-compile-defect]` marker route is gone (any skip fails), plus floors (`LatexStandaloneAllFamiliesTest` >= 15, `BpmnCollaborationPdfBuildTest` >= 2).

#### Verification

- Reproduced first with the local CLI (`pgf Error: No shape named 'p_customer_start_1'`), then compiled with MacTeX (pdflatex) and rasterised: pools, lanes, dashed message flows with open tips and labels render; compared with the SVG of the same model.
- Strict job command of `ci.yml` run locally (`-Pkuml.latex.require=true -Pkuml.latex.only=true --no-build-cache`), guard output: NoteTikzPdfBuildTest 7/0/0, BpmnCollaborationPdfBuildTest 2/0/0, LatexKnowledgePdfBuildTest 1/0/0, LatexFolderPdfBuildTest 1/0/0, WorkspaceLatexKnowledgePdfBuildTest 1/0/0, LatexStandaloneAllFamiliesTest 15/0/0 (executed/skipped/failed).

#### Not verified

The GitHub run of the strict job (before the push), the second CI runner OS, other TeX engines (lualatex, xelatex), association lines from notes to inner flow nodes, the vault copy of example 32 and the kuml.dev playground sources (same wrong ids; outside this repo). Differences to the SVG: the LaTeX layout is linear with estimated node widths, not the layout-engine layout; a message flow starting at an event with a label crosses the label; very wide task texts can overlap their neighbour.

### Nacharbeit 34: CI job that builds the exported LaTeX with a real TeX

#### Why

Every pdflatex test was skipped on GitHub CI because the runners have no TeX, so "the exported LaTeX compiles" was verified on one Mac only.

#### Change

- New job `latex-pdf` in `.github/workflows/ci.yml` (`ubuntu-24.04`, independent of `build`): installs TeX Live from apt (download first, install offline, archive cache), then runs the three modules that hold pdflatex tests with `-Pkuml.latex.require=true -Pkuml.latex.only=true`. The default job `build` is unchanged.
- `-Pkuml.latex.require=true` is forwarded as the system property `kuml.latex.require`: a missing pdflatex then fails the tests instead of skipping them. `-Pkuml.latex.only=true` limits `:kuml-io:kuml-io-latex`, `:kuml-docs:kuml-workspace-latex` and `:kuml-cli` to the pdflatex test classes. Both are off by default.
- One shared test helper `Pdflatex` (`Pdflatex.kt`, three byte-identical copies apart from the package line) replaces the five private pdflatex lookups.
- `scripts/ci/check_latex_tests.py` reads the test XML: an unmarked skip, a failure, a class that ran nothing or is missing, or differing helper copies fail the job. The only exception route is `[known-compile-defect]` in the test name (used for `bpmn-collaboration`, which stays disabled and visible as skipped). The per-family pdflatex timeout is now 300 s.

#### Verification

- Local, MacTeX, exact CI command with `--no-build-cache --rerun-tasks`: build green; guard table executed/skipped/failed per class: NoteTikzPdfBuildTest 7/0/0, LatexKnowledgePdfBuildTest 1/0/0, LatexFolderPdfBuildTest 1/0/0, WorkspaceLatexKnowledgePdfBuildTest 1/0/0, LatexStandaloneAllFamiliesTest 14/1 (marked)/0.
- No TeX (fallback paths temporarily removed, PATH without texbin): default mode green with all pdflatex tests skipped; strict mode red with the tests failing on "pdflatex not found"; the guard fails in both cases.
- `actionlint .github/workflows/ci.yml` clean, YAML parses.

#### Not verified

The GitHub run of the new job (before the push), the apt package set and run time on the real runner, and the container route (colima was not running). Making `latex-pdf` a required status check is a repository setting to change by hand after the first green run. Website and README not touched (internal CI change); handbook `cli.adoc` got one note, `export.adoc` needs none.

### Nacharbeit 33: Desktop dialog "Export Workspace > As LaTeX..."

#### Why

The LaTeX export of a workspace (Nacharbeit 31 and 32) existed only on the command line. Desktop users could export a workspace as PDF but not as LaTeX.

#### Change

- The logic of `kuml workspace export --format latex` moved out of `WorkspaceExportCommand` into a public, shared `WorkspaceLatexRun` (detect, prepare, strict rule, existing-file check, guarded write) and `LatexRunReport` (the report lines, counts and summary lines, `shown()`). The command is now a thin caller. The Desktop dialog calls the same functions and re-types nothing; an architecture test (`WorkspaceLatexNoDuplicateLogicTest`) forbids the lower layers and the CLI's report strings in Desktop code.
- New menu entry *File > Export Workspace > As LaTeX...* (enabled for Knowledge and Engineering workspaces; PDF stays Knowledge-only) and dialog `WorkspaceLatexExportDialog`: output folder (default `.kuml-out/export/latex`, never the workspace folder itself), *Strict*, theme, detected workspace kind. Status area: progress, overwrite question (lists the files), strict refusal with the protocol, result with the CLI's summary lines and `NOTE/SKIP/WARN/ERROR` protocol, *Show folder* (only when the system can open a folder, a failure is shown in the banner), *Copy report*.
- `--force` is the banner question *Replace / Keep existing*, there is no checkbox. The rendered result is kept in memory for it, so scripts do not run twice.
- Cancel discards the result while diagrams are rendered; once files are written it is disabled (one compare-and-set decides between "write" and "cancel", so "Cancelled, nothing written" is never shown after files were written). The shared evaluation gate is held only while scripts run. An untrusted workspace disables the button.
- The output folder is written to exactly as typed, so the existing guard still refuses a symbolic link in it; only the exclusion of the target from the scan uses the canonical path. Unexpected exceptions become a "failed" banner with only the class name.
- A document with unsaved edits in a Knowledge workspace gets the same hint as the PDF dialog (the export reads the files on disk).
- Texts in German and English (`WorkspaceLatexExportStrings`, nested in `PdfExportStrings`, because `Strings` is at the 255-parameter limit); new `ButtonAction.EXPORT_LATEX`; handbook: Desktop page has a new section, CLI, Knowledge-workspace and PDF-export pages link to it.
- The MCP tool is deliberately not part of this wave. `kuml_desktop_workspace_export_pdf` exists, but port, timeout, schema, trust and `restrictToRoot` path rules with their tests are not small; they belong in their own wave.

#### Verification

- Golden test `WorkspaceExportLatexGoldenTest` (exit code, stdout and stderr of plain, second run, `--force`, `--strict` and "nothing to export" for a Knowledge workspace and an Engineering folder) was recorded from the unchanged command first, committed, and stays green after the refactor: the CLI output is byte-identical.
- New tests: `WorkspaceLatexRunTest` (kuml-cli); `WorkspaceLatexExportFormTest`, `WorkspaceLatexExportStatusTest`, `WorkspaceLatexExportStatusAreaUiTest` (Compose, tag `compose-ui`), `WorkspaceLatexNoDuplicateLogicTest`, `WorkspaceLatexExportStringsTest`, and `WorkspaceLatexExportRunTest` (kuml-desktop), which runs the function the dialog calls on real workspaces: Knowledge and Engineering, strict, overwrite, broken script, nothing to export, cancel before writing, busy gate, gate release after a failure, a symbolic link as output folder.
- Handbook pages checked: `desktop.adoc`, `cli.adoc`, `knowledge-workspaces.adoc`, `workspace-pdf-export.adoc`.

#### Not verified

The real window was not started and looked at (no automated UI start). Windows and Linux; macOS with another file manager (`Desktop.Action.OPEN`); a `pdflatex` build of a file written by the dialog (covered by the CLI tests of Nacharbeit 32; the CI TeX job is a later wave). Not touched and not claimed as done: CI TeX job, note placement, the BPMN collaboration compile bug, the label of the initial pseudo-state.

### Nacharbeit 32: LaTeX export for Knowledge workspaces (`kuml workspace export --format latex`)

#### Why

`kuml workspace export --format latex` (Nacharbeit 31) only handled folders of `*.kuml.kts` scripts; a Knowledge workspace (Markdown documents with ```` ```kuml ```` blocks) ended in "not exported yet". Authors who want the handbook as editable LaTeX had only the PDF.

#### Change

- Architecture: the Markdown parser stays in one place. `kuml-workspace-pdf` now converts a document to a neutral, PDFBox-free model (`SourceBlock`, `SourceInline`, `SourceDocument`; images are only referenced, raw HTML and unsupported constructs are reported as `SourceDiagnostic`) and exposes a small public facade, `WorkspaceSource` (plan, metadata, label language, titles, `SourceReader`) plus `WorkspaceImageFiles` (the single place that decides which image files may be read). The PDF composer maps the neutral model to its layout blocks (`SourceToPdfBlocks`); the layout engine and its block model are untouched.
- New module `kuml-docs/kuml-workspace-latex`: `LatexKnowledgeExporter.prepare` builds `main.tex` (class `report`, one chapter per document, babel before the shared preamble, `shorthands=off`, hyperref last), `kuml-preamble.tex`, `figures/*.tex` and `images/*`. It runs no scripts: diagrams come through the `LatexDiagramSource` port, implemented in `kuml-cli` (`WorkspaceLatexExport`) with `LatexExportService.exportFile`. Documents, order, titles, metadata and language come from `WorkspaceSource`, so PDF and LaTeX agree on them.
- One text escaper (`LatexEscaper`) for all document text: the ten special characters, `"`, brackets, `|` and angle brackets; code is set line by line without `verbatim`; URLs only for http/https/mailto and percent-encoded; labels are counters; characters pdflatex cannot typeset become `\kumlglyph{U+XXXX}` plus a `WARN`.
- `kuml workspace export <dir> --format latex` decides by the scanner's mode: Knowledge workspace gives the Markdown export, otherwise the unchanged script export. Same options (`-o`, `--force`, `--strict`, `--theme`). `--strict` fails on any `SKIP`, `ERROR` or `WARN` (missing image, excluded figure, placeholder characters) and writes nothing; `NOTE` (HTML, footnote syntax, math, strikethrough, flattened nesting) does not block.
- `LatexOutputGuard` writes binary files (`writeAllBytes`); `LatexDocumentAssembler.figureMacro(placement, maxHeight)` and `isSafeInput` are public (default output of the folder export unchanged). The Knowledge export uses `[htbp]` and 0.7 of the text height, because `[H]` left blank pages when a tall figure met a chapter break.
- PDF side effects: a quote or callout no longer prints the `>` markers of its continuation lines as text (visible in the real run: "Hinweis > Dies ist ...").

#### Verification

- New tests: `WorkspaceSourceTest`, `WorkspaceImageFilesTest`, `PdfImageFallbackTest` (kuml-workspace-pdf; all earlier PDF suites unchanged and green); `LatexEscaperTest`, `LatexBlockWriterTest`, `LatexFigureCollectorTest`, `LatexImageCollectorTest`, `LatexKnowledgeExporterTest`, `LatexInjectionTest` (18 hostile payloads at every position of a workspace, control sequences of the output compared with the same document built from harmless text), `LatexKnowledgePdfBuildTest` (kuml-workspace-latex); `LatexOutputGuardTest`, `WorkspaceExportLatexKnowledgeCommandTest`, `WorkspaceLatexKnowledgePdfBuildTest` (kuml-cli).
- Real run with the installed CLI on `kuml-cli/src/test/resources/latex-knowledge` (5 documents, UML, C4, SysML 2 STM and a BPMN collaboration): exit 0, 3 figures, 1 image, 1 figure excluded; two pdflatex runs (`-no-shell-escape`) give a 10-page PDF without errors; the pages were rasterised and looked at. The same workspace as PDF handbook (13 pages) has the same documents in the same order.
- A hostile workspace (`\write18`, `\input`, `\end{document}`, bidi and control characters, emoji) builds with pdflatex; the payload appears as text and the touched file does not exist.

#### Not verified

Windows and Linux; TeX on CI (the pdflatex tests are skipped there, marker in the test name); XeLaTeX and LuaLaTeX; the Desktop UI (a later wave). Differences from the PDF, all by design: no element table after a diagram, no traceability or open-items chapter, no cover logo, no AI notes, no A3 or tiling, the BPMN collaboration is left out (undefined TikZ nodes), footnotes are set by LaTeX. Not in this wave: the overlapping label of the "initial pseudo-state" in the STM figure (renderer issue). README and website were not changed (release work).

### Nacharbeit 31: Shared LaTeX preamble and folder export (`kuml workspace export --format latex`)

#### Why

Every standalone LaTeX file repeats the complete preamble and the whole `kuml-*` style block. A collection of figures in one document had no export: each diagram had to be rendered, named and stitched together by hand.

#### Change

- `kuml-io-latex`: new `LatexRenderOptions.sharedPreamble` (default `false`, mutually exclusive with `standalone`) leaves the `kuml-*` `\tikzset` block out of a snippet. `KumlLatexRenderer.sharedPreamble(families)` writes `kuml-preamble.tex`: packages loaded only if the host document has not loaded them (`\@ifpackageloaded`, so a German `babel` does not clash), the union of the TikZ libraries of the families used, and the styles once. `LatexFamily` is now the single source of the per-family libraries. Default and standalone output are byte-identical to before (all goldens unchanged).
- `LatexDocumentAssembler` builds `main.tex` (`\kumlfigure` scales a figure down to the line width or 85 % of the text height, never up; figure paths are whitelisted, captions are escaped, reasons are comment-safe). `LatexSourceCheck` finds `(name)` references that no node defines.
- `kuml workspace export <dir> --format latex [-o <dir>] [--force] [--strict] [--theme <name>]`: every `*.kuml.kts` below the folder (same walk rules as the workspace scan: hidden, symlinked and excluded directories are skipped, at most 5000 scripts) becomes `<name>.tex`, plus `kuml-preamble.tex` and `main.tex`. Names are sanitised and made unique case-insensitively. Diagram families without LaTeX output (ERM, SysML 2 package, BPMN choreography and conversation) are reported as `SKIP`; a script that fails is an `ERROR` (exit 3, the other figures are still written). Only the first diagram of a script is exported (`NOTE`). A figure that references an undefined TikZ node (today: the BPMN collaboration) is written but left out of `main.tex` (`WARN`). Existing files need `--force`; all targets are checked before the first write, no path component may be a symbolic link, and every file is replaced atomically. `--strict` turns any failure, skip or exclusion into exit 3 and writes nothing. PDF-only options are rejected with exit 2.
- `LatexExportService.exportFile`, `unsupportedReason` and `familyOf` are the per-file entry for the folder export (and for the Desktop in a later wave); `export()` and `LatexExportResult` are unchanged.
- The `kuml` launcher now passes `-XX:ReservedCodeCacheSize=256m`: with `-XX:TieredStopAtLevel=1` the JVM reserves only 48 MB of code cache, and exporting 72 scripts in one process ended in "Out of space in CodeCache".

#### Verification

- New tests: `SharedPreambleTest`, `LatexDocumentAssemblerTest`, `LatexSourceCheckTest`, `WorkspaceScannerDiagramScriptsTest`, `LatexFolderExportTest`, `WorkspaceExportLatexCommandTest`, extended `LatexExportServiceTest`, and `LatexFolderPdfBuildTest` (builds the 15 fixtures with pdflatex).
- Real run with the installed CLI: the 15 test fixtures export 15 figures (1 excluded: the BPMN collaboration) and `main.tex` builds with pdflatex to 12 pages; the 72 scripts of the kuml.dev playground export 65 figures (7 skipped: 5 ERM, choreography, conversation; 1 excluded: the BPMN collaboration) and build to 46 pages. Pages were rasterised and looked at.
- Building the 65-figure document first failed with "Too many unprocessed floats"; `main.tex` therefore places figures with `[H]` (package `float`).

#### Not verified

XeLaTeX and LuaLaTeX; Windows paths; TeX on CI (the pdflatex test is skipped there); a time limit per script (like `kuml render`, none); Knowledge workspaces with Markdown diagrams (not exported yet); the Desktop still has its own `isLatexCapable` (to be merged in a later wave). Known, unchanged render issues remain visible in the PDFs (for example the label of the initial pseudo-state overlapping its box).

### Nacharbeit 30: LaTeX (TikZ) export in the Desktop app, and `--latex-standalone` for every diagram family

#### Why

The Desktop app could export SVG and PNG but not the LaTeX that `kuml render --format latex` has long produced. Building it on the existing code exposed a gap: the `--latex-standalone` flag only reached UML and Blueprint diagrams. C4 and all SysML 2 diagrams silently ignored it, and BPMN had no LaTeX branch in the command line at all, although the renderer for it existed.

#### Change

- `RenderPipeline`: one `latexOptions()` helper now serves every family. `renderC4`, `renderSysml2` and `renderBpmn` take `latexStandalone`; BPMN process and collaboration diagrams now export LaTeX (choreography and conversation still do not).
- `KumlLatexRenderer`: the standalone preamble is one function that takes extra TikZ libraries (BPMN and Blueprint use it instead of appending their own line). One visible effect: their extra `\usetikzlibrary` line now sits before `\begin{document}` where it belongs, not after it; the BPMN golden file is updated for that.
- New public `LatexExportService` in `kuml-cli` (`dev.kuml.cli.export`): runs the CLI's own LaTeX path from a script string and returns the TikZ text, the diagram count and the first diagram's name, or a failure with its message. The Desktop app uses it, so there is one implementation of the per-family LaTeX code. Temporary files live in an owner-only directory and are removed afterwards.
- Desktop: *File ▸ Export LaTeX (TikZ)…* and a third export button (backslash badge) open a dialog (complete document or figure only, remembered choice, no "do not ask again"), then the file dialog. Only the first diagram is exported; the dialog names it when the script holds more. The button stays visible when unavailable and says why in its tooltip. In a knowledge workspace (Markdown) it is disabled; in an engineering workspace it exports the open script. EN and DE texts; new setting `latexStandalone` (default true, additive, `schemaVersion` stays 1).

#### Verification

- `LatexStandaloneAllFamiliesTest`: 15 fixtures from the vault examples (UML class, sequence, state; C4; SysML 2 BDD, IBD, UC, REQ, STM, ACT, SEQ, PAR; BPMN process and collaboration; Blueprint), each in standalone and snippet mode, plus an opt-in test that compiles the standalone output with a real `pdflatex` (it is disabled with a printed reason when none is installed; no Gradle dependency on TeX).
- With MacTeX (TeX Live 2026) 14 of the 15 documents compile and were rasterised and looked at. The 15th, the BPMN collaboration, does not compile: its message flows name nodes (`p_customer_start_1`) that the collaboration TikZ never defines (`No shape named`). That is a renderer content bug, not a preamble problem; it is reported as a finding, its compile test is disabled with that reason, and it is not fixed in this wave.
- `LatexExportServiceTest` (10 tests) and the Desktop tests (`LatexExportTest`, `ZoomToolbarLatexTest`, settings, strings, icons).
- Not verified: Windows and Linux; a hand-driven run of the Desktop window (the dialog and file chooser were not clicked through); package, ERM, choreography and conversation diagrams (disabled by design). Visual finding, unchanged: in several generated pictures (SysML 2 sequence and activity) the content is very small or sparse; the initial pseudo-state label in state machines overlaps.

### Nacharbeit 29: activity-diagram notes keep clear of edges, pin labels, lane borders and each other

#### Why

In an activity diagram a note could lie across an edge, end exactly where a pin label is drawn, be cut by a line, or straddle the border of a swimlane. The strict placement rules of Nacharbeit 25 and 26 (16 px clearance, no crossing anchor line, strip fallback) only ran for state machines, because they were switched on by the state-machine-only `noteWidthFactor` argument. Activity diagrams still used the soft cost model, and pin labels are planned after the notes, so the notes could not see them.

#### Change

- New `StrictNotePolicy` (clearance, width factor, costs, lanes, hard labels, sort order) replaces the implicit coupling to `noteWidthFactor`. `placeSysml2Notes` and `placeSysml2NotesResult` take `strictNotes`; the state-machine call passes the policy with its unchanged values. The old `noteWidthFactor` argument stays and maps to the same policy.
- Activity diagrams use the policy with their swimlanes, hard clearance to pin labels, edge labels and lane title strips, and notes processed in the order of their anchors' height.
- Lane invariant: a note lies fully inside one lane (16 px from its border) or fully outside all lanes (24 px away), never across a border.
- New first stage in the placer: a position beside the anchor inside the anchor's own lane. Then the near side column, the far side column, the ring, the strip below, and the cheapest plan as before. Without lanes the order is exactly the state-machine order.
- The pin-label zones are estimated before the notes are placed (`actNoteObstacles`): the label on the pin's outward side plus its neighbouring positions, plus 4 px.

#### Verification

- New `Sysml2ActNotesClearanceTest` (order example with five notes, fork/join, linear flow, diagram without lanes): 16 px to edges, nodes, pin-label zones, lane title strips and other notes, plus the lane invariant. On the previous `master` (`917b828b`) the order example fails with 7 violations (edge crossings, a pin-label zone, three lane-border straddles); it passes now.
- New `NotePlacerLaneTest` (6 tests): stage 1 keeps a note inside a roomy lane, the lane invariant, hard labels, ordering, and equality with the state-machine behaviour without lanes.
- The SVGs of the vault examples were rendered before and after and compared byte by byte; only the activity examples with notes may differ.
- Not verified: the UML activity diagram (`DiagramType.ACTIVITY`) was not looked at and is unchanged; Windows and Linux fonts; lanes with very dense content; the routes the tests measure are the layout routes the placer sees, not the final drawn routes after clipping and pin routing (that deviation was not measured for activity diagrams).
- Known weak points: pin-label sizes are estimates and 4 px only partly absorbs font differences; the drawn label can still land elsewhere. When a lane has no room, notes go outside the lanes and their anchor lines get long. Growing lanes or nodes to make room is deliberately not part of this change.

### Nacharbeit 28: a plain UML association is a bare line in the LaTeX/TikZ output

#### Why

The SVG renderer draws no arrowhead on an association whose ends are both navigable (the DSL default) or neither navigable. The LaTeX renderer left the style `kuml-association` untouched for that case, and that style carries a stealth head, so the same diagram showed an arrow in the TikZ output but not in the SVG.

#### Change

- `edgeEndsOverride` now returns `-` for a plain association (no aggregation, both or neither end navigable), which removes the head. Diamonds and the open head for a single navigable end are unchanged.
- `lineEnds` reports no tip at either end for that case, and the unused `STEALTH` end is removed.
- The five UML goldens change by exactly one token per association: `\draw[kuml-association]` becomes `\draw[kuml-association, -]`.
- Not changed: SysML 2 associations in the LaTeX output (they take another path, no comparison with their SVG was made).

#### Verification

- `UmlEdgeEndsTest`, `KumlLatexRendererTest`, `Sysml2EdgeLabelLatexTest`, `UmlEdgeLabelLatexRendererTest` and the no-notes goldens adapted to the new output.
- Not verified: a pdflatex build of the changed output (no TeX toolchain on this machine).

### Nacharbeit 27: the OCL guard editor accepts `!`, `&&`, `||` and `!=`

#### Why

A guard such as `!emergency` ran in the simulation and passed `kuml validate`, because both use the lenient expression parser. The strict OCL lexer behind the guard editor and `ModelPatch.ChangeGuard` rejected it with "Unexpected character: '!' at position 0", so a guard could be simulated but not edited or patched.

#### Change

- `OclLexer` maps `!` to `not`, `&&` to `and`, `||` to `or` and `!=` to `<>`. A lone `|` still separates an iterator variable from its body.
- Scope: syntax check, highlighting and live guard patches. The OCL evaluator and standard OCL semantics are unchanged.

#### Verification

- New `OclSyntaxTest` cases (C-style operators accepted, equal to the word forms, lone `|` unchanged) and an `ApplyPatchTest` case for a patched guard.
- Not verified: the guard editor UI in the running desktop app.

### Nacharbeit 26: notes of state-machine diagrams sit beside their anchor

#### Why

The Nacharbeit 25 fix kept notes clear of edges, but the 125 % width budget removed every position beside the diagram (a 400 px diagram plus a 220 px note is already 1.6x), so almost every note fell into the strip below the content and its anchor line ran across the whole diagram, through other notes and states.

#### Change

- Side columns derived from the content extent (right first, then left), with the anchor height as the preferred position and stacking in steps of one note height plus gap.
- Lexicographic choice: columns, then ring candidates, then the strip, each stage returning only a plan whose anchor lines cross no state, foreign note, edge label, foreign edge or other anchor line; if nothing is clean, the previous cost model decides.
- The width budget now only limits ring candidates and the strip, and never drops below the width of two note columns. `STM_NOTE_WIDTH_FACTOR` goes from 1.25 to 2.0.
- The strip is the last fallback.
- Scope: only paths with an edge clearance, which today is only the state machine. All other diagram types use the unchanged code path.

#### Verification

- New `Sysml2StmNotesBesideAnchorTest` (five notes on the traffic light, drawn edges and anchor lines): red on the previous master (anchor lines through Start, Yellow, the Warning note and the Error note), green now.
- New `NotePlacerTest` cases: right column at anchor height, shared column with stack gap, left column when an edge blocks the right, two-column width, regression without clearance, fully fenced input, 30 notes on one anchor, bit-exact determinism.
- Changed: `Sysml2StmWave2dBNotesTest` replaces the 125 % assertion by the two-column bound, because this change deliberately lifts that rule. Its other assertions are unchanged.
- Visual check of a CLI PNG: every note beside its anchor, short horizontal lines, nothing crossed. Weak points: the Todo line for the initial pseudostate is diagonal and about 140 px long, and the side (left or right) of a note looks arbitrary.
- Other diagram types were not rendered before and after; they are unchanged by construction (the new logic hangs on the edge clearance, which only the state machine sets). Activity diagrams pass no width factor and were not changed.
- Not verified: other platforms, real-world models beyond the traffic light.

### Nacharbeit 25: notes in state-machine diagrams no longer cover edges

#### Fixed

- **A note in a state machine can no longer sit on an edge or touch a state.** *Why:* the 0.56.0 release promised placement without overlap, but in a state machine a note could land on a transition and the edge ran through the text. The placer only scored edges (a cost of 15 000) and preferred an awkward-but-clean spot on an edge over a free spot with a harder anchor line; the emergency fallback was an arbitrary rectangle.
- **New switch `NotePlacementConfig.edgeClearance` (default `null`, so every other diagram type is unchanged).** State machines turn it on at 16 px: a candidate that comes closer than that to a drawn edge or a state box, or closer than 16 px to another note, is excluded. The anchor lines of a note are exempt by construction (they are planned after the rectangle is chosen).
- **Strip-underneath fallback.** When nothing nearby is clear, the note goes into a strip below the content: rows 24 px apart, x positions left to right, the first row that obeys the rule wins, the search is capped at 80 rows (reported through `truncated`), and the width budget of 125 % is unchanged. The old arbitrary last-resort rectangle is not used while the clearance is set.
- **Route data:** measured, not assumed. For the reproduction the routes the note placer sees and the routes that are drawn (padding shift, pseudostate and endpoint spread) deviate by 0.0 px, so the placer was not working on stale routes and no route-data change was made. `stmRouteTransform` was extracted from the renderer so tests run the very same function.
- `placeSysml2NotesResult` takes an optional `measure` parameter (wins over `noteMaxWidth`) so tests can prove placement independent of the font.

#### Verification

- New `Sysml2StmNotesNoEdgeOverlapTest` (Traffic Light with five notes, one on transition `t3`; fixed note measure, drawn edges, 16 px clearance against edges, states and other notes). Red before the fix with 7 violations (notes Error and Info within 16 px of the edges Red to Green, Yellow to Red and Green to Yellow, Warning within 16 px of the state Yellow and of the note Decision); green after.
- New `NotePlacerTest` cases: the clearance rule itself, notes in the strip below a full grid, default `null` unchanged, the 80-row cap, many notes stay bounded and apart.
- Other diagram types were scanned, not changed: about 700 placed notes across the SVG tests and the vault examples (BDD, IBD, use case, requirement, activity, parallel, sequence; BPMN, ERM, blueprint and C4 use their own placement). No node overlaps; 4 notes crossed one edge each, all in the `Sysml2StmWave2dBRenderTest` fixtures that run without the width factor (the clearance is off there).
- Live check of the CLI render of the reproduction (`kuml render ... -f png -w 1000`, local build): no note touches an edge or a state any more; three notes sit in the strip below Yellow. Not solved: some anchor lines now run across other notes or states (for example the Todo line through the Error note and the initial dot, the Decision line through Yellow). The requirement covers note rectangles, not anchor lines; routing them around obstacles is a separate follow-up.

### Nacharbeit 24: kUML Desktop, empty diagram area during simulation

#### Fixed

- **The diagram area is no longer squeezed to zero height by the simulation bar (the actual cause).** *Why:* the bar's button groups were separated by Material 3 `VerticalDivider`, which calls `fillMaxHeight()`. Inside the bar's `Row`, which sits in a height-bounded `Column`, that stretched the whole bar to the full window height. The preview's `SwingPanel` below it received a slot of height 0 (measured live: panel 1765 × 0 px, its Swing container `visible=false`), so the diagram stayed blank for the whole simulation while the simulation itself kept working and the diagram came back after closing it. The simulation base SVG and Batik were not at fault. *Change:* both dividers are now `BarDivider()`, a fixed 24 dp high and vertically centred. *Tests:* `SimulationBarLayoutTest` places the bar in a 700 dp `Column` above a weighted box and requires the box to keep at least 550 dp and the bar to stay below 150 dp; it fails with the old `VerticalDivider` and passes now.
- **Preview never ends up blank without a visible reason.** *Why:* while a simulation ran, the preview parsed the session's base SVG and, if that returned nothing, silently kept whatever the canvas held, with no log and no hint. A Batik build or render failure is reported only through listeners and was never observed at all. *Change:* the choice of document is now one pure function (`previewDocumentChoice`: simulation, plain fallback, normal or empty). If the base SVG cannot be parsed, or Batik reports a build or render failure for it, the preview shows the plain render without state markers and a one-line hint under the simulation bar ("Highlighting unavailable", German and English); highlight patching is switched off in that state and image export delivers the plain render that is shown. If nothing can be shown at all, the session ends and the status bar says why. Every such decision is logged (WARN or DEBUG, lengths only, never script content).
- **The view is settled for every new document.** *Why:* the "new document" hook listened to `SVGDocumentLoaderListener`, which Batik fires only for URI loads, never for `setSVGDocument`, which the preview always uses; the one-off clamp and the last-view reset therefore never ran after the first document. A resize in "fit" mode also only clamped, keeping a translation computed for a transient viewport size. *Change:* the Batik GVT build listener now marks a new document. After its first render the view is fitted (last view "fit"), or the previous zoom and pan are carried over (last view free or 1:1), and the step is deferred until the canvas has a positive size (`fitDecision`). A resize in "fit" mode now re-fits instead of clamping.

#### Verification

- Verified by tests: `previewDocumentChoice` (all four outcomes and their edge cases), the export choice, `fitDecision`, the resize rule, and a real Batik canvas that keeps a panned view across `setSVGDocument` and re-fits after "fit".
- Checked with the Traffic Light STM: the simulation base SVG and the plain render both parse and carry the same `viewBox`, so the SVG content is not the cause.
- **Live check in the running app (Traffic Light STM, Tools > Simulate):** before the fix the preview was blank (panel 1765 × 0 px); after the fix the diagram is shown with the active state `Red` highlighted, the inspector and the trace beside it. The two document-handling defects above were found by code reading and are kept as hardening, but they were not the cause of the blank area.

### Nacharbeit 23: kUML Desktop, File menu alignment and Simulate hint

#### Fixed

- **File menu: text edges line up.** *Why:* "Export Workspace" and "Open Recent" are submenus, and Compose's `Menu` has no `icon` parameter, so they had no symbol and their text sat about 22 px to the left of the iconed items. *Change:* both submenu headers now get a symbol (workspace and clock) through the underlying Swing `JMenu` (`applySubmenuIcons`), with the same vector, size and tint as the item icons. The icons are re-applied for a short time after start and whenever the language, the recent-files list or the open workspace changes, because Compose builds the menu bar asynchronously. The View menu and all other menus are unchanged. Two new `MenuEntryId` values, `FILE_EXPORT_WORKSPACE_MENU` and `FILE_RECENT_MENU`, and `KumlIcons.History` back this.
- **Simulate: the reason appears only after an attempt.** *Why:* the line "Simulation is only available for UML state machines and SysML 2 STM" was shown permanently in the status bar for every other diagram type, including at start. *Change:* the permanent line is removed (the status bar shows "Ready" again). Tools > Simulate and its shortcut are now clickable for such diagrams; the request is then refused without side effects (no stop of a running session, no view-mode change, no script evaluation) and the reason shows in grey in the status bar, for 6 seconds or until the script changes or a new render result arrives. With no diagram yet, or after a render error, the request still goes to the session start, which reports the precise failure. Simulate stays disabled while a simulation runs or starts. The wording of the text is unchanged (German and English).

#### Verification

- Seen live on 2026-11-06 (macOS, app started from the branch):
  - File menu: symbols at "Export Workspace" and "Open Recent", text edges aligned with the other items.
  - Status bar at start: "Ready". Tools > Simulate and Cmd+R on a class diagram: the grey reason appears, the view does not change, the text is gone after about 6 seconds.
  - Menu icons in the Edit, Help, AI and Tools menus, the icons of the preview toolbar, the hint in the MCP server dialog and the About dialog (version 0.56.0).
- Not verified live: starting a simulation on a state machine after this change (the attempt to load an example into the running app failed; the start path is unchanged and only covered by the existing tests), dark mode tint, dimming of disabled entries, symbols on the dialog buttons beyond the MCP and About dialogs, opening a link and the clipboard in the About dialog.

## [0.56.0] — 2026-11-05

### Highlights

- **SysML 2 grows into a complete diagram family.** State machines (composite and orthogonal states, timers, history, junctions), activity diagrams (signals, time events, interruptible regions, swimlanes), requirement and use-case diagrams, block definition and internal block diagrams with ports, flows and allocation, parametric diagrams, sequence-diagram extensions, package diagrams with views and viewpoints, and analysis cases and calculations.
- **A new label and layout foundation (PAL waves 2A to 2I).** Deterministic layout, collision-free label placement for UML, SysML 2, C4, ERM and Service Blueprint, edge ends that dock on port and pin borders, and 50 % more space between components so that longer labels fit (`LAYOUT_SPACING_SCALE` 1.5).
- **Notes on every diagram type.** Note kinds with symbols, formatted note text (bold, italic, code, lists, links), placement without overlap and anchors that attach to the drawn geometry, for UML, SysML 2, C4, BPMN, ERM and Service Blueprint; the C4 and Service Blueprint DSL printers write notes too, and there is a new Service Blueprint DSL printer.
- **LaTeX/TikZ output catches up.** Notes (UML, SysML 2, C4, BPMN, Service Blueprint), UML edge labels, aggregation and composition diamonds, navigability, include/extend notation, labels on a backdrop, and BPMN message flows that build with `pdflatex` again.
- **kUML Desktop.** Icons in the menu and on the dialog buttons, an About dialog, a preview toolbar (actual size, centre, export to SVG, PNG and PDF), adjustable column widths and scrollable documents in the Knowledge Workspace, a simulator inspector, and a hint in the MCP dialog that the server runs only while the app is open.
- **Workspace PDF export** from the CLI, the Desktop and MCP, a workspace mode for the Desktop MCP server, and **multi-script model composition** (transform and generate over several `.kuml.kts` files).
- **Breaking:** in the expression parser the word operators `and`, `or` and `not` are recognised in lowercase only and never directly after a `.`; uppercase `AND`, `OR`, `NOT` are no longer operators (see "Changed (potentially breaking)" below).
- **Removed:** the outdated guides `docs/getting-started.adoc` and `docs/diagram-types.adoc`; the handbook replaces them.
- **Infrastructure and tests.** CI frees runner disk space, logs disk usage and runs with a read-only token; several load-dependent mock-server tests were hardened.

The detailed entries below are written per work wave and keep their original wave names.

### Nacharbeit 22b: ERM name labels at the wider layout spacing

- **Why:** at `LAYOUT_SPACING_SCALE` 1.5 the self-loop `rel_1` of vault example 39 (Martin e-commerce schema) has no free spot beside it, because a foreign line runs closer than the label is wide. The planned name label crossed the line of `rel_9`, and `ErmLabelGeometryInvariantTest` failed (it was green at 1.25). The invariant test is unchanged.
- **Change:** the ERM name labels are planned with their own cost model, `ErmEdgeLabelPlan.ERM_COSTS`: candidates along the whole arc length of the line (every 8 px, up to 45 % of it) instead of only the middle fractions of the three longest segments, and offsets of 4 to 48 px instead of 4 to 12 px. The label of a short self-loop moves above it. This applies to every ERM diagram, not only to that loop; the planner itself (`LabelPlacer`) is unchanged. `ErmEdgeLabelPlanSelfLoopTest` guards the self-loop case.
- **Not verified:** how the new candidate set changes the label positions of the other ERM examples; the invariant test is green for all vault examples, but the positions were not compared one by one.

### Nacharbeit 22: more space between components (spacing factor 1.5)

- **Change:** every ELK-laid-out diagram now spaces components 50 % further apart. The factor is the single constant `LAYOUT_SPACING_SCALE` in `kuml-layout-api` (`Geometry.kt`); `HintsMapper` applies it exactly once to the final value (diagram hint or engine default), on the root and on compound nodes. Both levels were compared as images (before, +25 % and +50 %); level B (1.5) was chosen. Going back to level A is a one-line change to `1.25f`.
- **Parameters (old / now):**
  - node to node 40 / 60; layer gap 90 / 135; edge to node 30 / 45; edge to edge 12 / 18.
  - STM overrides 110 and 130 become 165 and 195; ERM overrides 70 and 110 become 105 and 165; sequence and other per-diagram overrides scale alike.
  - Unchanged: group padding (16), edge-label spacing, the PAL channel sizes (`edgeToEdgeBetweenLayers`, port to port) and the lower bounds (8 and 25, applied after scaling).
- **Effect (measured on the comparison images, PNG at a fixed width of 1024 px, so the effect shows as height; before / +25 % / +50 %):** UML class 737 / 762 / 785; use case 1103 / 1178 / 1249; BDD 1406 / 1492 / 1578; IBD 509 / 562 / 614; STM 1060 / 1160 / 1254; PAR 904 / 919 / 934; REQ 672 / 714 / 754; C4 container 1000 / 1072 / 1142; BPMN 3344 / 3623 / 3878; ERM 801 / 839 / 873. ACT and Blueprint are unchanged (see below). viewBox of the UML class diagram: 954x687 to 1014x777 at level B. Box and font sizes are unchanged.
- **Does not follow the factor:** SysML 2 ACT swimlanes (output byte-identical in the test run), Blueprint (`BlueprintGeometry`), UML sequence row height (`UmlSequenceSvg`), SysML 2 sequence row height, `GridLayoutEngine`, and LaTeX BPMN (`BpmnLatexRenderer`, fixed `node distance`). `ElkEngineConfiguration.nodeSpacing` is not read by the mapper.

### Nacharbeit 21: end labels clear diamonds and open heads in the LaTeX/TikZ output

- **Fixes:**
  - Role and multiplicity labels at an association end now keep clear of the diamond or open chevron drawn there. The distance from the endpoint is `max(10 pt, end length + 3 pt)`, capped at 40 % of the end segment: 19 pt for a diamond, 15 pt for a chevron, 10 pt for a plain or Stealth end, and 31 pt where a diamond and a chevron share the source end (`{diamond chevron}-`). That last combination is not in the design specification; it is simply the sum of both tip lengths.
  - The tip lengths are now constants (`DIAMOND_LENGTH_PT`, `OPEN_HEAD_LENGTH_PT`) from which the arrow-option strings are built, so the output of `edgeEndsOverride` is unchanged. A new function `UmlEdgeLatexRenderer.lineEnds` returns the tips per end; a test checks that it agrees with `edgeEndsOverride` for all twelve combinations.
- **Effect on output:** only `uml-class-edge-ends.tex` changes, and only the `at (...)` lines of end labels at a diamond or a chevron (3 edges). Plain and Stealth ends are byte-identical, as are all other goldens and the SVG, C4, SysML 2, BPMN and Blueprint outputs. The result was compiled with `pdflatex` and inspected as an image.
- **Known limits:**
  - There is still no label planner. End segments shorter than 47.5 pt (diamond), 37.5 pt (chevron) or 77.5 pt (diamond plus chevron) hit the 40 % cap and can still overlap the tip.
  - Only the first and last non-degenerate segment of a route is considered.
  - The offsets are in layout units and follow `LatexRenderOptions.scale`, whereas the tip lengths are fixed in pt, so clearance is exact only at scale 1.
  - Wider spacing between components, so that long labels fit, is not part of this change; it belongs to the layout step and will follow separately.

### Nacharbeit 20: line ends of UML edges in the LaTeX/TikZ output

- **Additions:**
  - Shared aggregation is drawn with an open diamond and composition with a filled diamond (16pt by 10pt) at the source end, as in the SVG output.
  - A one-way navigable association gets an open chevron (`Straight Barb`, 12pt by 10pt) at the navigable end. With a diamond and a navigable source end, the chevron sits directly behind the diamond.
  - `include` and `extend` edges end in the same open chevron instead of a Stealth head; connectors and communication paths are plain lines without an arrowhead.
  - The ends are set through an arrow option appended to the edge style, so the shared preamble is unchanged. The table lives in one function, `UmlEdgeLatexRenderer.edgeEndsOverride`.
- **Effect on output:** a plain association (no diamond, both or neither end navigable) is byte-identical to before. Of the 13 existing goldens exactly one line changes, the shared association in `uml-class-edge-labels.tex`. New goldens `uml-class-edge-ends.tex` and `uml-usecase-edge-ends.tex`. SVG, C4, SysML 2, BPMN, Blueprint and notes output are unchanged. The result was compiled with `pdflatex` and inspected as an image.
- **Known limits:**
  - ~~A role or multiplicity at the source end of a diamond edge overlaps the diamond.~~ Fixed in Nacharbeit 21.
  - ~~Role and multiplicity labels at a target end touch the 12pt chevron.~~ Fixed in Nacharbeit 21.
  - A plain association still has a Stealth head, while the SVG draws none when both ends are navigable. After this change a diamond edge has no head but a plain edge does. Aligning this would change all goldens with associations.
  - The UML diamond (16pt) and the SysML 2 diamond (3mm) differ in size.
  - Include and extend are black in LaTeX and muted in SVG; `kuml-dependency` is drawn with a Stealth head elsewhere, SVG uses an open chevron.
  - An association class is still drawn as a plain edge in LaTeX, although it has navigability and aggregation.
  - Arrow sizes are fixed in pt and do not follow `LatexRenderOptions.scale`, like the existing Stealth head.

### Nacharbeit 19: UML edge labels in the LaTeX/TikZ output

- **Additions:**
  - Association name and stereotype are drawn at the route mid-point on a white backdrop (`fill=white, inner sep=1.5pt`, a constant local to the UML label renderer, not part of the shared preamble).
  - Roles and multiplicities are drawn beside the line near each end (`\sffamily\footnotesize`, no backdrop). The offset is 10pt along the first or last non-degenerate segment, at most 40 percent of that segment.
  - Fixed `\guillemotleft{}include\guillemotright{}` and `\guillemotleft{}extend\guillemotright{}` labels; name and stereotypes of dependencies, connectors, communication paths, generalisations and interface realisations.
  - A multiplicity of `1` is not drawn, as in the SVG output. For an association class the line carries stereotypes, roles and multiplicities but no name (the class box already shows it).
- **Effect on output:** only UML edges that carry labels change. Measured: all 12 existing no-notes goldens are byte-identical. New golden `uml-class-edge-labels.tex`. The route mid-point helper moved from the C4 renderer to `EdgeRouteGeometry.kt` without changing the arithmetic; the C4 goldens are byte-identical.
- **Security:** each label text is escaped exactly once; control characters and line separators become spaces first, so a label cannot start a new paragraph or close the node.
- **Known limits:**
  - There is no label planner, so labels may overlap on dense diagrams and short edges.
  - The centre of a polyline is the middle segment by point index, not by arc length.
  - ~~Aggregation and composition diamonds and the navigability distinction are still missing in LaTeX.~~ Fixed in Nacharbeit 20.
  - ~~Include, extend and connector edges are still drawn as solid arrows.~~ Fixed in Nacharbeit 20.
- **Still open:** Should multiplicity `1` be shown? This is a joint question for SVG and LaTeX.

### Nacharbeit 18: edge labels beside the line or on a backdrop in the LaTeX/TikZ output (BPMN, SysML 2)

- **Fixes:**
  - BPMN message-flow labels now sit beside the line (`midway,right=3pt`) instead of on the dashed line and the source circle. Message flows are always vertical and only 20pt long, so after the circle and the triangle only 10.5pt of line remain.
  - BPMN sequence-flow conditions are drawn on an opaque white backdrop (`fill=white, inner sep=1.5pt`, as in the C4 output). The flow name keeps its placement (`midway,above`) and has no backdrop.
  - SysML 2 edge labels and stereotypes are drawn on the same white backdrop with `above=1pt` (was `above`); when both are present the stereotype is raised by `yshift=11pt` (was `8pt`).
- **Effect on output:** three goldens change by one line each (`bpmn-collaboration.tex`, `bpmn-process.tex`, `bpmn-process-standalone.tex`; the process goldens because they contain a condition label). All other goldens are byte-identical. Label text still goes through `escapeLatex` exactly once; the new option strings are constants.
- **Tests:** placement and backdrop for message-flow, name and condition labels; SysML 2 label only, stereotype only, both, and neither; escaping of `a_b&c` for BPMN name, condition and SysML 2 label; a test that records that the UML renderer emits no edge label.
- **Closed:** the open point from Nacharbeit 17 (message-flow label sits on the circle).
- **Still open:**
  - C4 labels over a tinted box (Nacharbeit 15) are not changed here.
  - ~~The UML LaTeX renderer draws no edge labels at all (association name, multiplicities, roles).~~ Fixed in Nacharbeit 19.

### Nacharbeit 17: BPMN message flows build with `pdflatex` again (LaTeX/TikZ output)

- **Fix:** BPMN message flows in LaTeX output now use `arrows.meta` tips, an open triangle at the target and an open circle at the source (dashed line, as in the SVG output). The old tip `open triangle 45` no longer exists in current TikZ, so a collaboration with a message flow stopped `pdflatex` with `Unknown arrow tip kind 'open triangle 45'`. A collaboration with message flows now redefines `kuml-bpmn-msgflow` once, locally inside its `tikzpicture`; the `\draw` lines are unchanged. The `arrows.meta` library is already loaded by the standalone preamble; a hand-written preamble for fragment output needs it too.
- **Effect on output:** only `bpmn-collaboration.tex` changes (one added line, the golden is updated). The other 11 no-notes goldens are byte-identical. Collaborations without message flows and all process views are unchanged.
- **Tests:** unit tests check that the override appears exactly once, inside the picture and before the first message-flow draw, that the draw site does not use `open triangle 45`, and that it is absent without a message flow. A PDF test builds a collaboration with a named message flow; the collaboration notes test from Nacharbeit 14 now also uses a message flow (skipped when TeX is not installed).
- **Still open:**
  - The shared preamble still defines the obsolete `open triangle 45` style. It is unused and harmless (TikZ resolves the tip only when a path uses the style) and will be removed when the goldens are next regenerated.
  - ~~In the rendered PDF the message flow label sits directly on the dashed line and the source circle, so it is hard to read.~~ Fixed in Nacharbeit 18.

### Nacharbeit 16: CI token limited to read access (infrastructure)

- `ci.yml` now declares `permissions: contents: read` for the whole workflow. The build only checks out the repository and uploads test results; it uses no secrets, no `gh` call and no pull-request or check write access, so the default token scopes were wider than needed. Other workflows are unchanged.
- **Not verified until the first CI run after the push:** that all five actions (`checkout`, `setup-java`, `setup-node`, `setup-gradle`, `upload-artifact`) work with read-only access. If one fails, the failing step names the missing scope.

### Nacharbeit 15: C4 relationship labels on a backdrop in the LaTeX/TikZ output

- **Additions:**
  - C4 relationship labels (`label`, `[technology]` or `label [technology]`) are drawn on an opaque white backdrop (`fill=white, inner sep=1.5pt`), so the edge line is visibly interrupted behind the text instead of running through it.
- **Behaviour changes:**
  - The backdrop sits on the label node itself, not in the shared preamble style `kuml-c4-edge-label` (which is unchanged). This is deliberate: a change to the style line would rewrite all 12 no-notes goldens, whereas the node-option change touches exactly two of them (`c4-context.tex`, `c4-context-with-note.tex`), one line each. UML, SysML 2, BPMN and Blueprint LaTeX output is byte-identical.
  - White is the renderer's canvas colour; there is no theme or page colour yet. The backdrop is fully opaque (no `opacity`), so the PDF gets no transparency group. No offset is used because it fails on diagonal and vertical edges.
  - Label text still goes through `escapeLatex` exactly once; the constant takes no input.
- **Still open:** a long label that overlaps a tinted box (`blue!10`, `blue!20`) shows its white backdrop on that box. Observation only, no fix in this wave.

### Nacharbeit 14: notes in the LaTeX/TikZ output, part 11b (BPMN, Service Blueprint)

- **Additions:**
  - BPMN text annotations are drawn: open bracket as in the SVG output (no accent stripe, the kind tone sits on the bracket stroke), the kind symbol, formatted text, and a dotted association line without end dot. In a process view every annotation gets one floor above the flow-node row, centred over its first drawn target; TikZ takes the base line from the real bounding box, so long task names and edge labels are not covered. In a collaboration view the annotations (also those of the referenced processes) form rows below the pools.
  - Service Blueprint notes are drawn: dog-ear frame with accent stripe, one column right of the grid, stacked downwards from the grid top; a dashed line with a dot runs to the east edge of every drawn step the note is linked to. When a model has notes, its steps get TikZ names (`kumlbpstepN`) so the lines hit the real node border; without notes the output has no names.
  - Placement is a simple LaTeX-side rule, not the SVG note router: positions differ from the SVG output.
- **Behaviour changes:**
  - LaTeX output of BPMN diagrams with annotations and of Blueprint models with notes changes. SVG output is byte-identical: all 687 SVG files of the `kuml-io-svg` and vault-example samples (all themes), and all PNGs, compared with the run on the base commit. The 56 vault-example `.tex` files are byte-identical too (the vault samples contain no BPMN or Blueprint LaTeX output with notes; the new output is covered by the tests and the PDF builds).
  - Fixed because the new output could not be verified otherwise (all three were pre-existing and affect BPMN output only): the first flow node of a process was written as `[at (0,0)]` (an option, so TikZ stopped with `I do not know the key '/tikz/at (0'`); the standalone BPMN preamble lacked `shapes.geometric` (gateway `diamond`); the `% Pool:`, `% Collaboration:` and inner-process comments could be left by a line break (the observation of Nacharbeit 11). The first two change the BPMN golden references (`bpmn-process*.tex`) by one line each.
  - Verified with `pdflatex`: a BPMN process (four notes, multi-anchor, all tones), a BPMN collaboration and a Blueprint journey and full view compile and the PNGs were inspected. Tests build PDFs for every kind and for hostile texts (skipped when TeX is not installed).
- **Security:** note text goes through `escapeNoteText` exactly once. Coordinate and node names come from a reserved prefix plus the annotation index (never from an id; the prefix moves when a flow node name could collide), lines use `require`d names (`[A-Za-z0-9_]+`), and the constant comments name no id. A height limit of 12000 pt (TeX stops at 16383.99 pt) omits further notes with a comment, so 200 long notes cannot break the build. A test with `-no-shell-escape` checks that a `\write18` in a note creates no file.
- **Still open:**
  - BPMN: no association line in the collaboration view (the inner flow nodes are not drawn there); targets that are data objects or inner nodes of a sub-process get no line in the process view either. Both get a constant comment instead. Notes on ports, owner frames and partitions (see Nacharbeit 11) are unchanged.
  - Blueprint: only steps are valid anchors; a link to a touchpoint or to a step in a hidden layer is not drawn.
  - Height limit: from about 12000 pt further notes are left out (with a comment).
  - ~~Pre-existing and not changed: the BPMN message flow style uses the arrow tip `open triangle 45`~~ Closed in Nacharbeit 17 (see above). The claim that the fix would change every LaTeX output byte for byte was wrong for the approach taken: the override is local to the collaboration picture, so only collaborations with message flows change.
  - ERM has no LaTeX renderer; the CLI cannot render BPMN as LaTeX (`kuml render -f latex` supports it only for UML, C4, SysML 2 and Blueprint).

### Nacharbeit 13: CI disk-space safeguard (infrastructure)

- New `Free disk space` step in `ci.yml`: removes only the Android SDK, .NET, GHC, the CodeQL bundle and unused Docker images (all verified as unused by the build), with `df -h` before and after. It is failure-tolerant and cannot turn the job red. A `Disk usage after build` diagnostic step (`if: always()`) reports free space, the largest workspace directories, Gradle caches, `build` directories and `/tmp`.
- Background: two runs on 2026-11-04 failed with `No space left on device`, and another with `Could not add file kotlin-compiler-embeddable ... to ZIP` in `:kuml-llm:kuml-llm-bench:distZip`. The cause was not printed and is not reproducible locally; lack of space or a damaged cache is plausible. The Gradle cache was deliberately left enabled.
- Not yet verified: the effect is confirmed only by the first green CI run after the push. Other workflows are unchanged.

### Nacharbeit 12: British spelling "modelling" in English prose

- English prose now uses the British spelling "modelling" consistently (owner decision of 2026-11-04): the README tagline, the `kuml-examples` README, the LLM benchmark handbook page, the English About text of the desktop app (its guard test in `StringsTest` now forbids the US spelling instead) and a comment in the desktop use-case example.
- Unchanged on purpose: official names (Eclipse Modeling Framework, Kernel Modeling Language, SoaML), code identifiers, runtime messages, nuspec tags and earlier changelog entries. Rendered output is not affected.

### Nacharbeit 11: notes in the LaTeX/TikZ output (UML, SysML 2, C4)

- **Additions:**
  - A shared TikZ note helper (`NoteTikz` in `kuml-io-latex`): dog-ear frame with fold, accent stripe, the kind symbol as a filled TikZ path (even-odd rule, no external graphics), one colour per tone (`\definecolor`, only for tones in use), formatted text (bold, italic, code, lists, links as underlined text) with one TikZ node per wrapped line, and dashed anchor lines with a dot at the anchored end.
  - UML comments, SysML 2 comments (BDD, IBD, UC, REQ, STM, ACT, PAR, SEQ) and C4 notes are drawn. Placement reuses `Sysml2NotePlacement` and `C4NotePlacement` (UML comments keep the ELK positions), so size, wrapping and the symbol are the same as in the SVG output.
  - `NoteSymbols` and `NoteTone` in `kuml-layout-bridge` are now the single source of the symbol paths, tones, labels and palettes. `NoteIcons` and `NoteTones` in `kuml-io-svg` delegate to it (SVG output unchanged).
- **Behaviour changes:**
  - A UML comment used to be drawn as an empty rectangle labelled with its element id, with a solid arrow as its link. It is now a note with its text and a dashed anchor.
  - LaTeX output of diagrams with notes changes. Notes cost nothing otherwise: the note styles and colours are written only when a note is drawn.
  - Checked: all 550 SVG files of the `kuml-io-svg` and vault-example samples (all themes) are byte-identical to the run on the base commit. Of the 99 vault-example `.tex` files exactly 10 differ, all of them diagrams with notes (01, 53, 54, 55, 57, 60, 66, 67, 70, 71); the 89 others and all other `kuml-io-latex` sample files are byte-identical. Five hand-built no-notes references (TeX text, `src/test/resources/golden/no-notes/`) are compared exactly in a test.
  - Verified with `pdflatex`: the output of the ten changed vault examples compiles, and the PNGs were inspected. A test builds PDFs for every note kind and for hostile texts (skipped when TeX is not installed).
- **Security:** note text goes through `escapeNoteText` exactly once (all ten LaTeX specials, control characters, line breaks and the Unicode line separators become spaces, no `%` or `^^` can survive). No `\href`, `\url`, `\input`, `\write` or other macro is produced from note text; the tests check every macro in the output against the renderer's own set for 13 hostile texts, also inside bold, link and code markup. The PDF test runs `pdflatex -no-shell-escape` without a shell.
- **Still open:**
  - BPMN and Service Blueprint (planned as Nacharbeit 11b): these two LaTeX renderers have no layout result (BPMN positions nodes relatively, Blueprint computes its own grid), so the note placement cannot be reused and needs its own placement rule. Closed in Nacharbeit 14 (see above).
  - Positions in LaTeX are not pixel-identical to SVG where the SVG pipeline adds diagram-specific planning (state-machine label planner, sequence lifeline stems, IBD port anchors). A note anchored only to a port, an owner frame, a partition or a nested constraint has no anchor geometry in LaTeX and is left out (vault examples 54 shows one of three notes, 56 none).
  - ERM has no LaTeX renderer. Links are drawn as underlined text without the URL and without a hyperlink. No dark theme. Characters outside the pdflatex `T1`/`utf8` set (emoji, CJK) still stop the TeX build; this is not specific to notes.
  - Observation outside this wave: `BpmnLatexRenderer` writes `% Pool: ...` and `% Collaboration: ...` TeX comments with an escaped label that is not stripped of line breaks. A name with a line break would put the rest of the name outside the comment. Escaping prevents macros, so this is a robustness gap, not a macro injection; not changed here. Fixed in Nacharbeit 14 (see above).

### Nacharbeit 10: harden SuiChainAdapterTest mock server against load flakiness (test code only)

- **Observed / cause:** the Sui `MockRpcServer` had the same pattern as the Aptos server hardened in Nacharbeit 8 (plain `mutableMapOf` shared between threads, no loopback bind, `executor = null`, `stop(0)`, no `reset()`, handler exceptions not visible). No failure of `SuiChainAdapterTest` has been observed. Under 18 busy CPU processes, 10 of 10 runs of the module (clean, `--no-build-cache --rerun-tasks`) were green with 14 tests each, and the baseline was not run under load before the change, so no failure was reproduced either way. This is a small sample and no proof; treat the change as hardening only.
- **Change (test helper and test only):** `MockRpcServer` binds to loopback, keeps its handlers in a `ConcurrentHashMap`, serves requests on a fixed two-thread executor that is shut down in `stop()` (`stop(1)` instead of `stop(0)`), gains `reset()`, and turns handler exceptions into a visible 500 response with a JSON-RPC error body (`-32603`). An unknown method still answers 200 with `-32601`. `SuiChainAdapterTest` uses one server per spec with `reset()` before each test, and the call counter is an `AtomicInteger`. The spec has 14 tests, unchanged. No production code changed.
- **Not changed:** the `MockRpcServer` classes in `kuml-examples` (dap), `kuml-runtime-chain-cosmos` and `kuml-runtime-chain-evm`.

### Nacharbeit 9: MCP dialog explains when the server is reachable

- **Change:** the *Tools ▸ MCP server…* dialog now shows a permanent hint in every state (off, running, error): the server only runs while kUML Desktop is open and the switch is on, otherwise the client reports `connection refused`; and the port is kept across restarts while it is free, otherwise a new port and token are assigned. The dialog is taller (480 to 600 dp), its content scrolls and the *Close* button stays fixed at the bottom. New handbook section "Troubleshooting: connection refused" in the MCP authoring page.
- **Tests:** string tests for the new texts (DE and EN, non-blank, different, `connection refused` named) and a font-independent overflow test of the hint at 480 dp.
- **Not seen live:** the new hint and the scrolling layout in the MCP server dialog have not been seen in a running app yet. They are only covered by the strings and overflow tests; the dialog window itself is not tested headless.

### Nacharbeit 8: harden AptosChainAdapterTest against load flakiness (test code only)

- **Observed:** once, in a full parallel check, `AptosChainAdapterTest` ("blockClock currentBlock reflects ledger_version") failed with `AptosChainAdapterException$NetworkError ... HTTP/1.1 header parser received no bytes`. Green with `--max-workers=1` and on rerun.
- **Cause:** reproduced once in 10 runs on unchanged code with 18 busy CPU processes (another test of the same spec, "subscribe is a cold flow", failed with a `NetworkError` caused by a `SocketException`: the server closed the connection without a response). The exact mechanism was not isolated; the single-thread dispatcher of the mock server plus `stop(0)` and per-test servers is the likely factor, not proven. After the change 10 of 10 runs under the same load were green. That is a small sample and shows no failure, it does not prove the cause is gone.
- **Change (test helper and test only):** `MockRestServer` now binds to loopback, keeps its routes in a `CopyOnWriteArrayList`, serves requests on a fixed two-thread executor that is shut down in `stop()` (`stop(1)` instead of `stop(0)`), gains `reset()`, drains the request body, and turns handler exceptions into a 500 response. `AptosChainAdapterTest` uses one server per spec with `reset()` before each test, and the call counters are `AtomicInteger`. `Connection: close` was not needed and is not set. No production code changed.
- **Observation, not changed:** the Sui `MockRpcServer` in the same module has the same pattern (`executor = null`, no loopback bind).

### Nacharbeit 7: regression tests for nullable text fields and unknown JSON keys (no behaviour change)

- **Checked, no defect found:** `TimeObservationUsage.label`, `UcExtend.condition` and `UcExtend.extensionPoint` (all nullable). `null`, an empty and a blank value survive a JSON round-trip with `encodeDefaults = true` and `false`, an explicit `"label": null` and a missing key both decode to `null`, the DSL printer omits them, the checker (411) does not react, and the SVG renderer shows only the name (no `= `, no `null`, no empty `[]`, no extension-point block). No production code was changed.
- **New tests:** `Sysml2NullableFieldRoundtripTest` (20 tests, metamodel) and `Sysml2NullableLabelSvgTest` (2 tests, SVG, font-independent text skeleton only).
- **Unknown JSON keys (documented, not changed):** the metamodel classes do not configure `ignoreUnknownKeys`; the caller decides. A strict `Json` rejects a document with an unknown key (`SerializationException`), a tolerant one drops the key silently, so a round trip through an older reader loses newer fields. The test `Sysml2NullableFieldRoundtripTest` documents both. Productive tolerant instances in this repository: `ExtractedDiagramCodec`, `WasmPlayground`, `DumpJsonCommand`, `KumlWebServer`.
- **kUML Portal (read only, not changed here):** `modelOpJson` (`ModelOp.kt`) already uses `ignoreUnknownKeys = true`. `DiagramLoroProjection.metaJson` (`Json { encodeDefaults = true }`) is strict: a `metadataJson` / `configJson` blob with a field unknown to an older Portal build is not decoded, the code logs a warning and falls back to empty metadata / no diagram config (data of that blob is lost on export). The KDoc of `modelOpJson` says `metaJson` has the same tolerant posture; it does not. Recommendation for the Portal: `ignoreUnknownKeys = true` on `metaJson`, or keep Portal and metamodel versions in step.
- Desktop MCP server (`kuml-desktop`) was not reachable (ECONNREFUSED, nothing listens on the configured port); the separate `kuml` MCP server works. Not part of this wave.

### Nacharbeit 6: notes in the C4 and Service Blueprint DSL printers

**Additions**

- `C4DslPrinter` now writes notes. Every note is printed as `note("text", <anchor vars>, id = "…")`, with `kind = NoteKind.X` only when the kind is not `NOTE`. A note listed in a diagram's `noteIds` is printed inside that diagram block, all other notes at model level before the diagrams, so the registry order and the `noteIds` order are reproduced. Anchors on nested containers, components, code elements and deployment nodes get a `lateinit var`, but only when notes exist, so output without notes is unchanged.
- New `BlueprintDslPrinter` (`dev.kuml.blueprint.dsl.print`). There was no Service Blueprint printer before; this is a minimal full-model printer (actors, channels, touchpoints, phases with their steps, connections, diagrams, notes). Ids are deterministic, so a blueprint built through the DSL round-trips with full data-class equality.

**Tests**

- `C4DslPrinterTest` (string level: anchors, free-standing diagram notes, every kind, nested anchors, unresolvable anchor, a note listed in two diagrams, diagram blocks that hold only a note) and `BlueprintDslPrinterTest`.
- `C4NotePrinterRoundTripTest` and `BlueprintPrinterRoundTripTest` in `kuml-core-script`: every `NoteKind`, mixed model-level and diagram notes, several anchors, markup characters, `\`, `"`, `$x`, `${y}`, multi-line text, empty text and Unicode.

**Still open**

- C4 element ids are random and the DSL has no `id =` parameter for elements, so a C4 round trip is identical only after id normalization (the tests compare note id, body, kind, anchor element names and `noteIds`). An anchor on a container instance has no variable and is printed as a `// TODO`.
- The Blueprint printer does not write `layout`, `metadata`, diagram `elementIds`, a `null` step name (printed as the empty string, with a `// TODO`) or a phase `order` that differs from its position.
- BPMN still has no DSL printer. New note kinds, KerML, LaTeX, PDF and the desktop preview are out of scope.

### kUML Desktop: dialog button icons in the AI and simulation dialogs (part b2b)

**Additions**

- Part b2b finishes b2: the dialog buttons of the AI panel, the patch preview, the AI provider settings, the tool-call inspector and the simulation bar and side panes now show an icon before their label. `DialogButtonCoverageTest` scans the whole desktop module instead of a fixed list.
- Ten new `ButtonAction` values (`ACCEPT`, `REJECT`, `ACKNOWLEDGE`, `MANAGE_PROVIDERS`, `NEW_SESSION`, `INSPECT`, `EDIT`, `DELETE`, `SEND`, `ADD`) and five new stroke-only icons in `KumlIcons` (`Reject`, `Edit`, `Delete`, `Send`, `Add`). `Reject` is a ring with a bar so that it differs from `Close`.
- Two new documented exceptions in `ButtonIconException`: `MENU_TRIGGER` (buttons that open a menu or list in place) and `ROW_INLINE` (buttons repeated in every row of a dense list).
- `AiDialogStrings` (English and German) holds the accept, reject and inspect labels of the patch preview and the tool-call card.

**Changes**

- The footer warning of the patch preview is no longer hard-coded German; it follows the "Reject all" label of the chosen language. The German label for the tool-call details changed from "Inspect" to "Ansehen".
- The patch preview, the tool-call inspector and the model picker now take their "Close" and "Model" texts from the existing language strings.
- `IconLabel` takes an optional `contentColor`, used by the Material 2 patch preview buttons.

**Not seen live:** the desktop UI was checked with headless Compose tests only.

### kUML Desktop: dialog button icons (part b2a)

**Additions**

- Dialog buttons in the workspace, MCP, plugin and About dialogs now show an icon before their label (part b2a; the AI and simulation dialogs follow in b2b).
- `IconLabel` and `ButtonAction` in `ui/IconLabel.kt`: the icon is derived from the action (exhaustive `when`), never passed directly. Buttons without an icon carry a `// no-icon: <reason>` comment (`ButtonIconException`), enforced by `DialogButtonCoverageTest`.
- Six new stroke-only icons in `KumlIcons`: `Check`, `Warning`, `Copy`, `Refresh`, `Document`, `PageLandscape`. The copy buttons show a check mark once the text has been copied.

**Changes**

- The three token buttons of the MCP dialog now wrap onto a second line when the dialog is too narrow (`McpTokenButtons`).

**Not seen live:** the desktop UI was checked with headless Compose tests only.

### kUML Desktop: menu icons

**Additions**

- Menu items now show an icon next to the label (27 of the fixed entries across File, Edit, View > View mode, Help, AI and Tools). Selection lists such as theme, language and recent files, and the watermark toggle intentionally stay text-only.
- 19 new stroke-only icons in `KumlIcons` (`DocumentNew`, `FolderOpen`, `WorkspaceNew`, `Workspace`, `Save`, `SaveAs`, `Quit`, `Undo`, `Redo`, `Search`, `Help`, `Info`, `Settings`, `Ai`, `ChatNew`, `SimStart`, `SimStop`, `Server`, `Plugins`). `Close`, `SaveSvg`, `SavePng`, `PdfDocument`, `SimInspector` and the view-mode icons are reused.
- `MenuEntryId`, `MainMenuIcons` and `menuIcon(id, enabled)` in `ui/menu/MainMenuEntries.kt` map every menu entry to its icon (exhaustive `when`, so a new entry cannot be forgotten) and tint it 16x16 px; disabled entries are dimmed to 35 % alpha on the icon itself.

**Changes**

- `KumlIcons`: the internal zoom builder accepts "no sign" (plain lens) and the save builder accepts "no badge" (plain tray). `SaveSvg` and `SavePng` are unchanged; a regression test pins their path data.

**Not seen live:** the tint against the macOS dark system menu bar and the dimming of disabled items are only verified by headless tests (colour logic and rendered alpha), not on a real native menu.

### Vault examples 66 to 73: note kinds and formatted note text

**Additions**

- Eight new vault examples show the note features of the notes waves: note kinds with symbols (UML class, SysML 2 BDD, ERM, BPMN), formatted note text (UML class, SysML 2 BDD, BPMN) and a C4 system context with kinds and formatting. They live in `vault-examples/` and run through `VaultExamplesRenderTest` like all others.
- `scripts/sync-vault-examples.sh` maps the eight examples to playground sources (`uml-class-note-kinds`, `sysml2-bdd-note-kinds`, `erm-note-kinds`, `bpmn-note-kinds`, `uml-class-note-format`, `sysml2-bdd-note-format`, `c4-context-note-kinds-format`, `bpmn-note-format`).
- Vault example 42 (state machine timer): the text now says that `trigger` and `timer` can be combined; the old checker error 124 no longer exists. The diagram block is unchanged.
- `AiContextSeedingRoundtripTest`: the two UML class note examples (66, 70) are listed with the other documented comment-loss example (01), because comments have no bucket in the AI editing context.

### kUML Desktop: export from the preview

**Additions**

- The zoom strip has two icon buttons after a separator, *Save as SVG* and *Save as PNG*, in the single-file preview and in the knowledge workspace. They save the diagram that is shown (workspace: the selected document's, including unsaved editor edits; simulation: the frozen base diagram) through the file dialog. They are disabled with an explanatory tooltip when there is nothing to save.
- *File ▸ Export SVG / Export PNG* now work in a knowledge workspace too (they were tied to the single-file diagram). Buttons and menu share one selection (`shownSvg`) and one save path (`saveShownDiagram`); in a workspace a document without a diagram never falls back to the stale single-file SVG.
- PNG export is twice the diagram's natural width, clamped to 800..4096 px (1600 px when unreadable), instead of a fixed 1024 px. Cancelling writes nothing; write or transcoding errors are shown in a message box.
- PDF export dialog: new scope *Current document (path)* next to *Entire workspace* and *Folder*, disabled with a reason when no document is open. A *PDF* icon in the document header opens the dialog with that scope and the per-document kind (no cover). A hint appears when the document has unsaved edits, because the PDF is built from disk.
- New icons `SaveSvg`, `SavePng`, `PdfDocument` and nested `PreviewExportStrings` (DE and EN), reached through `PdfExportStrings.previewExport` because `Strings` is at the JVM limit of 255 constructor parameters.

**Changes**

- `PdfExportFormState.folderScope` is replaced by `scope: PdfScope` (`ALL`, `FOLDER`, `DOCUMENT`) and `documentPath`; `PdfExportFormState.forDocument(path)` builds the icon preset.
- `ZoomToolbar` and `PreviewPane` take optional export parameters; existing calls are unchanged.

**Tests**

- New `ExportTargetTest` (file names, PNG width rules, selection rules, SVG well-formedness with an XXE-hardened parser, PNG signature and width, a real rendered diagram), more `PdfExportFormTest` cases, `StringsTest` and icon-bounds tests, and a PDFBox check in `kuml-workspace-pdf` that exporting one document puts only that document's text in the PDF.

**Not seen live**

- The new icons and the layout of the strip, the dialog's scope row and the header icon were not seen in the running app, and the Desktop MCP was not reachable. The tooltip placement (`tooltipEnd` in the strip, `tooltipStart` in the document header) follows the existing rule for heavyweight `SwingPanel` neighbours but is unconfirmed on screen. The icon geometry is checked only by bounds in a unit test.

**Note**

- The wave 2H entry below ("Removed: the Desktop button Use A3 landscape") is partly outdated, corrected there: the button is back, shown only with a fixed page size (see the previous section).

### kUML Desktop: fixed status area in dialogs

**Additions**

- `WindowAlertDialog` has an optional `status` slot between the content and the buttons. A dialog that sets it reserves at least 56 dp (at most 168 dp, scrolling beyond that) even while empty, so messages no longer push the content or the buttons around.
- The PDF export dialog shows progress, warnings, the overwrite question, success and failure in that area (`PdfStatusArea`, with the pure `pdfStatusView` mapping). A few affected diagrams are listed, the rest is counted.
- "Use A3 landscape" is offered only with a fixed page size that is not already A3 landscape. Clicking it sets A3 landscape and checks again; it does not export silently. With the automatic page size a hint about the minimum scale is shown instead.
- New nested `PdfStatusStrings` (DE and EN), reached through `PdfExportStrings.status` because `Strings` is at the JVM limit of 255 constructor parameters.

**Changes**

- Banners replace the plain text lines; "renderer busy" is amber instead of red and no longer blocks the main button. The main button is disabled only while a warning or an overwrite question needs a decision.
- The New Workspace error is shown in the fixed area (shared `StatusBanner`).
- The overwrite button has its own string instead of trimming the "Save…" label.

**Not seen live**

- Not verified in the running app: scrolling of long banners, banner colors in light and dark, whether the area still jumps, whether a 56 dp area is enough for the progress bar, and whether A3 landscape resolves the scale warning under a fixed page size (the warning is a result of the check). The logic is covered by unit tests and the banner by headless Compose tests; the Desktop MCP was not reachable.

**Still open**

- `McpServerDialog` and `AboutDialog` use `DialogWindow` directly and do not have the area. "Show in folder" / "Open file" do not exist. Icons follow in part b.

### kUML Desktop: preview toolbar with actual size, center and a visible-area limit

**Additions**

- Two new buttons in the preview toolbar (single-file preview and Knowledge Workspace): "Actual size (1:1)" shows the diagram at one pixel per viewBox unit, centered; "Center" centers it without changing the zoom. The Fit tooltip now names its shortcuts.
- Home and Ctrl/Cmd+0 fit the diagram while the preview has focus (a click on the preview focuses it). Ctrl/Cmd+1 is taken by the "source" view mode, so 1:1 and Center have no shortcut.
- The diagram can no longer be panned or zoomed out of sight: at least 25 % of it, and at least 96 px (or all of it, if it is smaller), stay in the viewport. The zoom is never changed by this limit; only the offset is.
- New nested `PreviewViewStrings` (DE and EN).

**Changes**

- Drag, wheel, zoom buttons, double-click and the new buttons share one navigation path (`PreviewNavigation`, stored as a client property on the canvas), so the visible-area limit applies everywhere.
- The view maths lives in the new pure `PreviewViewMath.kt`.

**Not seen live**

- Not verified in the running app: keyboard focus on the Compose `SwingPanel`, tooltips over the heavyweight panel for five buttons, and whether re-applying 1:1 after a window resize flickers against Batik's own re-fit. The headless tests cover the maths, the key bindings and a real Batik canvas.

### kUML Desktop: adjustable column widths in the Knowledge Workspace

**Additions**

- The three Knowledge Workspace columns (tree, editor, preview) are now separated by two draggable dividers instead of fixed 1 / 2 / 2 weights. Defaults are 20 / 40 / 40 (about 286 / 569 / 569 dp at 1440 dp). The tree takes 15 to 40 % of the width, the editor 15 to 85 % of the area right of the tree, every column keeps at least 200 dp.
- Keyboard and reset behaviour match the editor/preview divider: arrow keys, Shift for larger steps, Home/End, and Enter or double-click to return that divider to its default (20 % or 50 %). Below a window width of 616 dp the default 20 / 40 / 40 is used; the chosen widths are kept and reapplied when the window grows.
- Two new additive settings, `workspaceNavFraction` and `workspaceEditorFraction`, are saved when a divider is released. No `schemaVersion` change: older files load with the defaults, unknown or out-of-range values are clamped (NaN falls back to the default), and an older app ignores the new fields.
- Both dividers have their own accessible description (new nested `WorkspaceLayoutStrings`, DE and EN).

**Changes**

- `ResizableSplit` gained optional parameters for the default share, separate minimum widths per side, an upper limit and a test tag; `splitBounds` and `clampSplitFraction` take the matching optional arguments. Existing callers behave as before.
- Reset (Enter, double-click) now stores the divider's default itself rather than the value clamped to the current window, so a narrow window no longer overwrites the saved share.
- The two 1 dp divider lines between the columns are replaced by the dividers' own line.

**Verification**

- The UI was not observed live; the Desktop MCP was unreachable. Layout logic, clamping, persistence and backward compatibility are covered by unit tests only.
- Also not checked live: how the diagram preview behaves while the outer divider is dragged, and whether the mouse release is reliably seen next to the Batik preview panel.

### kUML Desktop: About dialog

**Additions**

- *Help ▸ About* now shows the product name, a one-line description, the copyright (Irakli Betchvaia), a clickable kuml.dev link and the Apache License 2.0 name with a link to its text. Links open only two fixed addresses; without browser support the address is shown as selectable text, and a failed launch shows an error line.
- Version, build date and Java version are listed, with a *Copy version info* button that copies exactly the displayed lines. The build date is the commit date of the build, written to `version.properties` as `buildDate` by `jvmProcessResources` (via `providers.exec`, tolerant of a missing git; shown as unknown when empty).
- *Open-source licenses* opens a second dialog with the bundled NOTICE (copied to `dev/kuml/desktop/NOTICE.txt`) and the Inter and JetBrains Mono OFL texts it references. The loader accepts only `*-OFL.txt` paths under `src/main/resources/`, rejects traversal, and caps each resource at 256 KiB.
- All About texts live in a new nested `AboutStrings` class (the `Strings` constructor was at the JVM limit of 255 parameters); the existing `aboutTitle`, `aboutBody` and `aboutVersion` moved into it.

**Changes**

- The description now reads "modeling" (US spelling) and no longer repeats the product name or the URL.
- `NOTICE` (root and `kuml-workspace-pdf`) names "Irakli Betchvaia" instead of "the kUML authors".

**Verification**

- Covered by unit tests only (row order and clipboard text, browser outcomes, license loader incl. hostile paths, build-date parsing, string catalogs). The dialog layout, the hover cursor, a real browser launch and the real clipboard have not been seen running (the desktop MCP server was unavailable).
- Open points: ~~the README and handbook still use "modelling" in several places~~ (done in Nacharbeit 12); the kuml.dev footer says "© {year} kUML.".

### Nacharbeit 5: ACT and `PortEdgeClamp.clamp` (checked, intentionally kept separate)

**Changes**

- No production code changed. `Sysml2PinRouting.STUB_PX` was already derived from `PortEdgeClamp.ARROW_LEN_PX` (Nacharbeit 2), so the stub value has one source. Output of every diagram is unchanged.

**Measured**

- Spike (not committed): `Sysml2PinRouting.orthogonalize` against `PortEdgeClamp.clamp` (radius 4) for all 16 face pairs and 49 relative positions (784 routes between two 10 px pins). With the ACT arrowhead layout (target only) 772 of 784 routes differ, 356 of them in the number of points. Even with an arrowhead at both ends 532 differ, 308 in point count. So `clamp` is not a drop-in replacement; swapping it would change ACT images.
- Causes: ACT uses a fixed 16 px stub at both pin ends, `clamp` only at an arrowhead end (4 px elbow otherwise; setting `sourceArrowhead` on an arrowless source would only fake the stub); ACT discards the inner way points of a non orthogonal route and rebuilds an L, Z or S shape, `clamp` keeps them; for pins on one row or column ACT falls back to an S shape, `clamp` adds a detour of twice the stub; ACT always uses radius 4, `clamp` inherits and caps the radius. The ACT obstacle avoidance (`ActObstacleRouting`) has no counterpart in `clamp`.
- The helpers `simplify` and `inferDir` exist in both classes with the same text. Sharing them would make them public API of the layout bridge for no change in output, so they stay duplicated.

**Additions**

- `Sysml2C2bUnitTest`: the stub equals `PortEdgeClamp.arrowStubPx(CORNER_RADIUS_PX)`, and three tests that fail when the ACT router is replaced by `clamp` (full stub at an arrowless source, way points of a non orthogonal route dropped, same-row pins).

**Not done (open)**

- A deliberate unification of both routers would change ACT images and needs its own decision; it was not attempted.

### Nacharbeit 4: arrowhead stub at IBD ports

**Changes**

- Measured: of 32 arrowhead ends at IBD ports (IBD item flows are the only IBD/PAR edges with an arrowhead; no vault example has one, so the inputs are synthetic scripts in all four flow directions), 2 had a straight run of 6 px in front of the arrowhead, less than the 12 px arrowhead length. The cause is two things together: the end stub was 12 px, and the IBD route radius is `min(6, shortest segment / 2)`, so a 6 px arc started 6 px after the port border and the arrowhead base sat inside the corner arc. (The earlier note assumed a 4 px corner and 8 px of straight run; the real radius at that point is 6 px.)
- `PortEdgeClamp.arrowStubPx(cornerRadiusPx)` (arrowhead length plus corner radius, 16 px at radius 4) is the end stub of a route that bends at an arrowhead end; a straight single segment still needs only `ARROW_LEN_PX`. `isValid` takes both minimums (`straight`, `bent`) instead of one stub value. `ibdStubPoints` uses the same stub.
- `PortEdgeClamp.clamp` caps an inherited corner radius at `cornerRadiusPx` (4 px) when an end carries an arrowhead, so the stub and the arc stay consistent. Edges without an arrowhead keep their radius (6 px) and stub.
- `Sysml2DiagramLabelPlan` no longer keeps its own 12 px arrowhead length; it uses `PortEdgeClamp.ARROW_LEN_PX`. Output byte-identical.
- The ACT stub (`Sysml2PinRouting`, `ErmBachmanEdgeSvg`, other diagram types) is not touched.

**Additions**

- `IbdParArrowStraightRunTest` (module `kuml-vault-examples-tests`, because it needs the full pipeline): reads the raw path `d` and measures the straight run from the port or pin border to the start of the first arc. The existing contract rule (c) restores arcs to sharp corners and therefore cannot see this. Inputs: all vault examples with IBD ports or PAR pins, and synthetic IBD scripts (plain connectors, five flows between four parts, flows in both directions between two parts, a single straight flow) in all four flow directions. An oracle self test, a count guard (32 arrowhead ends) and a coverage guard (bent and straight arrowhead ends) are included.
- `PortEdgeClampTest`: the arrow stub value, the bent end segment at an arrowhead end, the 12 px minimum of a straight segment, and the radius cap. The existing lower bounds of 12 px in that test still hold and were not changed.

**Images**

- All 77 vault example SVGs rendered by the CLI are byte-identical before and after (no vault example has an IBD/PAR arrowhead). Of the synthetic scripts, only the "five flows" script changed (all four directions); plain, two-way and single-flow scripts are identical. In the failing case the arc now ends 12 px before the arrowhead tip (corner moves 4 px away from the port).

**Not done (open)**

- The two-way flow case has one arrowhead per edge, so a route with an arrowhead at both ends of the same edge was not exercised (the edge metadata has a head at one end only).
- ~~`Sysml2PinRouting` (ACT) still has its own router; reusing `clamp` there is open.~~ Checked in "Nacharbeit 5": intentionally kept separate.

### Nacharbeit 3: ACT routes from pin rectangles

**Changes**

- ACT edge ends are now derived from the pin rectangles, as for IBD and PAR ports: `actionPinAttachment` (replacing `actionPinAnchorWithSide`) returns a `PortAttachment` (the drawn pin square plus its outward face), the end point is `PortEdgeClamp.borderPoint` of it, and `Sysml2PinRouting.orthogonalize` takes `PortAttachment?` for source and target instead of `PinSide?`. The face normal comes from the attachment, so the source and target side mapping (`PinSide.toPortFace`) happens in one place. `actionPinAnchor` had no other caller and was removed.
- The routing logic itself did not change: same L, Z and S shapes, same 16 px stub, same obstacle routing. Only where the end points and directions come from changed.

**Additions**

- Unit tests (`Sysml2C2bUnitTest`): the attachment rectangle equals the drawn pin square; its border point equals the former anchor (literal values from the old formula) on all four sides for inputs and outputs; every face as source and as target ends on the border with a perpendicular full stub; same face at both ends gives a U route; three pins on a tiny box stay finite and deterministic; an end without a pin keeps its end point; an obstacle between the pins is avoided with both stubs kept. The five existing `orthogonalize` tests changed only their call form, expected values are unchanged.

**Images**

- No image changed: 37 SVG and PNG renderings (all vault examples with SysML 2 or activity content, plus the synthetic four-side ACT script of `PortEdgeBorderContractTest`) are byte-identical before and after (sha256 per SVG, `cmp` per PNG). The border point is computed from the rectangle, which could in theory differ from the old anchor by float rounding; it did not in any case.

**Not done (open)**

- ACT does not use `PortEdgeClamp.clamp`. The stub contract is now the same (arrowhead plus 4 px corner radius = 16 px at an arrowhead end, see "Nacharbeit 4" above); the previous blocker, the unverified IBD/PAR corner overlap, is measured and fixed. ~~Reusing `clamp` for ACT is still not done.~~ Checked in "Nacharbeit 5": intentionally kept separate.

### Nacharbeit 2: ACT pin stub

**Changes**

- The ACT pin stub (`Sysml2PinRouting.STUB_PX`) is now derived from the shared arrowhead length (`PortEdgeClamp.ARROW_LEN_PX` + ACT corner radius = 16 px) instead of a separate literal; output unchanged. A flat 12 px stub was rejected: with the 4 px bend the arrowhead base would sit inside the corner arc (only 8 px of straight run remain) and the bend leg would end exactly at the edge of the 12 px pin-label zone.
- New unit tests: the stub derivation, and a straight run of at least the arrowhead length after the bend for L, Z and S routes.

**Images**

- No image changed, vault example and sample SVGs byte-identical to `master` before.

**Not done (open)**

- ~~ACT routes still start from pin end points rather than pin rectangles.~~ Done in "Nacharbeit 3: ACT routes from pin rectangles" above (route building now takes `PortAttachment`s). Reusing `PortEdgeClamp.clamp` was checked in "Nacharbeit 5" and intentionally kept separate.
- ~~IBD/PAR stub `max(ARROW_LEN_PX, 4)` may let an arrowhead overlap a 4 px corner directly at a port; unverified.~~ Measured and fixed in "Nacharbeit 4": 2 of 32 arrowhead ends had a straight run of 6 px (< 12 px); guarded by `IbdParArrowStraightRunTest`.
- ~~`Sysml2DiagramLabelPlan` keeps a private copy of the 12 px arrowhead length.~~ Done in "Nacharbeit 4": it uses `PortEdgeClamp.ARROW_LEN_PX`, output byte-identical.

### Port edge clamp: contract test and shared geometry

**Additions**

- The port and pin clamp itself was delivered earlier (see "PAL wave 2C, partial: ports and pins" below). This wave adds the proof over the whole pipeline: `PortEdgeBorderContractTest` reads path coordinates and port or pin squares from the rendered SVG (no text metrics) and checks every pin or port end of IBD, ACT and PAR against one oracle: (a) the end lies on the border of its square (tolerance 0.01 px plus 0.01 px for the two-decimal rounding of the SVG), (b) the end segment arrives from outside, perpendicular to the face, (c) with an arrowhead the end segment is at least one arrowhead long, (d) it is axis parallel.
- Coverage is counted, not claimed: the test fails unless all four faces, as source and as target, were exercised for ACT (example 49 and a synthetic four-action script with a pin on every side) and IBD (examples 27 and 54 and a synthetic script rendered with all four flow directions), and PAR (example 51; pins sit left for `in`, right for `out`, so only those faces exist). The oracle has a self test with deliberately wrong ends (inside, outside, oblique, from the wrong side, too short, beside the face).
- `PinSide.toPortFace(isOutput)` (layout bridge): total mapping of an action pin side to a port face; `Auto` is decided by the pin direction (input left, output right).

**Changes**

- ACT pin routing (`Sysml2PinRouting`) takes its face normals from `PortEdgeClamp.normal` through `PinSide.toPortFace` instead of its own `when` with a silent bottom fallback.
- The arrowhead length is defined once: `SvgInlineArrow` uses `PortEdgeClamp.ARROW_LEN_PX` (before, two constants of 12 px had to be kept in sync by hand).

**Images**

- No image changed by this wave (checked against `master` before it, see the measurement note in the wave report: vault example SVGs byte-identical).

**Not done (open)**

- ~~ACT keeps its own 16 px stub at a pin; not unified.~~ Done in "Nacharbeit 2: ACT pin stub" below: the stub is now derived from the shared arrowhead length (a flat 12 px was rejected).
- ~~The ACT route building (`orthogonalize`) still works on end points, not on port rectangles.~~ Done in "Nacharbeit 3: ACT routes from pin rectangles": it now takes `PortAttachment`s and shares `borderPoint` and the face normal; `clamp` is not used by ACT, see "Nacharbeit 5" for why.

### Notes N3: formatted note text

**Additions**

- Note text understands a small markup, in every notation that has notes (UML `comment`, SysML 2 `comment`/`note`, C4 `note`, BPMN `textAnnotation`/`note`, ERM `note`, Service Blueprint `note`): `**bold**`, `*italic*`, `***bold italic***`, `` `code` ``, `[text](https://url)`, `- ` bullet items, `1. ` numbered items (counted on from the first number) and backslash escapes (`\*`, `` \` ``, `\[`, `\]`, `\\`). One parser (`NoteMarkup` in `kuml-core-model`) and one layout and drawing path (`NoteLayout`, `renderNote`) serve all notations. The model does not change: the markup is part of the note text, so the DSL, the printers, JSON and BPMN XML carry it as before.
- Only `http://` and `https://` links are made (printable ASCII, no space, up to 2048 characters). Everything else, for example `javascript:`, `data:`, `vbscript:`, `mailto:` or a relative path, is shown as the literal text `[text](url)`. The SVG renderer checks the address again before it writes `<a href>`; the address is escaped as an attribute value.
- SVG: bold, italic and code are plain presentation attributes (`font-weight`, `font-style`, `font-family="monospace"`), a link is `<a href><tspan text-decoration="underline">`. No new CSS class, no colour, no `xlink`. A formatted line is one `<tspan>` with inline runs, written without pretty-print whitespace.
- Layout: bold and code runs are sized 10 percent wider, lists hang (bullet indent 14 px, numbered items sized for the longest number of the run), wrapping works on characters so a long word or link breaks by width. `NoteText` gets an optional `styledLines` (`null` for a note without markup).
- Limits: markup is read only in the first 2000 characters, at most 256 formatted spans per note, at most three nested levels (bold italic counts as two), and nothing throws; beyond a limit the rest stays plain text. The parser is O(depth x L^2) for L <= 2000.
- Tests: `NoteMarkupTest` (plain text that must stay plain, styles, links, rejected schemes, lists, escapes, limits, adversarial input), `NoteLayoutFormatTest`, `NoteSvgFormatTest` (including a PNG render of a link through Batik), `NoteFormatSvgInvariantTest` (four new fixtures `*-format` for UML, SysML 2, C4 and BPMN in two themes: every text run inside its note, no overlap, injection, determinism), and round trips of text with markup characters through the UML, interpreter, SysML 2 and ERM printers, BPMN XML and JSON.
- Handbook: new section "Formatted note text" in the UML DSL reference, linked from the SysML 2, C4, BPMN, ERM and Service Blueprint note pages. Also corrected the stale sentence there that C4 notes draw nothing.

**Behaviour changes (visible in existing diagrams)**

- A note whose text contains markup is now drawn formatted. Text without markup, including text with look-alike characters such as `2*3*4`, `0..*`, `snake_case`, `List<T>`, `C:\Users` or `<b>soon</b> &`, is unchanged: the plain-text code path is untouched and the note-kinds fixtures keep their `<b>soon</b> &` text.
- Checked: the vault example and `kuml-io-svg` sample SVGs (614 files, all themes) rendered on the commit before this wave and after it are byte-identical; the only new files are the eight SVGs of the four new `*-format` fixtures.

**Not done in this wave (open)**

- Code background, link colour, nested lists and `_` for italics.
- LaTeX/TikZ output (done in Nacharbeit 11 for UML, SysML 2 and C4 and in Nacharbeit 14 for BPMN and Blueprint), PDF, the desktop preview and the desktop UI.
- Vault examples from number 66 on, the kuml.dev playground sync, KerML.
- The C4 and Service Blueprint DSL printers did not write notes; this is closed in Nacharbeit 6 (see above). BPMN has no DSL printer and is checked through XML export and import.
- In a PNG a link is only underlined; the URL is lost. In an SVG it is clickable only when the SVG is embedded inline (an `<img>` element disables links, and a sanitiser may remove `<a>`); this was not checked for Obsidian, Antora or kuml.dev.
- The desktop MCP server (`kuml-desktop`) was not reachable in this session (ECONNREFUSED), so the desktop preview was not looked at.

### Notes N2: placement without overlap, kinds in C4, Service Blueprint and BPMN XML

**Additions**

- C4 `note(text, vararg anchors, id, kind = NoteKind.X)` (on the model and in all six diagram builders) and Service Blueprint `note(text, vararg stepIds, id, kind = NoteKind.X)`: the same symbols, accent stripes and tones as in the other notations. The tone rules of a Blueprint SVG are written only for the tones in use.
- BPMN XML: a text annotation with a kind other than `NOTE` is exported with `kuml:kind="WARNING"` (namespace `https://kuml.dev/schema/bpmn/1`, declared only when a kind is used) and imported again. A missing, empty or unknown value gives a plain note. An export without kinds is unchanged.
- Tests: `NotePlacementInvariantTest` (15 notes on one SysML 2 element, a C4 context diagram and a Service Blueprint: no two notes within 8 px, no note on a part, no anchor line through another note, deterministic output), `NoteKindMoreDiagramsTest`, three synthetic placer tests (20 notes with a tiny work budget, order stability, bit-identical results) and three BPMN XML tests.

**Behaviour changes (visible in existing diagrams)**

- Note placement never chooses a position on top of another note or on a part box any more. Before, a position without a usable anchor line (penalty 200 000) lost against an overlapping one (penalty 50 000), so crowded anchors produced stacked notes and lines through text. When no free position near the anchor has a clean anchor line, the note goes into a row beside the content (right and left alternating, nearest to the anchor first); the fallback runs on its own work budget, so it also works when the main budget is spent. In the extreme case (15 notes on one element) the anchor lines of the outer rows are straight diagonals and long, but none runs through a note.
- Checked: all vault example SVGs (all themes) rendered on the commit before this wave and after it are byte-identical, except the note-kinds fixture `sysml2-bdd` (15 notes on one element), which overlapped before. An attempt with two additional candidate rings (5 and 7 gaps) changed vault examples 54 and 57 and the state machine fixture `sysml2-stm-d2b` without need, so it was dropped.
- Corrected: the known limitation "C4 `note(text)` is a no-op" below was out of date since PAL wave 2A; C4 notes are placed, drawn and now carry a kind.
- Service Blueprint: notes were already stacked in a column right of the lanes (no overlap by construction, no line through a lane boundary); that placement is unchanged, only the size now includes the symbol column.

**Not done in this wave (open)**

- KerML: it has no diagram type, model builder or renderer (only metamodel base classes), so there is no note to give a kind. It needs a KerML diagram first.
- LaTeX/TikZ output: UML, SysML 2 and C4 draw notes (Nacharbeit 11), BPMN and Service Blueprint too (Nacharbeit 14, with the limits listed there).
- Blueprint placement next to the step instead of in the column; a warning when very many notes share one anchor; the text format (N3); playground sync; the desktop MCP server (`kuml-desktop`) was not reachable in this session (ECONNREFUSED).
- The C4 DSL printer and the Service Blueprint printer did not write notes (before and after this wave); this is closed in Nacharbeit 6 (see above).

### Notes N1: note kinds with symbols

**Additions**

- `NoteKind` (15 values: `NOTE`, `INFO`, `HINT`, `WARNING`, `ERROR`, `IMPORTANT`, `SUCCESS`, `QUESTION`, `TODO`, `DECISION`, `ASSUMPTION`, `RISK`, `EXAMPLE`, `REFERENCE`, `DEPRECATED`) and a `kind = NoteKind.X` argument on the note verbs of UML (`comment`), SysML 2 (`comment`/`note`), ERM (`note`) and BPMN (`textAnnotation`/`note`). Example: `comment(text = "Totals are not rounded.", order, kind = NoteKind.WARNING)`. `NoteKind` is a script default import.
- SVG/PNG: every kind except `NOTE` has its own symbol (hand-drawn polygons on a 24 grid, `fill-rule="evenodd"`, `role="img"` with a fixed `aria-label`), a coloured accent stripe (BPMN: coloured bracket) and a theme-aware colour tone (light and dark palette, contrast fallback to the theme text colour below 3:1). The text column starts after the symbol, sizing and drawn wrap use the same width.
- The DSL printers (UML, interpreter dialect, SysML 2, ERM) write `kind = NoteKind.X` only for non-plain notes; the interpreter understands it.

**Behaviour changes**

- Notes without a kind are unchanged: JSON gets no `kind` field for `NOTE` (old JSON stays readable), SVG output and the style block are byte-identical (checked against all vault example SVGs rendered on the commit before this wave).
- `kuml-metamodel-uml` now exposes `kuml-core-model` as `api` (was `implementation`), because `NoteKind` appears in its public signatures.
- `NoteLayout.displayText/sizeOf/isTruncated`, `NotePlacementInput` and `NoteMeasure` gained a `kind` parameter (defaulted, source compatible); internal `renderNote` has a new `kind` parameter. `NoteKind` was added to the script default imports (`KumlScript`, style worker).

**Not done in this wave (open)**

- Kinds for KerML, Service Blueprint and C4 notes; LaTeX and PDF output; desktop preview; text format; BPMN XML round trip (`kuml:kind`); vault examples 66 and later; playground sync.
- The tone colours are not yet overridable per theme. There is no built-in dark theme, so dark colours are tested with a test-only theme.
- The desktop MCP server (`kuml-desktop`) was not reachable in this session.

### SysML 2 analysis cases, calculations, perform and exhibit (wave 2I-b)

**Behaviour changes (visible in existing diagrams)**

- None for models that do not use the new constructs: a BDD box without `perform`, `exhibit`, calc or analysis content is drawn exactly as before (checked: all SVGs of the vault examples are byte-identical to a run on the commit before this wave). The model JSON gains optional fields on `PartDefinition` (`performs`, `exhibits`); old JSON stays readable.
- New checker errors (`SYSML2_*`, see below) only concern the new constructs; existing models are not affected.

**Additions**

- `calcDef(name) { input / output / inout(name, type); expression(text); returns(name, type) }` (`CalculationDefinition`): a `<<calc def>>` box with the compartments `parameters`, `expression` (monospaced, wrapped at 34 characters) and `return`.
- `analysisDef(name) { subject(part); objective(text); calc(name, calcDef); returns(name, type) }` (`AnalysisCaseDefinition`): an `<<analysis def>>` box with `objective` and `return`; each calc is a composition edge labelled with the calc name, the subject a dashed `<<subject>>` edge. A calc or subject whose target is not in the diagram stays as a `calcs` / `subject` line.
- `perform(name, action)` and `exhibit(name, state)` in `partDef { }`: the compartments `perform actions` and `exhibit states` (lines in declaration order). Each also has an id overload for forward references.
- Checker `Sysml2AnalysisChecker` (reached by `kuml validate` for BDDs): `SYSML2_CALC_REF_UNKNOWN`, `SYSML2_ANALYSIS_SUBJECT_UNKNOWN`, `SYSML2_PERFORM_TARGET_NOT_ACTION`, `SYSML2_EXHIBIT_TARGET_NOT_STATE`, `SYSML2_DUPLICATE_USAGE_NAME` (the last one is an addition to the design), `SYSML2_ANALYSIS_LIMIT`. All are errors.
- Limits: 64 parameters, calcs, performs or exhibits per definition, 512 characters per name, type or expression (the DSL refuses more).
- The DSL printer round-trips the new constructs (id forms). Handbook: chapter "Analysis cases, calculations, perform and exhibit (wave 2I-b)"; ADR-0016 addendum.

**Behaviour you may not expect**

- A compartment shows at most 20 lines; longer lists and texts end with an ellipsis in the drawing (the model keeps everything). This is the same cap as the existing `actions` compartment.
- The `calcs` and `subject` lines appear only for what is not drawn as an edge, so the same fact is never shown twice.
- Type names of calc parameters are free text and are not checked. A reference to an unknown id is drawn with the raw id and reported by the checker.
- Boxes with extra compartments have a little free space at the bottom (the layout bridge reckons 14 px per line, the renderer draws 13 px), as for the existing `actions` compartment.

**Open**

- No separate analysis view; analysis and calc usages are not model elements of their own (fields of the definition); no calc in PAR or IBD; views (`expose` / `filter`) are still not evaluated.
- No edge for `exhibit` and `perform`.
- The LaTeX renderer draws the new definitions as a plain labelled rectangle, without compartments.
- Playground sources, vault example texts, README and kuml.dev were not extended; the Wasm playground was not run in a browser.
- The desktop MCP (`kuml-desktop`) was not reachable while this wave was built (ECONNREFUSED); the desktop UI was not checked, only Gradle and rendered PNGs.

### SysML 2 package diagram (wave 2I-a)

**Behaviour changes (visible in existing diagrams)**

- None. BDD, IBD, UC, REQ, STM, ACT, SEQ and PAR diagrams render exactly as before (checked: all 304 SVGs of the vault examples are byte-identical to a run on the previous `master` on the same machine).
- The model JSON gains four optional fields (`packages`, `imports`, `viewpoints`, `views`) and the diagram list gains one kind (`Sysml2PackageDiagram`). Old `.kuml.json` files stay readable; the fields are written with their (empty) defaults only where a serialiser uses `encodeDefaults`.

**Additions**

- `packageDiagram("Name") { include(...) }` (`Sysml2PackageDiagram`): packages as nested unfilled frames with a name tab (three levels; deeper packages are flat cards inside the level-3 frame, tab `C::D`, members listed, at most 8 and then `+N more`), `import` arrows (dashed `6 4`, open head, labels `«import»`, `«import» *`, `«import» **`, `public «import»`), view and viewpoint cards, a dashed `«satisfy»` arrow from a view to each of its viewpoints.
- DSL: `pkg(name, id) { ... }`, `imports(target, public)` (`P::*`, `P::**`, `P::Member`), `viewpoint(name) { stakeholder(..); concern(..) }`, `view(name) { satisfies(..); expose(..); filter(..) }`; id forms `packageById`, `importById`, `satisfiesById`, `includeById` (the DSL printer writes them, so packages round-trip). Definition ids are unchanged; a definition's qualified name is derived from its package. Package ids are `pkg:<qualifiedName>`, views `view:<name>`, viewpoints `viewpoint:<name>`.
- Checker `Sysml2PackageChecker` with the codes `KUML-PKG-E001` (package cycle or unknown parent), `E002` (view satisfies an unknown viewpoint), `E003` (limit exceeded), `W001` (import target unknown), `W002` (package lists an unknown member), `W003` (diagram lists an unknown id), `W004` (import of the own package, an ancestor or a descendant), `W005` (package deeper than three levels in the diagram). `kuml validate` and the desktop findings report them.
- Limits: 128 packages, 8 levels of nesting, 256 imports, 128 views and 128 viewpoints, 32 entries per view or viewpoint.
- `layout { }` works on package diagrams like on the other layered diagrams (`SpecDiagramKind.SYSML2_PKG`); notes can be anchored to definition cards.
- Handbook: chapter "Package diagrams (wave 2I-a)" in the SysML 2 reference; ADR-0016 accepted (partial).

**Behaviour you may not expect**

- An import of the own package, of an ancestor or of a descendant is drawn as a text line in the frame, not as an arrow (an arrow between a frame and its own ancestor or descendant cannot be routed).
- An import whose target is a member of a collapsed package points at the collapsed card.
- `public` is the only visibility mark; a plain import is private and carries no extra label.
- A tab slides along the top of its frame until no arrow crosses it.
- Unknown viewpoint names, unknown import targets and unknown diagram ids are findings of the checker, not build errors (forward references stay possible); id collisions between packages, definitions, views and viewpoints, and a definition in two packages, are build errors.

**Open**

- Views are not evaluated: `expose` and `filter` are plain text (ADR-0016, option 3; wave 2I-b).
- Stakeholders and concerns are text, not model elements.
- No LaTeX rendering of package diagrams: `--format latex` fails with a one-line script error ("Package diagrams are not supported by the LaTeX renderer yet (wave 2I-a)").
- No package frames in BDD and IBD.
- Knowledge-workspace export (`kuml convert`) has no standard OKF type for package diagrams; it derives a custom type from the Kotlin type name.
- Playground sources, vault example texts and handbook SVGs were not extended; the Wasm playground only compiles the new branch, it was not run in a browser.
- The desktop MCP (`kuml-desktop`) was not reachable while this wave was built (ECONNREFUSED); the check ran through Gradle and rendered PNGs.

### Service Blueprint (wave 2G-c)

**Behaviour changes (visible in existing diagrams)**

- **Actor name on the card:** a step with an actor now shows the actor's name next to its role icon in a footer row of the card (icon 16 px, name 10 px, truncated with an ellipsis, full name in the tooltip). Before, only the role icon was drawn and two actors of the same role (for example two systems) could not be told apart.
- **Card footer:** the actor sits left, the touchpoints right. A touchpoint is a numbered badge of its own symbol shape (16 px, 20 px step, the number is the legend number); when they do not fit beside the actor name (at least 60 px), the surplus collapses into one `+n` chip. The channel glyph moved out of the 16 px badge (it was unreadable there) into the touchpoint legend below the diagram, which now shows symbol, glyph and name per entry; the tooltip of a badge names the touchpoint and its channel.
- **Cards grow with their content:** the card height is computed per card (title lines, marker row, footer; at least 80 px). Cards of one layer line up to the band's height; a card without actor and touchpoints and with a short title keeps the classic 184 x 80 px in a 112 px band. Cards with a footer are taller than before, and Journey diagrams whose customer steps carry an actor become taller, too.
- **Pain reserve per card:** the extra row for the pain/opportunity marker is reserved per card, not for the whole diagram. The opportunity dot moved from the bottom-right corner to the marker row (right end), so it no longer collides with the badges; an opportunity without a pain point now also gets the row.
- **Band height per layer:** every layer band has its own height (the tallest cell stack of that layer, at least 112 px) instead of one height for the whole diagram. Layers with short content get shorter.
- **Several cards per cell are stacked** (declaration order, 14 px apart) instead of drawn on top of each other. The band grows with the stack. A cell with more than 12 cards is reported (see below).
- **Title text uses the full card width** (168 px, 8 px inner padding): no space is reserved for an icon any more, so titles wrap slightly differently (25 characters per line). A word longer than a line is cut with a hyphen on cards and swimlane headers (it used to run out of the card); card titles are limited to 300 characters and 12 lines, headers to 60 characters and 6 lines (an ellipsis marks the cut). The full text stays in the model.
- **Connections end at the card centre** of the source and target step instead of the cell centre (it only matters for stacked cells, but the endpoints of all connections can move for taller cards).
- **Swimlane headers wrap** inside the 132 px label column instead of running into the lane.
- **Note anchors** enter the card they belong to; in a stack they use the gap between two cards (the gap is 14 px so two tracks fit). Tracks keep out of every card area now. Separator-line caption width for the notes router follows the caption text.

**Additions**

- `blueprintDiagram(name, ..., labels = BlueprintLabels.GERMAN)` and the same parameter on `journeyDiagram`: swimlane headers, the three line captions and the pain/opportunity tooltip prefixes come from `BlueprintLabels`. The default is `BlueprintLabels.ENGLISH`, so existing scripts render the same texts as before. Nothing reads the JVM locale; the SVG and the LaTeX renderer use the same texts. `BlueprintLabels(...)` can be built field by field for other languages. `BlueprintDiagram.labels` is new (serialised with a default: old JSON stays readable).
- `BlueprintGridConstants`: `cardHeight`, `layerHeights`, `stackedCards`, `footerBadgeLayout`, `wrapWords`, `cardTitleLines`, `laneLabelLines`, `captionWidth` and the card metrics; the one source for the SVG renderer and the layout bridge. `contentAwareRowHeight` is gone (replaced by `layerHeights`).
- Constraint check: a cell with more than 12 cards is a warning.
- Handbook page `blueprint.adoc`; vault tests for the invariants (stacked cards do not overlap, footer rows stay inside the card, German labels fit the column, connections and note anchors end at their own card).

**Compatibility**

- No JSON schema break: `BlueprintDiagram.labels` has a default.
- `BlueprintLayoutBridge` keeps its `Cell` model; the heights are now per layer.
- The desktop MCP (`kuml-desktop`) was not reachable while this wave was built (ECONNREFUSED); the check ran through Gradle and rendered PNGs.

**Open**

- The LaTeX renderer takes the new labels, but still writes the actor as a `[ROLE]` suffix and has no card footer; it is not touched otherwise.
- An anchor line to a card in the middle of a stack of three or more uses a track in the gap between two cards; if another column has a card at that height, the track falls back to the channel below the grid and crosses the cards under it.
- Playground sources, vault example texts and handbook SVGs were not regenerated; the vault examples from 66 on were not part of this wave.
- Card text is laid out with an average character width (6.5 px at 12 px, 5.4 px at 9 px); a font with very wide glyphs can still reach the card edge.

### C4 diagrams (wave 2G-b)

**Behaviour changes (visible in existing diagrams)**

- **External elements are grey (P-C4-01b):** a software system or person with `external = true` is drawn with the classes `kuml-system-external` / `kuml-person-external` (neutral grey fill, white text; dark themes derive the fill from `muted`). The internal system keeps its look. `kuml-system` itself is unchanged because groups and packages use it too.
- **Type tags (P-C4-01c):** one function `c4TypeTag` (`kuml-metamodel-c4`) now feeds the SVG renderer, the size provider and Kuiver. External elements carry the prefix `External `: `[External Software System]`, `[External Person]` (an external person gets a tag line in its label box; internal persons still have none). A container or component without technology shows `[Container]` instead of `[Container:]`; with technology the text is `[Container: Tech]`; the deployment node text is `[Deployment Node: Tech]` (a blank after the colon).
- **Relationship labels (P-C4-01a):** planned with the central `LabelPlacer` instead of the old +-18 px stagger. A label is wrapped at 36 characters on word boundaries, never shortened (an input above 4096 characters is cut with an ellipsis as a DoS guard), drawn on a translucent background (canvas colour, opacity 0.9). Edges between the same two elements that are closer than 24 px are pushed 24 px apart, the label of an opposite pair stays out of the corridor between the two lines. A label may sit up to 24 px from its line. The canvas grows (and shifts) so that every label lies inside it. The Dynamic diagram keeps its own label drawing.
- Edge elements of C4 relationships carry `data-edge-id`; label groups carry `data-label-id` / `data-label-rect`.

**Additions**

- `c4TypeTag(element)` and `c4IsExternal(element)`.
- Theme fields `c4SystemExternalFill`, `c4SystemExternalBorder`, `c4PersonExternalFill`, `c4PersonExternalBorder` in `KumlColors` (nullable, default `null`: existing themes compile and render unchanged apart from the grey default).

**Verified, unchanged**

- `layout { }` in `containerDiagram` exists since wave 2B (`ContainerDiagramBuilder.layout`); a test now pins `direction = Right` in the pipeline.
- **Hint for `relationship()` inside a `softwareSystem` block (fix):** the hint code existed but never fired, because the enclosing-call lookup named the outer call instead of `relationship`; the function name is now read from the compiler message. The text reads "Declare relationships at model level, or call `this@c4Model.relationship(...)` inside the softwareSystem block." The `@DslMarker` guard is untouched.
- The layout engine already spreads the docking points of ten edges to one external system in the tested fixture (at least 16 px apart, no detours); no new router was needed there.

**Compatibility**

- No metamodel kind, JSON schema or OKF vocabulary changed; no migration.
- The desktop MCP (`kuml-desktop`) was not reachable while this wave was built (ECONNREFUSED).

**Open**

- No `Document` / `Organization` kinds; they can only be typed through `technology` or a tag override.
- The focus system is not blue (`c4.system = #1168BD`): only external elements changed colour. Blue would change every C4 example; the tokens for it are not added yet.
- Wide labels in very narrow corridors between two layout layers can still touch a neighbouring line (the corridor is set by the layout engine); the central placer only searches up to 24 px from the line.
- Opposite edges are pushed apart only for straight or orthogonal routes whose ends slide along a node border; other shapes keep the engine's route.
- Playground sources and handbook SVGs were not regenerated.

### UML class and deployment diagrams (wave 2G-a)

**Behaviour changes (visible in existing diagrams)**

- **Auto wrap and grid (P-UML-01b):** a class diagram layer with more than 6 nodes wraps into `ceil(sqrt(n))` columns when nothing steers the width. A wide generalisation fan (more specialisations than one row holds, at least 4) is drawn as a column-aligned grid with one orthogonal, individually routed edge per specialisation (gutters of at least 32 px between the columns, no edge touches a box); see handbook `layout.adoc`. The pass only recognises edges with the default id (`gen::...`), skips horizontal flows and falls back to the engine layout when a specialisation has an edge other than a comment link.
- **Band of edgeless classifiers (P-UML-01b):** classes, interfaces and enumerations without any edge (a comment link counts) move to a band 40 px below the diagram (new `NodeHints.bandable`, set by the UML bridge; callers other than the UML bridge are unaffected). This changes every existing class diagram that has isolated classifiers, for example the enumeration of vault example 01.
- **Keyword size (P-UML-01e):** `«enumeration»` and `«interface»` are 12 px, italic, in the text colour (class `kuml-keyword`); edge and feature stereotypes keep `kuml-stereotype`.
- **`communicationPath` (P-UML-02):** a plain solid line without arrowhead and without a `«communicationPath»` label; the label is drawn only when `name` is given. **API change:** `communicationPath(...)` returns the new `UmlCommunicationPath` instead of a `UmlDependency`.
- **OKF save gate (P-UML-02):** `OKF-W-002` (unknown `type:`) no longer blocks a save in the desktop editor or the desktop MCP write tools; only `OKF-E-001` does. The OKF vocabulary gains `UmlDeploymentDiagram`, `UmlObjectDiagram`, `UmlPackageDiagram`, `UmlProfileDiagram`, `UmlCompositeStructureDiagram`, `UmlCommunicationDiagram`, `UmlTimingDiagram` and `UmlInteractionOverviewDiagram` (enum and `kuml-okf-vocabulary.json` together).

**Additions**

- **Default value and static (P-UML-01a):** an attribute with a `defaultValue` shows ` = value` verbatim after its type (`UmlProperty.displayLine()` in `kuml-metamodel-uml` is the single source for the SVG renderer, the kuiver renderer, the box-width estimate and the LaTeX renderer, so measured and drawn text cannot drift apart). Static attributes and operations are underlined (`kuml-static-underline`, a `text-decoration` tspan; kuiver: `TextDecoration.Underline`). The LaTeX renderer shows the default value but does not underline.
- **`secondAnchor` (P-UML-01c):** `comment(text, firstAnchor, secondAnchor, ...)` (UML class-like scopes, sequence and state machine scopes); the positional form and three or more anchors resolve as before. The script interpreter accepts `secondAnchor` too; the interpreter printer still prints one anchor plus a TODO (unchanged contract).
- **`attributeTypeEdges` (P-UML-01d):** opt-in dashed dependencies from attribute types, see handbook `uml-dsl.adoc`. The label sits at the centre of the edge, not at the target end.

**Verified, unchanged**

- Visibility defaults: attributes are private (`-`), operations public (`+`). This is the metamodel value; a test pins it. A nullable `Visibility?` ("no visibility shown") is not introduced, see Open.

**Compatibility**

- New JSON with a `UmlCommunicationPath` cannot be read by an older kUML (for example an older kUML Portal or an installed plugin). Old JSON with the dependency is read unchanged and drawn as before.
- The "Unresolved reference 'layout'" problem of the vault prompt does not occur on this baseline: `ClassDiagramBuilder` has implemented `DiagramLayoutScope` since wave 2B.
- The desktop MCP was not reachable while this wave was built; the save gate is covered by `OkfSaveGateTest`, `OkfDocumentWriterTest`, `WorkspaceStateEditingTest`, `WorkspaceStateMcpWritesTest` and `DesktopMcpWorkspaceToolsTest`, not by a live MCP call.

**Open**

- `Visibility?` on attributes (hide the symbol when nothing is declared).
- A common collector line (one shared trunk) for the generalisation fan; each edge is individual here.
- The attribute-type edge label at the target end (placed by the central label placer; now centred on the edge).
- Printing `communicationPath` back from the model printers (they print neither deployment diagrams nor this type).
- Comment links of an anchored specialisation inside a grid are drawn as straight lines and may cross neighbouring boxes.
- The playground sources and the handbook SVGs were not regenerated.

### Activity and sequence diagrams (wave 2F)

**Activity diagrams (P-ACT-01 to 03)**

- **Swimlanes are columns (P-ACT-01):** the lanes are no longer compound groups for the layout engine. `normalizeActLayout` (new, called by the SVG renderer before notes and label overhang; not part of `LayoutSpecRunner`) derives the layers from the flow graph itself (depth-first back-edge detection from the sources in declaration order, longest path, pure sources sit directly above their earliest successor), orders the nodes of a lane and layer by the engine's x, sizes every lane to its widest row and draws all lanes as bands of equal top and bottom edge. Rows are as high as their tallest node plus 40 px, nodes are centred in their row, so `sameLayer` members (moved to the deepest layer of their group) share their centre line. A back edge leaves at the right of its source, runs up in a 16 px corridor at the right of the source lane and returns to the target; foreign lanes are crossed horizontally at the height of the target row only. Nodes without a lane stand in a header-less column on the left. Without any lane the engine result stays untouched (examples 49 and others without lanes are unchanged).
- **Deviation from the design note:** the lane width is not "widest node + 2 x 24" but the widest *row* (sum of the node widths of one lane and layer plus 24 px gaps) plus 2 x 24, at least 160 px, plus 16 px for the back-edge corridor only if a back edge leaves the lane. The note's formula is too narrow when several nodes of one lane share a layer (the fork branches in example 48). Pin labels get 56 px of room at their side.
- **Lane header:** a 28 px band (6 % tint, no band fill, 1 px outline in the border colour, neighbouring lanes share the line), name 13 px semi-bold and upright, centred, wrapped to the lane width (the band grows by 16 px per extra line, never shortened). CSS classes `kuml-lane`, `kuml-lane-header-band`, `kuml-lane-header`.
- **Regions (P-ACT-02):** `ActRegionFrames.compute` (bridge, public) is the single source of the frame geometry for the layout pass and for the renderer: padding 12 px (was 16), dash `4 3` (was `6 4`), corner radius 8 (was 10), a nested frame lies at least 8 px inside its parent. A node that is not a member of a region (nor of a nested one) is pushed horizontally out of the frame (at most 8 rounds, deterministic, then re-placed); if a frame still overlaps a non-member the new warning **`KUML-LAYOUT-W006`** (`LayoutCodes.REGION_OVERLAP`) names the nodes. The vertical displacement of the design note is not implemented, see "Not done".
- **Interruption (P-ACT-02):** the zigzag polyline is gone. An `interrupts = true` flow and an exception handler are drawn as an orthogonal line with a lightning-bolt glyph (12 x 16 px, class `kuml-interrupt-glyph`) at the first crossing of the frame of the source's region (middle of the longest segment when the source is in no region); the glyph is an obstacle for label planning (`planActLabels(glyphRects)`). An interrupting flow now shows its name (and `[guard]`).
- **Merge fan and object-flow type (P-ACT-03):** several arrivals at one node are spread along its top side (at least 8 px apart on a diamond, which grows to `max(28, n * 10 + 8)` px from five arrivals on, capped at 16 arrivals); the end points are projected per end onto the diamond by the existing clipper. An object flow shows `«Type»` in secondary text, upright (was `[Type]`; class `kuml-object-type`).
- **Names are wrapped, never shortened:** signal, accept-event and time-event names (and the second signal line) are wrapped at word boundaries (`ActTextWrap`, shared by the size provider and the renderer, at most 4 lines, otherwise the node grows wider; hard split for words wider than a line); no ellipsis. Umlauts are written unchanged.
- **Pin-to-pin flows (A4):** a pin edge that would cross a foreign node is re-routed around it (`ActObstacleRouting`, a public facade over the obstacle router of the IBD; the IBD router itself is unchanged). `ActCorridorSeparation` moves a collinear interior segment of a later edge sideways until it keeps 12 px (at most 4 passes).
- **Example 48:** status of the defects found before the change. Nested regions Payment / Retry: *fixed* (indent 12 px, no foreign node in the frame, checked by `Sysml2ActWave2FInvariantTest`). Pin-to-pin flow `order`: *fixed* (obstacle-aware route; still long because the lanes are far apart). `timedOut` interruption: *fixed* (glyph and name, the event sits directly above its successor, the line does not run backwards). Signal names: *fixed* (wrapped). Customer / Shop bands: *fixed* (equal bands). *Open:* in 48 the `in stock?` decision is pushed beside the Payment frame (the frame reaches up to the hourglass), the exception edge and the `no` branch still cross the frame, and some lines of different edges meet in the end nodes. The 2C-b pin label entries ("pin labels shortened", "notes borders", "ACT pin routing stays on `Sysml2PinRouting`") still hold: pin labels are planned as before, notes are placed after `normalizeActLayout`, pin routing stays in `Sysml2PinRouting` (only extended by the obstacle list).

**Sequence diagrams (P-SEQ-01)**

- **Fragments (S1):** a combined fragment is as wide as the lifelines it covers (messages, `ref`, time observations, duration constraints in its row range and nested fragments; `coveredLifelines`, empty means all), margin 24 px beside the outermost covered lifeline box (+10 px per nesting level). Its bottom edge lies below its last content, including a self loop and a `ref` frame. Between two consecutive fragments at least 12 px are kept (`SeqRowOffsets` opens the gap), a self loop in the last row opens the room for it.
- **`ref` / self loop / `par` (S2):** the `ref` frame is as high as its text plus 12 px (28 px, was 48 px, rows after it are no longer pushed down) and its tag as high as the frame. A self message is a 32 x 20 px loop (was 24 x 16) with its label right of it. An operand without a guard writes no text, not even `[]`; the divider stays.
- **Time (S3):** `timeObservation(..., label = ...)` (`TimeObservationUsage.label`, nullable, absent in old JSON, printed only when set); the fixed " = now" is gone: the text is the name, or `name = label`. The label stands left of the tick (right for the leftmost lifeline and when a message in the row runs to the left). A duration constraint stands 12 px *left* of the outermost activation bar with its text left of it (was 14 px right).
- **Found / lost (S4):** `foundMessage(label, target, seqNo, source = lifeline)` draws an arrow from the sender lifeline with a filled dot (r = 4) at its start; the checker (411) no longer demands equal lifelines for a found message (still for a lost message). Without `source` the arrow comes from outside; found and lost lines are at least 120 px (was 80) and long enough for the label (plus 24 px), the label stands above the line.
- **Margins (S5):** the engine centred the lifelines vertically, leaving 130 to 230 px of blank space above and below. The lifelines now start 8 px from the top (plus the 16 px canvas padding = 24 px) and the canvas ends 24 px below the lowest lifeline end. The extra left room for frames and guards is added in x only (the content moves right, the canvas widens), so it no longer inflates the top and bottom margin.

**Compatibility and API (additive)**

- `TimeObservationUsage.label`, `foundMessage(source)`, `timeObservation(label)`, `LayoutCodes.REGION_OVERLAP`, `ActRegionFrames`, `ActRegionFrame`, `ActTextWrap`, `ActObstacleRouting`, `normalizeActLayout`, `Sysml2LayoutBridge.SEQ_FRAGMENT_END_GAP`, `planActLabels(glyphRects)`. The metamodel JSON gets one new nullable field; this repository has no decoder that rejects unknown keys for the metamodel, but whether kUML Portal reads it with `ignoreUnknownKeys` was not checked here: an older Portal build might refuse a document that carries `label` (the field is only written when set).
- **Behaviour changes (defaults, every ACT and SEQ image changes):** lanes are columns and the layout follows the flow; lane header semi-bold, upright, wrapped; lane outline solid 1 px instead of dashed with a filled band; interruption glyph instead of the zigzag; region padding 12 / dash `4 3` / radius 8; `«Type»` instead of `[Type]`; diamonds grow from five arrivals; event names are wrapped instead of shortened; no " = now"; fragments as wide as the covered lifelines; found / lost 120 px with the label above; `par` without `[]`; ref frame 28 px; self loop 32 x 20; duration constraint left of the axis; 24 px top and bottom margin; new code `KUML-LAYOUT-W006`. LaTeX output also writes `«Type»`.
- Playground and website SVGs look different after the next `build:with-render`; the sync of the playground examples is not part of this wave.
- Existing tests whose expectation encoded exactly one of the changes above were adjusted (region padding 16 to 12, dash and radius, `[Order]` to `«Order»`, lane bands touching instead of 16 px apart, ref 48 to 28 px, duration constraint side, found / lost length, checker 411, "= now", lifeline height with the fragment reserve, SEQ margins, the time-event width cap that is now a wrap); no invariant was weakened and no tolerance enlarged.
- New tests: `Sysml2ActWave2FInvariantTest`, `Sysml2SeqWave2FInvariantTest` (fixtures `sysml2-f2`: `act-lanes-16`, `act-all-2f`, `seq-fragments-time`), `Sysml2Wave2FActBridgeTest` (text wrap, region frames, lane pass, corridor separation), `Sysml2Wave2FSeqModelTest` (DSL, printer, JSON without `label`, checker, `acceptEvent(region)`).
- Desktop MCP server (`kuml-desktop`) was not reachable (ECONNREFUSED); desktop rendering is not verified interactively.
- **Not done in wave 2F:** (1) the diagram direction `Right` / `Left` / `Up` with swimlanes keeps the old compound lanes and none of the wave 2F ACT behaviour (no lane columns, no re-routing); (2) laneless activity diagrams keep the engine layout, so a region frame can still contain a foreign node there and no merge fan is drawn; (3) the vertical displacement of foreign nodes out of a region frame (only horizontal pushes exist; an unresolved overlap gives W006); (4) `ActMergeFan` and the corridor separation of the design note are folded into `ActOrthogonalRouter` / `ActCorridorSeparation` (fan only for edges the new router draws; the separation covers any collinear overlap, not only exception handler against interruption); (5) `Sysml2DiagramLabelPlan.planSeqLabels` with its own cost model and W005 for time labels: the time label is placed by a simple rule (left unless blocked), not by the label placer; (6) the 1300 px height bound for the 16-node lane fixture is not reachable with 16 rows of 80 px boxes plus the 40 px gap, the test checks the row formula instead; (7) the Vault mirror of example 48 and the Playground sources were deliberately not changed; (8) images were checked on the PNGs of examples 48, 07, 50 and the three new fixtures; examples 49, 55, 06 and 57 were rendered and only checked by the render and invariant tests, not looked at one by one after the final change.

### Use-case and block definition diagrams (wave 2E-b)

- **Use-case members (P-UC-01):** a use case declared only inside `subject { include(...) }` is now a member of the diagram (`UcDiagram.elementIds` is the explicit list followed by the subject members, distinct, in declaration order; the bridge and the SVG renderer also accept old models that lack them). Before, it vanished with every line that touched it, without a message. New warning **219** (a line points at an element that is not shown).
- **`extend` condition and extension point (P-UC-02):** `extend(source, target, condition, extensionPoint)` (`UcExtend.condition` / `extensionPoint`, nullable, absent in old JSON). The line shows `<<extend>>` plus `[condition]` (cut at 84 characters, wrapped by the label placer); the extension point is drawn inside the extended ellipse (divider, `extension points`, one line per point, at most six of 40 characters); the ellipse grows (`Sysml2LayoutBridge.ucExtensionPoints`, `UC_EXTENSION_*`). Hint **220** for over-long text.
- **UC grid layout:** a use-case diagram with a subject frame is laid out by `UcFrameGrid` instead of the layered engine. `wrapColumns` gives the column count; without it the smallest count with at most 1.6:1 (frame plus actor columns). Actors stand beside the frame: new `layout { actorSide = ActorSide.Auto | Left | Right | Both }` (`LayoutSpec.actorSide`, `LayoutOption.ACTOR_SIDE`, effective for use-case diagrams only, check **439**); `Auto` = up to two actors left, more split. Within a side actors are ordered by the mean height of the use cases they touch (this deviates from pure declaration order to avoid crossings). Lines are routed orthogonally around the final nodes. UC edge labels are planned by the shared label placer (labels, notes, labels), like the BDD.
- **BDD labels (P-BDD-01):** the role name of a composition / reference is the label in the middle of the line (planned by the label placer), the multiplicity stays at the target end (`1` is not drawn). Before, both were stacked at the target end.
- **`refPart` (P-BDD-04h):** new `BddEdgeKind.Reference`, drawn as a plain line with an open arrow and no diamond (was an open diamond). Edge ids (`agg:...`) are unchanged.
- **BDD attributes (P-BDD-04):** `attribute(name, typeId, default = -5.0)` (number only, unit from the attribute definition) and `attribute(..., defaultLiteral = "Red")`; shown as `name : Type = -5 Pa` (`formatAttributeValue`: no `.0`, NBSP, ASCII minus, never through the platform locale). Existing `1500.kg` defaults show as `1500 kg`. New units `Unit.PASCAL`, `Unit.CELSIUS`, `Unit.MILLIAMPERE` (`5.Pa`, `21.degC`, `4.mA`). New `enumerationDef { literal(...) }` (`EnumerationDefinition`, at most 64 literals; sealed hierarchy extended in the printer, both renderers). `Sysml2ValueChecker` (`kuml validate` on a BDD): 501 unit mismatch, 502 default is not a literal, 503 number for an enumeration. `actionDef` in a BDD is a box with `<<action def>>`.
- **BDD generalisation bus (P-BDD-02):** a block with three or more specialisations and no other edge is placed centred above (`Up`: below) them; the edges form a bus with one hollow triangle (all edges end in the same point); specialisations of later rows reach the bus through the gaps between the columns above (`BddGeneralizationBus`). A fan whose moved block would touch another node keeps the layered routes. Horizontal flows keep the layered routes.
- **BDD `sameLayer` with edges (P-BDD-02b):** an edge between two members of one `sameLayer` group is withheld from the engine and drawn between the facing sides of the aligned boxes, as for state machines.
- **BDD allocation (P-BDD-03):** an allocation edge docks at the line of its action in the `actions` compartment of the target block (flow `Right` / `Left`, own lane per edge, `EdgeHints.targetAnchorOffset`, `bddActionRowCenter`); other edges keep the engine's route. A block grows by 14 px per edge beyond two (at most 112 px) across the flow; this changes the size of every BDD block with three or more edges.
- **API changes (additive):** `UcExtend.condition` / `extensionPoint`, `LayoutSpec.actorSide`, `ActorSide`, `LayoutOption.ACTOR_SIDE`, `EdgeHints.targetAnchorOffset`, `EnumerationDefinition`, `BddEdgeKind.Reference`, `BddEdge.label` for compositions and references, `Sysml2NodeContext.ucExtensionPoints`, `Sysml2LayoutBridge.ucContentAwareSizeProvider(model, extensionPoints)`, `Sysml2ValueChecker`, DSL `enumerationDef`, `extend(condition, extensionPoint)`, `attribute(default: Double)`, `attribute(defaultLiteral)`, `layout { actorSide }`, codes 219, 220, 439, 501-503.
- **Behaviour changes for images:** use-case diagrams with a subject frame (grid, actors beside the frame, labels by the placer); every BDD with `refPart`, compositions with role names, three or more specialisations, allocations, or blocks with three or more edges; attribute defaults. The SVG syncs (vault examples, playground, presentation repository) follow outside this wave. The LaTeX renderer still prints defaults in the stored form (`1500.0[kg]`).
- New tests: `Sysml2Wave2EbTest` (members, extend, 219/220, `actorSide`, units, formatter in three locales, enumeration, value checker 501-503, reference edge, role labels), `Sysml2Wave2EbRenderTest` (fixtures `sysml2-e2b`: UC grid, BDD labels, generalisation fans down / up / two / fourteen, `sameLayer`, allocation, attributes), updated `UnitsTest`, `Sysml2BddSvgTest`, `Sysml2WelleBBridgeTest`, `LayoutEffectMatrixTest`.
- Desktop MCP server (`kuml-desktop`) was not reachable (ECONNREFUSED); desktop behaviour is unverified.
- **Open / not done in this wave:** (1) the **range type** (P-BDD-04 d) is deliberately left out; (2) a no-default attribute is not shown as `name : Type [Pa]` (clashes with the multiplicity notation); (3) generalisation fans mixed with other edges, and fans in horizontal flows, keep the layered routes (no bus); (4) the "detour at most 1.5 x Manhattan distance" rule is not enforced for rows three and later (they may use the outer margin); (5) the use-case actor split does not follow pure declaration order inside a side; (6) the `LabelPlacer` has no extra obstacle kind for comment anchor lines and no dedicated BDD cost model, a label on the line of a comment is not excluded; (7) `kuml validate` of a BDD runs the value check, the desktop validate does not; (8) the vault examples from 66 on and the playground sync are untouched; (9) in a use-case grid an actor line may still cross the label of an `include` / `extend` line that runs through the same gap between two rows (the label placer does not route the actor lines; lines between use cases never cross a label); (10) no independent review or security round ran in this session (single agent), see the commit message.

### Requirement diagrams (wave 2E-a)

- **Group grid:** a requirement diagram with `group { }` frames and one of `wrapColumns`, `aspectRatio`, `maxWidth` or a `sameLayer` of groups is laid out as a grid (`ReqGroupGrid`) instead of by the layered engine, which ignores these hints inside compound groups. The top-level groups (declaration order) plus one cell for ungrouped requirements fill the grid; the column count is `wrapColumns`, otherwise the one whose canvas is closest to `aspectRatio` (default 1.6, ties go to fewer columns, within `maxWidth`). The same rule applies inside every group: cards in `include` order, then child groups, row by row. `direction = Right` transposes the grid, `Up` / `Left` mirror it. `sameLayer(groupA, groupB)` (new `sameLayer(vararg RequirementGroup)` overload) puts groups in one row; a row longer than the column count is widened and reported as `KUML-LAYOUT-I001` (information). Without these options the layout is unchanged. Packing is done by the grid code itself (no engine run per group, so the `include` order is exact); all edges are routed afterwards around the final cards with the obstacle router, inside the content box.
- **Block rail:** `partDef` blocks that are in no group stand on a rail left of the grid (above it for `Right` / `Left`), each at the mean position of the requirements it satisfies (at least 24 px apart).
- **Determinism:** fixed seed and model order as before. The grid iterates only ordered collections; a test renders every requirement example twice and compares the SVG strings.
- **Behaviour change: `showSubjectEdges` defaults to `false`.** A `subjectRef` no longer draws a `<<subject>>` edge (it doubled every `satisfy` edge and sometimes ran around the canvas). The card shows `subject: <Name>` (the name of the referenced definition, not its id). `layout { showSubjectEdges = true }` brings the edges back, still without a second line for a pair that already has a `satisfy` edge. New field `LayoutSpec.showSubjectEdges` (nullable, absent in JSON while `null`, so old JSON decodes), new option `LayoutOption.SHOW_SUBJECT_EDGES` (effective for requirement diagrams only, `KUML-LAYOUT-W001` elsewhere), layout check 438.
- **Containment:** the `<<containment>>` text label is gone; a containment edge is a solid line with a circled plus at the parent end (`Sysml2ArrowHead.ContainmentCrosshair`, LaTeX style `kuml-sysml2-edge-containment`).
- **One `<<satisfy>>` label per source:** the satisfy edge with the smallest id of a source carries the label, its siblings stay unlabelled. Edge labels of requirement diagrams avoid group frames (border strips and the header band are hard obstacles with a high cost); a label is never dropped, if no free spot exists the cheapest one is used. Label groups now carry `data-label-id` and `data-label-rect`.
- **No bundles:** every requirement diagram gets spread edge ends (at least 12 px between ends on one side, 8 px from the corners; new `EndpointSpread`, the state machine version keeps its own 16 px copy) and nudged parallel segments (`ReqEdgeBands`: segments of different edges closer than 8 px over a common stretch move to a 10 px pitch, at most three passes; a move into a card, out of the canvas or onto a too short neighbour is skipped). REQ now uses `edgeToEdgeBetweenLayers = 12`; `edgeToEdge` stays 20 (the design note asked for 10, which would be a regression).
- **External requirements:** `externalRequirement(reqId, source, text?)` creates a stub (`RequirementDefinition.externalSource`, id `ext:<reqId>`, nullable field), drawn dashed with `<<external>>`, the id as title and `source: ...`; it can be an end of `copy` and `derive`. Same `reqId` twice returns the same stub. Printed by `Sysml2DslPrinter`.
- **Validation:** new warning **218** (two requirements of the model share a `reqId` but differ in text; whitespace-normalised, case-sensitive; pairs joined by `copy` are left to 202; external stubs without text are ignored). Code 202 no longer fires against an external stub without text. Code 211 also counts the `externalSource`. Layout check 438.
- **API changes (all additive):** `LayoutSpec.showSubjectEdges`, `LayoutOption.SHOW_SUBJECT_EDGES`, `LayoutLimits.GRID_*` / `RAIL_*`, `LayoutCodes.SAME_LAYER_WIDENS_ROW`, `NodeHints.rail`, `RequirementDefinition.externalSource`, `Sysml2ArrowHead.ContainmentCrosshair`, `Sysml2ReqCard.withResolvedSubject` / `forExternal`, DSL `externalRequirement`, `layout { showSubjectEdges }`, `sameLayer(groups)`.
- **Behaviour change for images:** every requirement diagram changes (no subject edges, crosshair instead of the containment label, spread ends, nudged segments, one satisfy label per source, no label on frames). The SVG syncs (vault examples, playground, presentation repository) follow outside this wave. kUML Portal note: a reader of the JSON metamodel needs `ignoreUnknownKeys` for the new fields (not changed here).
- New tests: `ReqGroupGridTest`, `ReqEdgeBandsTest`, `Sysml2ReqLayoutInvariantTest` (fixtures `sysml2-e2a`: grid down / right / aspect / subject; 2 x 2 grid, transposed grid, order, byte-identical renders, no parallel segment pair closer than 6 px over 100 px, no label on a card or frame, block height, crosshair, one satisfy label per source, 218, escaping), `Sysml2Wave2EaReqTest`, `ValidateCommandReqIdTest`, `LayoutSpecTest`, `LayoutEffectMatrixTest`, `HintsMapperSeedTest`; existing REQ assertions were updated to the new behaviour, none was weakened.
- Desktop MCP server (`kuml-desktop`) was not reachable during this wave (ECONNREFUSED); verification ran on the Gradle sample outputs.
- **Open:** (1) a shared workspace model library for references across documents; (2) a `reqId` check across several files (`kuml validate` reads exactly one file); (3) the desktop `validate` (it shows the findings of `ValidationService`) does not run the structural checkers of `ValidateCommand`, so code 218 is reported by `kuml validate` only; (4) a label with no free spot is placed at the cheapest position and no `KUML-LAYOUT-W005` is emitted for it; (5) the vault example 46 still says that `subjectRef` draws an extra `<<subject>>` edge; fix it in the vault and sync (outside this repository); (6) not in this wave: examples from 66 on, playground sync, UC and BDD items.

### Added / Changed / Fixed (wave 2D-b: state machine layout and compartments)

- **Filled initial dot (P-STM-04a):** the initial pseudo-state, the core of the final state (SysML 2 and UML) and the UML fork/join bar were drawn with `class="kuml-class"` plus `fill="currentColor"`; the CSS rule `.kuml-class { fill: nodeFill }` beat the attribute and the dot came out hollow. New class `.kuml-pseudo-filled { fill: <theme border colour>; stroke: none }` (after `.kuml-class`, so it follows every theme); the SysML 2 initial dot has radius 7 (diameter 14, the 24 x 24 node bounds are unchanged). A PNG test checks a solid dark block.
- **Initial next to its target (P-STM-04b):** `withSpec` pins an initial pseudo-state to the layer directly before its single target whenever explicit layer indices are in play (`pinInitialsToTarget`; never negative, initials/targets that are `first`/`last` are left alone). The layered engine only treats partition hints as an ordering hint and may still leave a source node far away, so `LayoutSpecRunner` also runs `pinInitialsToTargets` for state machines: the initial moves to 36 px in front of its target, centred on the target's centre, joined by a straight two point edge. A spot that would touch another node or cross a composite border is not used (the engine placement stays). Only flat nodes are moved. This also applies to state machines without a `layout { }` block.
- **`sameLayer` with centre alignment (P-STM-04c):** edges between two members of one `sameLayer` group are withheld from the engine (they pulled the members into different layers) and drawn afterwards as a straight line between the facing sides. Then `alignSameLayerCenters` moves every member along the flow axis to the centre of the largest member of the group (`y` for `direction = Down/Up`, `x` for `Right/Left`, tolerance 0.5 px), pulls the edge ends along and grows the canvas where needed. Because every member stays inside the band of the largest member nothing collides with its lane neighbours. A group whose members do not share a layer is left alone and logged with `logger.warn`, not reported by the checker. Active for state machines (SysML 2 and UML).
- **Composite entry text (P-STM-04d):** `compositeActionCompartmentRect` is the one source for the rectangle of the entry/do/exit lines of a composite; it is added to the obstacles of the label placer (`StmObstacleNode.regionNameRects`), the composite header strip grows with the number of lines (now including `[invariant]`) and the frame is at least as wide as the longest line. Edge routing itself was not changed: edges into a composite end at the frame, the strip below the header belongs to the padding the layout engine reserves; the new render test checks that no edge point lies inside the text rectangle. `Sysml2LayoutBridge`, `Spacing.edgeToEdgeBetweenLayers`, `StmLabelPlacer`, `Sysml2DiagramLabelPlan.planStmLabels` and `StmEndpointSpread` were not touched.
- **Notes (P-STM-04e):** in state machines notes wrap at 220 px (`NoteLayout.STM_MAX_W`, `NoteLayout.sizeOf(..., maxWidth)`, `WidthLimitedNoteMeasure`); the SVG note renderer wraps at the width of the box it was sized for, so all other diagrams keep their 260 px. New `NotePlacementConfig.maxWidthFactor` (state machines: 1.25): candidate positions that would make the picture wider than 125 % of its width without notes are dropped; positions stacked vertically below the content (12 px apart, `stackGap`) are always offered and the cost model chooses. State machines use a higher cost for a note on a composite title or on a transition line. The separate note column proposed in the review was dropped.
- **`invariant` and one compartment (P-STM-04f, P-STM-05):** `StateDefinition.invariant` (`stateDef(..., invariant = "x > 0")`, printed by `Sysml2DslPrinter`, JSON field omitted while `null`) and `UmlState.invariant` (`state { invariant = "..." }`). New `StateActionCompartment` (layout bridge) builds, orders and measures the lines: `[invariant]`, `entry / ...`, `do / ...`, `exit / ...`; blank texts give no line. The SysML 2 state box, the SysML 2 composite header and the UML simple state use it for sizing and drawing, so text never leaves the box (width grows with the longest line). **Behaviour change:** the SysML 2 order was entry, exit, do and is now entry, do, exit. The UML state draws name, separator, lines; UML composite states have no compartment yet (their header is sized by the layout engine).
- **Checker:** new rule 131 (error, blank `invariant`). Rule 129 now also covers over-long invariant and entry/do/exit text of a state (limit `STM_MAX_TEXT_LEN`). Rule 124 stays reserved.
- **API changes:** `StateDefinition.invariant`, `UmlState.invariant` (last constructor parameter), `stateDef(invariant = ...)`, `NoteLayout.STM_MAX_W`, `NoteLayout.sizeOf(maxWidth)`, `NotePlacementConfig.maxWidthFactor` / `stackGap`, `Sysml2NotePlacement.place(measure = ...)`, `StateActionCompartment`, `UmlContentSizeProvider.stateDividerY` and `STATE_COMPARTMENT_*`.
- **Behaviour change for images:** every state machine image changes (dot, initial position, compartment order, note width). The SVG syncs (vault examples, playground, presentation repository) follow outside this wave.
- New tests: `Sysml2StmWave2dBLayoutTest` (initial pin, `sameLayer` centres in both directions), `Sysml2StmWave2dBNotesTest` (eight notes: width, wrap, no anchor line through a foreign state), `Sysml2StateInvariantTest` (DSL, JSON, printer, rules 131/129), `Sysml2StmWave2dBRenderTest` (fixtures `sysml2-stm-d2b`: `main`, `main-right`, `uml-compartment`), SVG tests for the dot class, theme colours, compartment order and escaping, PNG pixel test, `UmlLayoutBridgeTest` (compartment sizing).
- Desktop MCP (`kuml-desktop`) was not reachable (ECONNREFUSED); desktop behaviour verified by unit tests only.
- Not in this wave: examples from 66 on, playground sync. Edge routing around the composite entry text is by padding reservation only (see above). **The vault example 42 still says that `trigger` and `timer` together are checker error 124; correct it in the vault (outside this repository).**

### Added / Changed / Fixed (wave 2D-a: state machine labels)

- **Wrap instead of cut (P-STM-01):** a transition label is no longer cut at 28 characters or three lines. `StmLabelPlacer.wrap` breaks at the wrap width (default 220 px, new `layout { labelMaxWidth = 120..400 }`): at spaces, then after `,` and `(` and around `&&` / `||`, and only for a word that is still too long inside the word with a `-`. A label that fits stays on one line, otherwise every part (name, event, guard, effect) starts on its own line and a prose guard stays italic on every line. The full text is always the `<title>` of the label group. `LayoutSpec.labelMaxWidth` (new field, default `null`) is range-checked like `maxWidth` (`KUML-LAYOUT-E001`, `LAYOUT437`) and acts on SysML 2 state machines only (`KUML-LAYOUT-W001` elsewhere).
- **One central label plan (P-STM-02):** STM labels go through `Sysml2DiagramLabelPlan.planStmLabels` over the one `LabelPlacer` (cost model `STM_COSTS`). New `EdgeCandidateMode.ARC_LENGTH`: candidates at positions along the arc length of the whole line (Bezier curves sampled), nearest the middle first, right of the direction of travel before left, offsets 3 to 14 px; penalties for the left side, shared and short segments, and for a foreign line at least as close as the own line; a work budget per label (`perRequestWorkBudget`) so later labels no longer starve. Obstacles: states, pseudo-states, notes, composite frame (closed line), header band, dividers and region names, every drawn line, the box of every arrow head (the source end a 12 px square) and the strip above the frame title; a label of an edge that does not run through a composite never enters it (`LabelRequest.avoid`). The old `StmLabelPlacer.place` (fixed fractions and distance steps) is gone.
- **Halo instead of backdrop rectangle (P-STM-02):** the label group carries `data-edge-id`, `data-label-id` and `data-label-rect` and draws every line twice (2 px halo in the background colour, then fill text). The opaque backdrop rectangle that hid the start of an arrow is gone.
- **16 px between lines (P-STM-02):** new `Spacing.edgeToEdgeBetweenLayers` (ELK `SPACING_EDGE_EDGE_BETWEEN_LAYERS` and `SPACING_PORT_PORT`, never below 10), 16 for state machines, also inside composites. New `StmEndpointSpread` spreads the ends at one side of a state (or composite frame) to at least 16 px, keeping the route orthogonal (way point moves along or a small jog). The connection puffer of state boxes now follows `layout { direction }` (before it always grew the width, so with `direction = Right` a box with many lines stayed too short).
- **`showName` and trigger plus timer (P-STM-03):** `transition(..., showName = true)` prints the name as `T37:` in front of the label (`TransitionUsage.showName`, `EdgeLabelKind.Name`; omitted from JSON and from the printed DSL while `false`). `trigger` and `timer` combine: the label reads `tick, after(10s)`, the simulator fires on the event or on the timer expiry (no runtime change, covered by `StmTriggerAndTimerRuntimeTest`). Checker code 124 is removed (the number stays reserved), new warning 130 (`showName` with a blank name).
- **API changes:** `StmLabelBlock.truncated` removed, `StmLabelBlock.lines` are `StmLabelLine`; `EdgeLabelKind.Name`; `LayoutSpec.labelMaxWidth`, `LayoutOption.LABEL_MAX_WIDTH`, `LayoutLimits.LABEL_MAX_WIDTH_MIN/MAX`; `Spacing.edgeToEdgeBetweenLayers`; `LabelCostModel` (`edgeCandidateMode`, `arcStepPx`, `arcMaxFraction`, `leftSidePenalty`, `sharedSegmentPenalty`, `shortSegmentPenalty`, `foreignCloserPenalty`, `perRequestWorkBudget`), `LabelRequest.avoid` / `segmentFlags`, `PlacedLabel.segment`, `StmLabelSpec`, `StmCompositeObstacle`; all new fields have neutral defaults, PAR, ACT and BDD placement is unchanged.
- **Behaviour change for images:** every state machine image changes (label positions, wrapping, halo, line spacing, box sizes with `direction = Right`). The SVG syncs (vault examples, playground, presentation repository) follow outside this wave.
- New tests: `StmLabelPlacerTest` (wrap), `LabelPlacerArcTest`, `StmLabelPlanTest`, `StmEndpointSpreadTest`, `HintsMapperSeedTest` (spacing), `Sysml2StmShowNameTest`, `StmTriggerAndTimerRuntimeTest`, `Sysml2StmLabelInvariantTest` (density fixtures `sysml2-stm-d2a/density*.kuml.kts` down and right, examples 04, 42, 43, 44, 45, 53); `Sysml2StmLabelPlacementTest` and `Sysml2StmEdgeLabelSvgTest` read `data-label-rect` instead of the backdrop rectangle.
- Desktop MCP (`kuml-desktop`) was not reachable (ECONNREFUSED); desktop behaviour verified by unit tests only.
- Not in this wave: P-STM-04 and P-STM-05, examples from 66 on, playground sync. The vault example 42 still says that `trigger` and `timer` together are checker error 124; fix it in the vault and sync.

### Added / Changed / Fixed (wave 2C-b3: parametric diagrams, IBD finding)

- **Pins (P-PAR-01):** one geometry source, `ParConstraintGeometry` (layout bridge), for the renderer, the size provider and the pin positions. Parameter rows are 18 px apart (was 13): the pin squares (8 px) keep 10 px between them, the first baseline sits 16 px below its divider (ascenders 4 px clear of the line). The renderer has no geometry numbers of its own any more; a test compares the pin squares in the SVG with `pinPoint`.
- **Expressions wrap:** an expression is no longer cut at 30 characters. `ParConstraintGeometry.wrapExpression` breaks at 60 characters, preferably before `&&`/`||`, then before a comparison or `+`/`-`, then at a blank, otherwise hard; one `<text>` per line (14 px pitch), the box grows with the line count. Deliberate limit: an expression is still capped at `Sysml2Limits.TEXT` (200 characters, then `...`), as a guard against huge input; this is a decision, not an open item.
- **Units:** a parameter row reads `name : Type [unit]`; the unit is the `unitSymbol` of the `attributeDef` the parameter is typed with (`AttributeDefinition.unit`, no new field, no JSON change). Only the type name is shortened, never the unit.
- **Binding labels (P-PAR-02):** binding labels go through the one `LabelPlacer` (`Sysml2DiagramLabelPlan.planParLabels`, cost model `PAR_COSTS`): 2 px clear of every line, line end (12 px square), box, pin, box text and other label, search outwards up to 24 px, no leader lines. When no spot is free the label sits on its line (halo) and `KUML-LAYOUT-W005` is reported (`kuml render`, Desktop render warnings). The halo stays the 2 px two-pass text of wave 2C-b2 (no `paint-order`, Batik ignores it). Comment notes avoid the planned label rectangles and the labels move away from the notes in a second pass. The PAR renderer now passes a `Sysml2NodeContext`, so part boxes in a parametric diagram use the shared BDD box content.
- **PAR442 (new warning):** `include(...)` of an `AttributeDefinition` in a `parDiagram` has no effect; the checker says so and points to `unitSymbol`.
- **IBD501 (new warning):** no IBD5xx rules existed in the code; the existing check for unresolved ends (`IbdProjection.unresolvedEnds`) is now reported as `IBD501` in `kuml validate`, Desktop validate and Desktop render warnings (`Sysml2IbdChecker`, at most 256 findings, then one summary). The structure findings `PAR437`..`PAR442` and `IBD501` are part of `ValidationService.findingsOf`, so the Desktop sees what the CLI reports; `kuml validate` lists each once.
- **API changes:** `PAR_EXPRESSION_MAX_CHARS_FOR_SIZING` removed (the renderer no longer truncates); `ParConstraintGeometry.pinY` / `paramBaseline` take the number of expression lines instead of `hasExpression`; `DIVIDER_AFTER_EXPRESSION_Y` is now `dividerAfterExpressionY(lines)`; `Sysml2LayoutBridge.PAR_EXPRESSION_CHAR_PX` is deprecated in favour of `ParConstraintGeometry.EXPRESSION_CHAR_PX`; new defaulted fields `LabelCostModel.edgeOffsets` / `nodeClearance` and `PlacedLabel.clean` (not serialised, defaults keep UML, ERM, IBD and ACT images unchanged); new `LayoutCodes.LABEL_NO_FREE_SPOT`, `KumlSvgRenderer.parLabelPlan`. `StmLabelPlacer` is untouched.
- **Behaviour change for images:** every parametric image changes (row pitch, wrapped expressions, units, label positions, box heights). The SVG syncs (vault examples, playground, presentation repository) are outside this wave.
- New tests: `ParConstraintGeometryTest`, `LabelPlacerParTest`, `Sysml2IbdAndParIncludeCheckerTest`, `Sysml2ParLabelInvariantTest` (examples 28, 51, 56), validation tests for `IBD501` / `PAR442` in CLI and Desktop; `Sysml2ParSvgTest` adapted (wrap, unit, pin match).
- Desktop MCP (`kuml-desktop`) was not reachable (ECONNREFUSED); the desktop findings are verified by unit tests only.

### Added / Changed / Fixed (PAL wave 2C-b2b: label plan for pins and ports, example 54, box in box)

- **Label plan (A), done:** `LabelPlacer` ranks port and pin label positions in a fixed order (`LabelRequest.outward`): clockwise behind the port, counter clockwise behind it, straight away from it shifted left/up and right/down, then the same four inside the owner box (`LabelCostModel.innerPenalty`, taken only when every outside position collides). Gap to the port 4 px; `excludedSide` also drops the straight-away positions on the docking side. New `Sysml2DiagramLabelPlan.planActLabels` plans activity pin labels and edge labels together over the final routes (obstacles: boxes, every edge segment, arrow tips, pin squares, action names); `PortLabelSpec` gained `outward` and `parentId`. The activity renderer draws the planned groups after all edges and no longer draws pin labels inside the action group; the fixed quadrants and `pinLabelRects` are gone. IBD part-port labels (also on nested frames) are planned with the connector labels (`Sysml2LayoutBridge.ibdPortLabelSpecs`) and drawn at the planned rectangle (`Sysml2NodeContext.ibdPortLabels`); notes avoid exactly these rectangles. Activity edge labels (`[Part]`) now stand beside their line instead of on it; in example 49 `scrap` no longer touches the incoming edge. Connector labels may also use the second and third longest segment of their line.
- **Halo:** the halo of SysML 2 edge, port and pin labels is 2 px (was 3 px).
- **Notes and anchors (B), done:** a note keeps 8 px from every part (`NotePlacementConfig.minPartGap`; covering a part is excluded outright) and 8 px from other notes; wider candidate rings (2x and 3.5x the gap) keep a free position in reach. The owner anchor of a frame-less IBD ends on the border of a real part (before: on an invisible box 12 px around all parts, so the line floated in empty space). Anchors on one connection get their own attach points at least 16 px apart (`minAttachSpacing`). A port anchor may also end on the lateral face of the port square (4.5 px off the border line) when the outer face is not reachable. A route never crosses a part or another note; anchors of different notes run no closer than 3 px side by side (hard) and 6 px (cost); a jog shorter than 3 px at the note exit is absorbed. The port label `dcOut` keeps 4 px from its port.
- **Box in box (E), done:** parts nested inside a visible part are drawn as frames, recursively (new `IbdNesting`, `IbdNestedFrame`, `LayoutResult.ibdNestedFrames`, `Sysml2LayoutBridge.addIbdNestedFrames`). Sizes grow from the inside out (16 px inner distance left/right/bottom, 24 px below a header, header 22 px on levels 2 and up, 160 x 78 px minimum for a leaf frame so that port labels fit), the visible part keeps its two-line head, the fill alternates by level. Ports sit on the border of the frame of their own part; a connector that ends on a nested port is routed to a gate on the border of the visible box and then runs straight into the frame (the port moves along its frame or to another side until the corridor crosses no title, attribute text or foreign frame). Behaviour change: every IBD part whose definition has parts now draws them inside its box, so existing diagrams with such parts change.
- **Behaviour change for images:** all ACT and IBD images change (labels, halo, note positions); the SVG groups of ACT edge labels changed from `data-edge-id` to `data-label-id`. Run the SVG syncs (vault examples, playground, presentation repository) after this wave; they are outside this wave.
- New tests: `Sysml2ActPinLabelInvariantTest` (49, 27, 54), `Sysml2Example54NoteTest`, `PortLabelRankingTest`, box in box in `Sysml2BoxInBoxTest` (three levels, 16 px containment, port on its own box, feed crosses only ancestor frames, viewBox); helper `SvgGeometry`. Existing tests adapted to the label groups of ACT (`Sysml2ActSvgTest`, `Sysml2C2RenderTest`).
- Desktop MCP (`kuml-desktop`) was not reachable (ECONNREFUSED), no end-to-end Desktop test.

### Added / Changed / Fixed (wave 2C-b2: labels and presentation)

- **Label plan (A):** new `Sysml2DiagramLabelPlan` plans port labels and edge labels in one `LabelPlacer` run with one obstacle index; arrow tips enter as `ObstacleKind.ARROWHEAD` squares (12 x 12 px) and a `PortLabelSpec.excludedSide` keeps a port label off the side where an edge docks. `Sysml2EdgeLabelPlan` forwards to it. `LabelCostModel.lineClearance` is now 2 px (was 1). The renderer wiring for IBD port labels and ACT pins was completed in wave 2C-b2b (see above).
- **Port labels wrap (A):** a port label longer than 24 characters is wrapped to at most two lines (`Sysml2LabelSizing.wrapPortLabel`, break after `:`/`.` or at a space), never cut (before: shortened to 32 characters with an ellipsis). Estimates and port pitch follow the label height; the SVG draws one text per line.
- **ACT pin labels (A):** pin labels are no longer cut at 12 characters. Planned by `LabelPlacer` since wave 2C-b2b.
- **Halo (A):** labels are drawn as a `<g class="kuml-label">` with a halo text directly below the fill text (same coordinates, no backdrop rectangle) for SysML 2 edge labels, SysML 2 port labels and `renderEdgeLabelWithHalo`. Two text passes are kept instead of `paint-order="stroke"` because Batik (PNG) does not honour `paint-order`. The SVG attribute `data-label-rect` of the group carries the planned rectangle (the former backdrop `<rect class="kuml-port-label-bg">` is gone).
- **Note anchors (B):** a straight anchor that crosses nothing is taken first, then routes with one bend, then the former candidates; an anchor that ends on a port keeps its last segment straight for at least 8 px. In example 54 no anchor crosses a foreign note or part any more. The leftovers of example 54 were fixed in wave 2C-b2b.
- **Attribute compartment (C):** `ibd(name, owner, showAttributes = true) { }`; an IBD part shows the attributes of its definition and the redefinitions on the usage below a rule as `name : Type = value` (`= value` only when a value exists), at most 8 lines plus `... n more`. Behaviour change: attributes of a visible part are now listed in the part box. An attribute usage was never drawn as an own box in an IBD and still is not.
- **Connection line style (D):** `connectionDef(name, style = ConnectionLineStyle.DASHED, color = "#RRGGBB")` with `SOLID`, `DASHED` (`6 4`), `DOTTED` (`1.5 3`, round caps) and `DASH_DOT` (`8 3 1.5 3`); the colour is validated against `#RRGGBB` and written as an inline style, so it cannot inject SVG attributes. JSON, builder and DSL printer round-trip; old JSON without the fields decodes to the defaults. No legend entries were added (the IBD has no legend).
- **Box-in-box (E), projection part:** `Sysml2PathResolver.resolve(nestedNodeIds = ...)` resolves a path to the deepest nested part, and `IbdProjection.nestedPartPaths` / `parentOf` list the parts nested inside the visible parts (depth limit 8, at most 256 paths, recursive types end at the limit). The layout bridge and the SVG renderer draw the nested frames since wave 2C-b2b.
- New tests: `ConnectionLineStyleTest`, `Sysml2PathResolverNestedTest`, `Sysml2B2LabelPlanTest`, `Sysml2PortLabelSizingTest`, `Sysml2B2LabelInvariantTest` (examples 27, 49, 54), `Sysml2BoxInBoxTest` (fixture `ibd-fixtures/IBD Box-in-Box 3 Ebenen.md`, outside the synced `vault-examples/` folder). Existing tests adapted to the halo group (`Sysml2WelleBRenderTest`, `UmlStateMachineSvgTest`).
- Desktop MCP (`kuml-desktop`) was not reachable (ECONNREFUSED), no end-to-end Desktop test. The JSON metamodel gained fields with defaults (`ConnectionDefinition.style/color`, `IbdDiagram.showAttributes`); consumers that decode with `ignoreUnknownKeys = false` (check kUML Portal) need to accept them.

### Added / Changed / Fixed (PAL wave 2C-b1: geometry in the IBD)

- **Port ends:** `PortEdgeClamp.clamp` takes `sourceArrowhead` / `targetArrowhead`; a stub of arrowhead length is only forced at an end that draws an arrowhead, otherwise the line may touch the port border directly (still perpendicular; where an elbow is needed the stub is the corner radius). PAR pins lose their fixed stub (bindings have no arrowheads), so PAR lines now end directly at the pin.
- **IBD routing around parts:** new `IbdObstacleRouter` (straight, L and Z candidates, grid A* with a hard node limit as fallback, deterministic) keeps connectors out of foreign parts (8 px clearance); used with and without an owner frame. The result is re-checked after clamping.
- **Owner ports:** side = frame side nearest to the connected part, position = projection of the connected port centres, at least 16 px from a corner, ties resolved by port id (independent of part declaration order).
- **Port pitch:** neighbouring part ports keep `max(24, label width + 8)` (top/bottom) or `max(24, line height + 6)` (left/right); part boxes grow (capped) so that their ports fit.
- **viewBox from labels:** the IBD view box grows to contain every text (measured with the layout's label estimate); `SvgDocument` accepts a `viewOrigin`, background, frame and watermark follow it. Fixed: node-local IBD port positions were shifted a second time when the canvas was widened on the left.
- **Review fixes (2C-b1):** framed IBD connectors between two ports now also keep clear of foreign part-port and owner-port labels and port squares (`IbdObstacleRouter.route(extraObstacles)`, 2 px clearance; obstacles containing an end stub are ignored). The IBD view-box fit treats the watermark band as chrome (no extra empty 18 px strip with `watermark = true`, the watermark text is no content). The router refuses to allocate a search grid above `MAX_GRID_STATES` (200 000 states) and falls back to the least-colliding candidate. `PortEdgeClamp` now requires an end segment of at least the corner radius at an arrowless end as soon as the line bends (a straight single segment may still touch the port).
- New tests: `IbdObstacleRouterTest`, `Sysml2IbdRoutingInvariantTest`, `Sysml2Example27PortDockingTest`, `IbdViewBoxTest`.
- Layout bridge now depends on kotlin-logging (diagnostics of the router).
- Desktop MCP was not reachable (ECONNREFUSED), no end-to-end Desktop test.

### Added / Changed / Fixed (PAL wave 2C, partial: ports and pins)

- `PortEdgeClamp` (layout bridge): one central function that lets an edge end on the outer border of a port or pin, perpendicular to its face (a stub of at least the arrowhead length only at an end that draws an arrowhead). Used by unframed IBDs (`enrichIbdPortPositions`, port centres are now snapped onto the box border), framed IBDs and PAR pins (`parEnrich`). The layout engine contract is unchanged (it still reports the port centre); the clamping happens when drawing. Images with ports and pins change at the port ends.
- **Behaviour change in all diagram families that use `LabelPlacer`** (SysML 2 edge labels, UML associations, ERM, UML edges): when the two sides of a vertical edge are equally good, the centre label now goes to the right of the line (before: left). This keeps an edge label and a note anchored on the left of the line apart (vault example 54). Labels of downward vertical edges can therefore move to the other side of the line in existing UML and ERM images. Positions are otherwise unchanged.
- IBD: a bare owner-port name (`eingang`) in `connect(...)` now resolves like `Owner::eingang`; unresolvable ends are reported in `IbdProjection.unresolvedEnds` instead of being dropped silently.
- Not part of wave 2C: vault examples 66 and up (to be created later in one batch); `ComponentPortEdgeClipper` and the C4 canvas (checked by the reviewer of wave 2C-b3, see there); ACT pin routing stays on `Sysml2PinRouting` (it already ends on the outer border). Parametric rows, units, expression wrapping, `include(attributeDef)`, the IBD finding and the handbook are done in wave 2C-b3.

### Added / Changed / Fixed (wave 2H: workspace PDF export)

- **Automatic page size:** each diagram is placed on A4 portrait or landscape, on A3, or split into overlapping tiles, so that its scale stays at or above the minimum scale (default 0.5). New options `--page-strategy auto|fixed`, `--min-scale` and `--tiling/--no-tiling` (CLI), the same in the Desktop dialog and the MCP tool `kuml_desktop_workspace_export_pdf` (`pageStrategy`, `minScale`, `tiling`). A3 is only chosen automatically with `auto`; tiled diagrams carry part labels, a grid locator and registration marks and add a level-4 bookmark.
- **Behaviour change:** scale warnings now mean "illegible" and use the minimum scale as threshold (was fixed 40 %), so `--strict` fails on diagrams that stay below `--min-scale` after A3 and tiling were tried. Warnings carry a `code` and a localized `message`; results report `a3Count`, `tiledCount`, `tilePages`, `illegibleCount`.
- Figure titles, the running header and table-of-contents entries are shortened with an ellipsis (binary search, no per-character loop); the tile suffix always survives. The running header follows the margin of A3 pages inside an A4 document.
- **Cover page and PDF properties:** labelled fields (author, organization, version, date, status, export date, number of documents) and "Created with kUML <version>"; dates are formatted per language. Info dictionary: subject is the kind of export, creator `kUML`, creation date from the injected clock (`WorkspacePdfExporter.prepare(..., clock)`).
- **Removed in this wave:** the Desktop button "Use A3 landscape", `WorkspacePdfExporter.MIN_SCALE_WARN` and `PdfLayoutEngine.MIN_SCALE_WARN`. The Desktop page-layout texts moved to `PdfExportStrings` because `Strings` had reached the JVM limit of 255 constructor arguments. The button was reintroduced later and is offered only with a fixed page size (see the section on the fixed status area in dialogs).

### Added / Changed / Fixed (PAL wave 2B foundation: P-LAY-01, P-IBD-06, P-WS-01, determinism)

- **Deterministic layout:** ELK now always gets a fixed non-zero `RANDOM_SEED` (seed 0 means "random" in ELK; `LayoutHints.deterministicSeed` was never applied) and `considerModelOrder = NODES_AND_EDGES` (`LayoutHints.modelOrder`). New cross-process test (`DeterminismCrossProcessTest`) renders 61 vault examples in two JVMs with different identity hash seeds and locales and compares SHA-256 of the SVGs; before the change it failed.
- **One `layout { }` block:** shared `LayoutSpec` (`kuml-core-model`) with `direction`, `wrapColumns`, `sameLayer`, `first`, `last` and the new `maxWidth` and `aspectRatio`; `Sysml2LayoutSpec` is now a type alias (JSON unchanged). `sameLayer`/`first`/`last` accept id strings (`sameLayer("A::b", "A::c")`, fixes the "Argument type mismatch" of P-IBD-06). All UML diagram builders got a diagram-level `layout { }` (stored as `KumlDiagram.layout`).
- `LayoutSpecRunner` (`kuml-layout-bridge`) applies the spec around the layout call (direction, layer hints, bounded `maxWidth`/`aspectRatio` iteration, two runs at most); CLI `kuml render` uses it for UML and all SysML 2 diagrams. Codes `KUML-LAYOUT-W001/W002/W003/E001`; SysML 2 checker code 437 and a clearer message for 431.
- Minimum edge-to-edge spacing 8 px in ELK (`SPACING_EDGE_EDGE`); the between-layers edge channel stays at ELK's default 10 px. UML boxes are sized for the `layout { direction }` flow. Unknown ids / exceeded limits in `layout { }` are reported (`KUML-LAYOUT-W004`, `E001`).
- **OKF-E-007** now names the document line and the line inside the block (`kuml block #2 line 8 (block line 3): ... [DSL_ERROR]`), locale independent; runtime exceptions inside a script are reported with their line instead of "produces no renderable diagram" (`ScriptProblems` in `kuml-core-script`).
- **Behaviour changes:** model order is applied globally (most layouts can shift slightly); diagrams with an aspect ratio outside 1:2.5..2.5:1 are re-wrapped automatically (`LayoutHints.autoAspect = false` disables it).

### Added / Changed / Fixed (PAL wave 2B-b: labels, layout blocks, validate parity)

- **Collision-free labels on UML associations:** name, multiplicity and role labels are placed by one cost-based placer instead of fixed offsets, so they keep clear of nodes, notes, other labels and foreign lines (`LabelPlacer`, `UmlAssociationLabelPlan`; deterministic, bounded work).
- **`layout { }` for C4, ERM and Service Blueprint,** with a documented matrix of which directive acts on which diagram family (`LayoutEffectMatrix`, `SpecDiagramKind`); layout findings are part of the render outcome.
- **Validate parity:** `kuml validate` and Desktop validate share one service (`ValidationService`) and give the same results, Desktop honours `layout { }` blocks.
- New vault examples 61 to 65 and a geometry regression test for labels (`LabelGeometryInvariantTest`).

### Added / Changed / Fixed (PAL wave 2B-c: labels in SysML 2, ERM and Service Blueprint)

- **SysML 2 IBD and BDD:** connector labels and notes now come from one plan. The labels are planned first (`Sysml2EdgeLabelPlan`, one size estimate `Sysml2LabelSizing` for plan, notes and drawing), the notes are placed around them, and once the notes stand the labels move away from the notes and their anchor lines. The label is drawn exactly at the planned rectangle (`data-label-rect`), so a note no longer ends up under a label (example 54). Port labels keep their existing placement and are obstacles.
- **ERM (Martin, Bachman, IDEF1X):** relationship names and role labels are placed by the shared placer (`ErmEdgeLabelPlan`); crow's feet, bars, circles and arrows are fixed obstacles. A name no longer lies on its own line or on the self-reference of an entity (example 39).
- **Service Blueprint:** note anchor lines no longer use fixed track heights. A track is picked from a 6 px raster in the margin below the step card with at least 6 px to every lane boundary (Line of Interaction, Visibility, Internal Interaction), 4 px to card edges and 6 px to every other anchor track of the diagram; if none is free the line runs in an outer channel below the lanes. No anchor line lies on the Line of Visibility any more (example 59).
- API additions: `NotePlacementResult.dx/dy`, `placedLabels` parameter of `Sysml2NotePlacement.place/obstaclesOf`, `KumlSvgRenderer.ermLabelGeometry` (geometry for tests and tooling).
- **Behaviour change:** IBD and BDD connector labels now sit beside their line (placer candidates) instead of centred above the midpoint; ERM labels likewise. Diagrams with SysML 2 IBD/BDD, ERM or Blueprint notes change slightly.

### Open for 2C

- The distance between IBD ports and their labels (port labels keep their old placement; in example 54 the label `dcOut : DcPort` still sits close to the port edge). Port-edge clamping, the A* router, port pitch and the viewBox fit are done in 2C-b1.
- Unifying the label handling of STM and SEQ with the new plan; STM, SEQ, PAR, REQ, UC and ACT labels are unchanged in this wave.
- Edge end labels of IBD/BDD (multiplicity text at an end) are not yet part of the plan; ERM Chen cardinality labels keep their fixed offsets.
- Outer-channel anchor lines of Service Blueprint can cross cards of lower lanes in the same column.
- Desktop MCP was not reachable, no end-to-end Desktop test.

### Added (PAL wave 2A: notes, P-COM-01 to P-COM-04)

- Notes are placed after the layout by a new engine (`dev.kuml.layout.bridge.note`: `NotePlacer`, `ObstacleIndex`, `AnchorGeometryResolver`): candidate positions around the anchors and in the margins, one orthogonal anchor line per anchor with separated exit points, nodes, composite titles, edge labels, port labels, lifeline stems, message arrows and other notes as obstacles, free-standing notes in a grid of at most four columns, deterministic, bounded work.
- SysML 2 notes can anchor to transitions (STM), part ports, connections and the owner of an IBD (also without a drawn frame), activity partitions (ACT), nested constraints (PAR) and lifelines (SEQ, the line ends on the lifeline stem). Before, such notes disappeared without a message.
- C4: `note(text, vararg anchors, id)` on the model and in all six diagram builders now works (it was a no-op); a note shows in a diagram when listed there or when an anchor is visible. Service Blueprint: `note(text, vararg stepIds, id)`, drawn in a column right of the lanes with a dotted anchor line to the step card.
- Warnings `KUML-NOTE-W001` (anchor unknown), `KUML-NOTE-W002` (anchor not drawable in this diagram kind), `KUML-NOTE-W003` (more than 8 anchors or 200 notes) with note, anchor and diagram ids (never the text). They appear in `kuml render`, `kuml validate`, `kuml workspace validate --evaluate`, `kuml workspace render`, in Desktop validate/render and in the Desktop MCP tools (`warnings` / `diagnostics`).
- Notes anchor lines are dotted with an anchor dot (distinguishable from `satisfy`/`allocate`/`contains`).

### Fixed (PAL wave 2A-b: note anchors)

- Note anchors: port notes attach to the drawn port square (the layout shifted the part-local port positions together with the part when a note enlarged the canvas, so square and anchor drifted apart; the square and the anchor now come from one function, `Sysml2LayoutBridge.ibdPortSquare`), lifeline notes sit beside the lifeline with a short horizontal anchor, multi-anchor notes get separate non-overlapping routes (Service Blueprint: own exit point, own gutter vertical and own lane track per anchor); anchor lines never run along borders, lifelines or lane lines, are orthogonal with at most three bends and never end on a port's own connection. The anchor dot is 2 px; port anchors have no dot.

### Changed (PAL wave 2A)

- **Behaviour change:** a comment anchored to an unknown element id no longer aborts `Sysml2ModelBuilder.build()` (this produced the misleading `OKF-E-007 produces no renderable diagram`). It is the warning `KUML-NOTE-W001`, the note is drawn free-standing. `SYSML2_NOTE_ANCHOR_UNKNOWN` remains for a link that points to an unknown note.
- SysML 2 notes are no longer ELK nodes (`withSysml2Notes` and `placeSeqNotes` removed); `Sysml2Model.notesVisibleIn` has an overload taking a predicate. Layouts and SVGs of diagrams with notes change; diagrams without notes are unchanged.
- `NoteChecks` in `kuml-cli` and `DesktopRenderResult.Svg.warnings` are new public API.

### Not done in this wave

- KerML has no diagrams, so no note concept was added. UML, BPMN and ERM keep their own placement and only share the new anchor style. Combined-fragment frames are not yet obstacles in sequence diagrams.

### Added (Workspace PDF export, wave F)

- `kuml workspace export <dir> --format pdf`: exports a knowledge workspace as a handbook (cover, table of contents, chapters in `index.md` order, traceability, open items, glossary, appendix), one PDF per document, or a diagram folio (`--split` for one PDF per diagram). Options for A4/A3, orientation (`auto` turns diagram pages to landscape when that gains scale), cover, table of contents, header/footer, `--draft` watermark, author/version/date/language, scope, `--force`, `--strict`. Diagrams stay vector graphics; a diagram shrunk below 40 % produces a warning with a suggestion; a failed diagram becomes a placeholder box. Bookmarks, internal links, metadata (Info + XMP) included.
- kUML Desktop: *File > Export Workspace > As PDF...* dialog (presets, disabled options with reasons, progress, cancel, scale-warning bar) and the MCP tool `kuml_desktop_workspace_export_pdf`.
- New module `kuml-docs:kuml-workspace-pdf` (no script execution; diagrams come through the `DiagramSource` port). `RenderPipeline.renderToSvg` and the public `DiagramFactsExtractor` / `WorkspacePdfExport` in `kuml-cli` are the single code path for CLI, Desktop and MCP.
- New dependencies: Apache PDFBox 3.0.8 (+ XmpBox), pdfbox-graphics2d 3.0.5, JetBrains markdown 0.7.9, slf4j-api. Bundled fonts Inter 4.1 and JetBrains Mono 2.304 (SIL OFL 1.1; license texts in the module). New `NOTICE` file in the repository root.

### Added (Desktop MCP workspace mode)

- kUML Desktop MCP server: ten `kuml_desktop_workspace_*` tools for an open OKF Knowledge workspace -- `info`, `list_documents`, `get_document`, `set_document` (revision-guarded write/create to disk through the Ctrl+S save gate), `delete_document` (`confirm:true`), `validate`, `render_document` (SVG, or PNG as image content), `render_all`, `open_document` and `reload`. Path confinement (`..`, absolute/UNC/drive paths, symlinks, hidden folders), trusted-workspace requirement for write/render/evaluate, size limits, and a never-overwrite rule for documents with unsaved editor changes (`DOCUMENT_DIRTY`).
- Desktop: a banner offers "reload" or "keep my version" when the open document has unsaved edits and its file changed on disk; all disk writes of a workspace are serialised.
- `kuml-workspace`: `WorkspaceDocumentResolver.resolveForCreate` (new rejections `PARENT_SEGMENT`, `INVALID_NAME`, `ALREADY_EXISTS`, `TOO_DEEP`), `WorkspaceWriteGuard.resolveCreatable`, `OkfDocumentWriter.create` / `delete`, `OkfWriteResult.CreateRejected`, `OkfDeleteResult`.

### Changed (Desktop MCP workspace mode)

- `kuml-cli`: `WorkspaceRenderer` and `WorkspaceBlockEvaluator` are now public API (reused by Desktop); `WorkspaceRenderer.render` takes an optional `themeName` (default `null`, CLI behaviour unchanged).
- Desktop MCP: `WORKSPACE_MODE_UNSUPPORTED` additionally carries `mode`, `hint` and the workspace tool names; `kuml_desktop_get_last_error` reports the document error in knowledge mode and has a new `source` field (`script`/`workspace`); a UI thread that does not answer in time now releases the waiting tool call immediately with `UI_BUSY`.

### Fixed

- SysML-2-SEQ (L9): lifelines are laid out in declaration order regardless of their widths (`preserveNodeOrder` hint plus a post-layout normalisation); `«destroy»` label no longer touches the X marker (marker 16x16).
- SysML 2: Desktop, Asciidoc, Gradle, Web and `kuml-ai` renders now use the same ELK spacings as the CLI for REQ/STM/ACT (central `Sysml2LayoutBridge.layoutHintsFor`); images from those paths for REQ, STM and ACT change accordingly.

- SysML-2-STM: Kantenbeschriftungen werden nach allen Kanten auf einem deckenden Hintergrund gezeichnet und kollisionsfrei neben einem nur der eigenen Kante gehörenden Segment platziert.
- SysML-2-REQ/UC/ACT (Welle C2b): Kantenbeschriftungen sitzen mittig auf der eigenen Linie (deckender Hintergrund, nach allen Kanten, ohne Überlappung); Rahmen-Beschriftungen (Requirement-Reiter, UC-Titel, Swimlane-Namen) weichen Kanten aus; Pin-Kanten verlaufen achsenparallel mit senkrechtem Eintritt in den Pin; Pin-Beschriftungen kollidieren nicht mehr mit Linie und Pfeilspitze; Rechteck-Endpunkte werden nicht mehr radial verkippt; Fork/Join-Balken wachsen mit der Kantenzahl und verteilen die Anschlüsse; Swimlanes sind echte Compound-Gruppen und überlappen sich nicht mehr.

### Fixed (review of SysML 2 STM wave A2)

- Runtime: a limit hit while a timer fires now rolls the instance back before the exception propagates.
- Trace replay: virtual time advances without a timer firing are restored from event timestamps.
- Desktop simulation: multi-question prose dialogs recompose; time steps after scrubbing keep the variables of the scrub position; prose guards on junction/choice branches and join legs are asked.
- Timer reconstruction after scrubbing restarts self-loop timers at their last firing; timer legs into a join are no longer ready before their timer fired.

### Changed (potentially breaking)

- Expression parser: the word operators `and` / `or` / `not` are recognised in lowercase only and never directly after a `.` (so `LogicKind.OR`, `Mode.AND`, `flags.not` are identifiers again). Uppercase `AND` / `OR` / `NOT` are no longer operators; use backticks for identifiers named like operators.

### Added (SysML 2 parametric diagrams, wave C4)

- Nested constraint definitions: `constraintDef(..., parent = outer)` (`ConstraintDefinition.ownerConstraintId`, default `null`, old JSON still decodes). The inner box is drawn inside the owner box; depth limit `Sysml2Limits.CONSTRAINT_DEPTH` = 4 (two levels recommended), at most `Sysml2Limits.CONSTRAINT_PARAMETERS` = 64 parameters per constraint.
- Pin-anchored bindings: every constraint parameter is drawn as a square pin on the frame (`in` left, `out`/`inout` right, at the height of its parameter row) and a binding whose endpoint is `"<constraint>::<parameter>"` ends at that pin. New DSL helper `constraintDef.pin("name")` returns the endpoint id and fails at build time for an unknown parameter. Bindings inside one composite (owner pin to child pin, child to child) run in lanes inside the owner box and carry no label.
- `Sysml2ParChecker` and `kuml validate`: 437 nesting too deep, 438 ownership cycle, 439 unknown owner, 440 more than 64 parameters, 441 binding names no parameter of its constraint (warning).
- Layout API: `LayoutPort.offset` fixes a port at an exact position along its side (ELK `FIXED_POS`).
- `Sysml2LayoutBridge.parEnrich` places nested boxes and inner binding routes; the SVG renderer calls it, so existing callers need no change. `ParConstraintGeometry` is the single source for pin positions.
- New vault examples 50 (SEQ nested fragments, ref, time), 51 (PAR nested constraints with pins) and 52 (REQ `wrapColumns`), mirrored to the kuml.dev playground sources.
- Router obstacle invariant test for ACT and PAR examples (`Sysml2RouterInvariantTest`).

### Changed (wave C4)

- Parameter text in constraint boxes starts at x = 18 (was 6) to leave room for the inner lanes; parameter and type names are shortened at `Sysml2Limits.TEXT`.

### Added

**Layout API**: ports (`LayoutPort`: the layout engine reports the port centre; when drawing, `PortEdgeClamp` clamps the edge onto the outer border of the port or pin, see wave 2C; port/node labels reserved OUTSIDE), `NodeHints.layerIndex` / `layerPin`, `NodeLayout.labels`, capabilities `supportsPorts` / `supportsLayerHints` (ELK engine). ELK's `layerChoiceConstraint` is not evaluated by ELK Layered 0.12.0, so `layerIndex` maps to partitioning (flat graphs only).

**SysML 2 layout hints (wave C3)**: `layout { direction; wrapColumns; sameLayer; first; last }` on every diagram, checks `LAYOUT431`-`LAYOUT436`.

**SysML 2 sequence diagrams (wave C3)**: nested combined fragments, interaction use (`ref`), duration constraints, time observations, found/lost messages; checks `SEQ401`-`SEQ411`.

**SysML 2 activity diagrams: signals, regions, exceptions, pins (wave C2)**
New activity node kinds `SendSignal` (pentagon), `AcceptEvent` (notched rectangle), `AcceptTimeEvent` (hourglass with
label) and `CallBehavior` (action with a rake symbol and a machine-readable `data-kuml-calls` attribute), with DSL
helpers `sendSignal`, `acceptEvent`, `acceptTimeEvent`, `callBehavior`. `interruptibleRegion(name, showLabel, parent)`
draws a dashed rounded frame around its members (nestable up to 4 levels; the frame is the bounding box of the members,
the layout engine does not know about regions). `exceptionHandler(protectedNode, handler, type, handlerPin)` and
`interrupts = true` on control/object flows draw a lightning-bolt edge with an open arrow. `ActionPin.side`
(`PinSide.Auto|Left|Right|Top|Bottom`) places pins on any side and widens/heightens the box per explicit pin;
object flows with `sourcePin`/`targetPin` end at the pin squares (snapped after layout; pins are no ELK ports).
`showName = true` shows the name of decision, merge, fork and join nodes. New checker `Sysml2ActChecker`
(codes 301-315, reported by `kuml validate` as `ACT<code>`). All additions have defaults: existing models, JSON and
diagrams without the new constructs are unchanged. Syntax highlighting lists in `kuml-vscode` and `obsidian-kuml`
are separate repositories and are not part of this change.
Fixes carried over from C1: requirement-group tabs, use-case subject titles, swimlane headers and region names are
painted after all edges on an opaque fill; edge labels in REQ, UC and ACT are pulled back to their own line when
stacking or an anchor override would place them more than 16 px away. Known limits: an unrelated node that the
layout places inside a region's bounding box looks like a member; an edge may still run underneath a group tab.

**SysML 2 requirement and use-case diagrams (wave C1)**
REQ: `requirementDef` gains `priority`, `source`, `status`, `isAssumption` (dashed border, `<<assumption>>`) and `subjectRef` (draws a `<<subject>>` edge); new `testCaseDef` (`<<testCase>>`); new relationships `refine`, `trace` and `copy`; nestable `group("Name") { ... }` frames (max. depth 3, 64 per diagram). Requirement titles are wrapped instead of truncated, box width 160-240 px, height grows with content. UC: `subject("Name") { ... }` system boundaries (use cases inside, actors outside by construction), `generalize(specific, general)` actor generalisation (hollow triangle), `useCaseDef(description = ...)` (italic, max. 4 lines). New checker `Sysml2ReqUcChecker` (codes 201-217, wired into `kuml validate`). Wrapping and card geometry live in one shared `Sysml2ReqCard` used by layout bridge and SVG renderer. All new model fields have defaults: existing models, JSON and printed scripts are unchanged. LaTeX draws frames, the generalisation triangle and dashed assumption borders; PNG follows SVG. New examples 46 and 47 (playground keys `sysml2-req-groups`, `sysml2-uc-subject-frames`).

**SysML 2 state machines: composite states, orthogonal regions, pseudo-states, history (wave A1)**
`stateDef(..., parent = composite, region = r)`, `region(owner, "name")`, `choice`, `junction`, `fork`,
`join` and `history(name, deep = false, parent = composite)` (id-based variants `parentId`/`regionId`/`regionById`
for printed scripts). `StateDefinition` gains `kind`, `parentStateId`, `regionId`, `regions`; all defaults keep
existing models and their JSON byte-identical, and flat machines still lay out exactly as before. Layout: composites
are nested compound groups (transitions may end on the composite frame), regions are sub-groups chained in
declaration order, fork/join bars (6 px, length grows with the attached transitions, perpendicular to the layout
direction), choice diamond, junction dot, history circle `H`/`H*`. SVG draws the composite frame with a name
header, optional `entry/exit/do` lines and dashed region separators (horizontal for stacked, vertical for
side-by-side regions). New structural checker `Sysml2StmChecker` (codes 101-123, wired into `kuml validate`;
errors fail, warnings only with `--strict`); limits: nesting depth 16, 16 regions per composite, 1000 states,
256 characters per name. `Sysml2DslPrinter` round-trips the new constructs.
Not in this wave: the simulator (rejected composites, regions and pseudo-states until wave A2); the LaTeX backend
draws every state as a flat box (a comment line says so).

**SysML 2 state machines: timers, simulation, prose guards, edge labels (wave A2)**
`transition(..., timer = after(duration = 5.seconds))` / `timer = at(iso = "2026-01-01T08:00:00Z")` (UTC, ms precision;
mutually exclusive with `trigger`), `guard = prose(text = "...")` for free-text guards (`GuardKind.Prose`; kept out of
`validate --strict`, which also stops parsing transition effects). New checker codes 124-129 (timer+trigger, `after`
range 1 ms..3650 d, timer on a pseudo-state, duplicate `after`, sub-ms `at`, texts over 512 characters). The guard grammar
accepts `and`/`or`/`not` (case-insensitive) and backtick identifiers (`` `Tür offen` ``); this also applies to UML
and activity guards because the parser is shared. JSON/metamodel: `TransitionUsage.timer`/`guardKind` and
`UmlState.regions`/`UmlTransition.timer`/`guardIsProse` are additive; existing documents serialise unchanged.
Simulator: composite states, orthogonal regions (one transition per region, inner pre-empts outer), fork, join,
junction chains, choice and shallow/deep history now run for SysML 2 (`kuml simulate`, `kuml run`, MCP, desktop);
a deterministic virtual clock drives timers (`--start-time`, time events `+next`/`+5s`/`+1m30s`, REPL command `timers`,
`ClockStarted`/`TimerFired`/`JoinWaiting`/`Preempted`/`NotFired`/`GuardNotEvaluable` trace entries, trace replay of timer
traces); `--prose-guards block|allow` (desktop: dialog). Hard limits: 1024 armed timers, 10 000 firings per advance,
3650-day horizon, 64 active leaves, junction chains of 32; exceeding one aborts with a clear message. Snapshots move to
schema version 2 (v1 loads, newer is rejected). Desktop: *+1 s*, *+10 s*, *Next timer* buttons, timer/leaf/history
inspector section, prose-guard dialog. Diagrams: STM edge labels are wrapped (at most three lines, long parts truncated with a tooltip), placed collision-aware beside the line on a halo, prose guards in italics; junction/choice ends are fanned out on the outline; fork/join/junction/choice paint above arrow tips.
Not in this wave: effects are still only logged; UML `stateDiagram` has no DSL for regions; the LaTeX backend still draws
flat boxes. Examples 42-45 in the vault and the kuml.dev playground sources.

**SysML 2 ports, flows, IBD frame and richer BDD (wave B)**
`port(..., direction = PortDirection.In, conjugated = true)`, `flowProperty`, `refPart`, `action`,
`flow(item, from, to, via)`, `allocate(from, to)` and `attributeDef(..., unitSymbol = "kg")`. Connection
and flow endpoints accept dotted paths (`engine.crank.out`, owner ports `Vehicle::fuelIn`); the model
keeps the `::` form. IBD: connections to owner ports draw an owner frame (`ibd [part] Owner`) with
boundary ports (12 px square, direction triangle, `name : Type`, `~Type` when conjugated), item flows
appear as mid-arrows on their connector, bindings are dashed. The frame appears only when an end sits
on an owner port or nested deeper than one step; other IBDs gain no frame. BDD: composition (filled
diamond), aggregation (`refPart`, hollow diamond), association (connection definition with two
block-typed parts), allocation (`«allocate»`), `actions` and `flows` compartments (`flows` lists the flow properties of a
block's ports as `<dir> <name> : <Type>`, e.g. `in fuel : Mass`; there is no signals compartment),
`unit = kg` on attribute definitions. Drawn composition and aggregation rows leave the feature compartment.
Diamonds are also emitted in LaTeX; frame and mid-arrows are SVG only.
IBD layout: the frame is the union of part boxes, port squares and port labels (24 px padding) and the
title tab is a pentagon inside its top-left corner; owner ports sit on the frame side facing their
connected part port, spread by label width, with a 40 px elbow when both ports share an axis; port
labels stand outside the part or frame, never on the border; connector labels move beside the line and
away from port squares and labels; the canvas is measured from the content (16 px margin); label
backdrops follow the theme background instead of white.
Not in this wave: multi-level box-in-box nesting, connector properties, packages/imports/views in
diagrams (see ADR-0016), LaTeX frame, `UnitValue` parser in the DSL printer, `ItemDefinition`.


**Workspace CLI: single documents, multi-diagram warning**
`kuml workspace validate` and `render` accept a repeatable `--document <path>` (relative to the
workspace root, confined to it; no symlinks, no hidden or excluded directories) and then handle only
those documents. New finding `OKF-W-008` reports a ```kuml block that produces more than one diagram
(only the first is rendered); `render` reports it, `validate --evaluate` (opt-in, executes block
code) does too, and `--strict` promotes it to an error. `validate --evaluate` also reports
evaluation failures as `OKF-E-007`, and blocks that evaluate but yield no renderable diagram. JSON output of `validate` gained `scope` and, for `--document`
runs, `documents`.

**Notes for SysML 2, BPMN and ERM**
SysML 2 comments (`comment(...)` / `note(...)`, model level or inside any of the eight diagram kinds),
BPMN text annotations (`textAnnotation(...)` with dotted associations, in processes and collaborations)
and ERM notes (`note(...)`, all four notations) are modelled, laid out, rendered and serialised
(JSON, SysML 2 DSL printer, SQL-reverse ERM printer). BPMN XML export and import now cover
`textAnnotation` and `association`; associations are normalised to annotation to target on import.
Notes share a new `KumlNote` core in `kuml-core-model` with a hard 64 KiB body limit. `kuml validate`
and `kuml render` report new note diagnostics (see the handbook, validate page).

**Desktop: workspaces refresh themselves when files change on disk**
A Knowledge or Engineering workspace is checked every two seconds. New, deleted and edited
documents and scripts appear without reopening the workspace. The open document reloads when it has
no unsaved edits; unsaved edits are never overwritten, and a document deleted while it has unsaved
changes stays open. Detection is a polled fingerprint over `*.md` and `*.kuml.kts` files, identical on
macOS, Linux and Windows.

### Changed

- SysML 2 IBD: resolvable boundary ports on part boxes now read `name : Type` instead of the bare name and are 12 px (was 10 px) squares.

**Workspace render output**
`kuml workspace render` prints `Output: <path>`, a warning count in the summary, and a hint when
the default `.kuml-out` lies inside the workspace. Warnings go to stderr.

**Note display limits, also for UML comments**
Note text is cut at 2000 characters and 30 lines (ellipsis, warning `NOTE_TRUNCATED` in `kuml render` and
`kuml validate`), and single words longer than the note width are broken hard instead of overflowing the
box. This also applies to UML comments; it only changes notes above roughly 1000 characters and
over-long words. UML comments keep no hard length limit.

### Known limitations

* LaTeX/TikZ export: BPMN collaboration views draw their annotations without association lines (the inner flow nodes are not drawn there), see Nacharbeit 14; BPMN choreographies and conversations and KerML have no notes.
* SysML 2 notes cannot be anchored to ports or activity partitions; BPMN annotations cannot be
  anchored to pools, lanes or sequence flows; ERM notes only to entities and views.
* Note diagnostics are reported by the CLI only (not by the web, desktop or MCP validate).

### Fixed

**Workspace commands: `.` and other relative roots found no documents**
`kuml workspace info/validate/render .` (also `dir/.`, `dir/sub/..`, a symlinked root or a root named
like a hidden directory) treated the root itself as hidden, scanned 0 documents and reported
`OKF-W-006`. The root is now normalised and always scanned.

**Workspace render: `-o <root>` with `--mirror` overwrote the source documents**
Mirroring into the workspace root or one of its ancestors now fails with exit code 2 before
anything is written. The same applies to a root sub-directory that already holds source documents;
output directories written by an earlier render (marker file `.kuml-render-output`, or any hidden
directory such as the default `.kuml-out`) remain reusable.

**Desktop simulator: modelled actions such as `validate()` no longer abort the start**
The sandbox rejected every function outside its allowlist, so shipped examples like "Order Lifecycle"
(`entry = "validate()"`, `effect = "notifyCustomer()"`) failed with "Function 'validate' is not in the
sandbox allowlist". The Desktop now treats a bare call of an unknown function as an abstract action:
it is recorded in the trace and skipped (new `SandboxPolicy.skipAbstractActions`). Unknown functions
inside expressions or assignments, and all limits, still fail.

**Desktop workspace: documents could not be scrolled**
The Markdown read view of a Knowledge workspace document did not scroll, so everything below the
first screen was cut off. It now scrolls (with a scrollbar) and starts at the top for each document.

**Desktop workspace: diagram preview had no zoom buttons**
The diagram column of a Knowledge workspace now has the same zoom in / zoom out / fit strip as the
single-file preview (shared `ZoomToolbar`).

**Events file: `kuml simulate` also accepts a bare JSON array**
The handbook showed `[{"name":"confirm"}]`, but only `{"events":[...]}` was accepted. Both forms load now.

**Animated sequence diagrams: the message dot drifted away from its arrow**

In sequence diagrams with combined fragments (`alt`, `opt`, `loop`, …) the animated dot ran above the painted
arrows, and the offset grew with every fragment operand (24 px each) on top of a constant 12 px. The static renderer
inserts a header band above each operand and widens the canvas padding when fragments are present, but the animation
used neither. Both renderers now share one padding function and the dot adds the same per-operand offset;
a regression test compares the dot path with the painted arrow of every message. The animation in the README is
re-rendered.

### Removed

**Outdated guides `docs/getting-started.adoc` and `docs/diagram-types.adoc`**

Both dated from v0.1 to v0.4 and no longer matched the tool (wrong clone URL and dependency coordinates,
options such as `kuml validate --rule` and `kuml generate --target` that do not exist, and 7 of 20 diagram
examples that no longer compile). The handbook replaces them: Quick Start, Installation, UML DSL and C4 DSL.

### Added

**Desktop simulator: inspector, variables, event payloads and temporary guard editing**

The simulation side panel now has an inspector (guard results per reachable transition, the events that are not
enabled and why, the selected transition highlighted in the diagram), a variables editor (typed and validated,
read-only while scrubbing, the fork keeps the variables of its position), real event payloads (`event.<key>` in
guards; 16 KiB, 8 levels, reserved keys rejected, validated before anything is sent, ⌘/Ctrl+Enter sends) and
temporary guard editing with confirmation for protected transitions, an "edited" marker, restore and a full reset.
Nothing is ever written back to the script. Guards are evaluated against a frozen copy through the sandbox.

- Widget (`kuml-widget-compose`): `EventPayloads`, `sendEvent` parses its payload (it was ignored before),
  `BehaviourWidgetState.resetAll`, `setVariable`, `removeVariable`, `liveVariables`, `editedGuardIds`,
  `forkAtScrubPosition(variables)`, `revertGuard`, and the localizable public `GuardEditorField`.
- SVG (`kuml-io-svg`): `SvgRenderOptions.preparedHighlightEdgeIds` (hidden `highlight-edge-<id>` overlays for the
  desktop simulation; static output is unchanged).
- Runtime (`kuml-runtime-core`): `JsonElement.toRuntimeValue()` and `runtimeValueToJson()`.

**Multi-script models: merge several `.kuml.kts` scripts into one model (#10)**

Large models split across scripts needed stub entities, and generating from the plain union produced colliding
declarations. `UmlModelMerger` (module `kuml-transform-uml-to-erm`) now merges UML class diagrams into one model:
stubs are de-duplicated by `«Entity».tableName` (the declaration with the most attributes wins, ties go to the
first script in sorted order); plain classes, interfaces and enumerations are de-duplicated by name across scripts
with the same subset rule, references are redirected, identical associations are kept once, and irreconcilable
declarations (including associations that differ in name, stereotypes, multiplicity, navigability or aggregation)
fail with a message naming the declaration, scripts and offending members. The result does not depend on the
order of the inputs, and a merged model generates byte-identical output to the equivalent single script.

* `kuml transform <script>...` and `kuml generate -i a -i b ...` accept several scripts. `kuml transform` gains
  `--options key=value,...` (for example `idType=uuid`) and `--model-name`. A merge conflict exits with the new
  exit code 18, and a transformer that does not consume UML class diagrams is rejected with a clear message. Single-script runs are unchanged.
* Gradle plugin: new task `kumlTransform` (extension: `transformer`, `transformOptions`, `transformModelName`,
  `skipNonUmlScripts`) merges all scripts of `sourceDir` and applies a transformer; build-cache and
  configuration-cache compatible. `kumlGenerate` gains `mergeScripts`, and now processes scripts in sorted order.
* `GeneratedFileWriter` (module `kuml-codegen-m2m`) is the shared writer for generated files. It rejects absolute
  paths and paths that leave the output directory, which now also applies to single-script `kuml transform`.
* `TransformerRegistry.loadFromClasspath(classLoader)` loads providers through an explicit class loader.

**kUML Desktop: shortcuts for New, Open and Save As**

File ▸ New (⌘N / Ctrl+N), Open… (⌘O / Ctrl+O) and Save As… (⇧⌘S / Ctrl+Shift+S) now have keyboard
shortcuts, following the platform convention (⌘ on macOS, Ctrl elsewhere). The handbook's Desktop page lists
all menu shortcuts.

## [0.55.3] — 2026-10-21

### Fixed

**kUML Desktop: menu shortcuts use ⌘ on macOS**

Save, Undo, Redo, Find, the view-mode switches and Simulate were defined with `ctrl = true`, so a Mac
needed ⌃S instead of the expected ⌘S. Compose Desktop does not translate `ctrl` to ⌘. All menu shortcuts
now go through one helper (`platformShortcut`): ⌘ on macOS, Ctrl on Windows and Linux.

**kUML Desktop: File → New Workspace… showed no dialog**

The "New Workspace…", "Trust this workspace?" and "Open as…" dialogs were Material `AlertDialog`s drawn
inside the main window. Compose popups are not painted over heavyweight Swing components, and the editor
and the SVG preview are exactly that, so the dialogs opened invisibly or were cut off at the preview edge.
They are now real dialog windows (shared `WindowAlertDialog`), like the About dialog.

**kUML Desktop: new scripts did not appear in the Engineering workspace tree**

The file tree was scanned once when the workspace was opened. A script created via Save / Save As stayed
invisible in the navigation. The tree now rescans (off the UI thread) when the current file changes or a
save completes.

### Changed

**kUML Desktop: workspace document header uses tabs and aligns its controls**

Read/Edit is now a real tab pair, placed directly above the content it switches (type and title are shared
by both views and sit above the tabs). The `type:` dropdown became an outlined
field like the title field, so both share one height and sit on the same line; dirty indicator and Save
moved to the tab row.

## [0.55.2] — 2026-10-17

### Fixed

**Kotlin reverse engine ignored `--include`/`--exclude`**

`kuml reverse --lang kotlin` passed whole source roots to the Kotlin compiler and never applied the
`--include`/`--exclude` globs, so test and spec files could not be left out of the model. Globs are now
matched against the file name or the path relative to the source root (`*Test.kt`, `**/test/**`),
excludes win over includes, excluded files are not parsed, and an invalid glob fails with the new
diagnostic `REV-CORE-003`. The Java engine is unchanged. Fixes #6.

**`kuml serve`: the web editor did not start**

The Web editor loaded CodeMirror from esm.sh and combined the legacy `@codemirror/basic-setup@0.20.0` with
CodeMirror 6 packages, which pulled in two instances of `@codemirror/state`; the browser reported
"Unrecognized extension value in extension set" and the editor was never created. The frontend is now built
from one locked npm dependency graph and bundled with Vite (`kuml-web/frontend/app.js` →
`/assets/app.js`), so the page no longer loads any script from a third-party CDN. A Playwright regression
test runs the packaged distribution in a container (`kuml-web/DEVELOPMENT.adoc`). Contributed by
@WhereJuly in #5, which fixes #4.

### Changed

- Tests are portable to Windows: path-separator and CRLF assumptions removed from assertions, Logback
  contexts are stopped before temporary log directories are deleted, the MCP on/off test polls instead of
  sleeping a fixed 500 ms, and the symlink guard tests skip themselves where Windows refuses symlinks
  (no Developer Mode or administrator right). Test code only, no behaviour change.
- Building kUML now requires Node.js (`^20.19` or `>=22.12`) with npm, because `kuml-web` bundles its frontend
  with Vite during `processResources` (`npm ci`; network access on the first build). All CI, release and docs
  workflows set up Node 22 (the docs workflow moved up from Node 20, which is end-of-life), and on Windows
  Gradle starts npm through `cmd /c`. Dependabot now watches the `kuml-web` npm dependencies.
- `kuml-web` frontend dependencies updated by Dependabot (`@codemirror/view` 6.43.14, Vite 8.3.4,
  Playwright 1.64.1, plus transitive patch updates; osv.dev audit clean). The Playwright Docker images of the
  browser test moved to v1.64.1 with it, and a new `PlaywrightVersionSyncTest` keeps `@playwright/test` and
  the image tags in lockstep (a mismatch makes the container test fail with "Executable doesn't exist").

## [0.55.1] — 2026-10-12

### Added

**Resizable editor/preview split (kUML Desktop)**

In split view mode the divider between source editor and diagram preview can now be dragged
(minimum 15 % and 200 dp per pane), nudged with the arrow keys when focused (Shift for larger
steps, Home/End for the limits), and reset to 50/50 by double-click or Enter. The position is
saved with the other settings when the drag is released.

### Fixed

**JetBrains plugin: `NoSuchMethodError` risk on IntelliJ 2024.3 / 2025.1**

Built with Kotlin 2.4.10, `sequenceOf(def)` in `KumlScriptDefinitionsSource` compiled to a
single-element overload that the kotlin-stdlib bundled with older IDEs does not have. The
Marketplace gate (`verifyPlugin`) caught it before publishing, so no broken plugin shipped;
v0.55.0 therefore has no JetBrains plugin build. The call now uses `listOf(def).asSequence()`.
Everything else in v0.55.0 is unchanged.

**macOS installer and runtimes missing from v0.55.0**

Apple's notarization service rejected the uploads of v0.55.0 (HTTP 403: an account agreement had to be
renewed), so the release has no macOS DMG and no Darwin runtimes and the Homebrew tap stayed on 0.54.1.
The agreement is renewed; v0.55.1 is the first release to ship them again.

**kUML Desktop: sporadic `NoSuchElementException` when closing the AI provider settings**

`AiProviderSettingsState.awaitPendingWrites()` copied its queue of tracked writes with
`toList()`, which for exactly one element reads `size` and then `iterator().next()`; a write
finishing in between made `next()` throw. The queue is now snapshotted with `ArrayList(...)`.
This was also the sporadic CI failure of `AiProviderSettingsStateTest`; a stress test now guards it.
`WorkspaceState` takes an injectable I/O dispatcher (default `Dispatchers.IO`, no behaviour
change) so the select/save interleaving test is deterministic, and `SimulationSessionTest` tracks
its own sandbox-guard threads instead of JVM-global thread counts.

**kUML Desktop: tooltips on the toolbars show up again (and stay out of the editor and preview)**

Compose popups are not drawn over a heavyweight `SwingPanel`, and the editor and the Batik preview are
exactly that. After the previous tooltip fix the zoom, simulation, find and view-mode tooltips were
placed above or below their buttons, i.e. over those panels, and vanished. They now appear beside the
button inside the toolbar's own band (`tooltipEnd`/`tooltipStart`); `IconTooltipButton` requires the
placement explicitly and documents the restriction. `IconTooltipButtonPlacementTest` models the panel
and asserts the tooltip never touches it.

**kUML Desktop: tooltips no longer cover their own button**

The "Source" tooltip of the view-mode buttons in the status bar sat on top of the button it
describes. `TooltipPlacement.ComponentRect` takes `alignment` as the popup's position relative to the
anchor point, so `tooltipAbove()` (anchor = top edge, alignment = BottomCenter) put the popup *below* the
top edge, over the button; `tooltipBelow()` had the mirror-image mistake. Both now use the matching
alignment. `IconTooltipButtonPlacementTest` measures the placement in a headless Compose scene.

**kUML Desktop: the diagram preview can be moved and zoomed with the mouse**

The preview (a Batik canvas) only reacted to the arrow keys; its own mouse interactors hide behind
Shift/Ctrl+Shift chords. Dragging with the left button now pans, the mouse wheel / trackpad scroll
pans (Shift: horizontally), Ctrl or Cmd + wheel zooms around the pointer, and a double-click fits the
diagram to the window. Batik's Shift-drag pan and Ctrl+Shift zoom keep working. Applies to the editor
preview, the Knowledge Workspace viewer and the AI patch preview. `PreviewMouseNavigationTest` covers it.

**kUML Desktop: application icon is the official kUML logo**

The icon showed a differently proportioned `{k}` on a plain white square, which macOS then wrapped in its own
plate. It now uses the logo from `docs/images/logo.svg` (identical to the one on kuml.dev: `{k}` plus the
"kUML" wordmark) on a proper macOS icon tile; sizes below 64 px show the `{k}` alone because the wordmark is
unreadable there. `kuml-desktop/scripts/generate-app-icon.py` regenerates the `.icns`, `.ico` and `.png`.

**kUML Desktop: Help ▸ About now shows the version**

The About dialog showed no version, and the MCP server's `serverInfo` reported `dev`: the version was
read from the JAR manifest, which the packaged app does not carry. It now comes from a
`version.properties` resource that Gradle expands from the project version; `AppVersionTest` guards it.

## [0.55.0] — 2026-10-10

### Added

- **kUML Desktop: optional local MCP server** (Tools ▸ MCP server…). Off by default; when enabled it
  serves MCP over Streamable HTTP (POST `/mcp`) on `127.0.0.1` only, so an agent such as Claude Code
  can work on the script that is open in the running app. Seven live tools —
  `kuml_desktop_get_script`, `kuml_desktop_set_script` (optimistic concurrency via `baseRevision`;
  in-memory and undoable only, never saves), `kuml_desktop_render`, `kuml_desktop_validate`,
  `kuml_desktop_get_last_error`, `kuml_desktop_get_theme`, `kuml_desktop_set_theme` — plus the four
  stateless authoring tools (`kuml.describe`, `kuml.examples`, `kuml.generate`, `kuml.list_elements`).
  A non-modal notice with an "Undo" button appears whenever a client replaced the script. The dialog
  copies a ready-made `claude mcp add …` command; the token is never displayed.
- Security of the desktop MCP server: 256-bit bearer token stored in its own file with owner-only
  permissions (never in `settings.json`), constant-time comparison, strict `Host`/`Origin` checks
  (DNS-rebinding defence), `405` for everything but POST, 1 MiB body limit (also when chunked),
  request/response timeouts, a single script-evaluation slot, no logging of tokens or bodies. If the
  remembered port is taken at startup, the server moves to a free port and rotates the token.
- `kuml-mcp` now has a public API for embedding: `McpRequestHandler` (transport-independent JSON-RPC
  handler), `McpToolRegistry`, `McpTool`, `KumlAuthoringTools`, the JSON-RPC/MCP protocol types and
  optional tool `annotations`. The stdio server's wire output is unchanged.
- The packaged desktop runtime now includes the `jdk.httpserver` jlink module.

### Changed

- Dependency refresh: Gradle 9.8.1, Koog 1.3.0, Ktor 3.6.0, Compose Multiplatform 1.12.1, Kuiver 0.4.2,
  Coil 3.6.3, Kotest 6.2.5, JUnit 6.1.3, Logback 1.6.5, GraalVM native plugin 1.1.14, Gradle plugin-publish
  2.2.1, IntelliJ Platform plugin 2.19.0, Kotlin 2.4.10. Held back deliberately: Kotlin 2.4.20/2.4.21
  (break `kuml-codegen-reverse-kotlin` and the detekt analysis-API based `kuml-style-worker`) and
  JSqlParser 5.4 (changes FK constraint parsing, breaks `kuml-codegen-reverse-sql`).

### Fixed

**kUML Desktop (installierte App): Vorschau blieb leer, Statusleiste zeigte `java.lang.ExceptionInInitializerError`**

Die jlink-Runtime der gepackten Desktop-App (DMG/MSI/DEB/RPM) enthielt nur acht JDK-Module;
`jdk.unsupported` fehlte. Der Kotlin-Scripting-Stack braucht `sun.misc.Unsafe`, daher scheiterte
in der installierten App **jedes** Rendern — auch das Standardskript beim Start und das Öffnen
eines neu angelegten OKF-Workspaces. `./gradlew run` (volles JDK) und die CLI waren nicht
betroffen, weshalb der Fehler unbemerkt blieb. `kuml-desktop/build.gradle.kts` pinnt die
Runtime-Module jetzt explizit (`jdk.unsupported`, `java.scripting`, `java.management`,
`java.naming`, `java.net.http`, `java.sql`, `jdk.zipfs`), analog zur CLI. Regressionsguard:
`RuntimeModulesConfigTest`.

## [0.54.1] — 2026-09-12

### Fixed

**SVG-Kanten hatten keine adressierbare Element-ID — Klick-Selektion in kUML Portal traf nur Knoten, nie Kanten**

Alle Kanten-/Relationship-Renderer in `kuml-io-svg` wickeln ihre Ausgabe jetzt — analog
zu den Knoten-Renderern — in ein `<g id="…">` mit der stabilen Element-ID der jeweiligen
Relationship. Betroffen: UML-Assoziationen/-Generalisierungen/-Realisierungen/
-Abhängigkeiten/-Konnektoren/-Include/-Extend/-Links/-Aktivitätskanten/-Kommentarlinks
(zentral über `EdgeRendererDispatcher`), C4-Relationships und -Interactions (Dynamic
Diagram), BPMN Sequence-/Message-/Choreography-Sequence-Flows und Conversation-Links,
alle vier ERM-Notationen (Martin, Bachman, Chen — inkl. beider Diamond-Connector-Hälften
mit je eigener, kollisionsfreier ID —, IDEF1X inkl. Kategorie-Kanten), SysML-2-Kanten
(dispatcher-, adapter- und reine Fallback-Pfade) sowie Service-Blueprint-Verbindungen
(`33_Blueprint_PdV_Mitglieder-Journey.svg` ist das Referenzbeispiel dafür). IDs werden
konsequent über `xmlEscapeAttr` escaped. Reine Markup-Erweiterung ohne geometrische
Änderung — bestehende Renderer-Tests (Substring-Assertions) bleiben unverändert grün.

## [0.54.0] — 2026-09-12

### Added

**`kuml simulate` für BPMN-Prozessdiagramme (ADR-0015) — neue `TokenFlowEngine`**

Neues Modul `kuml-runtime-tokenflow` mit einer modellunabhängigen `TokenFlowEngine`,
die BPMN-2.0-Prozessdiagramme, UML-Activity-Diagramme und (über
`ActivityRuntimeSpec.toTokenFlowSpec`) SysML-2-ACT-Diagramme gegen dieselbe
Petri-Netz-artige Token-Flow-Semantik ausführt. `kuml simulate <script.kuml.kts>
<events.json>` erkennt BPMN-Prozessdiagramme automatisch und routet sie über die
neue Engine; `--process <id>` wählt einen Prozess aus, wenn ein Modell mehrere
deklariert, `--max-tokens` und `--time-budget-ms` begrenzen Token-Explosion bzw.
Laufzeit in zyklischen Modellen. Guard-Auswertung läuft ausnahmslos sandboxed
(`TimeLimitedGuardEvaluator`, kein Ausschalter — ADR-0015 Security-Fix B2).
Unterstützt werden EXCLUSIVE/PARALLEL/INCLUSIVE-Gateways (konvergierend,
divergierend, gemischt), Terminate-/Flow-Final sowie BPMN-Default-Flows
(`default="…"`-Attribut). Ein Sub-Prozess **ohne** eigenen Inhalt (collapsed) wird als
einzelner opaker Knoten ausgeführt; ein **expandierter** Sub-Prozess mit eigenem Inhalt,
Loop-Characteristics (Standard-/Multi-Instance-Loop) sowie Boundary Events werden dagegen
nicht ausgeführt — `kuml simulate` bricht mit einem `UNSUPPORTED_SUBPROCESS_CONTENT`/
`UNSUPPORTED_LOOP_CHARACTERISTICS`/`UNSUPPORTED_BOUNDARY_EVENT`-Fehler ab, statt die
fehlende Semantik still zu ignorieren und einen materiell falschen Lauf als Erfolg zu
melden. Die neue Engine emittiert dieselben `TraceEntry`-Varianten wie der bestehende
`ActivityRuntime`-Interpreter, sodass `BpmnTokenTimelineBuilder` und
`TraceFlavourDetector` ohne Änderung auch BPMN-Traces verarbeiten.

**Live-Simulation von Zustandsautomaten im kUML-Desktop-Editor** — neuer Menüpunkt
`Werkzeuge ▸ Simulieren` (Strg+R) für UML-Zustandsautomaten und SysML-2-STM-Diagramme.
Startet eine sandboxed Live-Sitzung direkt im Vorschau-Bereich: eine Werkzeugleiste
über dem Diagramm bietet Schritt/Automatisch-weiter/Zurücksetzen sowie eine Liste der
im aktuellen Zustand möglichen Events, eine Ablauf-Spalte rechts zeigt den Trace und
erlaubt Scrubben. Aktive Zustände werden per Live-DOM-Patch im bestehenden Batik-SVG
hervorgehoben (Zoom/Pan bleiben erhalten) statt bei jedem Schritt neu zu rendern.
Guard-Auswertung und Effekt-Ausführung laufen ausnahmslos über die bestehende Sandbox
(`TimeLimitedGuardEvaluator` + `SandboxEffectInvoker`), ohne Ausschalter. Ein geändertes
Skript während einer laufenden Sitzung zeigt ein Veraltet-Banner statt die Simulation
unbemerkt gegen ein anderes Modell laufen zu lassen.

`SvgRenderOptions.preparedHighlightVertexIds` (neu, `kuml-io-svg`) emittiert für jede
genannte Vertex-ID einen Highlight-Ring mit `visibility="hidden"` — für die Desktop-
Simulation gedacht, in statischen Ausgaben (`kuml render`, Export, Website, Handbuch)
nicht gesetzt. Das SysML-2-STM-Highlighting im SVG-Renderer schließt damit die bisherige
Lücke gegenüber dem UML-Zustandsautomaten-Pfad.

**OKF-Knowledge-Workspace-Dokumente im kUML-Desktop-Editor jetzt bearbeitbar** — bisher
rein lesbarer Markdown-Viewer, jetzt mit Lesen/Bearbeiten-Umschaltung (Segmented Control
oder Doppelklick, Esc zurück bei sauberem Puffer) direkt im selben `RSyntaxTextArea`-Editor
wie das einzelne `.kuml.kts`-Skript — inklusive Undo/Redo und Ctrl+F-Suche. `type:`- und
`title:`-Frontmatter sind eigene Kopfleisten-Steuerelemente (Dropdown über das volle
29-Typen-OKF-Vokabular bzw. Textfeld), die chirurgisch in den bestehenden Puffer spleißen
(`FrontmatterWriter`, neu in `kuml-docs:kuml-workspace`) statt YAML neu zu serialisieren —
Kommentare, unbekannte Keys und deren Reihenfolge bleiben dabei byteidentisch erhalten.

Speichern (Strg+S) läuft durch ein festes Save-Gate: `OKF-E-001` (fehlendes Frontmatter)
und `OKF-W-002` (unbekannter `type:`, hier immer blockierend statt nur Warnung) verhindern
das Schreiben — beide sind mit einem Klick im `type:`-Dropdown behoben, es gibt bewusst
keinen "Trotzdem speichern"-Knopf. `OKF-E-003`/`OKF-W-004`/`OKF-E-005` werden weiterhin als
Banner-Hinweis angezeigt, blockieren aber nicht. Geschrieben wird atomar (Temp-Datei im
selben Verzeichnis + Rename), mit einer neuen, sicherheitsgeprüften Schreib-Sperre
(`WorkspaceWriteGuard`, neu) gegen Pfad-Traversal, Symlink-Eskalation und das Schreiben
außerhalb der Workspace-Wurzel oder in unbekannte Dateien. Ein erfolgreicher Save
parst nur das gespeicherte Dokument neu und aktualisiert Dokumentenliste und
Cross-Link-Index (`WorkspaceGraphIndex`) rein im Speicher — kein erneuter Workspace-Scan,
kein zweites Trust-Gate.

### Changed

**Routine dependency/plugin updates (13 of 14 candidates from a full `dependencyUpdates` sweep)**

Bumped to the latest stable release: `ktor` 3.5.1 → 3.5.2, `kotest` 6.2.1 → 6.2.4,
`sqlite-jdbc` 3.53.2.0 → 3.53.4.0, `elk` (layout engine) 0.11.0 → 0.12.0, `coil`
3.5.0 → 3.6.1, `markdown-renderer` (multiplatform-markdown-renderer-m3) 0.43.0 →
0.45.0, `xtext-xbase-lib` 2.43.0 → 2.44.0, `eclipse-emf-ecore` 2.40.0 → 2.43.0,
`eclipse-emf-ecore-xmi` 2.40.0 → 2.41.0, the `graalvm-native` Gradle plugin/library
1.1.3 → 1.1.11, the `shadow` Gradle plugin 9.4.3 → 9.6.1, and the
`intellij-platform` Gradle plugin 2.17.0 → 2.18.1. Also re-verified and bumped
`detekt` 2.0.0-alpha.5 → 2.0.0-alpha.6, staying on the alpha K2/Analysis-API line
this repo deliberately pins to (see the comment above `detekt-api` in
`gradle/libs.versions.toml`) — the pinning rationale still holds unchanged.
`./gradlew clean check` passes across the whole monorepo (1984 tasks) with all
thirteen bumps applied.

**Bumped `kuiver` 0.3.0 → 0.4.1** — the breaking change flagged in the previous
(reverted) attempt is now migrated: `Kuiver` became immutable in 0.4.1 (only
`withNode`/`withNodes`/`withEdge`/`withEdges`/`withoutNode`/`withoutEdge`/
`rebuild{}` remain; the mutable `addNode`/`addEdge` pair moved to a new
`KuiverBuilder` class, which is also the `buildKuiver { }` lambda receiver — so
the node/edge construction loop in `KuiverGraphAdapter.toKuiver()` needed no
change beyond the position type below). The real fix is in
`KuiverGraphAdapter.layoutConfig()`, which previously mutated a bare `Kuiver()`
via `addNode`/`addEdge` — that no longer compiles, so it now builds the
positioned node list functionally and applies it via
`Kuiver().withNodes(...).withEdges(...)` (nodes before edges — `withEdge`/
`withEdges` validate that both endpoints already exist and throw
`IllegalArgumentException` otherwise). Also, `KuiverNode.position` changed from
`androidx.compose.ui.geometry.Offset` to `androidx.compose.ui.unit.DpOffset`;
both call sites in `KuiverGraphAdapter.kt` now convert the `LayoutResult`'s raw
pixel floats via `.dp` per axis. `KuiverViewer`'s `edgeContent` callback
(`source`/`target: Offset`) is unaffected — that stayed on `Offset` in 0.4.1, so
`EdgeContentDispatcher`, `GenericFallbackEdge`, `C4Edges`, `UmlEdges` and the UML
node-drawing Composables needed no changes. No other module in the monorepo
depends on `:kuml-renderer:kuml-kuiver`. `./gradlew clean check` verified green
across the whole monorepo.

**Major-version dependency/plugin updates (the remaining, higher-risk candidates from the same sweep)**

Bumped four dependencies that looked like they needed real migration work but turned
out to compile and test clean as-is: `koog`/`koog-agents` 1.0.0 → 1.2.0 (with
`koog-mcp`/`koog-google` following from `1.0.0-beta-preview7` to `1.2.0-beta` — the
AI executor, tool-calling, provider settings and desktop AI panel all exercise this),
`org.eclipse.lsp4j` 0.24.0 → 1.0.0 (`kuml-language-server`), the
`com.gradle.plugin-publish` Gradle plugin 1.3.1 → 2.1.1 (`kuml-gradle-plugin`'s
Gradle Plugin Portal publishing, `gradlePlugin { website/vcsUrl/tags }` DSL
unchanged across the major version), and `com.fifesoft:rsyntaxtextarea` 3.5.3 →
4.0.1 (the desktop DSL editor pane and its find controller). Also bumped
`org.apache.pdfbox:pdfbox` 3.0.2 → 3.0.8 (`plugin-renderer-pdf` example plugin,
patch-level within the 3.x line). `./gradlew clean check` verified green across the
whole monorepo (1984 tasks) with all five applied.

Two further "large jump" candidates from the sweep were investigated and found to be
**not independently actionable**: `io.github.oshai:kotlin-logging` (5.1.0 → 8.0.4 in
the report) and the `org.junit.platform:junit-platform-console/-launcher/-reporting`
family (1.13.4 → 6.1.3) are both purely transitive in this repo — neither is declared
in any `build.gradle.kts`/`libs.versions.toml`, and `KotlinLogging`/`io.github.oshai`
has no call sites anywhere in the codebase (kUML's own code logs through the SLF4J
facade directly, per the `logback-classic` comment in `gradle/libs.versions.toml`).
Both will move only as a side effect of bumping whatever pulls them in transitively
(`koog` for kotlin-logging; likely `graalvm-native`/JUnit BOM alignment for the
platform artifacts) — no standalone catalog entry to bump.

### Fixed

**`kuml-desktop`: OKF-Workspace-Speichern erzeugte auf macOS ein kaputtes `relativePath` (`WorkspaceStateEditingTest` deterministisch rot)**

`OkfDocumentWriter.save` reichte das von `WorkspaceWriteGuard.resolveWritable` kanonisierte
(`File.canonicalFile`, löst Symlinks auf) Zieldatei-Objekt sowohl im zurückgegebenen
`OkfWriteResult.Written.file` als auch für die Vor-Schreib-Validierung
(`OkfDocumentParser.parse(root = root, file = resolved, ...)`) weiter — während `root`
selbst nirgends kanonisiert wird. Auf macOS, wo `/var` ein Symlink auf `/private/var`
ist (u. a. der Standard-`TMPDIR`), driftet dadurch die kanonisierte Datei
(`/private/var/folders/.../doc.md`) vom nicht-kanonisierten `root`
(`/var/folders/...`) auseinander: `file.relativeTo(root)` findet die Datei nicht mehr
als einfaches Präfix und liefert einen `../../../../../../private/var/folders/...`-
Pfad statt `doc.md`. Der frisch re-geparste `OkfDocument` nach einem Speichern hatte
dadurch ein anderes `relativePath` als jedes andere Dokument in `documents`, was
Selektions-Identität, `graphIndex`-Backlinks und Puffer-Neuladen nach dem Speichern
korrumpierte — deterministisch reproduzierbar mit `./gradlew
:kuml-desktop:jvmTest --tests "*WorkspaceStateEditingTest*"` auf macOS, unabhängig von
System-Last. Der Sicherheits-Check selbst (`WorkspaceWriteGuard`) und der physische
Schreibvorgang (`writeAtomically`, weiterhin über den kanonisierten Pfad — TOCTOU-sicher)
bleiben unverändert; nur das an den Aufrufer zurückgegebene bzw. zur Validierung genutzte
`File`-Objekt zeigt jetzt wieder auf das ursprüngliche, mit `root` konsistente `target`.
Gefunden beim Pre-Release-`clean check` für v0.54.0, nicht durch die ursprüngliche
Review-/Security-Loop der Welle (die vermutlich auf einer Umgebung ohne
`/var`→`/private/var`-Symlink lief).

**Worker-Pool-Shutdown konnte Kind-JVMs des Skript-Sandbox-Pools leaken**

Worker-Pool-Shutdown: Kind-JVMs des Skript-Sandbox-Pools konnten unter Last überleben,
wenn ein Worker exakt im Moment des Herunterfahrens ersetzt wurde. Der Shutdown beendet
jetzt zuverlässig jeden Worker-Prozess.

**`OclGuardEvaluator` (STM-Guard-Pfad) hatte dieselben Fail-Open-Lücken wie zuvor `ActivityGuardEvaluator`**

Der vorherige Fix für `ActivityGuardEvaluator` (siehe „`!`-negierte Guards auf dem
Activity-/BPMN-Pfad waren stiller toter Code" weiter unten) schloss `<>`/`!=`-Vergleiche
gegen eine fehlende Variable nur auf dem Activity-/BPMN-Pfad. Der ältere STM-Guard-Pfad
(`dev.kuml.runtime.OclGuardEvaluator`) hatte dieselbe Fail-Open-Klasse auf **beiden**
internen Auswertungswegen: `vars.missing <> 1` bzw. `vars.missing != 1` mit nie gesetzter
Variable `missing` evaluierte bisher zu einem vertrauenswürdigen `true` (`null <> 1` bzw.
`null != 1`) und die Transition feuerte auf Daten, die der Event-Stream nie geliefert hat —
identisch für `event.x`-Punktnavigation und Bare-Identifier-Schreibweise. Ein Vergleich
gegen einen Funktionsaufruf (`audit() != 1`) war aus demselben Grund betroffen: der AST-
Evaluator löst jeden `FunctionCall` unbedingt zu `null` auf.

Der bereits für den Activity-Pfad implementierte kurzschluss-bewusste
Fehlende-Variable-Check (`GuardAstTaint.referencesUnresolvedVariable`, jetzt aus
`ActivityGuardEvaluator` heraus in ein gemeinsames `dev.kuml.runtime.internal`-Objekt
extrahiert statt ein zweites Mal dupliziert zu werden) läuft jetzt auch auf dem AST-Pfad
von `OclGuardEvaluator`; der Legacy-OCL-Fallback nutzt jetzt `OclExpressions.evaluateTracked`
statt der ungetrackten `evaluate`, sodass ein `true`-Ergebnis, das auf einer fehlenden
`env`-Variable beruht, zu `GuardResult.Failed` herabgestuft wird statt vertraut zu werden.
Ein `false`-Ergebnis bleibt unverändert vertrauenswürdig (sichere Richtung), und
`&&`/`||`/`and`/`or`/`implies` bleiben kurzschließend — `isVip || spendOver1000` feuert
weiterhin bei `isVip = true`, auch wenn `spendOver1000` nie gesetzt wurde.

Zusätzlich schließt `OclGuardEvaluator.evaluate` jetzt dieselbe Vertrags-Lücke, die
`ActivityGuardEvaluator` bereits hatte: ein `StackOverflowError` aus einer sehr langen
`&&`/`and`-Verkettung sowie eine `InterruptedException` und beliebige unchecked
`RuntimeException`s aus `OclEvaluator` (z. B. `x->includes()` ohne Argument,
`x->forAll(1)` ohne `v | …`-Lambda) werden jetzt als `GuardResult.Failed` statt als
durchschlagende Exception behandelt — relevant, weil `OclGuardEvaluator` an mehreren
Stellen ungesandboxt direkt hängt (`StateMachineRuntime`-Default, `RunSessionManager`,
die MCP-`RuntimeSessionManager`, `TraceReplayer`).

Klarstellung: `vars.x <> null` bzw. `vars.x != null` als „ist X gesetzt?"-Idiom bleibt von
diesem Fix unberührt — ein Vergleich gegen `null` liefert bei fehlendem `x` weiterhin
`false` (nicht `true`), also `GuardResult.False`, und bei gesetztem, nicht-null `x`
weiterhin `true`. Die Failed-Herabstufung greift nur, wenn die fehlende Variable ein
`true`-Ergebnis erzeugt hätte (z. B. `vars.x <> 1` mit fehlendem `x`) — genau der Fall, den
dieser Fix schließt. `<> null`/`!= null` behandeln „fehlt" und „ist gesetzt, aber `null`"
gleich (`false`) und können die beiden Fälle daher nicht unterscheiden — `oclIsUndefined()`
schafft diese Unterscheidung ebenfalls nicht, denn es liefert `receiver == null` und ist
damit für beide Fälle gleichermaßen `true` (`not vars.x.oclIsUndefined()` ist folglich exakt
äquivalent zu `vars.x <> null`). Dieses OCL-Subset hat keinen Operator, der „nie gesetzt"
von „auf `null` gesetzt" trennt; wer das braucht, muss ein eigenes Sentinel-Feld modellieren
(z. B. eine zusätzliche boolesche Variable wie `vars.cancelReasonProvided`).

**Achtung, Breaking Change im spiegelbildlichen Idiom**: Das gilt **nicht** symmetrisch für
`vars.x = null` bzw. `vars.x == null` (und damit auch für `not (vars.x <> null)`) als „ist X
*nicht* gesetzt?"-Idiom — hier liefert ein fehlendes `x` genau das `true`-Ergebnis, das
dieser Fix abfängt: Vor diesem Fix war `vars.x = null` mit fehlendem `x` `GuardResult.True`,
jetzt ist es `GuardResult.Failed`. Ein Modell mit
`guard = "vars.rejectionReason = null"`, das bisher feuerte solange nie ein
Ablehnungsgrund gesetzt wurde, feuert nach diesem Upgrade nicht mehr — es entsteht nur noch
ein `GuardWarning` im Trace, kein Fehler, der sofort auffällt. Bestehende Guards mit diesem
Muster müssen auf `vars.x.oclIsUndefined()` umgestellt werden, um das ursprüngliche
Verhalten (fehlend **und** explizit-null gelten beide als „nicht gesetzt") zu erhalten.

**TokenFlowEngine (ADR-0015) — Security-Review-Nachbesserungen**

Ein Security-Review dieses Branches fand fünf offene Punkte im neuen `TokenFlowEngine`
und den damit verbundenen ACT-Aufrufstellen, alle behoben:

- `kuml trace replay` (`TraceReplayCommand.runActivityReplay`) war die einzige der vier
  ACT-Ausführungsstellen, die noch den ungesandboxten Default-`ActivityGuardEvaluator`
  nutzte und weder `--sandbox` noch `--guard-timeout-ms` kannte. Sandboxing ist hier jetzt
  unconditional (wie bei `RunSessionManager`/`RuntimeSessionManager`), ein neues
  `--guard-timeout-ms` tunt den Timeout.
- Ein expandierter BPMN-Sub-Prozess mit eigenem Inhalt, Loop-Characteristics oder ein
  Boundary Event fielen bisher stillschweigend auf einen einzelnen opaken Aktions-Knoten
  zusammen — `kuml simulate` lief den Happy Path und meldete Erfolg (Exit 0), obwohl die
  eigentliche Modelllogik nie ausgeführt wurde. `BpmnTokenFlowAdapter` meldet das jetzt als
  harten `UNSUPPORTED_SUBPROCESS_CONTENT`/`UNSUPPORTED_LOOP_CHARACTERISTICS`/
  `UNSUPPORTED_BOUNDARY_EVENT`-Fehler statt eines materiell falschen Erfolgs.
- Ein INCLUSIVE-Diverge ohne passenden Guard und ohne Default-Edge verwarf den Token still,
  ohne Warnung oder Laufzeitsignal. Die `NO_DEFAULT_BRANCH`-Warnung von `TokenFlowSpec.validate()`
  deckt jetzt auch INCLUSIVE ab (bisher nur EXCLUSIVE), und `kuml simulate` hat ein neues
  `--strict-guard-coverage`, das einen unabgedeckten EXCLUSIVE/INCLUSIVE-Split zu einem harten
  Fehler statt zum stillen Token-Verlust macht (`TokenFlowOptions.strictGuardCoverage` existierte
  bereits, war aber von der CLI aus nicht erreichbar).
- `--max-steps`, `--max-tokens`, `--time-budget-ms` und `--guard-timeout-ms` akzeptierten
  bisher jeden `Int`/`Long`-Wert einschließlich `0` und negativer Zahlen; ein extremer
  `--time-budget-ms`-Wert ließ die Nanosekunden-Umrechnung in `TokenFlowEngine.run`
  überlaufen und erzeugte eine widersinnige Abbruchmeldung. Alle vier Optionen validieren
  jetzt `>= 1` direkt beim CLI-Parsing; die Wall-Clock-Deadline wird zusätzlich
  überlaufsicher als Elapsed-Time (`nanoClock() - startNanos`) statt als absoluter
  Vergleich berechnet.
- Ein Guard-Timeout und eine Guard-Exception waren von einem legitim auf `false`
  ausgewertetem Guard nicht unterscheidbar — kein Trace-Eintrag, keine Warnung, kein
  eigener Exit-Code (`ExitCodes.SANDBOX_TIMEOUT` war deklariert, aber nirgends referenziert).
  `TokenFlowEngine` hat jetzt einen `guardResultListener`-Seitenkanal (bewusst außerhalb des
  `TraceEntry`-Formats, um `TraceFlavourDetector` nicht zu verwirren), über den
  `SimulateCommand` einen Guard-Fehlschlag als Warnung meldet und einen reinen
  Sandbox-Timeout auf `ExitCodes.SANDBOX_TIMEOUT` abbildet, statt ihn wie einen normalen
  Erfolg zu behandeln.

Zusätzlich als Härtung dokumentiert statt nur behauptet: `ActivityRuntime.restoreFrom`
lehnt jetzt einen Snapshot mit gesetztem `ActivityInstance.joinEdgeTokens` (nur vom
`TokenFlowEngine` geschrieben) mit einer `MigrationException` ab — die KDoc auf
`ActivityInstance.joinEdgeTokens` verwies bisher auf eine Absicherung, die nirgends
implementiert war.

**`!`-negierte Guards auf dem Activity-/BPMN-Pfad waren stiller toter Code**

`ActivityGuardEvaluator` (Activity-Runtime und `TokenFlowEngine` gleichermaßen) werteten
einen `!`-negierten Guard (`"!allow"`) auf **jedem** Eingabewert zu `false` aus, weil dieser
Evaluator ausschließlich das `dev.kuml.core.ocl`-Frontend nutzte, das `!` als Lexer-Fehler
behandelt — der Zweig war faktisch tot, egal was `allow` enthielt. Auf dem STM-Pfad
(`dev.kuml.runtime.OclGuardEvaluator`) funktionierte dieselbe Schreibweise bereits korrekt,
weil dieser Evaluator seit V2.0.20a zusätzlich ein typisiertes AST-Frontend probiert, das
`!` kennt. `ActivityGuardEvaluator` bekommt jetzt dieselbe Zwei-Frontend-Strategie (AST
zuerst, OCL-Legacy als Fallback) — betroffen waren u. a. das Order-Processing-Beispiel
(`!valid` → `CancelOrder`) und die CLI-Fixture `activity-decision.kuml.kts` (`!go`), die
beide bisher nie den negierten Zweig genommen hatten. Zusätzlich: ein echter Parse-/
Auswertungsfehler in einem Guard wird jetzt als `GuardResult.Failed` gemeldet statt still
als `false` — vorher war ein kaputter Guard von einem legitim falschen Guard nicht zu
unterscheiden, was genau diese Fehlerklasse unbemerkt bleiben lassen hat. Sichtbar wird das
allerdings nur auf dem `TokenFlowEngine`-Pfad (`guardResultListener` →
`GUARD_EVALUATION_FAILED`-Warnung von `kuml simulate`); auf dem `ActivityRuntime`-Pfad
bleibt ein `Failed` ohne jede Diagnoseausgabe. Die Zweigauswahl selbst ändert sich in
beiden Fällen nicht (`Failed` wählt wie `False` weiterhin keinen Zweig).

Zwei Review-Befunde an der neuen Zwei-Frontend-Strategie selbst wurden vor dem Merge noch
behoben: Erstens war `x != 1` bzw. `x != 'DONE'` mit **fehlender** Variable `x` fail-*offen*
statt fail-geschlossen — `ExpressionEvaluator`s nulltolerantes `==`/`!=` behandelt eine
fehlende Variable wie eine vorhandene-aber-`null`e, wodurch `!=` einen definiten (falschen)
`true` lieferte und die Kante feuerte, obwohl die Daten nie gesetzt waren. Ein `true`-Ergebnis
wird jetzt zusätzlich gegen die tatsächlich referenzierten Variablen geprüft und bei einer
fehlenden Variable verworfen (Fallback auf OCL, das `!=` mangels `!`-Unterstützung als
`Failed` meldet) — ein `false`-Ergebnis bleibt unverändert vertrauenswürdig, weil es ohnehin
die sichere Richtung ist. Zweitens fing der abschließende Catch in `evaluateViaOcl` nur vier
konkrete Exception-Typen ab; `OclEvaluator` wirft für einzelne Konstrukte (`x->includes()`
ohne Argument, `x->forAll(1)` ohne `v | ...`-Lambda) aber unchecked `NoSuchElementException`
bzw. `NullPointerException`, die daran vorbeiliefen und den Aufrufer abstürzen ließen — ein
abschließender `catch (ex: RuntimeException)` schließt diese Lücke.

Ein zweiter Review-Durchlauf deckte auf, dass der `<>`-Fix oben nur die Bare-Identifier-
Schreibweise (`x <> 1`) abdeckte: die im Handbuch dokumentierte Punkt-Schreibweise
(`vars.x <> 1`, `event.x <> 1`) navigiert stattdessen `OclExpression.Navigate` auf eine
`Map`-Receiver-Instanz, deren `map[prop]`-Zugriff für einen fehlenden Schlüssel genauso
still `null` liefert wie ein fehlender `env`-Eintrag — und blieb dadurch fail-*offen*, obwohl
Handbuch und KDoc `!=`/`<>` sowie Bare-Identifier/Punkt-Schreibweise ausdrücklich als
gleichwertig bewarben. `OclEvaluator` trackt jetzt auch einen fehlenden Map-Schlüssel bei
`Navigate` und beim `PropertyAccessor`-Fallback in `evalOperationCall` (deckt z. B.
`vars.getStatus() <> 'x'` ab). Zusätzlich war der Fehlende-Variable-Merker selbst nicht
ergebnis-relevanz-bewusst: `evalBinaryOp` wertete `and`/`or`/`implies` bisher eager aus (beide
Seiten immer), sodass ein legitim wahres `urgent or vip` fail-geschlossen als `Failed` endete,
sobald nur die niemals tatsächlich konsultierte andere Seite eine fehlende Variable
referenzierte. Die drei Operatoren werten jetzt lazy/kurzschließend aus — was nebenbei auch
näher an der OCL-2.4-Standardbibliothek-Semantik liegt (`false and invalid = false`,
`true or invalid = true`), analog zur bereits vorhandenen kurzschluss-bewussten Prüfung auf
dem AST-Dialekt (`ActivityGuardEvaluator.referencesUnresolvedVariableInBinary`).

**UML kennt Assoziationsklassen — kUML bisher nicht (ADR-0017, Welle D)**

UML 2.5 kennt die Assoziationsklasse (`AssociationClass`, §11.5.3) als Standardkonzept —
ein Modellelement mit echter Doppelnatur: gleichzeitig Klassifizierer (Attribute,
Operationen, Vererbung) und Beziehung (verbindet zwei Klassifizierer wie eine
Assoziation). kUML kannte dieses Konzept bisher nicht — per ADR-0017 ein Bug, keine
Nice-to-have-Erweiterung.

Formentscheidung: **ein Ding, ein Name, eine ID.** `UmlAssociationClass` implementiert
sowohl `UmlClassifier` als auch `UmlRelationship` (plus `Stereotypable`) direkt, statt
eine `UmlClass` mit einer separaten `UmlAssociation` plus einem synthetischen Link-Objekt
zu koppeln. Der Zwei-Objekt-Ansatz hätte demselben UML-Konzept zwei Identitäten im Modell
gegeben — zwei IDs, die auseinanderdriften können, und einen ungültigen Zwischenzustand
(Klasse ohne ihre Assoziation oder umgekehrt), den der Typ nicht ausschließt. Eine
API, die auf Maven Central veröffentlicht ist, sollte diese Redundanz nicht erst nach dem
ersten Release wieder entfernen müssen.

Registrierungs-Mechanik: dieselbe Element-ID steht **einmal** in `KumlDiagram.elements`
und erscheint im `LayoutResult` gleichzeitig als Knoten-ID (`nodes`) und als Kanten-ID
(`edges`) — zwei getrennte Maps, keine Kollision. Zusätzlich emittiert die Layout-Bridge
eine unsichtbare dritte Kante (ID-Suffix `#assocClassAnchor`) rein als ELK-Schwerkraft,
damit die Klassenbox in der Nähe ihrer Assoziationslinie platziert wird; der SVG-Renderer
überspringt unbekannte Kanten-IDs beim Zeichnen still, die Anker-Kante bleibt also
unsichtbar.

Notationsentscheidung für den Tether (die Verbindungslinie Klassenbox ↔ Assoziationslinie):
gestrichelt (`kuml-edge-dashed`, dieselbe CSS-Klasse wie der bestehende Notiz-Anker), kein
Pfeilkopf, kein Label, keine neue Theme-Konstante. Der Ankerpunkt auf der Assoziationslinie
ist der **Bogenlängen-Mittelpunkt** (`EdgeRoute.arcLengthMidpoint()`), nicht der mittlere
Wegpunkt-Index — ELK liefert orthogonale Routen mit stark ungleichen Segmentlängen, ein
Index-basierter Mittelpunkt würde bei jeder Layout-Änderung sichtbar springen. Der
Andockpunkt auf der Klassenbox ist der Rand-Schnittpunkt des Strahls von der Box-Mitte zum
Bogenlängen-Mittelpunkt (`Rect.borderIntersectionTowards(...)`), nicht die Box-Mitte selbst.
Beide Funktionen leben als einzige, geteilte Geometrie-Implementierung in
`kuml-layout-api/RouteGeometry.kt` — Klassenbox-Rendering und Assoziationslinie
(Navigability, Aggregationsraute, Labels) sind ebenfalls über gemeinsame Kernel
(`renderClassBox`, `renderAssociationLine`) mit `UmlClass`/`UmlAssociation` geteilt, keine
Duplikate.

Neu: `UmlAssociationClass` (`kuml-metamodel-uml`) mit geteilter `navigability()`-Ableitung
(dieselbe private Funktion wie `UmlAssociation.navigability()`); `associationClass(...)`-
DSL-Builder (`kuml-core-dsl`) mit drei Overloads (`UmlTypeRef`/String-ID/Klassifizierer-
Handle), vollem Klassen-Body (`attribute`/`operation`/`constraint`/`extends`/`implements`/
`stereotypes`/`layout`) und den beiden Assoziationsenden (`source { }`/`target { }`);
Drucker-Unterstützung in beiden Dialekten (`UmlModelDslPrinter`, `InterpreterUmlModelDslPrinter`
inkl. `DslInterpreter`); Layout-Bridge-Registrierung (`UmlLayoutBridge`,
`EndpointResolver`, `UmlContentSizeProvider` mit geteiltem `classLikeSize`-Kernel); volles
SVG-Rendering (Klassenbox, Assoziationslinie mit Welle-C-Navigability/Aggregationsrauten/
Labels, Tether-Pass). `StructuralValidator` erkennt jetzt auch bei Assoziationsklassen
hängende Endpunkt-Referenzen (`DANGLING_REFERENCE`).

Neue Tests: `AssociationClassModelTest`, `AssociationClassBuilderTest`,
`PrinterRoundTripTest`/`InterpreterPrinterRoundTripTest` (Assoziationsklassen-Fixtures,
inkl. TODO-Marker-Negativfall für < 2 Enden), `EndpointResolverTest`, erweiterte
`UmlLayoutBridgeTest`/`UmlContentSizeProviderTest`, `RouteGeometryTest`,
`UmlAssociationClassSvgTest`. `./gradlew clean check` grün über das gesamte Monorepo.

> [!warning] Breaking Change für Drittanbieter-Code (Quellcode-Ebene)
> `UmlRelationship` (`kuml-metamodel-uml/Relationships.kt`) und `UmlClassifier`
> (`kuml-metamodel-uml/Classifiers.kt`) sind öffentliche **sealed interfaces** in einem
> auf Maven Central veröffentlichten Modul. `UmlAssociationClass` ist ein neuer Subtyp
> beider — jedes erschöpfende `when (rel) { is UmlAssociation -> …; is UmlGeneralization
> -> …; … }` bzw. `when (classifier) { is UmlClass -> …; is UmlInterface -> …; … }` in
> Drittanbieter-Code (Plugins, Renderer-Erweiterungen, eigene Analysen) kompiliert nach
> diesem Update **nicht mehr** ("'when' expression must be exhaustive"), bis der neue
> Zweig ergänzt wird. Kein Laufzeit-Bug, kein binärer Bruch — reiner Kompilierzeit-Fehler
> beim nächsten Build gegen die neue Version. Betroffen sind nur `sealed` `when`-Ausdrücke
> ohne `else`-Zweig; Code mit `else -> …` ist unberührt. Migration: einen `is
> UmlAssociationClass -> …`-Zweig ergänzen (siehe `UmlAssociationClass`s KDoc für die
> Ein-ID-zwei-Rollen-Semantik).

**Ausdrücklich nicht in dieser Welle** — namentlich, nicht in einer Fußnote:

- **Codegen** (Java/Kotlin/TypeScript/C#/C++/Exposed, JPA-M2M, UML→ERM) — alle filtern über
  `is UmlClass` und überspringen eine Assoziationsklasse still, keine Fehlermeldung.
- **Kuiver-Rendering** (Klassenbox + Tether im Compose-Renderer) — `KuiverGraphAdapter`
  zeichnet für ein echtes Klassendiagramm heute **keine einzige** UML-Assoziationskante
  (die Edge-ID-Konvention `fromId + "--" + toId` passt auf keine reale Assoziations-ID,
  `Kuiver.addEdge` gibt still `false` zurück) — ein Kuiver-Zweig für Assoziationsklassen
  hätte also nur einen freistehenden Kasten ohne Linie erzeugt. Bewusst zurückgestellt bis
  zu einer eigenen Welle *„KuiverGraphAdapter: Edge-ID-Konvention reparieren"*.
- **Grid-Engine-Platzierung**: unter der Default-Layout-Engine für Klassendiagramme
  (`kuml.grid`) beeinflusst die unsichtbare `#assocClassAnchor`-Kante die Platzierung nicht
  (`GridPlacement.placeOnGrid` liest nur `graph.nodes`), und ein `RelativeConstraint`
  degradiert auf Slot (0,0), solange der Zielknoten noch nicht platziert ist — Assoziations-
  klassen ohne explizite `layout { }`-Hints landen daher an beliebiger Stelle, wirksam nur
  unter der ELK-Engine. Ein zweiphasiger Relative-Pass in der Grid-Engine ist als eigene
  Welle vorgemerkt (fixt nebenbei einen latenten Bug in jedem heutigen
  `layout { below(...) }`-Hint auf einen noch unplatzierten Knoten).
- N-äre Assoziationsklassen (> 2 Enden) — die DSL erzeugt sie nicht; Drucker/Bridge
  behandeln `ends.size != 2` defensiv (TODO-Marker bzw. reiner Knoten ohne Kante).
- `UmlMetaclass.AssociationClass` + Profil-/Stereotyp-Validierung — `AssociationClassBuilder`
  nutzt `UmlMetaclass.Class` als Kompromiss; ein eigenes Enum-Literal würde jeden `when`
  über `UmlMetaclass` zur Anpassung zwingen.
- EMF/UML2-Export, OCL-Navigation (`kuml-core-ocl`), MCP `list`/`describe`-Tools,
  LaTeX-Compartments (`UmlClassLatexRenderer` fällt auf `renderFallback` zurück — Box ohne
  Compartments, aber kein Absturz) — alle mit stillem `else`-Fallback, kein Fehler.
- Die bereits aus Welle C offene Kuiver-Aggregationsrauten-Lücke bleibt unverändert offen.

**UML-Assoziations-`navigable` wird jetzt von beiden Renderern respektiert (ADR-0017)**

Standard-Assoziationen (beide Enden navigierbar, der DSL-Default) werden ab sofort **ohne
Pfeilspitze** gezeichnet; bestehende Klassendiagramme im Vault, im kuml.dev-Playground und in
den Präsentations-SVGs ändern damit sichtbar ihr Aussehen. Bisher zeichneten sowohl
`kuml-io-svg` (`renderUmlAssociation`) als auch `kuml-kuiver` (`AssociationEdge`) unbedingt
einen offenen Pfeilkopf am Zielende — unabhängig von `UmlAssociationEnd.navigable`, obwohl
die DSL, der Drucker (`source { navigable = false }`) und der EMF/UML2-Exporter dieses
Attribut längst vollständig unterstützen. Per ADR-0017 ist das ein Bug, kein Nice-to-have.

Fallmatrix (Ends-Zuordnung `ends[0]` = Source, `ends[1]` = Target, bestätigt über
`AssociationBuilder.build()` und die Kuiver-Edge-ID-Konvention `"sourceId--targetId"`):

- beide navigierbar (Default) **und** beide nicht-navigierbar → keine Pfeilspitze (kein
  UML-Kreuz-Glyph — bewusste Design-Entscheidung, siehe unten).
- genau ein Ende nicht-navigierbar → offener Pfeilkopf ausschließlich am navigierbaren Ende.
- Kollisionsvermeidung (SVG-Renderer): trifft ein Pfeilkopf am Quellenende auf eine
  Aggregations-/Kompositionsraute (beide werden am selben Punkt verankert), wird die
  Pfeilspitze um `DIAMOND_LEN` (16px, bestehende Konstante, keine neue) entlang der Kante
  nach innen versetzt statt unterdrückt.
- `NEITHER` (beide Enden nicht-navigierbar) wird **bewusst** wie `BOTH` behandelt — kein
  separates UML-Kreuz-Glyph, um eine seltene Modellierungssituation nicht mit einer neuen,
  mit Multiplizitätslabels kollidierenden Notation zu belasten. Modellierungsseitig ist
  `NEITHER` fast immer ein Fehler — eine `kuml validate`-Warnung dafür ist als Folgewelle
  vorgemerkt, nicht Teil dieses Fixes.

Neue geteilte Ableitung `UmlAssociation.navigability(): UmlNavigability` in
`kuml-metamodel-uml` — reine Semantik, keine Zeichenentscheidung; beide Renderer bilden sie
lokal auf ihre jeweilige Notation ab. Kuiver zeichnet weiterhin keine
Aggregations-/Kompositionsrauten (eigene, ältere Lücke, unverändert von diesem Fix) — der
Kollisionsfall betrifft daher nur den SVG-Renderer.

Neue/erweiterte Tests: `AssociationNavigabilityTest` (Metamodell, alle 4 Kombinationen +
Degenerate-Fälle), `AssociationArrowTest` (Kuiver, reine Funktion ohne Compose-Harness),
`UmlAssociationDecorationSvgTest` (5 neue Fälle inkl. Kollisionsnachweis). `./gradlew clean
check` grün über das gesamte Monorepo. Renderer-Validierungs-Routine durchlaufen, SVGs neu
ins Präsentations-Repo übertragen.

**Ausdrücklich nicht in dieser Welle**: Kuiver-Aggregations-/Kompositionsdiamanten (eigene
Lücke, eigene Welle), `kuml validate`-Warnung für `NEITHER`-Assoziationen.

**SysML 2 DSL completeness gap closed per ADR-0017 (3 known non-round-tripping data points, Wave B)**

`Sysml2DslPrinter`'s "Known non-round-tripping data" KDoc section documented three DSL-builder
gaps below the SysML 2 metamodel's actual capability (plus one printer-side parsing gap that
stays out of scope, see below) — per ADR-0017 those three count as bugs, not optional
enhancements. All three are now fixed:

- `isAbstract` is now settable on `attributeDef`/`portDef`/`connectionDef` — the three definition
  builders that previously lacked it (all other 9 definition types already had the parameter).
- `specializesId` is now available on all 12 definition builders (previously only `partDef`),
  mirroring the existing single, self-specific-specialization pattern exactly. More than one
  specialization or a foreign (non-self) `specificId` on a definition remains unreachable through
  the DSL by construction and still surfaces as a `// TODO` when hand-crafted data forces it
  (same defensive-fallback treatment the printer already gives a dangling `IbdDiagram` owner id
  or `ExecutionSpecificationUsage` lifeline id) — no longer documented as a DSL completeness gap
  in the printer's KDoc, since it can no longer occur via normal DSL use.
- 8 of the 21 `Sysml2Usage` subtypes gained DSL constructors: `actorUsage`/`useCaseUsage`/
  `requirementUsage`/`stateUsage`/`actionUsage`/`activityPartitionUsage`/`lifelineUsage`/
  `constraintUsage`, each with an object-taking overload and an `…ById(...)` id-only sibling,
  mirroring the existing `transition`/`controlFlow`/`objectFlow` pattern. `IncludeUsage`/
  `ExtendUsage` remain intentionally unsupported — their diagram-level edges
  (`UcDiagram.includeById`/`extendById`) are the DSL-supported path for that relationship.

`AttributeUsage.defaultExpression` remains the one documented gap — it is a printer-side
`UnitValue` string-parsing limitation, not a missing DSL capability, and stays out of scope.

New/updated tests across `Sysml2DslTest` and `Sysml2DslPrinterTest`, plus an extended real-script-
host round-trip in `ScriptSerializerTest` exercising `isAbstract` and the new `actorUsage(...)`
constructor. `./gradlew clean check` passes across the monorepo.

**C4 DSL completeness gap closed per ADR-0017 (5 known non-round-tripping fields, Wave A)**

`C4DslPrinter`'s "Known non-round-tripping fields" KDoc section documented five DSL
gaps below the C4 metamodel's actual capability — per ADR-0017 those count as bugs,
not optional enhancements. All five are now fixed:

- `c4Model(name, description, block)`'s `description` parameter is now actually
  read by `C4ModelBuilder` and stored on `C4Model.description`.
- `containerInstance(name, containerId)` no longer drops `containerId` — `C4Container`
  gained a new `instanceOf: ElementId?` field, and the printer now round-trips it as
  `containerId = <var>.id` (referencing the original container's freshly regenerated
  id at script-eval time, since ids are not user-pinnable in the C4 DSL). The
  `containerInstance(...)` return-value limitation (still `Unit`, so an instance still
  cannot be a relationship/diagram endpoint) remains open; a partial relationship-subset
  diagram (a coarse `showRelationships` boolean can't express "some but not all"
  relationships) remains a separate, undocumented-until-now edge case out of scope for
  this wave.
- `C4CodeElement` (C4's optional Code level) now has a DSL entry point:
  `ComponentScope.codeElement(name) { … }`, nested inside `component { }`. `C4Component`
  gained a `codeElements: List<ElementId>` field mirroring the existing
  container/component parent-list pattern. No C4 diagram type currently *shows* code
  elements (C4 conventionally renders the Code level with UML class-diagram notation,
  not a dedicated C4 diagram) — out of scope for this wave.
- `DeploymentNodeScope` now extends `LayoutHintsScope`, so `layout { … }` (grid
  col/row/span/pinned hints) is available inside `deploymentNode(...)` / `node(...)`,
  matching `PersonScope`/`SoftwareSystemScope`/`ContainerScope`/`ComponentScope`.
- `ContainerDiagramBuilder`/`ComponentDiagramBuilder` gained `include(vararg elements: C4Element)`,
  mirroring `SystemContextDiagramBuilder`'s existing pattern — lets a diagram pull in
  specific external systems/persons/containers the coarse `show*`/`exclude()` flags
  can't reach on their own. `C4DslPrinter`'s reconstruction logic for these two
  diagram types was rewritten to use it: it now reconstructs *exactly* whenever the
  referenced elements genuinely exist in the model, falling back to a `// TODO` only
  for a truly dangling/non-existent element reference (or one whose variable can't be
  resolved for `include(...)`).

`C4DslPrinter`'s top-level print order now always emits persons/software systems
before deployment nodes (stable sort, relative order preserved within each group) —
required so a `containerInstance(...)`'s referenced container variable is always
already assigned by the time it's read, avoiding a `lateinit`
`UninitializedPropertyAccessException` in the generated script. Along the way, a
pre-existing bug surfaced by the new, more thorough round-trip test: a top-level
`C4DeploymentNode` was printed as a bare `c4vN = deploymentNode(...)` assignment with
no matching `val`/`lateinit var` declaration (only *nested* child nodes can be
`lateinit`-predeclared) — the generated script failed to compile with an unresolved
reference whenever a root deployment node's variable was ever assigned at all. Fixed
by giving top-level deployment nodes their own fresh `val $varName = ` declaration,
mirroring how `person`/`softwareSystem` are already printed.

New/updated tests across `C4ModelBuilderTest`, `LayoutHintsTest`,
`ContainerDiagramBuilderTest`, `ComponentDiagramBuilderTest`, `C4DslPrinterTest`, and
the real-script-host round-trip in `ScriptSerializerTest` (now also exercises
`description`, `containerInstance`, `codeElement`, and deployment-node `layout {}` in
one non-trivial model). `./gradlew clean check` passes across the monorepo.

**Implemented `C4DslPrinter` and `Sysml2DslPrinter`, closing the two `ScriptSerializer` TODO stubs**

The desktop AI agent could not write C4 or SysML 2 model changes back into the editor —
`ScriptSerializer.toDsl()` returned only a `// TODO V3.0.26` comment for `AnyKumlModel.C4`/
`.Sysml2`, so any agent edit to those two model kinds vanished instead of appearing in the
script. Both model kinds now round-trip through a real printer, mirroring the existing
`UmlModelDslPrinter`. `C4DslPrinter` (new, `kuml-core-dsl`,
`dev.kuml.c4.dsl.print`) reconstructs the nested Person/SoftwareSystem/Container/Component/
DeploymentNode structure — including a `lateinit var` hoisting scheme for container/component
references that only exist inside their enclosing DSL lambda — and all six C4 diagram types:
SystemContext/SystemLandscape/Deployment/Dynamic reconstruct exactly, while Container/Component
diagrams are best-effort (the builder only exposes coarse `show*`/`exclude()` flags, no
per-element `include()`) with a `// TODO` fallback when the reachable reconstruction doesn't
match the original element set bit-for-bit. `Sysml2DslPrinter` (new, `kuml-metamodel-sysml2`,
`dev.kuml.sysml2.dsl.print`) reconstructs all 12 definition types (with explicit `id =`, since
unlike C4 the SysML 2 DSL preserves ids) and all 8 diagram types exactly via `includeById(...)`;
`PartDefinition`/`LifelineDefinition`/`ActivityPartitionDefinition` are always bound to a `val`
so the three DSL calls that need an object reference (`ibd(owner =)`, `executionSpec(lifeline =)`,
`actionDef(partition =)`) can always resolve one. Both printers document their known
non-round-tripping fields in their class KDoc (e.g. `C4Model.description` is accepted but never
stored by the builder; `AttributeUsage.defaultExpression` has no public parser back from its
spec-form string) rather than silently dropping data — every unreachable field becomes a visible
`// TODO` comment in the printed script. Verified with new `C4DslPrinterTest`/
`Sysml2DslPrinterTest` unit tests plus two new `ScriptSerializerTest` cases that round-trip a
non-trivial model through the real `KumlScriptHost` compiler. `AgentRunner` still uses
`KumlToolRegistry.forUml()` (not `.full()`) — switching to a C4/SysML2-aware tool registry is an
explicit follow-up, deferred because the Container/Component diagram best-effort gap means an
agent editing one of those two diagram types could still see a stale preview.

**`kuml-jetbrains-plugin`: JetBrains Marketplace publish was blocked by an internal-API verifier failure (0.51.0–0.53.0)**

`KumlMarkdownCodeFenceProvider` implemented `org.intellij.plugins.markdown.extensions.CodeFenceGeneratingProvider`
— an interface (and, as of IDE build 262, `@ApiStatus.Obsolete`) `@ApiStatus.Internal` — to render
`kuml` fenced code blocks in the built-in Markdown preview. Every Marketplace submission since 0.51.0
failed the Plugin Verifier with an `INTERNAL_API_USAGES` problem on all six `recommended()` IDE builds
(243 through 262), which blocks upload outright; the CI publish step also had no `verifyPlugin` gate,
so this went unnoticed at release time. Replaced with `MarkdownBrowserPreviewExtension` (the sanctioned,
non-internal extension point): the standard `<pre><code class="language-kuml">` fence now stays in the
preview DOM, and a bundled bridge script (`kuml-markdown-preview.js`) finds it, sends its source to the
IDE over the JCEF `BrowserPipe`, and swaps in the rendered SVG the IDE side computes — same visual
result, same theme/name/width attribute handling, same error/empty containers. Along the way: a plain
Java class (`KumlBrowserPipeRequestHandler`) implements `BrowserPipe.Handler` instead of a Kotlin
`object : ... { }` expression, because Kotlin synthesizes a forwarding override for the interface's
*other*, untouched default method (`messageReceived`, removed entirely on IDE build 262+) even when only
`processMessageReceived` is overridden — that synthetic override was itself a second, separate
`COMPATIBILITY_PROBLEMS` verifier failure (an unresolved-method `invokespecial`, confirmed via `javap`),
only found once the internal-API problem was fixed and `verifyPlugin` could run cleanly enough to surface
it. `./gradlew :kuml-jetbrains:kuml-jetbrains-plugin:verifyPlugin` now passes (exit 0) against all six
`recommended()` IDE builds with zero internal-API and zero compatibility-problem findings. Two
pre-existing, non-blocking findings remain unchanged and are explicitly out of scope for this fix: the
`supportsKotlinPluginMode` compatibility warning (the verifier appears not to read optional config-file
fragments — `kuml-kotlin-support.xml` already declares it) and a `ReadAction.compute(ThrowableComputable)`
deprecated-API usage on IDE builds 261/262 introduced by the new PSI lookup (informational only, does not
fail verification). The release workflow's `publish-jetbrains-plugin` job now runs `verifyPlugin` before
`publishPlugin` in the same `clean` invocation, so a future internal-API/compatibility regression fails
CI instead of silently reaching the Marketplace queue.

Three defects in the new bridge itself were found and fixed during review, all of them in the
fence-identity path the browser and the IDE have to agree on:

- **A rendered fence's `<pre>` is now hidden in place instead of being removed from the DOM.** The
  ordinal the browser sends is a count over the live `pre > code` set, while the IDE side counts over
  the pristine PSI — removing each fence as it rendered made the two counts diverge by exactly the
  number of already-rendered fences, so from the second render pass onward *every* ordinal was wrong
  and the content-match fallback was silently load-bearing for correctness.
- **`resolveFence` no longer falls back to the positional guess when nothing matches by content.** That
  fallback returned another fence's `(infoString, source)` pair, and the `source` half is what actually
  gets rendered — so a fence could display a *different* fence's diagram. Reachable whenever the preview
  DOM lags the PSI (mid-typing debounce), where the browser legitimately sends a source no PSI fence
  matches yet. It now returns `null`, and the caller renders the browser's own source under the default
  info string: worst case is the default theme/name for one pass, never someone else's diagram.
- **Every accepted render request now produces exactly one response.** An unexpected failure was
  swallowed with no reply, and the bridge script skips a fence while its in-flight request still matches
  its content — so a single failure left that fence permanently blank, with no retry and no error shown.
  Unexpected failures now render an error container, and the in-flight marker is cleared on every
  terminal path.

### Changed

**`kuml-jetbrains-plugin`: size-stable placeholder while a Markdown preview fence renders**

Since the `MarkdownBrowserPreviewExtension` rewrite above, a `kuml` fence's raw
`<pre><code class="language-kuml">` source stayed visible in the preview until the render
response arrived, then got swapped for the (usually much taller) rendered SVG — a visible
layout jump on every render, including on every keystroke while editing a fence. The bridge
script (`kuml-markdown-preview.js`) now hides the raw fence and inserts a blank, size-stable
placeholder (`.kuml-diagram-placeholder`, styled via a new bundled `kuml-markdown-preview.css`
injected through `MarkdownBrowserPreviewExtension.styles`) as soon as the render request is
successfully posted to the IDE — reserving either the height this exact fence's last successful
render measured, or a fixed 240px default for a fence that has never rendered yet. No spinner: a
static "Rendering kUML diagram…" hint fades in only if the render takes longer than 150ms, so the
common case (a small diagram rendering well under that) never shows any placeholder text at all,
just holds its reserved height for an instant. If posting the request itself fails (broken message
pipe), the raw fence source is left untouched, matching the existing graceful-degrade behavior.
Only a genuinely successful diagram render (never an error/empty container) updates the
remembered height, so a fixed error doesn't get penalized with the wrong placeholder size on its
next render.

## [0.53.0] — 2026-08-25

### Security

**macOS Keychain credential misrouting — cross-provider API key leakage (fixed)**

On macOS, `kuml-desktop`'s API-key vault stored every cloud provider's key under
the *same* Keychain item, differing only by a cosmetic `-l`/label attribute.
Measured empirically: `security find-generic-password -a $USER -s dev.kuml.ai
-l "OpenAILLMProvider" -w` returned the **Anthropic** key with exit code 0 — the
label is not evaluated as a search predicate by `find-generic-password`, only
the (account, service) pair is. Consequently, saving a second provider's API
key silently overwrote the first provider's item, and reading any provider's
key actually read whichever single item happened to be stored — an API key
could be sent to a completely different provider's endpoint than the one it
was entered for. Fixed by folding the key into the Keychain *service* string
itself, so each provider now gets its own independent (account, service)
identity; verified against the real macOS Keychain (not just mocked) via a
shared cross-backend contract test suite. **If you have used the AI Providers
dialog on macOS before this release, please re-enter your API keys** — a
neutral notice in the dialog also flags this automatically when a leftover
shared-service item is detected. Also fixed in the same pass: `security
add-generic-password -w` requires its value on stdin *twice* (password +
confirmation) when stdin is not a real terminal; the vault previously wrote it
once, which could silently store an empty secret.

### Fixed

- **AI panel token-usage counter always showed 0/0/$0.0000** — `AgentRunner` never read
  the real per-turn token counts Koog already exposes on `Message.Assistant.metaInfo` for
  every provider (openai/anthropic/google/ollama/gonka), so the footer's `↑{in} ↓{out}` /
  `≈ ${cost}` display was permanently stuck at zero regardless of actual usage. Fixed by
  emitting `AgentEvent.TokenUsage` with the real counts after every completed turn; a
  missing/null count (which can happen per-provider on any given response) is now treated
  as "unknown, skip this turn's accounting" rather than silently counted as zero.
  Local-provider (Ollama) cost correctly continues to show $0.00 — that was already
  correct, only the token counts were broken.

- **Theme changes had no visible effect until the next keystroke** — the only
  render trigger lived inside the editor's document listener, so switching
  themes, toggling the new watermark, or opening the app (before ever typing)
  rendered nothing until the user typed something. In `ViewMode.DIAGRAM` mode
  the editor isn't even mounted, so a theme switch there was permanently
  inert. All render-relevant inputs (script, theme, watermark) now flow
  through one reactive derivation, so every change (including the very first
  render of the welcome script) applies immediately.
- **View ▸ Theme listed two theme names that did not exist** (`dark`,
  `blueprint`) — an artifact of the theme registry not yet being populated
  when the menu bar was first built; selecting them silently fell back to the
  default theme. The engine now initializes before the menu bar is built, and
  the fallback list only names the one theme guaranteed to exist.
- **Blueprint/Journey-Map diagrams ignored the active theme** — the desktop
  render pipeline's Blueprint branch never passed `theme` through, always
  falling back to the plain theme regardless of the selected one.
- **Undo/Redo could act on a disposed editor** after switching to
  `ViewMode.DIAGRAM` and back — the handle was never cleared on unmount.

### Added

**Desktop UX polish — compact toolbars, anchored tooltips, watermark toggle, inline find**

- **Enter sends, Shift+Enter inserts a newline** in the AI panel's input field
  (previously Enter always inserted a newline, so sending required going for
  the mouse) — a hint line under the field documents both. Known limitation:
  during active IME/CJK composition, Enter still confirms the composition
  rather than sending, per this Compose Desktop version's public API.
- **Compact 32/18 icon buttons** for the zoom strip, view-mode segmented
  control, and the new find bar — previously an 18 dp icon sat inside a full
  48 dp Material3 hit target. Dialog action buttons (Save/Discard/Close etc.)
  are unchanged; only frequent, low-consequence toolbar controls were tightened.
- **Tooltips anchor to their button** instead of following the mouse cursor,
  and no longer sit under the cursor blocking the click they describe.
- **View ▸ Sprache and View ▸ Theme now mark the active choice** with a radio
  button, matching the existing View ▸ Ansichtsmodus submenu.
- **Opt-in "Powered by kUML" watermark** (View ▸ Wasserzeichen) — off by
  default, matching the CLI's `kuml render` default. Applies to the live
  preview and to SVG/PNG export uniformly. Known gap: Blueprint/Journey-Map
  diagrams cannot show the watermark yet (same renderer limitation the CLI has
  documented since V3.1.24).
- **Inline incremental find** (Edit ▸ Suchen / Ctrl+F) — a slim bar below the
  editor (never a Compose overlay on top of it — the editor is a heavyweight
  Swing component) with next/previous match, case-sensitivity toggle, and a
  clear "no match" indicator. Escape closes it and leaves the caret at the
  last match.

**AI Providers dialog — configure providers, models and API keys without editing JSON**

`kuml-desktop`'s AI panel had no UI for provider configuration: enabling a cloud
provider, changing its default model, or storing/removing its API key all
required hand-editing `ai-settings.json`. A new **AI Providers…** dialog
(reachable from the `AI` menu and from a new **Providers…** button in the panel
header itself) now covers all of it — enable/disable per provider, pick a
default provider and default model (a dropdown for OpenAI/Anthropic/Google, a
free-text field for Ollama/Gonka since both accept any locally-resolved model
id), and save/change/delete each cloud provider's API key. Every change is
persisted immediately; there is no separate Apply/OK step.

A privacy-mode switch frames the whole dialog: while it's on, only local
providers are selectable. Turning it **off** requires a one-time confirmation
that names the concrete consequence ("your prompts, your model content and the
diagrams derived from them will be sent to the selected cloud provider and
processed there") rather than a generic "Are you sure?"; turning it back on
never asks. A small "Private" badge appears in the panel header whenever
privacy mode is active.

The dialog also closes a real crash source: enabling a cloud provider without
ever storing an API key for it used to bring down the *entire* AI executor on
the next message — not just that provider — because `KumlAiExecutor.fromSettings()`
builds every enabled provider's client up front. The dialog now enforces the
same invariants the executor implicitly requires (every enabled provider is
known and either local or has a stored key, `defaultProvider` always stays
inside the enabled set, every enabled provider has a resolvable default
model) before persisting, so this class of self-inflicted crash can no longer
happen through the UI.

Review-loop fixes on top of the initial implementation: reloading settings
after the dialog closes now also picks up a pure default-model change for a
still-enabled provider (previously only a change of *which* providers were
enabled was noticed, so retyping Ollama's or Gonka's model in the free-text
field silently had no effect until the app was restarted); a dynamic-catalog
cloud provider (Gonka) whose checkbox looked clickable but was silently
dropped the instant it was checked (no resolvable default model — Gonka's
model catalog is network-hosted, so kUML has no safe built-in default) now
shows a **"needs a model first"** lock reason and stays disabled until a
model is entered, instead of reverting with no explanation; every settings
mutation the dialog triggers is now serialized through a `Mutex` so two
overlapping dialog callbacks (e.g. a checkbox toggle and a default-provider
radio click a moment apart) can no longer race and silently drop one of the
two changes; and a hand-corrupted `ai-settings.json` no longer crashes the
dialog on open — it self-heals to defaults instead, matching this feature's
own documented self-healing behaviour for the merely-stale (not corrupt) case.

**Real tool-calling in the desktop AI panel**

The AI panel's "direct" (non-orchestrated) agent path used to decode a patch
from the LLM's text output but never actually execute any tool against the
open diagram — and the editing context used to ground the LLM was built once
per session from an always-empty model instead of the diagram actually open
in the editor, so every turn after the first operated on stale/empty context.
Both are fixed: the panel now does real tool-calling against the same tool
registry the orchestrated path uses, in a bounded round loop, and re-seeds
its editing context from the current script before every turn.

**Real app icon, Source/Split/Diagram view toggle, and a live Ollama model list**

- `kuml-desktop` finally has its own app icon (derived from the `{k}` brand
  mark) instead of falling back to a generic Java icon — the `.icns`/`.ico`
  bundling this needed had been silently absent since V3.2.x.
- A new View ▸ Ansichtsmodus toggle (also `Cmd`/`Ctrl`-1/2/3) switches between
  seeing only the script source, a split source+diagram view, or only the
  rendered diagram — persisted across restarts.
- The Ollama model dropdown now queries Ollama's own `/api/tags` endpoint for
  the models actually installed locally, instead of showing a static,
  potentially-wrong suggestion list.
- The zoom toolbar uses real icons instead of raw text glyphs.

### Fixed

**AI panel crashed on every message sent — missing Main-dispatcher module**

Sending any message in the AI panel threw `IllegalStateException: Module with
the Main dispatcher is missing` and crashed the panel. Root cause:
`kuml-desktop`'s runtime classpath never declared `kotlinx-coroutines-swing`,
the module that registers a `MainDispatcherFactory` for `Dispatchers.Main` —
Compose Desktop ships its own internal UI dispatcher but does not register
one for kotlinx-coroutines. `kuml-desktop` now depends on
`kotlinx-coroutines-swing` at runtime, matching the version already pinned
for `kotlinx-coroutines-core`.

**AI panel crashed with "Key was already used" during multi-round tool calls**

Ollama's tool-call ID is a hash over `toolName:content:index`, which collides
across separate rounds of a multi-round tool loop when arguments are
structurally similar — `AgentRunner` previously used that provider-supplied ID
directly as the Compose `LazyColumn` key, so two colliding tool-call entries
crashed the UI. The key is now always a locally-generated UUID; the raw
provider ID is kept only as an optional diagnostic field.

**Logging actually works now — an SLF4J backend is finally shipped**

kUML's code logs through the SLF4J facade, but no module ever shipped an SLF4J
provider. Every run therefore printed `SLF4J(W): No SLF4J providers were found.`
and silently discarded *all* log output — including `kuml ai`'s warning that API
keys are being stored in plain text because no OS keystore was available.
`kuml-desktop`, `kuml-cli` and `kuml-mcp` now ship `logback-classic`.

All log output goes to **stderr** in every module — stdout stays reserved for the
CLI's rendered output/structured JSON and for the MCP server's JSON-RPC protocol.
`kuml-desktop` additionally writes a size-and-time-rolled log file next to its
settings (`…/kUML/logs/kuml-desktop.log`, 5 MB × 7 days, 50 MB cap, directory
restricted to owner-only where POSIX permissions are available).

Third-party HTTP/AI loggers (Ktor, Koog, AWS Smithy, ELK) are pinned to `WARN` so
that raising kUML's own verbosity never turns on request/response body logging,
which would expose `Authorization` headers.

New environment variable `KUML_LOG_LEVEL` controls kUML's own log verbosity
(default `WARN` for `kuml-cli`/`kuml-mcp`, `INFO` for `kuml-desktop`'s log file).
Third-party HTTP/AI loggers are intentionally pinned to `WARN` regardless of
this setting.

Out of scope for this change: `kuml-web` has the identical root cause
(slf4j-api without a provider) but is deferred to a follow-up wave.

Note on convention: the vault-wide Kotlin logging convention prescribes
`kotlin-logging` over direct `org.slf4j.LoggerFactory` use. kUML's existing (7)
log call sites all predate this change and use `org.slf4j.LoggerFactory`
directly; this wave ships the missing backend without migrating those call
sites (kotlin-logging is itself only an SLF4J facade, so the backend fix is
identical either way) — a `kotlin-logging` migration is left to its own,
separate wave.

## [0.52.0] — 2026-08-20

### Added

**`kuml-ai`: Gonka as a new built-in LLM provider**

The kUML AI assistant (`kuml-desktop`'s AI panel, and `kuml ai` on the CLI) now supports
[Gonka](https://gonka.ai), a decentralized, blockchain-based AI-compute network with an
OpenAI-compatible API, as a fifth built-in provider alongside OpenAI, Anthropic, Google, and
Ollama — via [`koog-gonka`](https://github.com/betschwa/koog-gonka)
(`de.betchvaia:koog-gonka`), a Koog `LLMClient` implementation for Gonka now published on Maven
Central.

Gonka is wired the same way the other cloud providers are: it requires an API key (Gonka's
Broker endpoint), is treated as a cloud provider under kUML's privacy mode (blocked by default
under `privacyMode = true`, exactly like OpenAI/Anthropic/Google — Gonka dispatches prompts to
decentralized, network-selected compute hosts, not the user's own machine), and its model
catalog stays dynamic rather than a static table, matching how Ollama's locally-pulled models are
handled, since there's no fixed, verifiable list of models the network hosts at any given moment.

Only Gonka's API-key (Broker) authentication is supported. Gonka's own wallet-based signing
protocol isn't production-ready upstream yet, so kUML doesn't expose it as an option.

## [0.51.1] — 2026-08-18

### Fixed

**JetBrains plugin: eliminated a Marketplace-verifier "deprecated API" finding on the diagram export dialog**

No user-visible behavior change — this is a build/verification-hygiene fix. The plugin's export dialog
(`KumlExportAction.export`) built its `FileSaverDescriptor` using the platform's 3-arg vararg constructor,
which IntelliJ 2025.1+ marks `@Deprecated` in favor of a non-vararg 3-arg overload introduced in that
generation. The plugin's compile-time IntelliJ Platform SDK is bumped from 2024.3 to 2025.1.7.2 (latest
2025.1 patch) and the descriptor is now built reflectively, preferring the new constructor when the
running platform has it and falling back to the old one otherwise — verified via `javap` against both
platform generations' actual class files that the fallback path exactly matches the previously-shipped
constructor call, so behavior on any supported IDE is unchanged.

`sinceBuild` stays `"243"` (IntelliJ 2024.3+): the reflective fallback keeps the plugin fully functional
on IDE versions predating the new constructor, so there was no reason to drop support for them just to
silence a build-time warning.

## [0.51.0] — 2026-08-18

### Added

**JetBrains plugin: kUML diagram preview in Markdown and AsciiDoc documents**

`kuml` fenced code blocks (` ```kuml `) in the Markdown preview and `[source,kuml]` listing blocks
/ `kuml::path.kuml.kts[]` block macros in the AsciiDoc preview now render as inline SVG diagrams,
directly in IntelliJ's built-in preview panels — no separate `kuml render` step needed while
writing docs. Both support `theme`/`name`/`width` attributes, gutter actions (export SVG/PNG/TeX,
copy SVG, copy source), Kotlin syntax highlighting inside the block body, and a shared SHA-256/
LRU-50 render cache so the same script+theme combination only ever renders once regardless of
which preview surface asked for it.

Markdown integrates via IntelliJ's `CodeFenceGeneratingProvider` extension point. AsciiDoc has no
equivalent hook — the official AsciiDoc plugin exposes only an HTML-panel-provider EP — so
integration instead wraps the stock JCEF preview panel and rewrites the HTML Asciidoctor produces,
matching parsed `[source,kuml]`/`kuml::` blocks against the rendered markup via decoded-HTML-entity
comparison so it works regardless of which (if any) `source-highlighter` is configured — verified
directly against the real AsciidoctorJ engine bundled in the AsciiDoc plugin, including its own
default `source-highlighter=coderay`, which HTML-escapes quotes differently than the unhighlighted
default and would otherwise silently fail to match any script containing a string literal. Both
the Markdown and AsciiDoc integrations are optional plugin dependencies (`<depends optional="true">`
on `org.intellij.plugins.markdown` / `org.asciidoctor.intellij.asciidoc`) — kUML still loads and
its Kotlin-script preview keeps working normally on IDEs that have neither installed.

`kuml::` macro paths are resolved and containment-checked against the `.adoc` file's directory
(or the project root) before any file is read, rejecting `..` escapes, absolute paths outside the
project, and `http(s):`/`file:`/`ftp:` targets — including symlink-escape attempts, via
`toRealPath()` re-checking whenever the resolved target actually exists on disk, so a symlink
placed inside the allowed tree can't point a `kuml::` reference at an arbitrary file elsewhere on
the machine.

**`kuml validate` / `kuml.validate`: new default-on named-arguments style check**

Both the CLI's `validate` subcommand and the MCP `kuml.validate` tool previously only validated a
submitted script's *evaluated model* (OCL constraints, structural checks, ERM constraints) — never
the script's own source style. This project has long required named arguments for every call to a
kUML-owned function/constructor with more than one parameter (CLAUDE.md: "Named Parameters —
PFLICHT", enforced on kUML's own source at build time since the `RequireNamedArguments` Detekt rule),
specifically because it makes LLM-authored kUML scripts more reliable — but a script submitted
through `validate` got no such check at all, even though it calls the exact same DSL functions.

`validate` now runs that same check against the submitted script's actual source text and reports
every positional-argument call to a `dev.kuml.*` function/constructor as an error — `valid=false`
and CLI exit code 5, same as an OCL violation, on by default. The exemptions match the build-time
rule exactly: single-parameter calls, `vararg` parameters, operator/infix functions, and a block-
DSL's trailing lambda argument are never flagged.

The check runs in a new, disposable child-process worker (`:kuml-style-worker`) rather than
in-process: the Kotlin Analysis API session it needs cannot share a classpath with the
`kotlin-compiler-embeddable` already loaded for script evaluation without a `NoSuchMethodError` at
session-build time, and an in-process isolated classloader leaks a non-daemon thread that would
hang `kuml-mcp`'s long-lived server process forever. The worker never executes the analyzed script
— only static symbol resolution — so it intentionally runs without kUML's usual OS-level sandbox
(there is no code-execution trust boundary to cage here), guarded instead against resource
exhaustion: the same script-length cap the DSL-evaluation path already enforces, and a concurrency
ceiling (`KUML_STYLE_WORKER_MAX_CONCURRENT`, default 4) so a burst of concurrent `kuml.validate`
calls can't fork-bomb the host.

## [0.50.0] — 2026-08-12

### Fixed

**`kuml.render` (MCP): hardcoded `PlainTheme()`, ignoring the `kuml` brand-theme default used everywhere else**

v0.20.5 made `kuml` (navy/gold/off-white brand colours) the default theme "across CLI, Web/Server
(Obsidian auto mode), Gradle plugin, and Desktop" — but `kuml-mcp`'s `RenderTool`/`McpRenderPipeline`
were never updated and kept instantiating `PlainTheme()` directly, with no `theme` parameter on the
`kuml.render` tool at all. Every diagram rendered through an MCP client (Claude Desktop, Cursor,
etc.) came back black-and-white while every other surface had already switched to brand colours.

`kuml.render` now accepts an optional `theme` argument (same layering as the CLI: explicit argument
> built-in default `"kuml"`) and defaults to the brand theme when omitted or blank. An unknown theme
name throws a structured `McpToolException` (`KUML-MCP-E-RENDER-UNKNOWN-THEME`) listing the
registered themes instead of surfacing as a generic internal error. `"theme": "plain"` restores the
previous black-and-white output exactly.

This is a visible output change for existing MCP clients: renders that previously came back
black-and-white now come back in brand colours by default.

**Text overflow across renderer: edge labels and several node types only sized boxes by connected-edge count, never by their own content**

Found live: a Lapis-Cloud README diagram (SysML 2 STM) showed action text overflowing state
boxes, and a separate edge-label overflow was flagged as a related bug. Root-caused into a whole
bug class — several node/edge renderers in `kuml-io-svg` draw text with no width clamp while the
matching `kuml-layout-bridge` sizer computes box size independently; wherever the two drift, text
overflows.

Fixed the specific report plus every other instance of the same pattern found by a full audit:

- `Sysml2EdgeRenderer.emitText()` — long edge/transition labels now word-wrap onto multiple lines
  (`EDGE_LABEL_WRAP_CHARS = 40`) instead of drawing one unbounded-width line; also fixes classic
  UML state-machine transitions, which reuse this renderer.
- New `sysml2WidenForLabelOverhang` — pure SysML 2 diagrams (BDD/IBD/UC/REQ/STM/ACT/PAR) now get
  the same canvas-widening safety net classic UML STATE/ACTIVITY diagrams already had, so a long
  label can't run past the outer frame.
- `UmlLayoutBridge`, `C4LayoutBridge`, `ErmLayoutBridge`, `ErmChenLayoutBridge`,
  `ErmIdef1xLayoutBridge`: default `sizeProvider` switched from a fixed `SizeProvider.constant()`
  to the already-existing content-aware provider. Previously only `kuml-cli` opted into
  content-aware UML class sizing explicitly — every other pipeline (`kuml-web`, `kuml-desktop`,
  `kuml-gradle-plugin`, `kuml-mcp`, `kuml-ai-tools`, `kuml-docs/*`, `kuml-widget-compose`) silently
  rendered fixed 160×80 boxes regardless of content. Highest-impact fix: `kuml-mcp`/`kuml-ai-tools`
  are the surfaces most likely to see long LLM-generated class/attribute names.
- SysML 2 `Sysml2LayoutBridge`: ACT action boxes, UC actors/use-cases, SEQ lifeline header boxes,
  and PAR constraint boxes are now content-aware (previously fixed-size regardless of name/
  expression/parameter length); IBD boxes gained the edge-fan puffer STM/UML boxes already had.
- BPMN task/sub-process/call-activity labels now get a `textLength`/`lengthAdjust` clamp when they
  would exceed the box's DoS-capped `MAX_TASK_WIDTH`. BPMN sequence-flow condition labels switched
  to the shared halo-label pattern (readability) and an arc-length-aware midpoint (previously an
  array-index midpoint that could land off-center on multi-waypoint routes).

Verified: `kuml-layout-bridge` + `kuml-io-svg` `jvmTest` green, full `kuml-vault-examples-tests`
render suite green (all diagram types, all themes), `./gradlew clean check` green.

## [0.49.0] — 2026-08-07

### Fixed

**`kuml-codegen-m2m-exposed`: attribute defaults and enum `CHECK` constraints were never emitted, only left as comments**

Follow-up to the FK-naming-agreement fix in v0.48.0: once that fix let a downstream consumer's
Testcontainers-based CI (a real Postgres+PostGIS container) actually reach further down its table
list, it immediately caught two more pre-existing gaps in `ErmExposedEmitter` — every
`ErmAttribute.default` was left as a `// TODO default = "..."` comment instead of a typed
`.default(...)` call, and every `ErmDataType.Enum`-derived `CHECK` constraint was left unemitted
entirely (only a `// Note: N check constraint(s) ... not emitted` comment), both silently
disagreeing with what `ErmSqlEmitter`'s DDL actually declares.

`ErmExposedEmitter` now renders a typed `.default(...)` for `Boolean`/`Integer`/`Real`/`Decimal`
and non-sanitized-literal `Enum` attributes (`Varchar`/`Text`/date-time/`Uuid`/`Json`/`Custom`/
externally-retrofitted-enum defaults keep the safe TODO-comment fallback — there is no way to
safely infer a typed literal for those). Every `Enum`-typed attribute now also gets its
auto-derived `CHECK` constraint emitted via `Table.check(name) { col.inList(EnumType.entries) }`,
named to match Postgres's own auto-naming for the SQL side's anonymous `CHECK`
(`<table>_<column>_check`) — the same rationale `ermDefaultForeignKeyConstraintName`'s `fkName`
fix already established for foreign keys.

`sanitizeEnumConstantName` moved to a new shared `dev.kuml.erm.model.ErmEnumNaming`
(`kuml-metamodel-erm`), alongside a new `ermEnumNeedsCustomMapping(values)` predicate, so both
emitters answer "does this enum need `customEnumeration`'s `dbValue`/`fromDb` mapping" from one
source of truth instead of duplicating the logic — the same pattern that already prevented the FK
constraint name from silently diverging.

**Also fixed**: for an enum needing `customEnumeration`'s sanitizing (e.g. a literal like
`"NOT_APPLICABLE"` isn't a valid Kotlin identifier), Exposed 1.3.1's schema-diff
(`MigrationUtils.statementsRequiredForDatabaseMigration`) cannot recognize a default value
round-tripped through `customEnumeration`'s `toDb` lambda — verified empirically against a real
Postgres container that it keeps proposing a `SET DEFAULT`/`DROP DEFAULT` statement regardless of
whether the `Table` object declares a matching `.default(...)` or not. `ErmSqlEmitter` now skips
the DDL-level `DEFAULT` clause for exactly these columns too (`ermEnumNeedsCustomMapping(values)
== true`), keeping both emitters in agreement (neither declares a default) rather than a DB
default Exposed's own tooling can never confirm the generated `Table` object actually matches.

Added regression coverage matching the precedent `ErmSqlExposedFkAgreementTest` already set:
`ErmSqlEmitterTest` (a customEnumeration-needing enum default skips the DDL `DEFAULT` clause, a
plain enum default keeps it) and `ErmToExposedTransformerTest` (the auto-derived enum `CHECK` is
emitted with the Postgres-matching constraint name; a customEnumeration-needing default still
falls back to the TODO comment while its `CHECK` is emitted normally).

## [0.48.0] — 2026-08-06

### Fixed

**`kuml-codegen-m2m-exposed`: generated `reference()`/`optReference()` calls silently disagreed with the FK constraints `kuml-gen-sql` actually writes to the database**

`ErmSqlEmitter` (`kuml-gen-sql`) and `ErmExposedEmitter` (`kuml-codegen-m2m-exposed`) both derive
a foreign key's constraint name and referential actions from the same `ErmModel`, but never
agreed on how. `ErmSqlEmitter` named constraints `fk_<table>_<column>` and correctly omitted
`ON DELETE`/`ON UPDATE` clauses for `ReferentialAction.NO_ACTION` (an omitted clause *means*
`NO ACTION` on Postgres/MySQL/H2 — the SQL-standard default). `ErmExposedEmitter` left
`fkName`/`onDelete`/`onUpdate` off the generated `reference()`/`optReference()` call entirely for
that same `NO_ACTION` case, which meant Exposed itself computed its *own*, different, defaults at
runtime: `fk_<table>_<column>__<targetcolumn>` naming, and `RESTRICT` as the Postgres dialect's
default reference option — not `NO_ACTION`. A downstream consumer's Testcontainers-based CI (a
real Postgres container, migrated with the generated DDL) caught this the first time anything
actually compared the migrated schema against the compiled `Table` objects via Exposed's own
`SchemaUtils.statementsRequiredToActualizeScheme`; no kUML test had ever done that comparison
before, since each emitter's tests only asserted its own output in isolation.

Extracted the shared naming convention into `ermDefaultForeignKeyConstraintName` in
`kuml-metamodel-erm` (the single source of truth `ErmSqlEmitter` already used, now used by both
emitters) and made `ErmExposedEmitter` always pass `fkName`, `onDelete`, and `onUpdate` to
`reference()`/`optReference()` explicitly — including the `NO_ACTION` case, which now renders
`ReferenceOption.NO_ACTION` instead of omitting the arguments. Added
`ErmSqlExposedFkAgreementTest`, a golden-model test that renders one `ErmModel` through both
emitters and asserts they agree on every FK's constraint name and referential actions — no live
database required, guarding against this exact class of drift recurring. Existing
`ErmToExposedTransformerTest`/`UmlToExposedViaErmChainTest` assertions updated for the new,
always-explicit argument shape.

This changes `ErmExposedEmitter`'s output, not `ErmSqlEmitter`'s — the direction confirmed safe
for existing consumers with already-migrated databases: the new explicit `fkName` values match
what `ErmSqlEmitter`'s DDL already names those constraints (and always has), so no rename
migration is needed anywhere this generator's SQL output has already been applied.

## [0.47.0] — 2026-08-05

### Fixed

**Chocolatey package: `kuml` installed successfully but was uncallable — no shim was ever created**

`chocolateyInstall.ps1` assumed Chocolatey auto-shims `.bat` launchers the same way it does
`.exe` files — it doesn't. Chocolatey's automatic shim generation only ever considers `.exe`
files it finds under `tools\`; `.bat`/`.cmd` launchers are never picked up without an explicit
`Install-BinFile` call. As a result, `choco install kuml` reported success and deployed every
package file correctly, but left `C:\ProgramData\chocolatey\bin\` empty — no `kuml` command
existed anywhere on `PATH` after a clean install. Confirmed via `chocolatey.log`: not a single
`shimgen.exe` invocation occurred during install.

Added explicit `Install-BinFile` calls in `chocolateyInstall.ps1` for `kuml.bat` and, where
present, `kuml-mcp.bat`/`kuml-lsp.bat`, plus matching `Uninstall-BinFile` calls in
`chocolateyUninstall.ps1` so the shims are torn down again on uninstall like any other
Chocolatey package. Went through the standard review-loop + security-loop pipeline; both
independently flagged the same minor issue (unnecessary `-ErrorAction SilentlyContinue` risking
a masked removal failure on uninstall), fixed before merge.

## [0.46.0] — 2026-08-01

### Fixed

**`kuml-jetbrains-plugin`: hard `org.jetbrains.kotlin` dependency prevented the plugin from loading on any IDE without the Kotlin plugin**

`plugin.xml` declared `<depends>org.jetbrains.kotlin</depends>` unconditionally. The IntelliJ
Platform refuses to load a plugin at all if a hard `<depends>` target is missing, so on WebStorm,
PyCharm, GoLand, Rider, CLion, DataGrip, and RubyMine — none of which bundle the Kotlin plugin —
kUML failed to install with "Plugin kUML requires plugin org.jetbrains.kotlin to be installed".
That blocked not just the genuinely Kotlin-dependent features but also the file icon and the
live split-view SVG preview, both of which work purely off the `.kuml.kts` filename and the
external `kuml` CLI with no Kotlin-plugin API at all.

Split `plugin.xml` into two descriptors. `plugin.xml` now declares only
`com.intellij.modules.platform` as a hard dependency, plus the Kotlin-plugin-free extensions
(file icon, split editor, settings page, live templates, export notifications). A new
config-file fragment, `META-INF/kuml-kotlin-support.xml`, is referenced via `<depends
optional="true" config-file="kuml-kotlin-support.xml">org.jetbrains.kotlin</depends>` and is
loaded by the platform only when the Kotlin plugin is actually present; it holds
`scriptDefinitionsSource` plus `supportsKotlinPluginMode` and every extension bound to
`language="kotlin"` (external annotator, structure view, folding, completion, rename) —
including four classes (`KumlAnnotator`, `KumlStructureViewBuilderProvider`,
`KumlFoldingBuilder`, `KumlCompletionContributor`, `KumlRenameHandler`) that have zero
`org.jetbrains.kotlin.*` imports and move solely because their `language="kotlin"` extension-point
registration cannot resolve without the Kotlin plugin present. Only
`KumlScriptDefinitionsSource` genuinely needs Kotlin classes at load time.

Result: the plugin now installs and runs on every IntelliJ-Platform IDE. Script recognition,
completion, structure view, folding, rename, and inline diagnostics continue to activate
automatically wherever the Kotlin plugin is present; the file icon and split-view preview now
also work where it is not. `KumlPluginDescriptorTest` was extended to assert the descriptor split
and guard against the Kotlin-bound extensions being re-merged into `plugin.xml` in the future.
Pure descriptor change — no Kotlin source file under `src/main/kotlin/` was touched, and
`build.gradle.kts`'s dependency block (`bundledPlugin`, exclusions) is unchanged, since
`optional="true"` is a runtime descriptor concern, orthogonal to compile-time dependencies.

## [0.45.0] — 2026-07-30

### Changed

**`kuml-ai-tools`: `PatchValidator`'s RENDER phase is now pluggable, with no unsafe default**

`PatchValidator`'s RENDER phase (an optional, off-by-default smoke-render pass over an applied
patch) previously had an implicit default renderer (`RenderSmokeCheck`) with no size cap and no
timeout — appropriate for a trusted, single-user desktop/CLI caller, but a silent
denial-of-service trap for any future server-side caller validating untrusted, multi-tenant input.

`renderSmokeStrategy` is now a nullable constructor parameter with **no safe default** (it still
defaults to `null`, but that default is no longer usable together with `renderSmokeEnabled =
true`). Constructing `PatchValidator(renderSmokeEnabled = true)` without an explicit
`renderSmokeStrategy` still compiles, but now fails fast with `IllegalArgumentException` at
construction time, instead of silently falling back to the unbounded renderer. Trusted single-user
callers that want the old behavior back opt in explicitly via the new `PatchValidator.desktop(...)`
factory. Server-side callers inject their own DoS-hardened `RenderSmokeStrategy` (new `fun
interface`) instead — e.g. one that enforces a model-size cap and a render timeout before the
RENDER phase ever runs.

This is a runtime-breaking change for any caller that previously relied on the implicit default —
old call sites still compile, but throw the first time they execute. Replace
`PatchValidator(renderSmokeEnabled = true)` with `PatchValidator.desktop()`.

### Fixed

**`kuml-core-expr`: `OclLikeExpressionParser` could crash with a stack overflow on deeply nested input**

The recursive-descent parser had no nesting-depth limit: attacker-controlled input with enough
chained `!`/unary `-`, nested parentheses, or nested function-call arguments threw an uncaught
`StackOverflowError` — an `Error`, not an `Exception`, so it propagated straight through every
caller's `catch (_: Exception)`, including `tryParse`/`tryParseEffects`. Added a `MAX_NESTING_DEPTH`
of 200 enforced during parsing, well above any realistic `SandboxPolicy`'s own expression-depth
limit (16 for `Strict`, 64 for `Permissive`), so legitimate input is unaffected.

**`kuml-ai-tools` / `kuml-runtime-sandbox`: expression/guard/action-body strings had no upfront length bound before parsing**

`TypeCheckPatchChecks` and `SandboxValidator` handed raw strings straight to the expression parser
with no length check first — a very long string could burn CPU in the parser before any other
validation ran. Added an upfront length check (new `ViolationKind.EXPRESSION_TOO_LONG`) against
`SandboxPolicy.maxStringLength`, rejecting oversized input before parsing starts.

## [0.44.0] — 2026-07-29

### Added

**`InterpreterUmlModelDslPrinter` — a UML model-to-DSL printer targeting the interpreter dialect**

`UmlModelDslPrinter` emits UML class-diagram DSL text in the compiler dialect (string-ID
relationships, `stereotypes += "..."`, etc.), which `InterpreterScriptEvaluator` — the
execution-free, sandboxed-by-construction DSL evaluator — cannot parse back: its lexer has no `+`
token at all (a single stereotype anywhere fails the whole script, not just that element), and
every relationship builder requires a `val`-bound classifier reference, never a string ID. A
consumer that needs to serialize a `KumlModel` back to DSL text and keep it evaluable through the
interpreter (rather than a real, heavier Kotlin compiler) had no printer that produced compatible
output.

`InterpreterUmlModelDslPrinter` closes this gap: a two-pass printer (every classifier declared as
a `val` first, then every relationship/comment referencing those `val`s) that correctly handles
circular and self-referential structures, with a fully documented, tested boundary of exactly
which fields survive the interpreter's stricter grammar. Relationships (generalization,
realization, dependency, association) and attribute types round-trip via `val` references.
Several fields are always dropped on read-back, matching the interpreter's own grammar limits:
stereotypes and parameter/return-type classifier references are dropped silently (no representable
syntax exists for either); enum/interface `visibility`, grid layout hints, attribute
`multiplicity`, constraint `kind`/`contextOperation`, parameter `direction`/`defaultValue`,
comment `id`, and every relationship `id` are also silently dropped. Only two cases get a visible
`// TODO` marker in the printed output: an out-of-scope `UmlPackage`, and a comment anchor beyond
the first. Round-trip fidelity for everything that *is* claimed to survive is proven against the
real `InterpreterScriptEvaluator`, not a mock.

### Fixed

**`InterpreterUmlModelDslPrinter`: deeply nested packages could crash the printer with a stack overflow**

`countNestedMembers` (used when printing an out-of-scope `UmlPackage`'s `// TODO` marker) recursed
one JVM call-stack frame per level of package nesting; a diagram with a deeply nested package chain
(confirmed: 200,000 levels) threw an uncaught `StackOverflowError`. Replaced with an iterative
worklist — memory use now scales with total member count, never with nesting depth.

**`InterpreterUmlModelDslPrinter`: many comments could make printing quadratically slower**

`printComments` re-scanned the full comment-link list once per comment (`O(comments × links)`),
confirmed near-quadratic in practice (10,000 comments × 10,000 links was the pathological case
tested). Replaced with a single up-front grouping pass (`O(comments + links)`).

## [0.43.0] — 2026-07-28

### Added

**Opt-in "Powered by kUML" watermark exposed through the `kuml-web` render API**

The CLI's `--watermark` flag (visible, theme-consistent "Powered by kUML" label, off by
default) had no equivalent on the `kuml-web`/`kuml serve` render API — a consumer of
that API (e.g. the Obsidian plugin's server render mode) had no way to opt into it.
`WebRenderPipeline` now threads a `watermark` parameter through every SVG-producing
branch (UML, C4, all SysML 2 diagram types, BPMN, ERM — mirroring the CLI's existing
support matrix; Blueprint is intentionally excluded, matching the CLI), exposed as
`RenderRequest.watermark` (default `false`) on `POST /api/render`.

### Fixed

**UML plain state-machine diagrams: long state names overflowing their box**

`renderUmlState` drew a simple state's name on a single non-wrapping line regardless of
length, and `UmlContentSizeProvider` had no branch for `UmlState` at all, so every
simple state fell back to a fixed 160×80 box — a name like "Antragsvorschlag
Eingereicht auf Agora-Platform" ran past the box's rounded border. Simple states now
wrap their name at word boundaries and vertically center the resulting text block; box
height grows to fit when needed. A single-line name renders byte-identical to before.
Composite states are unaffected (ELK already sizes those from their substates).

**UML state-machine diagrams: watermark rendered below/outside the frame**

Every other diagram type draws its outer frame via `SvgDocument.render`'s generic
`renderDiagramFrame`, which already grows to cover the watermark band added to the
canvas. Plain UML state diagrams draw their frame differently — the `UmlStateMachine`
is rendered as a layout group sized only to its own content — so with the watermark on,
"Powered by kUML" (positioned near the true canvas bottom) landed below that frame's
bottom edge instead of inside it. The state-machine frame now stretches to the same
edge clearance the generic frame uses whenever the watermark is on.

**UML activity diagrams: long guard labels overflowing the frame**

A decision edge's `[guard]` label (e.g. a long boolean condition) could run past the
diagram's left/right frame border — unlike state machines, which already widen their
frame for overhanging transition labels, nothing did the equivalent for activity
diagrams. Added the matching fix: the canvas widens (and content shifts) so a guard
label's estimated background rect always fits inside the frame.

**UML state-machine diagrams: back-edge lines and labels overlapping**

A state with several transitions looping back into it from below (e.g. multiple
distinct "reminder sent" transitions into the same waiting state) rendered with the
near-parallel return lines bunched only a few px apart, and their trigger-text labels
overlapping into illegible text. Two causes: ELK's edge-to-edge spacing for state
diagrams was too tight for many parallel back-edges (widened 36px → 56px), and —
the actual bug — back-edge labels had no collision detection at all, because the
overlap-clustering pass measured each edge's *natural* route midpoint instead of the
different, fixed point back-edges actually render their label at. Overlapping
back-edges now get properly detected and staggered like any other colliding label
group.

## [0.42.0] — 2026-07-27

### Fixed

**Chocolatey/Windows package size: deduped jars shared between kuml-cli, kuml-mcp, and kuml-lsp**

`kuml-mcp` and `kuml-lsp` are separate Gradle `application`-plugin installDist outputs,
each copied verbatim into the bundled image with their own full `lib/` — mostly
overlapping with the main CLI's, since all three depend on much of the same
`kuml-core-*`/`kuml-metamodel-*`/`kotlin-compiler-*` graph. The ~60 MB
`kotlin-compiler-embeddable-*.jar` alone was physically duplicated once for `kuml-cli`
and again for `kuml-mcp`. Found investigating a Chocolatey moderation notice for the
v0.40.0 `kuml` package: `kuml-runtime-0.40.0-windows-x86_64.zip` was 262 MB, over
VirusTotal's 200 MB single-file scan limit that Chocolatey's automated review enforces
(the package was exempted from scanning and put up for manual moderator review instead
of failing outright, but every future release would have hit the same wall).

Jars that exactly match (filename + byte size) a jar already in the shared `lib/` are
now deleted from `mcp/lib`/`lsp/lib`, with both the Unix and Windows launcher
classpaths rewritten to reference the shared copy one directory up instead. Only exact
matches are deduplicated — a differing filename means a genuinely different dependency
version (Gradle/Maven jar names always embed the version) and is left untouched, so a
version skew between modules can never cause the wrong jar to be picked up. Result:
`kuml-runtime-*.zip` 273 MB → 188.6 MB, `kuml-universal-*.zip` 240 MB → 155.6 MB — both
comfortably under the 200 MB scan limit.

## [0.41.0] — 2026-07-23

### Added

**`UmlModelDslPrinter`: full round-trip coverage for the UML class-diagram subset**

`kuml-core-dsl`'s `KumlModel`/`KumlDiagram` → kUML-DSL-text printer (used today for
layout-hint round-tripping) previously covered only a subset of the class-diagram
model: dependencies, OCL constraints, comments, non-default visibility, aggregation
kind, association-level applied stereotypes, operation parameters, and association
name/role/navigable were all silently dropped on export (stereotypes on
classes/interfaces/enums/attributes/operations already worked). Extended the printer
to emit all of these, plus `UmlTypeRef.referencedId` (classifier-typed
attributes/parameters/return types, previously silently dropped too), closing the gap
against everything the DSL compiler (`InProcessScriptEvaluator`) accepts — validated
with full data-class-equality round-trip tests (build a model, print it, re-parse it,
assert it matches the original exactly), not just substring checks on the generated
text.

`UmlPackage`/`packageOf` remains a deliberate scope cut: doing it correctly needs
nested sub-package handling and has documented edge cases with `PackageBuilder`'s
inline `extends`/`implements` behavior, so rather than half-implement it, a package
element now emits a visible comment reporting exactly how many nested classifiers,
attributes, operations, and constraints it would otherwise silently drop — nothing
disappears from the output without a trace.

This closes a real, previously-undocumented gap found during independent review: the
printer never emitted `UmlProperty.defaultValue`/`isStatic` at all, in either of its
two call forms — fixed and covered by dedicated regression tests, including an
adversarial one (quotes, backslashes, `$`, embedded newlines in a string default
value) that caught the bug in the first place.

No other module's production code changed (only a new test in `kuml-core-script`,
needed because that module is the only place the compiler-path round-trip oracle is
available) — this is otherwise a self-contained `kuml-core-dsl` library extension.
Not consumed by the CLI/Desktop/website yet; it's the foundation for the
kUML Portal's upcoming real-time collaboration feature (CRDT sync layer), which needs
a reliable way to serialize a live-edited in-memory model back to DSL text.

## [0.40.0] — 2026-07-23

### Added

**Service Blueprint: pain-point captions and a touchpoint-name legend**

Two long-standing gaps in Service Blueprint / Journey Map diagrams: pain-point text
only ever existed in a hover-only `<title>` tooltip (invisible in PDF/PNG exports), and
touchpoint names were never rendered anywhere — only the channel icon — so two
touchpoints sharing a channel (e.g. two different push notifications) were visually
indistinguishable.

Pain points now get a short, single-line, truncated caption next to the existing pain
dot, on its own row directly above the touchpoint-icon row (the two sit close together
horizontally, so free text has nowhere to go if it shares the icon row); the full,
untruncated text remains available via the tooltip. Touchpoint names go in a new
legend band below the grid: each touchpoint actually referenced by a visible step gets
a small numbered badge on its icon, and the legend maps each number back to the
touchpoint's name — keyed by individual touchpoint, not just symbol+channel, since
those aren't unique. Legend entries wrap across as many rows as needed and the canvas
grows to fit; diagrams with no touchpoints render exactly as before (no empty legend
band).

Design reviewed against the project's standing UI/UX design-team review process before
implementation. An independent doc-review pass (part of the mandatory pre-release
documentation review) traced the release notes' claims against the actual renderer
code and caught a real bug before it ever shipped: the legend scanned all steps
regardless of which layers the diagram actually shows, so a step in a hidden layer
(e.g. a `journeyDiagram()`'s default single-layer view) could add an orphaned legend
entry with no matching badge anywhere on screen. Fixed by filtering the legend's
touchpoint collection by the diagram's visible layers before this version was tagged.

## [0.39.0] — 2026-07-22

### Added

**Comment/Note support extended to all remaining UML diagram types**

`comment(text = ..., anchors = ...)` — introduced in V0.23.1 for class, sequence, and
state-machine diagrams — now works on every other UML diagram type as well: component,
use-case, object, package, deployment, profile, composite-structure, activity,
communication, timing, and interaction-overview. The metamodel (`UmlComment`,
`UmlCommentLink`) and the renderer/layout-bridge support for them were already generic
across diagram types; the only gap was that nine of the diagram builders' internal
`addRelationship` guards rejected `UmlCommentLink` outright (two more, object and
package, already allowed it implicitly). Those guards are now opened up, so
free-standing notes and dashed anchor lines render exactly like they already did on
class diagrams — no new DSL surface was needed, since all fourteen diagram types share
the single `UmlModelScope.comment()` overload.

### Changed

**SDKMAN! candidate switched to a universal (no-bundled-JRE) distribution**

The SDKMAN! release (still pending vendor onboarding) now ships a single `UNIVERSAL`
candidate instead of five platform-specific archives, matching how every other JVM
candidate there (`kotlin`, `gradle`, `scala`, `kotlin-toolchain`, …) is distributed.
Chocolatey, Homebrew, and direct-download keep their self-contained jlink runtime
bundle unchanged; SDKMAN! specifically relies on the user's own active Java 21+
(`sdk install java`) instead of duplicating a ~56 MB bundled JRE five times over — a
channel whose entire purpose is already managing the JDK for the user. New
`:kuml-cli:universalDist` Gradle task builds the JAVA_HOME/PATH-based image once
(no per-OS matrix needed); `release.yml`'s `sdkman-release` job is a single
`platform: UNIVERSAL` publish instead of a 5-leg matrix.

### Fixed

**Requirement-box text overflow in SysML 2 REQ diagrams**

`Sysml2LayoutBridge.reqContentAwareSizeProvider()` estimated a requirement box's
text-compartment height from `text.length / 25`, assuming pure character-count
wrapping. The SVG renderer's actual `wrapWords()` only breaks at word boundaries,
which always produces a ragged right edge and therefore *more* lines than a naive
character-count division predicts — several requirement boxes (e.g. `FR-4`, `FR-5`,
`NFR-1.2` in a Pepela Portal requirements diagram) rendered 1–2 text lines taller
than the box reserved for them, spilling past the bottom edge. The estimator now
mirrors `wrapWords()`'s word-boundary algorithm exactly. The same provider also gave
every `UseCaseDefinition` ellipse a fixed 160 px width regardless of name length;
it now grows with the estimated label width, with extra padding since an ellipse
only reaches full width at its vertical center.

**Use-case ellipse and actor-label overflow in plain UML use-case diagrams**

The same fixed-size bug existed independently in `UmlContentSizeProvider`:
`UmlActor` and `UmlUseCase` had no dedicated `collect()` branch and fell through to
the generic `160 × 80` default regardless of name length, even though both
renderers (`renderUmlActor`, `renderUmlUseCase`) draw a single-line, non-wrapping,
centered label. Long names — e.g. `"Rate Tradesperson (Symmetric, Double-Blind)"`
or `"Payment Provider (BOG iPay / TBC Pay)"` — ran past the ellipse/box edge. Both
now size to their estimated label width, with the same ellipse-specific extra
padding as the SysML 2 fix above.

**Service Blueprint step-card text overflow**

`BlueprintGridConstants.ROW_HEIGHT` was a hardcoded 112 px regardless of title
length, and `renderStepCard()` vertically "centered" wrapped titles by shifting the
first line up by half the wrapped block's extra height. For titles wrapping to 3+
lines that shift pushed the first baseline above the card's top border (e.g.
`"Discovers Pepela Portal via search or word of mouth in Tbilisi; visits
pepela.ge"` in a Pepela Portal user-journey diagram); titles wrapping to 6+ lines
ran past the bottom border regardless of centering, since the fixed 80 px card
interior only fits ~5 lines. Added `BlueprintGridConstants.contentAwareRowHeight()`,
which grows the row height diagram-wide to fit the tallest wrapped title; both
`BlueprintGeometry` (SVG renderer) and `BlueprintLayoutBridge` (LaTeX/MCP
consumers) now call it instead of the fixed constant, keeping the two parallel grid
implementations in sync. `renderStepCard()` now always top-anchors the first line,
which is safe now that the card always has room below.

## [0.38.0] — 2026-07-20

> Bundled release: the branding, OKF, and desktop-UI waves below were originally cut
> as three separate versions (0.38.0/0.39.0/0.40.0) in quick succession. Consolidated
> into a single 0.38.0 release since none of the intermediate versions were tagged,
> published, or announced externally — no reason to ship three point releases for one
> afternoon's worth of related work.

### Added

**"Powered by kUML" attribution comment + opt-in watermark**

Two branding channels, both implemented once in `SvgDocument.render` (the single choke
point every `toSvg`/`toSvgFile` overload funnels through), so they automatically reach
every surface: CLI, Gradle plugin, MCP, and the Markdown/AsciiDoc doc processors.

An always-on metadata comment — `<!-- Generated by kUML v0.38.0 — kuml.dev -->` — is
now emitted on every rendered SVG, placed after the optional `<?xml` declaration.
It's independent of the existing `embedThemeAsComment` flag (which only gates the
separate theme/engine debug comment) and independent of the watermark below. The
version comes from a build-time-generated Kotlin constant (`KumlBuildInfo.VERSION`, a
new `generateKumlBuildInfo` Gradle task) rather than a hardcoded literal, since
`kuml-io-svg` is a Kotlin Multiplatform module (jvm/js/wasmJs) and the existing
`kuml-cli` `KumlVersion` (a JVM `.properties` lookup) isn't reachable from
`commonMain`. Blueprint diagrams — the one renderer that bypasses
`SvgDocument.render` entirely (deterministic grid geometry, no `LayoutResult`) — call
the extracted `SvgDocument.attributionComment()` helper directly so the guarantee
still holds there, prepending it before the `<svg>` root since Blueprint emits no XML
declaration.

An opt-in visible "Powered by kUML" watermark (`SvgRenderOptions.watermark`, default
`false`) grows the canvas downward by a small band below the existing bottom padding
— so it structurally cannot overlap diagram content — and draws a right-aligned label
themed via the theme's `typography.small`/`colors.muted` roles, plus a narrow-canvas
guard that widens the canvas when a diagram is narrower than the label itself. Wired
end-to-end: a new `--watermark` flag on `kuml render` (CLI), a new
`kuml { watermark.set(true) }` extension property on the Gradle plugin
(`@Input` on `KumlRenderTask` for correct UP-TO-DATE invalidation), and a new optional
`svgOptions` parameter on `KumlPngRenderer`'s `toPng(...)` overloads so the watermark
reaches PNG rasterization too (previously always `SvgRenderOptions.DEFAULT`
internally). MCP needed no change — it already uses `SvgRenderOptions.DEFAULT`, so the
watermark stays off there by construction. Blueprint is the one diagram type where
`--watermark`/`watermark.set(true)` has no effect, since its `toSvg(BlueprintModel,
BlueprintDiagram, ...)` overload takes no `SvgRenderOptions`; the always-on
attribution comment above is unaffected by this gap.

**`kuml workspace convert` — bridge between OKF knowledge notes and `.kuml.kts` scripts (FT-7)**

A new subcommand, `kuml workspace convert <src> --to okf|kts`, converts between OKF
knowledge-workspace Markdown notes and bare `.kuml.kts` engineering scripts. The two
formats share identical DSL text — an OKF ` ```kuml ` block's source is byte-for-byte a
valid standalone `.kuml.kts` body — so "convert" is a text wrap/unwrap plus frontmatter
synthesis/stripping operation, not a model re-serialization:

- `--to okf` wraps a `.kuml.kts` script's source in an OKF Markdown note, evaluating it
  once (`OkfTypeMapper`) to resolve the concrete diagram kind so the note's `type:`
  frontmatter is accurate rather than guessed.
- `--to kts` extracts every ` ```kuml ` block back into a standalone script, purely as
  text — no script evaluation on this path.
- `kts -> okf -> kts` round-trips the DSL text losslessly (modulo trailing-newline
  normalisation); `okf -> kts -> okf` is lossy by design and documented as such — prose,
  `title:`/`tags:` frontmatter, and non-diagram documents (`Concept`, `Article`,
  `Glossary`, …) do not survive the reverse direction.
- New finding codes `OKF-C-001`..`OKF-C-004` cover skipped prose documents, multi-block
  splits, un-mappable diagram kinds, and evaluation/write failures, with `--strict`
  escalating warnings to errors and a non-zero exit code.
- `--force` (overwrite existing output), `--output <dir>` (default: sibling
  `<src>-okf`/`<src>-kts` for a directory source), and `-o text|json` report output
  match the existing `workspace info`/`validate`/`render` conventions.
- Path-traversal defenses (`sanitizeStem` + `resolveWithin`) mirror the existing
  `WorkspaceRenderer` posture on both conversion directions.

Pure text mechanics (`OkfConverter`, `ConvertReport`) live in `kuml-docs:kuml-workspace`
to keep that module free of `kuml-core-script`/metamodel dependencies; the diagram-type
mapping (`OkfTypeMapper`) and the `WorkspaceConvertCommand` wiring live in `kuml-cli`,
which already evaluates scripts for `render`/`validate`.

**Obsidian Sync handbook page (FT-9)**

A new handbook page (`docs/handbook/modules/tooling/pages/obsidian-sync.adoc`)
documents using an Obsidian vault as an OKF knowledge workspace: why OKF's plain
Markdown + YAML frontmatter + ` ```kuml ` shape overlaps with Obsidian by construction,
the recommended `kuml workspace validate`/`render --mirror` loop, the wikilink caveat
(`kuml workspace` only parses Markdown-form links, `[text](path)`, not Obsidian
`[[wikilinks]]`), frontmatter compatibility, and how `kuml workspace convert` bridges a
vault to a plain engineering repository of scripts. The `knowledge-workspaces.adoc`
finding-code table is updated with the new `OKF-C-00x` codes, and the new page is
registered in `tooling/nav.adoc`.

> **Out of scope for this release**: FT-8, a separate `kuml-dev/kuml-okf-types`
> schema-repository for the OKF vocabulary, has not been started and remains a future
> wave.

### Changed

**Desktop: design-team review action list implemented (P1-P3, P5-P6)**

Following the kuml-desktop UI/UX design-team review (Susan Kare, Larry Tesler, Bill
Atkinson, Alan Kay, Don Norman, Jef Raskin, Dieter Rams, Jony Ive, Scott Forstall,
Matias Duarte, Julie Zhuo; final review by Steve Jobs), the approved action list was
worked in priority order:

- **P1 — unsaved-changes guard on file-tree navigation.** Engineering workspace
  file-tree selection now runs through the same `confirmUnsavedAndThen` guard already
  used by File → New/Open/Quit, instead of calling `AppState.loadFrom` directly.
  Clicking another file in the tree while the current file has unsaved edits now
  prompts Save/Discard/Cancel instead of silently discarding them.
- **P2 — real Undo/Redo.** Edit → Undo/Redo now drive RSyntaxTextArea's built-in undo
  manager (previously no-op placeholders), with `Ctrl+Z` / `Ctrl+Shift+Z` accelerators
  and menu items whose enabled state reactively reflects real undo/redo availability.
- **P3 — SVG/PNG export.** File menu gains *Export SVG…* (writes the in-memory SVG
  string directly) and *Export PNG…* (via the existing `kuml-io-png` renderer). Both
  are disabled until a diagram has actually been rendered (gated on `state.lastSvg`).
- **P4 — preview zoom/fit strip.** The preview pane gets a Zoom In / Zoom Out /
  Reset 100% / Fit control strip driving the SVG viewer's rendering transform
  directly, implemented as a pure `zoomedTransform` function over `AffineTransform`.
- **P5 — i18n cleanup.** Plugin Manager and the AI input placeholder are now routed
  through the `Strings` i18n system instead of hardcoded German literals mixed with
  English tab labels.
- **P6 — Help menu.** Help → About now shows a dialog (the strings already existed);
  Help → Documentation opens `kuml.dev/docs` in the system browser; Find… is disabled
  rather than a clickable no-op until search is actually implemented.

P7 (active theme/language checkmarks) and P8 (AI icon-button tooltips/labels, bundled
with the still-missing AI settings/API-key dialog) were deferred per the design
review's own prioritization. New pure-function unit tests (`FileMenuTest`,
`PreviewPaneTest`) cover the extracted guard/export/zoom logic, following the existing
convention of testing pure logic rather than full Compose rendering.

### Fixed

**Blueprint sample-output PNGs stopped generating after the attribution comment landed**

The renderer/layout PNG-inspection routine's `SampleOutput.write` helper only
side-rendered a PNG when the SVG content started with `<svg` or `<?xml`. Once the
always-on attribution comment made every Blueprint SVG start with `<!-- ... -->`
instead (Blueprint emits no XML declaration), Blueprint sample-output PNGs silently
stopped being written. Both `SampleOutput` copies (`kuml-io-svg` jvmTest and
`kuml-vault-examples-tests`) now also accept a leading XML comment that wraps an
`<svg>` root.

### Security

**Defense-in-depth: escape theme-derived strings in the watermark's `<text>` element**

The watermark interpolated the theme's `typography.small.family` and
`colors.muted.toHex()` raw into the `<text>` element, and dropped the watermark label
raw as element content — bypassing the renderer-wide `xmlEscapeAttr`/`xmlEscapeContent`
convention every other node/text emitter in `kuml-io-svg` follows. Not exploitable
today (the hex fill is structurally `#RRGGBB`, the label is a compile-time literal,
and a config script can only select a theme by registry name, not supply an arbitrary
font-family string), but the family slot is a free-form `String`, so raw
interpolation was a latent injection vector against any future feature that sources
theme strings from less-trusted input. Fixed by routing both attributes and the label
through the existing escape utilities; output is byte-identical for all built-in
themes.

## [0.37.0] — 2026-07-19

### Added

**`kuml-lsp` now shipped in the runtime zip (Homebrew, GitHub release, Chocolatey)**

`kuml-language-server` has been a fully working Gradle module (`./gradlew
:kuml-language-server:installDist`) for a while, but it was never wired into any actual
distribution channel — not Homebrew, not the GitHub release zip, not Chocolatey, and
deliberately not Maven Central (it ships as a distZip, like `kuml-web`/`kuml-cli`, never
a Maven artifact). Every real-world install of the `kuml-vscode` extension (or any other
LSP client) hit `ENOENT: spawn kuml-lsp` unless the user happened to have a local kUML
repo clone with a Gradle build lying around. Bundled the same way `kuml-mcp` was
(V3.2.13): a `lsp/` subtree in the runtime image plus a thin `bin/kuml-lsp` wrapper
(and Windows `.bat` counterpart), same `JAVA_HOME` patching, same duplicated-jars
trade-off. The Homebrew formula installs and smoke-tests it identically to `kuml-mcp`.

**`kuml-vscode` extracted into its own repository**

The VS Code extension (TypeScript/npm) lived inside the Kotlin/Gradle monorepo as
`kuml-vscode-plugin/`, inconsistent with the already-established pattern of
`obsidian-kuml` living in its own repo. Extracted with full git history via `git subtree
split` to [`kuml-dev/kuml-vscode`](https://github.com/kuml-dev/kuml-vscode) — own
npm/vsce release cadence, independent of the core kUML version numbers going forward.

### Fixed

**VS Code handbook page described a stale v0.1.0-era extension**

The handbook's VS Code page still said "no Language Server" and listed diagnostics,
completion, and live-preview as "V2 — not yet built", even though `kuml-vscode` v0.2.0
had already shipped a `kuml-lsp` LSP client and a live-preview webview. Rewritten against
the real feature set: a Requirements section for the two external binaries it depends on,
all 7 actual settings instead of 3, the live-preview's dual HTTP/CLI render strategy, and
the extension's actual current scope boundary instead of the outdated one.

**`kuml-lsp` process leak on client disconnect**

The language server never exited on its own once its input stream reached EOF (the
signal a client sends when it disconnects, e.g. VS Code closing the language client) —
`lsp4j`'s dispatch machinery keeps non-daemon threads alive past
`launcher.startListening().get()` returning, so the process just kept running. Every
editor session could leave a `kuml-lsp` zombie behind. Fixed with an explicit
`exitProcess(0)` once listening ends.

**`runtimeZip` shipped `kuml-lsp`/`kuml-mcp`-adjacent executables without their exec bit**

The `isExecutable` allowlist that `runtimeZip` uses to preserve Unix permissions inside
the generated zip (Gradle's `Zip` task defaults everything to 0644) wasn't extended for
the new `lsp/` paths when they were added, so `bin/kuml-lsp` and `lsp/bin/kuml-lsp` would
have shipped non-executable in the zip itself — masked for Homebrew users only because
the formula applies its own explicit `chmod`, but broken for anyone downloading the zip
directly. Caught by an independent review pass before release, not by manual testing
(which ran against the local build staging directory, not the actual zip artifact).

**Chocolatey installer double-shim risk for `kuml-lsp`**

`chocolateyInstall.ps1` only suppressed the duplicate Chocolatey shim that would
otherwise be created for `kuml-mcp`'s nested `.bat` launcher; added the equivalent
`.ignore` marker for `lsp/bin/kuml-lsp.bat`.

**OKF Workspaces: root-absolute links falsely flagged as broken**

`OkfValidator.checkLinks` resolved every Markdown link relative to the source document's
own directory, including root-absolute targets like `/notes/foo.md` — `File(parent,
child)` doesn't override an absolute-looking child, so it silently concatenated under the
wrong directory instead of the workspace root. This produced false-positive `OKF-E-005`
findings for links that `WorkspaceGraphIndex` and `DefaultWorkspaceLinkHandler` already
resolved correctly (both already special-case a leading `/` as root-relative).

### Changed

**Desktop: retroactive UI/UX design-team pass on Knowledge Workspace screens**

`TrustDialog`'s Trust action is now a filled primary button instead of a plain text
button, since it gates arbitrary script execution and deserves the visual weight
Material reserves for a consequential affirmative action. `WorkspaceModeChooserDialog`
now visually distinguishes Knowledge Workspace (ADR-0011's declared "hero mode", filled
primary button) from Engineering mode (secondary outlined button) — previously both
looked like identical plain text buttons. `WorkspaceTreePane`'s diagram/prose/unknown
type-badge glyphs now carry a hover tooltip explaining what they mean.

**OKF Workspaces ADR-0011 FT-6: cross-link resolver + knowledge-graph index**

New `WorkspaceGraphIndex` in `kuml-docs:kuml-workspace` builds a bidirectional link index
(outgoing links and backlinks) over a scanned workspace, resolving Markdown links the
same way `OkfValidator` and `DefaultWorkspaceLinkHandler` already do. `kuml-desktop` now
builds this index once per opened workspace and shows a "Linked from" backlinks footer in
the document pane — the first time the ADR's "indexed automatically, navigable in both
directions" property is actually visible; previously only forward navigation via link
clicks existed.

## [0.36.1] — 2026-07-17

### Fixed

**BPMN: content-aware sizing for task/subprocess/call-activity boxes**

BPMN Task/SubProcess/CallActivity boxes rendered at a fixed 120×60 size regardless of
label length, so longer labels (e.g. "Schriftlichen Aufnahmeantrag stellen") overflowed
the box on both sides in the SVG output. Unlike UML/ERM/SysML-2, BPMN had no content-aware
`SizeProvider` at all. Adds `BpmnContentSizeProvider`, modeled on `UmlContentSizeProvider`'s
char-width heuristic: box width now grows with label length, floored at the existing 120px
default and capped at 480px (DoS/sanity hardening, since box size is derived from untrusted
model text). Gateways, events and data objects keep their existing fixed shapes untouched,
since their labels render outside the shape. Wired into every production render pipeline
that calls `BpmnLayoutBridge.toLayoutGraph`: CLI, Web, Desktop, AsciiDoc/Gradle and the
Gradle plugin — the initial fix only covered the CLI, code review caught the rest. Also
fixes expanded BPMN SubProcess frames overflowing when the frame's content-driven minimum
size is larger than what the initial ELK layout produced.

**UML state machines: widen frame for overflowing transition labels instead of clamping**

Two UML state-machine label bugs, both surfaced by the vault's "Mitgliedschafts-
Lebenszyklus" example (a state machine with a choice node and multiple transitions
converging on one final state). First, a transition routed through a narrow corridor close
to the frame's left border could get a label wider than the corridor, pushing its
background rect past the frame's own drawn edge — fixed by widening the frame itself (and
the canvas with it) by exactly the overhang, instead of clamping the label inward and
visually disconnecting it from the line it annotates; a no-op when no label overflows, so
unrelated diagrams render byte-for-byte identical to before. Second, two transitions
converging on the same final state got assigned separate vertical label bands relative to
each edge's own natural anchor — when those anchors already differed, the intended gap
shrank to a few pixels and the labels visually collided; labels after a cluster's first
member now render relative to a shared baseline so the full intended gap always applies.

**UML: italicize abstract class names instead of fake «abstract» line**

UML 2.5 marks abstract classifiers by italicizing the name, not via a fake «abstract»
stereotype line. Fixed across all three renderers that shared this bug (SVG, the
layout-bridge sizing pass, and the Compose desktop viewer) — abstract class boxes no
longer reserve a blank stereotype-header line the SVG renderer never prints.

**UML: fan out converging association/link endpoint labels**

Role-name and multiplicity labels on UML associations and links used to stack on top of
each other when several relationships converged on the same node border close together
(e.g. multiple associations ending at one class) — the same overlap bug already fixed for
ERM/Chen cardinality labels. Converging endpoints now fan out along the border instead of
piling on the same spot; single, non-converging edges render identical to before.

**Sequence diagrams: wire `preserveNodeOrder` across the remaining five render pipelines**

The CLI's render pipeline already pinned `LayoutHints.preserveNodeOrder` for UML sequence
diagrams (declaration order is semantically meaningful for lifelines, unlike other diagram
types), but the Gradle plugin, Web, Desktop, MCP and AsciiDoc/Markdown pipelines still let
ELK reorder lifelines by size. Wired the same opt-in into all five remaining pipelines.

### Fixed — build

**ktlint now runs on all `kotlin.multiplatform` modules, closing a repo-wide lint gap**

ktlint was only hooked to `org.jetbrains.kotlin.jvm` in the root build script, so all ~19
`kotlin.multiplatform` modules (kuml-io-svg, kuml-layout-bridge, kuml-desktop,
kuml-widget-compose, kuml-core-\*, kuml-metamodel-\*, etc.) silently had no ktlint task at
all — `check` never linted them. Discovered while fixing the UML-abstract-rendering bug
above. Fixed the ~140-file formatting drift this exposed and the handful of violations
ktlint could not auto-correct (orphaned doc comments, non-conventional backing-field
naming, four fully-dead placeholder files).

## [0.36.0] — 2026-07-14

### Fixed

**Sequence diagrams: content-aware lifeline width, guard z-order, label color, node order**

Four related fixes found while producing an external-publication rendering. Lifeline
header boxes now size to the participant name instead of a fixed 140px width (long names
like "Hostsprachen-Compiler" no longer overflow). Combined-fragment guard labels
(LOOP/BREAK/ALT `[guard]` text) now paint after lifelines instead of before, so a
lifeline's dashed line no longer crosses through guard text. Label backgrounds are now
threaded through a `canvasBackgroundFill` parameter instead of hardcoded white, so labels
inside a tinted combined-fragment (e.g. BREAK's light-blue fill) blend in instead of
standing out. A follow-up ELK layout bug is also fixed: sequence-diagram lifelines have no
edges between themselves, so ELK was treating each as a disconnected component and
repacking them by size instead of declaration order once widths stopped being uniform —
new opt-in `LayoutHints.preserveNodeOrder`, wired for `DiagramType.SEQUENCE` in the CLI
render pipeline.

**Sequence diagrams: uniform label backdrop + guard/pentagon spacing**

Two follow-ups to the fix above, found via user report after it shipped. Root cause of
"some labels blue, some white": combined-fragment frame rects carry both a CSS class and a
`fill` presentation attribute, and the stylesheet rule always wins per the cascade — so a
fragment's intended tint never actually rendered, and the previous round's backdrop-
matching logic matched against the wrong (CSS-discarded) color. All sequence-diagram label
backgrounds now uniformly use the theme's effective node fill, the color that is actually
rendered. Also fixed guard labels ("[k ≤ 3]") overlapping the LOOP/BREAK pentagon operator
tag by a few pixels, for both the first operand and subsequent ALT/PAR branch operands.

**Activity/state diagrams: orientation now affects layout direction, content-aware action sizing**

`ActivityDiagramConfig.orientation` / `StateDiagramConfig.orientation` were dead DSL
properties with zero effect on the render — `orientation = ActivityOrientation.LEFT_RIGHT`
now genuinely produces a horizontal layout. ACTION/OBJECT activity nodes also no longer get
a hardcoded 160×60 box regardless of label length; sizing now reuses the same text-width
heuristic as classifier boxes, most visible once combined with the orientation fix where
overflowing text used to collide with the neighboring box.

**Release pipeline: retry `gh release upload` on transient GitHub API failure**

The v0.35.0 release's `linux-aarch64` runtime-upload leg hit a one-off "release not found"
from `gh release upload` despite the release having been published minutes earlier —
likely a GitHub API read-after-write consistency delay rather than the release genuinely
missing. A bare job re-run succeeded immediately. All three "Upload ... to existing GitHub
Release" steps (`package-runtime`, `desktop-dmg`, `desktop-msi`) now retry up to three
times with backoff instead of relying on a maintainer noticing and re-running manually.

### Added

**Code of Conduct (Contributor Covenant 2.1)**

Adds `CODE_OF_CONDUCT.adoc`, matching the repository's AsciiDoctor documentation
convention. Fulfils the Kotlin Foundation grant requirement that grant recipients have a
Code of Conduct in place.

## [0.35.0] — 2026-07-14

### Added

**ERM mapping profile: `«Index»` stereotype — composite/multi-column index and unique-constraint declaration**

`«Column».unique` only covers single-column uniqueness — there was no way to declare a
composite `UNIQUE` constraint or a standalone multi-column performance index from a UML
class diagram, even though the underlying `ErmIndex`/`EntityBuilder.index()` machinery
already supported it (only the UML-profile surface was missing). New repeatable
class-level `«Index»` stereotype (`columns: List<String>`, `unique: Boolean` default
`false`, `name: String` optional) — apply once per index a class needs. Resolved in a new
post-entity-construction pass (`UmlToErmTransformer.resolveIndexes`, mirroring
`resolveColumnLevelForeignKeys`), placed after association resolution so it sees the
entity's final attribute set including association-derived FK columns. An
unresolvable/empty column list fails the transform loudly (`UnresolvedIndexException`)
instead of silently producing a smaller index. Flows through
`ErmSqlEmitter`/`ErmExposedEmitter` unchanged, since both already key off `ErmEntity.indexes`
regardless of origin.

Found wiring up the ERM→SQL/Flyway branch of Lapis Cloud's MDA pipeline for the first
time: retroactively regenerating all 9 domain migrations from the model surfaced 11
composite `UNIQUE` constraints and 40 standalone indexes with no UML-profile equivalent.

### Fixed

**`UmlToErmTransformer`: `resolveIndexes` now runs after association resolution, not before**

An `«Index»` column can be an association-derived FK column that only exists once
`mapAssociation` has run (e.g. `contribution.member_id`) — resolving indexes before
associations meant such columns didn't exist yet, failing with "does not exist on entity"
for a column that legitimately would exist by the time the model is fully built. Moved
from step 4.6 to step 5.5. Caught immediately by the first real invocation against Lapis
Cloud's 9-domain model, before it could reach a release.

**`ErmSqlEmitter`: string-shaped `DEFAULT` values are now quoted**

`ErmAttribute.default` always holds the plain semantic value (e.g. `"GREMIUM_QUORUM"`),
never pre-quoted SQL literal syntax — matching the existing `"0"`/`"TRUE"` convention for
numeric/boolean defaults. The emitter interpolated it verbatim regardless of column type,
so a `Varchar`/`Enum`/`Text` default rendered as a bare, invalid identifier
(`DEFAULT GREMIUM_QUORUM`) instead of a string literal (`DEFAULT 'GREMIUM_QUORUM'`).
Embedded single quotes are now escaped by doubling. Found generating a real enum-column
default during the same Lapis Cloud Flyway-baseline regeneration.

## [0.34.0] — 2026-07-14

### Added

**ERM: external enum type — `«Column».enumType` (ADR-0016 retrofit gap)**

Every UML enum-typed attribute previously always generated its own local Kotlin `enum
class` in the Exposed output — no way to point a column at an already-existing enum
shared across an RPC boundary (the common case for a KMP client/server split). The new
`«Column».enumType` tag (fully-qualified name) sets `ErmDataType.Enum.externalFqName`;
`ErmExposedEmitter` then imports and references that external type instead of emitting
its own enum class (`null` preserves the original locally-generated behaviour). Also
lands in the same commit: `UmlErmTypeMapper.mapOverride` now recognises an explicit
`VARCHAR(n)`-shaped `sqlType` override (case-insensitive), mapping it to
`ErmDataType.Varchar(n)` instead of falling through to `ErmDataType.Custom`.

**ERM: column-level FK override — `«Column».fkEntity`/`fkAttribute` (ADR-0016 retrofit gap)**

`UmlToErmTransformer`'s association-to-FK derivation always names the generated column
`snake_case(singular(targetClass.name)) + "_id"` (e.g. `member_id`), with no way to
produce a differently-named real column (e.g. a real `created_by` referencing
`member.id`) short of a role-name collision. The new `«Column».fkEntity` (target class
name) and optional `«Column».fkAttribute` (target column name, defaults to the target's
primary key) tags let a plain attribute pin an explicit FK target directly, bypassing
association derivation entirely — resolved in a new post-entity-construction pass so the
target class may be declared anywhere in the diagram, including forward references. An
unresolvable `fkEntity`/`fkAttribute` fails the transform loudly instead of silently
leaving the column unreferenced. Flows through `ErmExposedEmitter`/`kuml-gen-sql`
unchanged, since both key off `ErmAttribute.foreignKey` regardless of its origin.

Found during the Lapis Cloud MDA production swap: dozens of real FK columns across seven
domains (`document.created_by`, `communication.sent_by`/`sender_id`/`recipient_id`,
`governance.recorded_by`/`target_gremium_id`/…, and more) had no `ErmForeignKey` at the
model level — harmless while the model was verification-only, but breaking every
generated-code `innerJoin()` that relied on implicit FK resolution once the swap made the
generated code the actual runtime table.

**`erm-to-exposed`: `uuidRepresentation` / `dateTimeRepresentation` transform options**

Two new, independent, freely-mixable opt-in `TransformContext.options` for
`ErmToExposedTransformer`/`ErmExposedEmitter`: `uuidRepresentation` (`"java"` default,
`"kotlin"`) renders `Uuid` columns via `kotlin.uuid.Uuid` + Exposed's `uuid(...)` instead
of `java.util.UUID` + `javaUUID(...)`; `dateTimeRepresentation` (`"java"` default,
`"kotlin"`) renders `Date`/`Timestamp` columns via `kotlinx.datetime.LocalDate`/
`LocalDateTime` + `org.jetbrains.exposed.v1.datetime.*` instead of `java.time.*` +
`org.jetbrains.exposed.v1.javatime.*`. Needed by any Kotlin Multiplatform (JVM+JS)
project, since `java.util.UUID`/`java.time.*` don't exist on Kotlin/JS — found during the
Lapis Cloud (KMP Ktor/Exposed) production swap.

### Fixed

**`UmlErmTypeMapper`: `DECIMAL(p,s)` sqlType override now maps to `ErmDataType.Decimal(p, s)`**

A `«Column».sqlType = "DECIMAL(p,s)"` override with an explicit precision/scale fell
through to `ErmDataType.Custom` (rendered as a generic `text(...)` fallback by the Exposed
emitter) — only the bare `"decimal"`/`"bigdecimal"`/`"money"` keywords (fixed default
`Decimal(19, 2)`) were recognised. Mirrors the existing `VARCHAR(n)` override handling.
Found retrofitting Lapis Cloud's monetary columns, each pinned to a project-specific
precision/scale the bare keyword's fixed default couldn't reproduce.

## [0.33.0] — 2026-07-13

### Added

**ERM mapping profile: `kotlinObjectName` tag for the UML `«Entity»` stereotype**

The ERM Kotlin DSL already let a model override the generated Kotlin identifier for
an Exposed `Table` object (`EntityBuilder.kotlinObjectName(name)`, shipped in v0.32.0)
— but the UML mapping profile (`ermMappingProfile`, used by every class-diagram author
who annotates entities with `«Entity»(tableName = ..., schema = ...)`) had no
equivalent tag, so the override was unreachable from the DSL surface most models
actually use. Closes that DSL-completeness gap (ADR-0017): `«Entity»` now accepts an
optional `kotlinObjectName` tag, and `UmlToErmTransformer` reads it and propagates it
through `ErmMetadataKeys`/`MutableErmEntity` into the generated Exposed artifacts —
identical effect to the ERM-DSL path, just reachable from UML class diagrams too.

Found and closed during a real second MDA retrofit attempt against Lapis Cloud
(2026-07-13): every one of its 34 hand-written Exposed `Table` objects uses an
`XxxTable` naming convention that the mechanical PascalCase default can't produce,
and the project's models are authored in UML via `ermMappingProfile`, not the ERM DSL
directly.

## [0.32.0] — 2026-07-13

### Added

**Gradle plugin publishing: `dev.kuml` wired for the Gradle Plugin Portal + Maven Central (ADR-0016 retrofit gap)**

The `dev.kuml` Gradle plugin (`kuml-gradle-plugin`) is now wired for publication to both
the Gradle Plugin Portal and Maven Central instead of remaining local-build-only.
`com.gradle.plugin-publish` reuses the `pluginMaven` + marker publications that
`java-gradle-plugin`/`maven-publish` already create, `signAllPublications()` is now gated
on a configured signing key so `publishToMavenLocal` keeps working without GPG credentials,
and a new gated `publish-gradle-plugin` CI job follows the same
detect-token/skip-gracefully pattern as the JetBrains plugin publish step. **The actual
Gradle Plugin Portal publish still requires `GRADLE_PUBLISH_KEY`/`GRADLE_PUBLISH_SECRET`
repository secrets, which are not yet configured** — the CI job skips gracefully until
they are set. `install.adoc`/`tooling/gradle.adoc` were corrected to stop claiming an
existing publication and now document the `publishToMavenLocal` workaround.

**ERM: enum column support across the UML→ERM→Exposed/SQL pipeline (ADR-0016 retrofit gap)**

`UmlToErmTransformer` now maps a UML enumeration-typed property to a new
`ErmDataType.Enum`, closing a gap where every enum attribute silently degraded to
`Varchar` with a comment. `ErmSqlEmitter`/`ErmSqlTypeMapper` render it as
`VARCHAR(longest literal)` plus a `CHECK (col IN (...))` constraint on every SQL dialect,
and `ErmExposedEmitter` generates a companion Kotlin enum class referenced via
`enumerationByName<T>(...)`. Human-readable literals (e.g. `"In Progress"`) that aren't
valid Kotlin identifiers are sanitized into PascalCase constant names, backed by a
constructor `dbValue` field + `Table.customEnumeration(...)` so the physical column keeps
storing the original literal.

**ERM: overridable Kotlin object names for generated Exposed tables (ADR-0016 retrofit gap)**

Generated Exposed `Table` objects were named by mechanically PascalCasing the entity name
(`member` → `Member`), breaking retrofits whose existing code expects a different
identifier (e.g. `MemberTable`). A new `EntityBuilder.kotlinObjectName(name)` DSL method
(backed by `ErmMetadataKeys.KOTLIN_OBJECT_NAME`) lets a model override just the generated
Kotlin identifier — the physical `Table("...")` string literal still always follows the
entity name. The override is validated as a Kotlin identifier and propagates correctly
into generated foreign-key `reference()` calls; collision detection still fires against
other overrides and generated enum object names.

### Fixed

**`ErmExposedEmitter` retargeted at the Exposed 1.x package layout (ADR-0016 retrofit gap)**

Generated Exposed code emitted imports and `reference()`/`optReference()` calls against
Exposed's pre-1.0 package paths (`org.jetbrains.exposed.sql.*`), which no longer resolve
against Exposed 1.3.1's `org.jetbrains.exposed.v1.*` layout — generated code failed to
compile against the current Exposed stack. Imports now target
`org.jetbrains.exposed.v1.core.*`, and `reference()`/`optReference()` pass the target
*column* rather than the target table, matching Exposed 1.3.1's `Table.reference()`
overload for plain (non-`IdTable`) tables. UUID columns keep rendering via `javaUUID(...)`
rather than Exposed 1.x's own `uuid()`, preserving the emitter's documented type-mapping
contract.

_Context: all four items above close the concrete gaps found during a real MDA retrofit
attempt against the Lapis Cloud project on 2026-07-12/13 (ADR-0016, UML-to-Exposed
pipeline). A second real retrofit attempt against Lapis Cloud with these fixes has not
yet been run._

## [0.31.0] — 2026-07-11

### Added

**Knowledge Workspaces: `kuml-workspace` core module + OKF type vocabulary 16 → 29 (ADR-0011 FT-2, V3.6.1)**

Wave 1 of V3.6.1 extracts the OKF workspace core (`Frontmatter`, `OkfDocument`/`OkfWorkspace`,
`OkfType`, `OkfValidator`, `WorkspaceScanner`) out of `kuml-cli` into a new
`kuml-docs:kuml-workspace` module with an explicit public API, making the workspace model
reusable outside the CLI (Desktop viewer, future `kuml-okf-types` artifact). The OkfType `type:`
vocabulary grows from 16 to 29 entries — 8 SysML 2, 4 BPMN, and 1 Service Blueprint diagram type,
each `requiresKumlBlock=true` — with `since`/`description` properties and a
`VOCABULARY_VERSION` constant, backed by a machine-readable contract at
`src/main/resources/okf/kuml-okf-vocabulary.json` kept in lockstep with the enum by a bijective
parity test. The tolerant mode-only TOML regex is replaced by a hand-rolled
`WorkspaceMarkerParser` covering the full `[workspace]`/`[okf]` marker subset (mode, name,
kuml-version, version, vocabulary, strict). New `kuml workspace validate --strict-vocabulary`
escalates an unrecognised `type:` (OKF-W-002) from WARNING to ERROR, with a Levenshtein-based
did-you-mean suggestion for near-miss type values. `WorkspaceCommand`/`WorkspaceRenderer` stay in
`kuml-cli` and only change their imports. A new "Knowledge Workspaces" handbook page documents
the marker format, the full vocabulary table, and the OKF-* finding codes.

**`kuml workspace init` scaffold + shared CLI scaffold engine (ADR-0011 FT-4, V3.6.2)**

New `kuml workspace init --mode knowledge|engineering --name <name>` scaffolds a fresh OKF
workspace: `knowledge` mode (the default) writes a 5-file starter set — `.kuml-workspace.toml`,
`index.md` (`type: KumlWorkspace`), an `Article`, a `UmlClassDiagram` with a minimal example
diagram, and a `Glossary` — that passes `kuml workspace validate` with zero findings and
renders cleanly; `engineering` mode writes a bare `.kuml-workspace.toml`, a starter
`<slug>.kuml.kts` script, and a `.gitignore`. The `{{var}}` template engine and file-writing
loop previously private to `kuml plugin init` were extracted into a shared
`dev.kuml.cli.scaffold.Scaffolder` engine so both commands render templates and enforce the
non-empty-target-dir `--force` guard the same way; `PluginScaffolder` now delegates to it with
no behavior change. Also fixes a code-injection-adjacent bug caught during review: the
user-supplied workspace name was interpolated unescaped into generated Kotlin/kuml script
content; the scaffold now properly escapes it for Kotlin string-literal context.

**Fictional sample-association Knowledge Workspace demo + rot-guard test (V3.6.3)**

FT-3 of V3.6.3 adds a self-contained, fictional Bürgerverein e.V. OKF knowledge workspace under
`kuml-examples` as a scan+validate+render demo of the `kuml-workspace` core (V3.6.1). The new
`sample-association-charter/` ships a `.kuml-workspace.toml` marker plus `articles/`, `concepts/`,
`glossary/`, and `models/` documents covering a fictional association's charter, membership
lifecycle, organs, and dispute resolution — three OKF models (class + state diagrams) embedded as
` ```kuml``` ` blocks. A new `SampleAssociationWorkspaceTest` + `WorkspaceExampleRenderer` scans
the workspace with `WorkspaceScanner`, validates it with `OkfValidator`, extracts diagrams via
`KumlScriptHost`/`DiagramExtractor`, and renders them through the layout/theme pipeline as a
rot-guard against regressions in the workspace core or renderer pipeline.

**kUML Desktop: read-only Knowledge Workspace viewer (V3.6.4)**

Adds "File → Open Workspace..." to kUML Desktop: a directory chooser that mode-detects via
`WorkspaceScanner` (`kuml-docs:kuml-workspace`) and opens either a three-pane Knowledge Workspace
view (document tree | rendered Markdown | live SVG preview for kuml-blocks, reusing
`DesktopRenderPipeline`) or, for Engineering workspaces, a symmetric file tree that loads a
selected `.kuml.kts` into the existing single-file editor. Unknown-mode directories show a
chooser dialog per the ADR-0011 fallback rule. Markdown rendering uses a minimal custom renderer
(`org.jetbrains:markdown`-based) rather than the originally proposed
multiplatform-markdown-renderer dependency. ERM diagrams in a Knowledge Workspace show a clear
"not yet supported in Desktop" message instead of crashing. Internal document links navigate the
tree selection via a new `WorkspaceLinkHandler` seam (external links open the system browser).

### Security

**kUML Desktop Knowledge Workspace viewer: mandatory trust dialog before any kuml-block evaluation**

Opening a Knowledge Workspace in kUML Desktop can evaluate `kuml-block` scripts from disk. A
mandatory "Trust this workspace?" dialog (`WorkspaceTrust`, `TrustDialog`) now gates all
kuml-block evaluation on first open of a workspace root, with the decision persisted per path in
`AppSettings` so it isn't re-asked. No kuml-block can be rendered before trust is confirmed.

## [0.30.1] — 2026-07-11

### Fixed

**ERM Chen notation: cardinality label collisions at hub entities**

Chen-notation `1`/`N` cardinality labels rendered incorrectly in the SVG
renderer: the source-side along-edge offset direction was inverted, landing
labels inside the entity box on top of its title; labels had no perpendicular
offset, so they straddled the connector line; and they lacked the halo pass
already used by every other ERM edge label, making them unreadable wherever
they crossed a line. Cardinality labels now route through a new shared
`renderErmCardinalityLabel` helper with deterministic per-hub stacking, so
labels converging on the same hub entity (multiple relationships meeting at
one entity) fan apart instead of overlapping, plus a bounded clearance guard
against residual title overlap. A new regression test covers title clearance,
off-line perpendicular offset, hub fan-out separation, and render
determinism.

## [0.30.0] — 2026-07-11

### Added

**ERM SQL/Exposed code generators: PostGIS geometry + TimescaleDB hypertable hooks (ADR-0016 §2.3)**

The ERM SQL and Exposed code generators can now emit PostGIS geometry columns
and TimescaleDB hypertables without a new `ErmDataType` variant or a runtime
plugin SPI. A new `CustomTypeHooks` extension point recognizes
`ErmDataType.Custom` raw strings shaped like
`geometry(Point|LineString|Polygon|Geometry[,SRID])` through an anchored,
keyword-whitelisted, SRID-length-capped regex; `ErmSqlTypeMapper` normalizes
matching columns to their canonical Postgres type (other SQL dialects are
unaffected), and `ErmExposedEmitter` renders a dependency-free
`geometry(name, sqlType)` column call backed by a new `PostGisColumnTypes.kt`
support file. Separately, a new `EntityBuilder.hypertable(timeColumn,
chunkInterval?)` DSL method (backed by `ErmMetadataKeys.HYPERTABLE`) marks an
entity as a TimescaleDB hypertable: `ErmSqlEmitter` emits a `SELECT
create_hypertable(...)` call right after `CREATE TABLE` on Postgres, while the
Exposed emitter adds an explanatory comment only, since Exposed has no native
equivalent. The free-text `chunkInterval` value is whitelist-validated before
being interpolated into SQL. Out of scope for this wave: a general GIS type
system, a ServiceLoader/plugin SPI, automatic hypertable inference, and a
UML «Hypertable» stereotype/profile authoring path.

**ERM: additive-only schema-diff SQL migrations (ADR-0016 deferred item)**

A new `kuml generate --sql-migration --from <old.kuml.kts> --to <new.kuml.kts>
--version <v> --description <desc>` CLI mode computes the delta between two
ERM model snapshots and writes a single Flyway-named migration file
containing only safe, additive DDL (`CREATE TABLE`, `ALTER TABLE ... ADD
COLUMN`, `CREATE INDEX`, `CREATE VIEW`, `ALTER TABLE ... ADD CONSTRAINT ...
CHECK`). Any destructive or ambiguous change — dropped or renamed entities or
columns, type or primary-key changes, and the like — makes generation refuse
with the complete list of blockers reported at once, instead of a
fix-one-rerun-repeat loop. The new `ErmSchemaDiffEmitter` reuses
`ErmSqlEmitter`'s existing per-element DDL fragment renderers rather than
duplicating identifier-safety or rendering logic.

### Fixed

**ERM: compartment divider position, self-loop routing, and per-notation SVG frame labels**

Entity/view compartment dividers (Martin, Bachman, IDEF1X, and the view
query-preview divider) were positioned at the midpoint of their gap and
visually cut through the first row of the next compartment; dividers now sit
at the top of the gap instead. ERM self-referencing relationships (e.g. a
`Category` entity's "subcategory of" self-FK) now route through the same
self-loop router already used by UML/C4 diagrams instead of ELK's cramped raw
route, fixing role-label collisions in Martin/Bachman/IDEF1X notation. SVG
frame labels also now report the specific notation (`erm/martin`,
`erm/bachman`, `erm/chen`, `erm/idef1x`) instead of a shared, ambiguous `erm`.
The widened FK-hub layout spacing used for dense ERM entities is now a single
shared constant (`ErmLayoutBridge.WIDENED_SPACING_HINTS`) referenced by every
production render path — CLI `render` and `dump-json`, the web playground, and
Asciidoctor handbook rendering — closing a gap where `dump-json` used to
diverge from `render` for Chen/IDEF1X scripts.

## [0.29.0] — 2026-07-10

### Added

**`kuml-language-server`: editor-agnostic LSP server (Wave 2–3)**

A new `kuml-language-server` module implements an LSP4J-based Language Server
Protocol server for kUML, giving any LSP-capable editor real-time diagnostics
and autocomplete instead of relying solely on CLI round-trips. Diagnostics are
produced by invoking the kUML CLI as a subprocess and translating its
validation output into LSP diagnostics with correct document ranges
(`DiagnosticsRunner`, `RangeMapping`). Completion serves the full 38-item
`KumlCompletionItems` catalogue via `CompletionMapper`, with per-group
`CompletionItemKind`s, snippet-style insert text with sequential tab stops,
and lazily-filled documentation on `completionItem/resolve`. The
editor-agnostic completion/rename/diagnostics/CLI-locator logic was extracted
from `kuml-jetbrains-plugin` into a new pure-Kotlin `kuml-lang-support`
module (no IntelliJ Platform dependency) so the JetBrains plugin and the LSP
server share one implementation instead of diverging.

**VS Code extension: LSP client + live-preview webview**

The VS Code extension now locates and launches the kUML language server via
an LSP client, and adds a live-preview webview panel with sanitized SVG
rendering — editor-integrated diagnostics and completion plus an in-editor
diagram preview, instead of relying solely on CLI round-trips.

**Interactive OCL guard editing (state-machine transitions)**

Transition guards (OCL boolean expressions) can now be edited live, both
programmatically and through a dedicated editor widget:
- `OclSyntax` is a new public facade for editor tooling (syntax highlight,
  live type-check) that validates an OCL expression against a scope without
  throwing, returning a structured `OclCheckResult` with position info for
  diagnostics. `OclParser`'s unbounded recursive-descent entry points now
  share a recursion-depth guard so pathological input (deeply nested parens
  or unary/`not` chains) fails cleanly instead of risking a
  `StackOverflowError` that would bypass the post-parse
  `MAX_NESTING_DEPTH` check.
- Transitions can be marked `protected` (`UmlTransition.isProtected`, a new
  `protected` DSL flag on `TransitionBuilder`), and a new
  `EditPolicy.guardEditGate(transition)` decision function
  (`Denied`/`Allowed`/`RequiresConfirmation`) in `kuml-widget-compose` makes
  protected transitions always demand confirmation before a guard edit is
  applied, preventing accidental silent edits to explicitly locked guards.
- `ModelPatch.ChangeGuard` + `applyPatch` (runtime) let a transition's OCL
  guard be edited on a running `StateMachineInstance` without in-place
  mutation: the new guard is statically type-checked, protected transitions
  are gated behind explicit confirmation, and a new `MigrationPolicy.onPatch`
  structural hook is consulted before atomically rebuilding a fresh instance
  over the patched model — closing the gap between static model authoring
  and live runtime edits.
- `OclGuardEditor` is a new Compose Multiplatform text field with live
  syntax highlighting for OCL guard expressions (`OclHighlightTransformation`
  + a dedicated `OclHighlightColors` scheme), wired into `BehaviourWidget`
  via a `ChangeGuard` bridge so edits flow through `BehaviourWidgetState`
  into `ModelPatch` application. Covered by new Compose UI robot tests
  (`ComposeUiTestSupport`, stable `EditorTestTags`) for the guard-editing
  flows in `OclGuardEditor` and `ControlPanel`.

**`kuml-web`: drag-and-drop node placement for class diagrams (V3.2 Waves 1–4)**

Class-diagram nodes in the web preview pane can now be dragged to a new grid
position instead of only round-tripping through the DSL editor:
- `LayoutHintService` + `POST /api/layout/hint` persists a dropped element's
  grid cell back into the DSL script (`UmlModelDslPrinter` relocated into
  `kuml-core-dsl` so both the CLI `reverse` command and the web layer share
  it).
- `RenderResponse` gained per-node hit-test boxes (`NodeBox`) and an
  approximate uniform grid (`GridGeometry`), extracted from the same
  `LayoutResult` used by the SVG renderer, so a client can hit-test nodes and
  resolve pointer drops to grid cells (`GridCellResolver`) without
  re-implementing layout math. Grid extraction is currently limited to class
  diagrams.
- The web UI preview pane gained a pointer-events-based drag gesture
  (`DragController`: pointer down/move/up/cancel via event delegation) that
  maps screen pixels to SVG viewBox user-space, mirrors the server-side
  `GridCellResolver`, and applies the drop through the existing CodeMirror
  editor + re-render flow.
- UX polish: hover/grabbing cursor affordance, an occupied-cell snap-preview
  highlight, and a distinct auto-dismissing error banner for drag-and-drop
  placement errors so transient drop errors no longer read as persistent
  render failures.

**`kuml-web`: ERM diagrams render end-to-end (all four notations)**

`ExtractedDiagram.Erm` is now wired through `WebRenderPipeline` (ELK layout
via the `Erm`/`ErmChen`/`ErmIdef1x` layout bridges, SVG/PNG output),
replacing the V3.4.1 stub that hard-errored on every ERM script. The
`/api/render` request gained an optional notation override
(`martin`/`bachman`/`chen`/`idef1x`) and `/api/examples` gained an ERM
example; ERROR-severity constraint violations block the render while
WARNINGs are ignored, mirroring the CLI's non-blocking treatment.

### Fixed

**ERM: self-loop relationship-name/role label collisions**

Self-referential ERM relationships (e.g. `Category -> Category`) always
rendered the relationship-name label with `text-anchor="middle"` and pushed
both role labels the same direction, so on tight self-loop routes the name
label straddled the entity border and the two role labels converged on it.
A shared, route/direction-aware `ErmEdgeLabels` helper (with a `perpBias`
param so self-loop role labels diverge from the shared name label) is now
used by all three ERM notations (Martin, Bachman, IDEF1X), consolidating
previously triplicated label-rendering logic.

## [0.28.0] — 2026-07-09

### Added

**Security: resource bounds (DoS guards) for the execution-free DSL interpreter**

The execution-free DSL interpreter in `kuml-core-script` never compiles or runs
bytecode, so it carries no RCE risk — but without bounds a *pathological* input
could still hurt the host process (memory exhaustion during lexing, a
`StackOverflowError` escaping the recursive-descent parser, or CPU burn on a huge
flat input). It now enforces four resource bounds: an input-size cap, a parse
recursion-depth guard, a wall-clock timeout, and `StackOverflowError`
containment. Limits are configured via the new `InterpreterLimits` value type
(defaults 100 000 chars / depth 64 / 5 s) and applied through a new
backward-compatible `evaluate(source, fileName, limits)` overload; the existing
`evaluate(source, fileName)` signature is unchanged and now delegates to
`InterpreterLimits.DEFAULT`. Over-limit inputs are rejected cheaply as an
`EvaluatedScript.Failure` without an exception escaping the evaluator.

### Fixed

**BPMN Choreography: branch edges crossed intervening tasks + condition labels slid under the target box**

`ChoreographyGridLayout.routeFlow` produced its vertical jog at the horizontal
midpoint regardless of intervening nodes, so a gateway spine-branch that skips a
cross-lane task (e.g. `gw → Lieferung` over `Nachbestellen` in the "37 BPMN
Choreography" example) ran straight through that task's box. Routing is now
obstacle-aware: when the default route would cut through another node's bounds,
the jog moves into the clear gap right after the source so the long horizontal
run happens on the *target* lane instead. Separately, `BpmnChoreoSvg`'s
sequence-flow condition/name label was anchored at the array midpoint (the corner
kink at the target's edge) with only a +4px offset, so labels like "nicht auf
Lager" slid under the target task; it now uses `EdgeLabelGeometry.midAnchor` +
`renderEdgeLabelWithHalo` (the same longest-segment, haloed placement as message
flows and C4/UML edges).

**Edge stereotype labels (`«FK»` etc.) rendered without background contrast**

`StereotypeHelper.renderEdgeStereotype()` emitted a single `<text class="kuml-stereotype">`
for association/generalization/realization/dependency/connector display-label stereotypes,
so the edge polyline underneath visually cut through the italic glyphs (most visible on
short vertical edges, e.g. the `«FK»` label in the "38 UML Profil – Exposed" example).
Edge role/name labels already used a two-pass halo technique (`kuml-edge-label-halo` +
`kuml-edge-label`); `renderEdgeStereotype` now does the same via a new `kuml-stereotype-halo`
CSS class, drawn before the visible copy. In-box header/feature stereotypes (`renderHeader`,
`featureStereotypeTspan`) are unaffected — they never sit on a line.

## [0.27.0] — 2026-07-09

### Added

**ERM (Entity-Relationship Modelling) as a seventh first-class metamodel (V3.4.1)**

New standalone module `kuml-metamodel-erm`: `Entity`/`Attribute`/`Relationship`/`View`/
`Index`/`CheckConstraint` model plus a notation-aware `ermModel { }` DSL (Martin/Crow's-Foot,
Bachman, Chen, IDEF1X as a single `notation` property on the model). Depends only on
`kuml-core-model` — no reuse of `kuml-metamodel-uml`. `ErmConstraintChecker` ships 19
structural rules (primary/foreign key, view, index, check-constraint validation, plus the
category/discriminator rules added in V3.4.5). Wired into `kuml validate` (new `"erm"`
category in the existing `"structural"` JSON section), the MCP validate tool, and the example
catalog.

**Four ERM notations as SVG renderers (V3.4.2–V3.4.5)**

- **Martin/Crow's-Foot (V3.4.2)** — `ErmMartinSvg`, `ErmMartinEdgeSvg`, `ErmSizing`,
  `ErmViewSvg`, a dedicated `ErmContentSizeProvider`/`ErmLayoutBridge` (ELK-based, analogous
  to the UML class-diagram layout path), wired into `KumlSvgRenderer`, the desktop/web/
  Asciidoctor render pipelines, and the Vault example renderer.
- **Bachman (V3.4.3)** — arrow-and-circle notation sharing layout and entity/view rendering
  with Martin via a new common `renderErm` body; only the relationship-edge glyph
  (`ErmBachmanEdgeSvg`) differs.
- **Chen (V3.4.4)** — classic entity-rectangle / relationship-diamond / attribute-ellipse
  rendering with its own sizing and layout bridge (`ErmChenSvg`, `ErmChenSizing`,
  `ErmChenLayoutBridge`).
- **IDEF1X (V3.4.5)** — identifying/non-identifying relationship lines, rounded corners for
  dependent entities, and a new `ErmCategory` element (supertype/subtype hierarchies with a
  discriminator circle and completeness line), backed by constraint rules 16–19.

Notation is selected in the DSL (`notation = MARTIN`) with a CLI override
(`kuml render --notation <martin|bachman|chen|idef1x>`).

**M2M transformation UML → ERM (V3.4.6)**

New module `kuml-transform-uml-to-erm` (`UmlToErmTransformer`): classes become entities,
associations become foreign keys or join tables, including root-to-leaf resolution of
`JOINED` inheritance and collision-safe FK column naming from association-end roles. Ships
with a companion profile module `kuml-profile-erm` (`ErmMappingProfile`) for mapping
overrides (inheritance strategy, junction-table/FK names), plus `UmlToErmScriptTransformer` /
`ErmScriptRenderer` to emit the ERM model directly as a runnable Kotlin Exposed script.

**ERM → Kotlin Exposed (V3.4.8)**

Shared engine `ErmToExposedTransformer` / `ErmExposedGenerator` (`ErmExposedEmitter`) reachable
through three entry points: `erm-to-exposed` (direct M2M), the `exposed` codegen plugin
(ERM-first via `kuml generate`), and `UmlToExposedViaErmScriptTransformer`
(`uml-to-exposed-via-erm`, chaining UML → ERM → Exposed via `kuml transform`). Many-to-many
associations become a real junction table with a composite primary key.

**SQL → ERM reverse engineering (V3.4.9)**

New module `kuml-codegen-reverse-sql` (JSqlParser 5.3): `PostgresErmReverseEngine` parses
PostgreSQL DDL in a two-pass pipeline (`CREATE TABLE` → entities/attributes with type mapping
and constraint parsing, then `ALTER TABLE`/`CREATE INDEX`/`CREATE VIEW` resolved against the
table index, then relationship inference for identifying/weak entities and cardinality). New
reverse SPI (`ErmReverseEngine`/`ErmReverseEngineRegistry`) in `kuml-codegen-reverse-api`
parallel to the existing UML reverse SPI. CLI: `kuml reverse <file|dir> --format sql
[--sql-dialect postgres]` via the new `ErmModelDslPrinter`, which renders the recovered model
back as `ermModel { }` DSL source. New exit code `REVERSE_SQL_PARSE_FAILED` (17).

**OKF workspaces: `kuml workspace` CLI (ADR-0011 FT-1, spike)**

New `kuml workspace` command with `info`/`validate`/`render` subcommands for Obsidian-vault
workspaces in the Open Knowledge Format: a YAML frontmatter parser, `OkfValidator`, a
`WorkspaceScanner` driven by `.kuml-workspace.toml`, and a `WorkspaceRenderer` that renders
embedded ` ```kuml ` blocks from workspace notes (with path-traversal-safe block-name
sanitization for file output).

**DSL stereotypes for attributes and associations**

`AssociationBuilder`/`ClassBuilder` can now carry stereotypes on attributes and associations;
the relationships metamodel stores them, `StereotypeHelper` renders them in SVG output, and
`UmlContentSizeProvider` accounts for them in content-aware node sizing.

**ERM Vault example + MCP catalog wiring**

New Vault example "39 ERM Martin – E-Commerce Schema" (neutral e-commerce domain: foreign
keys, self-reference, weak/identifying entity, multi-FK fan-out, views/indexes/checks),
added as a `kuml-vault-examples-tests` resource. `ExampleCatalog` gains `erm`/`martin` as a
sixth catalog language. New handbook page `erm-dsl.adoc` (all four notations live-rendered)
wired into the nav and `codegen.adoc`; README.adoc swept (intro, feature table, ERM Support
section, comparison table).

### Changed

**`kuml-gen-sql` repointed from UML stereotype matching to the ERM metamodel (V3.4.7)**

New `ErmSqlEmitter` is the single DDL-rendering engine for two equivalent input paths:
`SqlDdlGenerator` (UML direct path: `KumlDiagram` → `UmlToErmTransformer` → `ErmModel` →
`ErmSqlEmitter` → DDL) and the new `ErmSqlDdlGenerator` (ERM-first, via a new
`ErmCodeGenerator`/`ErmCodeGenRegistry` SPI in `kuml-codegen-api`). The emitter now supports
composite primary keys, indexes, views, check constraints, and referential actions (`ON
DELETE`/`ON UPDATE`) — none of which the old UML direct path could express. FK columns are
emitted inline in `CREATE TABLE` instead of via `ALTER TABLE ADD COLUMN`, many-to-many
associations produce real junction tables instead of TODO comments, and enums are emitted as
`VARCHAR` + `CHECK` instead of Postgres `CREATE TYPE` (deliberate behavior change). The Dual-
Annotations workaround from ADR-0016 (`«Table»` + `«Entity»` on the same class) is no longer
necessary now that the SQL path runs through the typed ERM model. `FlywayBaselineGenerator`
gains an ERM-first counterpart, `ErmFlywayBaselineGenerator`.

**`uml-to-exposed` / `uml-to-exposed-psm` deprecated (V3.4.8)**

Both remain fully functional; the recommended path for new UML → Exposed work is now the
ERM-based chain (`uml-to-exposed-via-erm`) introduced in the same wave.

### Fixed

- **`kuml-asciidoc`** — removed a leftover "ERM not yet supported" stub in
  `AsciidocRenderPipeline` (predating the ERM renderers of V3.4.2–V3.4.5), which blocked the
  Antora build of the new `erm-dsl.adoc` handbook page.
- **Handbook/CLI docs** — corrected the SQL generator option key from `dialect` to
  `sql-dialect` (the actual key read by `SqlDdlGenerator`/`ErmSqlDdlGenerator`) in
  `erm-dsl.adoc`, `codegen.adoc`, `cli.adoc`, and `quickstart.adoc`. The wrong key silently
  produced PostgreSQL DDL regardless of the requested dialect, since `postgres` is the
  default.

## [0.26.0] — 2026-07-07

### Added

**MDA persistence pipeline: UML → Kotlin Exposed ORM + Flyway baseline (ADR-0016)**

Adds a full model-driven-architecture path from a UML class diagram to a runnable Kotlin
Exposed persistence layer, driven by the Pepela Portal / Lapis Cloud stack (Kotlin + Exposed
ORM + PostgreSQL + Flyway). Delivered as three additive waves:

- **`uml-to-exposed` (Variante B — direct transformer)** — new module
  `kuml-codegen/kuml-codegen-m2m-exposed` with `UmlToExposedTransformer`, an M2M transformer
  (analogous to the existing `uml-to-jpa`) that emits one Kotlin Exposed `Table` object per
  `UmlClass` (`object Users : Table("users") { val id = long("id").autoIncrement(); ...;
  override val primaryKey = PrimaryKey(id) }`). Many-to-one associations become `reference()`
  foreign-key columns; many-to-many/collection sides and self-referential associations are
  intentionally skipped with an explanatory comment rather than emitting non-compiling code.

- **`uml-to-exposed-psm` (Variante A — renderable PSM)** — new profile module
  `kuml-profile-exposed` (extends `javaEeProfile`) defining `«Table»`, `«Column»`, and `«FK»`
  stereotypes, plus `UmlToExposedPsmTransformer` in the same module, which turns a raw PIM into
  a real, diagram-renderable UML model. Classes are dual-annotated (`«Table»` for PSM semantics
  and rendering, `«Entity»` for compatibility, since `kuml-gen-sql`'s stereotype detection
  matches literal names) so the PSM produces correct DDL through the existing SQL generator
  without any changes to it.

- **Flyway baseline generator** — `FlywayBaselineGenerator` (id `sql-flyway-baseline`) in
  `kuml-gen-sql`, a thin wrapper composing the existing `SqlDdlGenerator` and writing its output
  as `V<version>__<description>.sql` (Flyway's migration-file convention, default
  `V1__init.sql`) instead of the generic `schema.sql`. Works unchanged against either the raw
  PIM or the new Exposed PSM.

Deferred to a later wave: custom-type hooks for PostGIS geometry and TimescaleDB hypertables.

## [0.25.0] — 2026-07-07

### Added

**`kuml-mcp`: `kuml.examples` tool + granular per-type example resources (V3.3.1)**

LLMs working with kUML through an MCP client had no reliable way to request targeted syntax
examples for a specific diagram type — `kuml://dsl/examples` delivered all 42 bundled Vault
examples as a single blob, and many MCP clients never proactively fetch resources at all.
V3.3.1 addresses both problems with a two-part addition:

- **`kuml.examples` Tool** — a new MCP tool (Tools are proactively invoked by LLMs, unlike
  Resources) that accepts `language` (`uml` | `c4` | `sysml2` | `bpmn` | `blueprint`) and an
  optional `diagramType`, and returns the matching curated example script(s) (raw ` ```kuml `
  blocks) with a one-sentence description and the source note reference. Called with only
  `language`, it instead returns a discovery list of available diagram types for that language —
  supporting a natural "what can I draw → give me an example" flow. Invalid parameters produce
  structured `KUML-MCP-E-EXAMPLES-*` error codes with the list of valid values.

- **Granular per-type Resources** — 34 new Resources at `kuml://dsl/examples/<language>/<diagramType>`,
  all fed from the same `ExampleCatalog`. The existing aggregate Resource `kuml://dsl/examples` is
  unchanged (backward-compatible).

- **`ExampleCatalog`** — a hand-curated mapping of the 42 bundled Vault examples: 38 curated
  (classified by DSL entry point, not by German note title), 4 explicitly excluded (`00 Übersicht`
  + three SMIL animation variants). A completeness test enforces a catalog decision for every
  newly synced example, preventing silent gaps. `journey` is a `diagramType` under `blueprint`
  (both build `BlueprintModel`), not a separate language.

- **`BundledExamples`** — shared classpath-access layer (file- and jar-protocol) extracted from
  the previously private `ResourceRegistry` listing, with a defense-in-depth guard against
  path-like filenames.

Motivation from the GCR benchmark: Gemini scored 0 % first-shot on C4 and showed 64–69 %
hallucination rates on sequences — classic symptoms of missing syntax anchoring that a single
targeted few-shot example corrects. 76 tests, 0 failures, ktlint clean.

**`kuml-mcp`: granular per-language DSL reference resources (V3.3.2)**

Adds `kuml://dsl/reference/<language>` (`uml` | `sysml2` | `c4` | `bpmn`) as single-page
companions to the existing aggregate `kuml://dsl/reference` resource, mirroring the granular
per-`(language, diagramType)` example resources from V3.3.1. Lets an MCP client fetch just the
DSL reference for one diagram family instead of the full concatenated handbook text. `blueprint`
has no dedicated handbook reference page yet — out of scope for this wave.

## [0.24.6] — 2026-07-05

### Fixed

**`kuml-mcp`: every JSON-RPC response failed strict client-side validation, so the MCP
server never connected from Claude Code**

`McpServer`'s JSON encoder was configured with `encodeDefaults = true` but without
`explicitNulls = false`, so every response serialized *both* `result` and `error` — the
unused member as a literal `null` (e.g. `{"jsonrpc":"2.0","id":1,"result":{...},"error":null}`).
Strict MCP clients (Claude Code among them) validate responses against a JSON-RPC 2.0 union
schema that rejects a `result`/`error` pair appearing together at all, even when one side is
`null` — every otherwise-correct kuml-mcp response failed that validation, and the client
reported the connection itself as broken (not a per-call error) with no indication that the
payload shape was the cause. Fixed by adding `explicitNulls = false` to the encoder so only
the field that's actually set is serialized. Added a regression test
(`McpServerProtocolTest`) asserting neither key appears when unused. Verified with a manual
JSON-RPC handshake (`initialize` / `tools/list` / `tools/call` / an unknown-method error) and
a real `claude mcp list` connection, which now reports `✔ Connected` in ~4.5s instead of
timing out.

## [0.24.5] — 2026-07-05

### Fixed

**Chocolatey: `chocolateyUninstall.ps1` (kuml-desktop) could not be parsed at all**

Found during the first-ever real elevated `choco uninstall kuml-desktop` on Windows: the
script failed immediately with a PowerShell parse error ("The string is missing the
terminator: '.") before running any of its logic. Root cause: the script used a UTF-8
em-dash inside an active `Write-Warning` string, but the file had no UTF-8 BOM. Windows
PowerShell 5.1 reads BOM-less `.ps1` files using the system's ANSI codepage rather than
UTF-8, so those bytes decoded as unexpected characters and broke the tokenizer — since
PowerShell parses an entire script before executing any of it, this broke the whole file
regardless of which branch would actually have run. Fixed by replacing the em-dash with a
plain hyphen and adding a UTF-8 BOM to all four Chocolatey install/uninstall scripts as
defense-in-depth. Verified with `[System.Management.Automation.Language.Parser]::ParseFile`
(0 syntax errors) and a real elevated `choco uninstall kuml-desktop` round-trip.

**Test suite: `PluginScanPath.userPluginDir` had no test seam, silently writing into the
real `~/.kuml/plugins`**

`PluginInstallCommand`, `PluginRemoveCommand`, and `PluginUpgradeCommand` all read/write
`PluginScanPath.userPluginDir` directly, with no way to redirect it in tests (unlike
`KumlHome.base()`, which already supports a test-override system property). On a
development machine where the CLI test suite is rerun repeatedly, successful-upgrade test
cases in `PluginUpgradeCommandTest` copied their in-memory fixture JARs into the real
`~/.kuml/plugins/`, where they accumulated and were later picked up by unrelated test runs
(`PluginCommandTest`, `PluginCheckUpdatesCommandTest`), which then failed with
`ClassNotFoundException` for a class that only ever existed as an in-memory fixture. Added
the same test-seam pattern already used by `KumlHome` (`overrideUserPluginDirForTest` /
`clearTestOverride`, backed by a `kuml.plugins.dir` system property) and wired it into the
three affected test files. Test-only change; no production behaviour affected. Verified
with two consecutive full test suite runs, both green, with the real `~/.kuml/plugins`
left completely untouched.

### Also included in this release (test-only, no shipped-artifact change)

- Clikt's `CliktCommand.test(String)` testing helper tokenizes its argument with an
  escape-aware parser that treats backslash as an escape character, silently corrupting
  any Windows path passed as a single interpolated string (e.g.
  `C:\Users\...\kuml-trace-....json` arrived as `C:Users...kuml-trace-....json`). This is
  a test-only bug — production invocations are never affected, since the OS already splits
  the command line before the process starts. Converted 26 affected test files across
  `kuml-cli` to Clikt's `test(List<String>)` overload, which performs no re-tokenization.
  `:kuml-cli:test` went from 111 failing / 502 total to 0 failing on real Windows 11. (Not
  merged as a standalone release at the time — landed on `master` alongside v0.24.4's
  packaging fixes and ships in this version.)

## [0.24.4] — 2026-07-05

### Fixed

**Critical: `kuml.bat` could not start on Windows at all — Chocolatey, Homebrew-equivalent
runtime-zip download, every Windows channel affected**

This is the first release verified against a real Windows 11 host end-to-end (previously only
constructed/build-verified — no Windows machine had ever actually run `kuml.bat`). The Gradle
`application` plugin's generated Windows launcher lists the CLI's entire classpath (~300 jars —
AI providers, Compose Multiplatform, the AWS Bedrock SDK, the Kotlin compiler-embeddable, ELK,
Batik, Ktor, ...) on a single `set CLASSPATH=...` line, roughly 14.9 KB long. `cmd.exe` refuses to
read or execute any single line longer than ~8191 characters ("Die eingegebene Zeile ist zu
lang." / "The input line is too long."), so `kuml.bat` failed on every invocation before ever
reaching `java.exe` — on every Windows install of every version to date.

Splitting the assignment into many short `set CLASSPATH=%CLASSPATH%;...` appends does **not** fix
this: cmd.exe's ~8191-char ceiling also applies to the fully-expanded command it ultimately
executes, not just to literal source lines, so the launcher's closing invocation line hits the
identical limit once `%CLASSPATH%` is substituted at runtime.

Fixed with a "pathing jar" — the standard technique used by `maven-jar-plugin`'s classpath mode,
sbt-native-packager, and other JVM launchers facing the same problem: a stub jar with no class
files, just a `META-INF/MANIFEST.MF` `Class-Path:` attribute listing every real jar as a relative
filename. Per the JAR spec, manifest `Class-Path` entries resolve relative to the *containing
jar*, not the process's working directory, so the launcher now only ever needs
`-classpath kuml-windows-classpath.jar` — a single short path — and the JVM reads the rest
straight out of the manifest with no OS command-line involved, so no length limit applies.
Preserves the exact original jar order (unlike a `lib\*` wildcard, whose expansion order follows
NTFS directory enumeration and isn't guaranteed to match, which matters here because the bundled
Compose Multiplatform dependency tree intentionally carries more than one version of a handful of
jars).

Applied unconditionally to every generated Windows launcher (`kuml.bat` and `kuml-mcp.bat`),
regardless of how short its own classpath line looks: the actual failure depends on the
*expanded* line length, which varies with install path depth, not on jar count — confirmed by
reproducing the identical failure with `kuml-mcp.bat`'s much smaller (~90 jar) classpath at a
sufficiently deep install path.

Verified end-to-end on real Windows 11 without any system JDK on `PATH`/`JAVA_HOME`: `kuml
--version`, `kuml --help`, `kuml ai --help`, a full `kuml render` of
`docs/examples/kuml-getting-started.kuml.kts` (exercises the Kotlin scripting compiler, ELK
layout, and Batik SVG rendering), and a real `choco install kuml` against this release's own
published `kuml-runtime-*-windows-x86_64.zip` asset.

### Verified (no code change)

- **Windows Job Object sandbox** (`kuml-mcp` script execution cage, added in v0.23.3): closed the
  long-standing "constructed but never run on real Windows" gap. 8 new behavioural tests
  (`OsSandboxTest`) drive `WindowsJobObjectSandbox`/`OsSandbox.applyPostStart` against real running
  processes on a real Windows kernel — Job Object creation, `KILL_ON_JOB_CLOSE`,
  `JOB_OBJECT_LIMIT_PROCESS_MEMORY`, `JOB_OBJECT_LIMIT_ACTIVE_PROCESS=1` child-spawn blocking, and
  fail-closed/best-effort degradation. All 29 `OsSandboxTest` and all 22
  `SandboxSecurityAcceptanceTest` cases pass.
- **`kuml-desktop` Windows MSI** (`:kuml-desktop:packageMsi`): builds successfully on a real
  Windows host for the first time; structure validated via administrative MSI extraction (bundled
  JRE, correctly resolved classpath via jpackage's own per-jar `.cfg` mechanism, which is
  unaffected by the `cmd.exe` line-length bug above since it isn't a batch script).

### Changed

- A previously silent Windows sandbox degradation path (best-effort mode failing to install the
  Job Object cage) now logs a warning instead of failing silently, mirroring the existing Linux
  bwrap-missing warning.
- `.gitignore`: exclude `hs_err_pid*.log` — the Job Object memory-cap test intentionally drives a
  child JVM to a native OOM crash instead of a clean exit as part of verifying the cap works.

## [0.24.3] — 2026-07-05

### Fixed

**Actual root cause of the `libjli.dylib` ad-hoc-signing bug found and fixed: a missing `clean`**

v0.24.0, v0.24.1, and v0.24.2 all shipped believing signing was fixed; none of them actually were.
Root-caused via an isolated, temporary debug workflow (manual-dispatch-only, touched no release
channel) run directly against a real GitHub Actions macOS runner: `release.yml`'s "Build bundled
jlink runtime zip" step ran `./gradlew :kuml-mcp:installDist :kuml-cli:runtimeZip` without `clean`
first — the only signing-critical `./gradlew` invocation in the whole workflow that omitted it, in
violation of this project's own standing convention (always `clean` before any gradlew invocation,
adopted after past incidents of incremental-build/configuration-cache staleness). The sibling
`kuml-desktop` DMG build already ran with `clean` and was signed + notarized correctly in every
prior release attempt; the runtime-zip step, missing it, shipped ad-hoc every time. Multiple rounds
of live debug-workflow experimentation (mirroring `release.yml`'s exact two-invocation build+notarize
pattern, inspecting the signature of `libjli.dylib` both as a loose file and as packed inside the
actual zip) consistently signed correctly whenever `clean` was present and never reproduced the bug
under that condition. Added `clean` to the step; the debug workflow used to find this has been
deleted.

## [0.24.2] — 2026-07-05

### Still broken — see below

**v0.24.1's fix for the `libjli.dylib` ad-hoc-signing bug did not actually work.** The real
release build again signed only 43 of 44 Mach-O files and shipped the identical broken artifact —
confirmed by upgrading via Homebrew and hitting the same `dyld: ... different Team IDs` crash
again. This release does not claim to have fixed it; it adds real diagnostics (no more silently
swallowed read errors in the Mach-O detector, a hard build-time gate that locates
`libjli.dylib`/`libjvm.dylib` by filename and fails loudly with a full directory listing if either
is missing) so the next attempt is based on actual CI data instead of another guess. If you
installed v0.24.0 or v0.24.1 via Homebrew, `kuml`/`kuml-mcp` will not run — do not upgrade to
v0.24.2 expecting a fix; wait for the version that follows it.

## [0.24.1] — 2026-07-05

### Fixed

**Critical: Homebrew `kuml`/`kuml-mcp` failed to launch — `libjli.dylib` shipped ad-hoc-signed
despite v0.24.0's signing work**

The v0.24.0 release's `signBundledRuntime` task detected Mach-O files by shelling out to the
`file` command and pattern-matching its text output. On the actual GitHub Actions macOS release
runner, this signed only 43 of the 44 Mach-O files a local build signs — `runtime/lib/libjli.dylib`
(the exact file the original AMFI bug report named) was never recognized as Mach-O in that
environment, so it was never signed at all and shipped with its original ad-hoc signature. Every
real `brew install kuml` / `brew install --cask kuml-desktop` user hit a hard crash on launch:

```
dyld: Library not loaded: @rpath/libjli.dylib
code signature ... not valid for use in process: mapping process and mapped file
(non-platform) have different Team IDs
```

Fixed by replacing the `file`-command text match with direct magic-byte detection (reads each
file's first 4 bytes, compares against the six known Mach-O/fat-binary magic numbers) — no
external process, no version/environment drift possible. Also added a post-signing verification
gate: `signBundledRuntime` now independently re-scans the entire runtime image after signing and
fails the build if any Mach-O file — not just the ones the task believed it signed — still shows an
ad-hoc signature or missing Team ID. This closes the exact blind spot that let v0.24.0 ship broken:
a file invisible to the signing loop was previously invisible to verification too.

## [0.24.0] — 2026-07-04

### Added

**MCP script-evaluation sandbox — a nine-wave defence-in-depth overhaul**

Prior to this release the `kuml-mcp` server evaluated untrusted scripts (from `kuml.render`/
`validate`/`list_elements`/`describe`/`generate` and the `kuml.run.*` runtime tools) in-process,
in the server's own JVM, with `wholeClasspath = true` and no isolation. The only barrier was the
`KumlScriptGuard` static denylist — and even that had a hole. This release rebuilds the evaluation
path as a layered sandbox. The layers are honest about what each does and does not stop; a
consolidated `SECURITY-COVERAGE.md` matrix (attack vector × layer) ships alongside the code, and a
`SandboxSecurityAcceptanceTest` walks the full threat model (filesystem exfiltration, network
pivot, persistence, DoS, denylist bypass, process-start) end-to-end through the real evaluator.

* **`KumlScriptGuard` denylist hardening (layer 1).** Closed reflection-based bypasses: the prior
  list blocked `Class.forName`/`ProcessBuilder`/`Runtime.getRuntime` literally, but a payload
  routing through `getMethod("getRuntime").invoke(null)` or `getConstructor().newInstance()` passed
  cleanly and reached arbitrary code execution. Added patterns for `getMethod`/`getMethods`,
  `getField`, `getConstructor`/`getDeclaredConstructor`, `newInstance`, reflective `.invoke(`,
  `loadClass`, `MethodHandles`, `KCallable`, `::class.java` and `isAccessible`; added missing
  file-I/O primitives, `System.getProperties()`, `kotlin.system.exitProcess`, thread constructors,
  and a 256 KiB script-length cap before the regex scan. This remains a denylist, **not** a
  sandbox — which is why the following waves exist.

* **Child-process isolation + warm worker pool (layers 2–3).** A new `ScriptEvaluator` abstraction
  runs each untrusted script in a fresh, short-lived child JVM communicating over a minimal
  newline-delimited JSON IPC protocol, with a wall-clock timeout (default 15 s →
  `destroyForcibly()`), an `-Xmx` cap (default 256m) so a child OOM never touches the server heap,
  a fixed argv (no shell → no command injection), a cleared child environment (only `PATH`+`TMPDIR`
  restored, so server secrets are not inherited), and bounded stdout reads. The cold-start cost
  (~1.6 s/call measured on macOS) is then amortised by a `WorkerPool` of pre-started, use-once
  workers, cutting per-call overhead to roughly ~280 ms. The evaluator is **fail-closed**: an
  IPC/launch failure returns a `SANDBOX` error rather than silently re-running the script in-process
  (`KUML_MCP_SANDBOX_MODE`, default child-process; operators who cannot spawn child JVMs opt out
  explicitly with `KUML_MCP_SANDBOX_MODE=in-process`). Its value over the denylist alone is proven
  by a `while(true){}` test — not caught by any denylist — that the timeout kills while the parent
  stays responsive.

* **OS-native cages around the worker (layers 4–6, `KUML_MCP_SANDBOX_OS_ISOLATION`).**
  * **macOS** (`OsSandbox` + a bundled `kuml-worker.macos.sb` seatbelt profile via `sandbox-exec`):
    deny-by-default — network denied, file-writes confined to a per-worker temp dir, reads of
    `~/.ssh`/`~/.aws`/`~/.gnupg`/`~/.config/gcloud`/Keychains explicitly denied. Default `required`
    on macOS (launch fails closed if the cage cannot be applied). Behavioural escape tests
    (denylist-independent raw Java file-write to `$HOME`, raw-IP + DNS connect, `~/.ssh` read)
    confirm each is allowed with no sandbox and blocked by the kernel under the profile.
  * **Linux** (`bwrap`/bubblewrap): mirrors the macOS posture with `--unshare-all`, a per-worker
    read-write bind shadowing a broad root ro-bind, and no network. This wave was first written on
    a macOS machine and shipped construction-verified only; it has since been **verified on real
    Ubuntu 26.04 / kernel 7.0 hardware** using the same raw-escape methodology. That verification
    uncovered and fixed a real gap: the broad `--ro-bind / /` posture (needed for the embedded
    Kotlin compiler's scattered reads) left `~/.ssh`/`~/.aws`/`~/.gnupg`/`~/.config/gcloud`
    **readable** — the macOS profile had an explicit read-deny for these, the Linux command did not.
    Fixed by shadowing each existing secret directory with a private empty `--tmpfs` after the root
    ro-bind. Linux stays **best-effort** (not `required`): `bwrap` availability is inconsistent
    across distros/containers, and the container / no-unprivileged-userns degradation path is not
    yet verified.
  * **Windows** (`WindowsJobObjectSandbox`, JNA-bound Job Object: memory cap, active-process=1
    anti-fork-bomb, kill-on-close). **This path has never run on real Windows** — it was implemented
    on macOS with no ability to make a single Win32 call. It is default best-effort and honestly
    documents its gaps: Job Objects have **no network egress control** (not faked with UI-restriction
    flags), filesystem confinement is process/memory/kill-on-close only (no bind-mount equivalent),
    and there is a theoretical post-start race before `AssignProcessToJobObject`. Needs
    `windows-latest` CI before its default can move to `required`.

* **Restricted ClassLoader + curated classpath inside the worker (layer 7,
  `KUML_MCP_SANDBOX_CLASSLOADER`).** A second in-JVM defence behind the OS cage, fully testable on
  macOS. `SandboxClasspath` replaces `wholeClasspath = true` with a narrow jar set (`kuml-*`,
  kotlin-stdlib/-reflect, kotlinx-serialization/-io/atomicfu), so a script naming JNA or the Kotlin
  compiler fails with an unresolved-reference **compile** error before its body runs; an
  `AllowlistClassLoader` (real default-deny) sits behind it as belt-and-braces. Documented limit:
  JDK boot-layer classes (`java.*`, most `jdk.*`) are **not** filterable by a user classloader —
  neutralising their effects stays the OS cage's job. The trusted in-process CLI path is unchanged.

* **Experimental Data-DSL interpreter (layer 9, `KUML_MCP_SANDBOX_EVAL_STRATEGY=interpreter`).**
  An opt-in strategy that **interprets** the kUML DSL (`DslLexer` → `DslParser` → `DslInterpreter`
  driving the real DSL builders) instead of compiling it through the embedded Kotlin compiler, so
  RCE is structurally impossible — there is no grammar production for reflection/process/IO.
  **Deliberately partial: UML class diagrams only** (a fixed builder vocabulary and a small language
  subset — `val` bindings, positional/named args, trailing lambdas, string/int/bool literals, enum
  refs; no loops, conditionals, arithmetic, method chains, or string interpolation). All other
  diagram types are recognised by name and rejected with a "use `--eval-strategy=compiler`" message.
  The production default stays `compiler` (all containment layers active); a test proves the
  interpreter and compiler produce a byte-identical `KumlDiagram` for the supported subset.

**MP4 export for animated diagrams**

`kuml render --animated -f mp4` now encodes SMIL-animated diagrams to H.264/yuv420p MP4 via
`ffmpeg` (new `Mp4Encoder` in `kuml-io-anim`), alongside the existing APNG/WebP outputs. The
alpha-channel limitation of H.264 is documented rather than papered over.

**WASM playground: C4 / SysML 2 / BPMN / Blueprint rendering + real grid layout**

The browser-hosted Kotlin/Wasm playground previously rendered only UML class diagrams. New wasmJs
entry points (`renderC4DiagramJson`, `renderSysml2DiagramJson`, `renderBpmnDiagramJson`,
`renderBlueprintDiagramJson`) now decode and render C4, all 8 SysML 2 diagram kinds, all 4 BPMN
diagram types, and Blueprint diagrams entirely client-side. `kuml-layout-grid` was converted from a
JVM-only module to multiplatform, so `renderDiagramJsonWithGrid` computes a real multi-column,
content-sized layout instead of the previous single-row demo scaffold (ELK remains JVM-only). `kuml
dump-json` gained `--model-out` and now supports the same metamodels. All wasm entry points enforce
an 8 MiB UTF-8 payload cap before decoding untrusted browser JSON. KerML remains out of scope — no
`KumlSvgRenderer` overload exists for it on any platform, documented rather than faked.

**Chocolatey packaging for Windows**

A self-contained `kuml-mcp` launcher (`bin/kuml-mcp.bat`, patched the same way `kuml.bat` already
is) is now bundled so `kuml-mcp` runs without a system JDK on Windows and Chocolatey can shim a
`kuml-mcp` command. `kuml-desktop` is additionally published as its **own** Chocolatey package (own
package ID, MSI-based install via a new `packageMsi`/`publish-chocolatey-desktop` release job) —
the Windows counterpart to the macOS DMG/Cask channel. Neither has been exercised by a real `choco
install` yet — the MSI/WiX backend is Windows-only and both need Windows CI verification before
they can be trusted end-to-end.

**Handbook: live-rendered C4 / BPMN / SysML 2 diagrams + theme gallery**

The Antora pre-render bridge (`AsciidocRenderPipeline`) now renders C4, all 8 SysML 2 diagram
types, and all 4 BPMN diagram types inline — previously only UML and Blueprint blocks rendered and
the rest threw a "not yet supported" error. Dispatch mirrors the CLI `RenderPipeline` (same ELK
bridges, same per-kind `toSvg` overloads). A per-block `theme="..."` AsciiDoc attribute was added,
used by a new "Theme gallery" in `themes.adoc` that renders the same diagram once per built-in theme
(plain/kuml/elegant/playful). The `c4-dsl`/`bpmn-dsl`/`sysml2` pages now carry full runnable
`[source,kuml]` blocks sourced from the vault examples in place of Kotlin-only fragments, and
`uml-dsl.adoc` also documents all 8 previously-undocumented UML types (Package, Deployment,
Activity, Communication, Profile, Timing, Interaction Overview, Composite Structure).

**Apple Developer ID signing + notarization for the macOS artifacts (V3.2.25–27)**

The `kuml-desktop` DMG and the jlink-bundled JRE runtime (`kuml`/`kuml-mcp` CLI) are now signed
with a Developer ID identity under the hardened runtime and notarized (the DMG is additionally
stapled; the bare runtime zip cannot be stapled and correctly falls back to an online Gatekeeper
check). This fixes a real, previously-documented startup failure: `kuml-mcp` (and `kuml`) refused
to launch as a child of a hardened parent process (e.g. Claude Desktop) because macOS AMFI /
Library Validation rejected the bundled jlink JRE's ad-hoc-signed native libraries. A new
`signBundledRuntime` Gradle task signs every Mach-O under the runtime image bottom-up — including
native libraries **nested inside dependency jars** (JNA, sqlite-jdbc, Jansi), which notarytool
requires and which was discovered during local end-to-end verification. The hardened-runtime
entitlements are the minimum a HotSpot-JIT'd JVM needs (`allow-jit` +
`allow-unsigned-executable-memory`); a broader `disable-library-validation` entitlement was tried
and dropped after security review found it added attack surface without capability, since every
native lib is now signed with the same identity. All signing is gated on `KUML_SIGN_IDENTITY`, so
unsigned local/CI builds are unaffected. The pipeline (`release.yml`) now builds an ephemeral
signing keychain from repo secrets on both macOS runtime legs and the desktop-DMG job, with an
`apple_gate` step that makes every signing step no-op cleanly when the secrets are absent.

Honesty note: this was all verified **locally** against a real Developer ID certificate and App
Store Connect API key (signed DMG passes `spctl` + `stapler validate`; the runtime zip notarizes;
`kuml --version`, a real `classDiagram` render, and the `kuml-mcp` JSON-RPC handshake all succeed
post-signing). No real GitHub Actions run has exercised the CI wiring — that needs an actual tag
push. If the pipeline behaves as intended, **v0.24.0 should be the first release whose macOS
artifacts actually ship signed + notarized**, but that has not been proven against a real CI run.

### Changed

**Build: Gradle 10 preparation, dependency bumps, warning cleanup**

Bumped JNA (5.16.0 → 5.19.1), Compose Multiplatform (1.9.0 → 1.11.1, with material3 decoupled to
its own ref), graalvm-native (1.1.1 → 1.1.3), vanniktech-publish (0.36.0 → 0.37.0), and eclipse-emf
(2.36.0 → 2.40.0); removed a dead assertj catalog entry. Migrated the deprecated Compose plugin-DSL
string accessors to catalog refs and `TabRow` → `PrimaryTabRow`. The Problems report is now empty
with zero `@Suppress`/`-nowarn`/level downgrades — `@OptIn(ExperimentalWasmDsl)` added to the wasmJs
build scripts, redundant null checks / casts / `else` branches removed, and per-call `Json { … }`
instances hoisted into shared ones. The single remaining Gradle-10 "Project object as dependency
notation" warning originates inside the third-party GraalVM native-build-tools plugin (fixed
upstream, not yet released past 1.1.3), not in any kUML-authored build script.

**Docs: stale README facts corrected across many files**

Bumped stale `v0.20.5` version pins (Docker image, native installers, Maven Central coordinate) to
current across `README.adoc`; replaced a placeholder `0.1.0` Maven Central version — never actually
published — in ten module READMEs with the real released version; added the `kuml-wasm-playground`
module entry and marked `kuml-layout-grid` multiplatform; corrected the `kuml-packaging` entry
(jpackage installers, not GraalVM Native Image); rewrote `kuml-cli/README.adoc`'s Subcommands and
Options sections (17 missing subcommands added, `--theme` default corrected to `kuml`, and the
`--layout`/`--animated`/`--trace`/`--speed`/`--config` options plus latex/apng/webp/mp4 formats
documented); and updated the `kuml-ai-*` and `kuml-metamodel-bpmn` READMEs that still described
already-shipped features as deferred. Added `FUNDING.yml` with GitHub and PayPal links.

### Fixed

**MP4/WebP encoder: locale-dependent framerate formatting**

`"%.3f".format(fps)` used Kotlin's default-locale `String.format`, so on a non-US system (e.g.
`de_DE`) it emitted a decimal comma (`5,000`) for ffmpeg's `-framerate`, which ffmpeg's parser
rejects. Both `Mp4Encoder` and `WebpEncoder` now use `String.format(Locale.ROOT, "%.3f", fps)`,
matching the fix `SmilTimelineFrameSampler` already applies for this exact bug class. Found during a
real end-to-end MP4 verification on a German-locale machine — invisible on the English-locale
machines the feature was originally built on.

**MP4 encoder: odd frame dimensions rejected by libx264**

H.264/yuv420p requires even width and height, but kUML renders have layout-driven, frequently-odd
dimensions (a real STM render came out at 1024×3459), which made libx264 refuse with "height not
divisible by 2". `Mp4Encoder` now appends `scale=trunc(iw/2)*2:trunc(ih/2)*2` to the `-vf` chain
(the standard fix), cropping at most 1 px. WebP has no such constraint, so this is an MP4-only fix.
A new regression case covers odd (5×7) frame dimensions.

**Handbook: `--animated` CLI syntax in the SMIL Animation page**

Every example showed `--animated <trace-file>` as a single valued option, but the CLI has
`--animated` as a boolean flag plus a separate `--trace <file>` option — the documented form failed
with "got unexpected extra argument". Fixed all six examples to `--animated --trace <file>`
(confirmed while verifying MP4 export end-to-end).

### Security

**`KumlScriptGuard` bypass in the `kuml.run.*` MCP tools — guard was never invoked on the runtime
script path**

The five authoring tools ran their scripts through `KumlScriptGuard`, but the `kuml.run.*` runtime
tools evaluated scripts through `RuntimeSessionManager` on a path that **never called the guard at
all** — the denylist that was the sole barrier for authoring tools did not apply to the runtime
session path. All MCP script paths now route through a single `McpScriptEvaluator`; no direct
`KumlScriptHost.eval` call remains in `kuml-mcp` production code. This closed the immediate hole; the
sandbox overhaul in **Added** replaces the "denylist is the only barrier" posture entirely.

**Additional defence-in-depth from the full-project security audit**

EMF XMI import (`XmiReader`, `ProfileXmiImporter`) used EMF's eager `getResource(uri, true)` overload
whose default SAX parser resolves external entities and processes DOCTYPE — an XXE / billion-laughs
vector on attacker-supplied `.xmi`/`.uml` files. A shared `EmfXmlSecurity.secureLoadOptions()`
(disallow-doctype-decl, external entities off, external-DTD off) now hardens those load paths,
mirroring the existing ARXML/BPMN importer hardening. Separately, the last-resort plaintext API-key
store (`PlainJsonFallbackBackend`) now best-effort restricts its file to POSIX `0600` so other local
users cannot read stored keys (no-op on non-POSIX filesystems).

## [0.23.2] — 2026-07-03

### Fixed

**UML edge labels: halo rendering for association role names, multiplicity and dependency labels**

Labels on UML class-diagram edges — association role names (`role = "orders"`, `role = "items"`),
multiplicity labels (`0..*`, `1..*`) and dependency/connector names (`"notifies"`, `"«include»"`,
`"«extend»"`) — were emitted as a single `<text>` element without the two-pass halo that C4 and
BPMN edges already use. When the edge polyline crossed or ran directly through the label glyph
run, the stroke was visible through the text, making it hard to read — particularly in the
Order-Domain sample (`01 UML Klasse – Order Domain`) reported visually in the Obsidian plugin.

Fix: three changes in `UmlEdgesSvg.kt` and one CSS addition in `SvgDocument.kt`:

* `renderEdgeLabel` (mid-edge labels) now delegates to `renderEdgeLabelWithHalo`, emitting the
  `kuml-edge-label-halo` background pass before the visible `kuml-edge-label` text — identical to
  what C4 interaction edges and BPMN message flows already do.
* `endpointLabel` (source/target-end multiplicity and role names) now emits a `kuml-small-halo`
  background element before the `kuml-small` label text. A matching CSS class is added to
  `SvgDocument.buildDefs` with the same stroke technique as `kuml-edge-label-halo`.
* `renderUmlLink` source/target role labels are refactored to use `endpointLabel` (removing the
  inline duplication), picking up the halo for free.

The fix is Batik-safe (no `paint-order` reliance): the halo is always a separate preceding sibling
`<text>` element in z-order, identical to the Graphviz `xlabel` technique used elsewhere in kUML.

## [0.23.1] — 2026-07-03

### Added

**UML Comment / Note element**

`kuml-core-ocl`'s sibling metamodel module `kuml-metamodel-uml` gains `UmlComment` — the classic
UML note: a free-text annotation box with a folded top-right corner, optionally attached to zero
or more model elements by a dashed line (`UmlCommentLink`, modelled as a first-class
`UmlRelationship`). Available via `comment(text = ..., firstAnchor = ..., ...)` on class, sequence,
and state-machine diagram bodies — other diagram types (BPMN, SysML 2, C4, component, use case,
activity, object, deployment, package, profile, composite structure, communication, timing,
interaction-overview) do not have a `comment()` DSL function yet, a documented scope limitation
rather than an oversight. Comment body text is always emitted through the existing XML-escaping
`SvgBuilder.text()` path — pinned by dedicated XSS regression tests — since SVG output is
frequently embedded in browsers (kuml.dev playground, Obsidian previews, handbook pages).

### Fixed

**Website: v0.23.0 What's New entry and stale playground examples**

The kuml.dev release choreography step was missed for v0.23.0 — the site still showed 0.22.0 as
latest and the Playground's rendered SVGs were stale (the CI deploy runs a plain `npm run build`,
which does not re-render Playground SVGs; that step is a local, pre-commit convention). Added the
missing What's New entry (EN+DE) and re-rendered all Playground SVGs.

## [0.23.0] — 2026-07-02

### Added

**OCL: full 2.4/2.5 expression language (was: basic-constraints subset)**

`kuml-core-ocl` now implements the complete OCL iterator/expression surface instead of a small
subset: collection operations `select`/`reject`/`collect`/`iterate`/`any`/`one`/`sortedBy`/
`isUnique`/`sum`/`count`/`including`/`excluding`/`union`/`intersection`/`first`/`last`/`asSet`/
`asSequence`, `let`/`in` and `if`/`then`/`else`/`endif` expressions, and `Real` arithmetic with
correct Int/Real promotion. Association-end navigation (including opposite ends and multi-step
chains) replaces the previous hardcoded per-class property table with a metamodel-driven
accessor — no reflection, so it stays Native-Image/KMP-safe. `closure()` walks the association
graph cycle-safely. Adds type operations `oclIsTypeOf`/`oclIsKindOf`/`oclAsType`/
`oclIsUndefined`/`oclIsInvalid` against the classifier + generalization hierarchy, plus
`def:`/`pre:`/`post:`/`body:` constraint-kind stereotypes (with `result` and `@pre` snapshot
support for postconditions) and matching `invariant()`/`definition()`/`precondition()`/
`postcondition()`/`body()` DSL builders. OCL constraint validation now also covers **BPMN** and
**SysML 2** models (previously UML-only), and `KumlViolation` carries a real source position
(line/column) tracked through the lexer/parser. `kuml validate --output json` (alias
`--format`) includes the new BPMN/SysML2 sections and source positions. A new conformance test
suite exercises OMG OCL §7.4–7.6 examples plus a completed String/Integer/Real standard-library
surface (`substring`, `indexOf`, `abs`, `floor`, `round`, `max`, `min`, `mod`, `div`, …), with an
honest coverage matrix documenting what remains deliberately unsupported (e.g. `Tuple` types,
`oclType()` reflection, collection literals).

**MCP Resources — DSL knowledge as a Lehrkanal, not just a feedback loop**

`kuml-mcp` now advertises `capabilities.resources` and serves three resources so MCP clients
(Claude Desktop, Cursor, …) can load kUML's DSL knowledge automatically instead of only
learning it through render/compile-error iteration: `kuml://dsl/reference` (bundled handbook
DSL reference pages), `kuml://dsl/examples` (curated vault example scripts), and
`kuml://dsl/schema` (machine-readable builder-signature schema). `resources/list` and
`resources/read` are wired analogously to the existing `tools/list`/`tools/call` handlers.

**Distribution: `brew install kuml` now ships the MCP server, plus a Desktop Cask**

The standalone `kuml-mcp` binary is bundled into the shared `runtimeZip` artifact (own `mcp/`
subtree to avoid jar-dedup collisions with the CLI's `lib/`), so Homebrew/SDKMan! installs get a
working MCP server out of the box. The Homebrew formula symlinks `bin/kuml-mcp` with a
JSON-RPC smoke test. `kuml-desktop` gets its own Homebrew Cask (`brew install --cask
kuml-desktop`); this required adding a first-ever `kuml-desktop` DMG build+upload job to the
release workflow, since no such job existed before.

**Handbook: live-rendered `[kuml]` diagrams via a new `kuml asciidoc` bridge**

Antora runs on Asciidoctor.js, which cannot load the JVM-based `kuml-asciidoc` Asciidoctor
extension directly. Instead of skipping the integration, a new `kuml asciidoc` CLI subcommand
pre-renders `[source,kuml]` blocks to SVG before the Antora build consumes the tree
(`scripts/build-handbook.sh`), so handbook pages embed real, live-rendered example diagrams
(DSL source and image stay in the same file) rather than static screenshots. Also fixes a stale
User-Journey/Blueprint DSL example in the handbook that referenced a long-removed builder API.

**Vault examples: element-depth completeness audit**

Extended 8 existing vault example notes to cover previously-missing DSL elements/parameters
across UML, BPMN, and C4 (rather than adding new fragmented examples), with a gap matrix
documenting what was closed and what was deliberately left out. Kept in sync with the kUML repo
classpath-test-resources and the kuml.dev playground per the existing sync convention.

**Animated Diagrams section in the README**

Recovers a previously-drafted-but-never-committed showcase of the three SMIL animation examples
(UML Sequence message-dots, State Machine highlighting, BPMN token flow) directly in the
project README.

### Fixed

**Maven Central skip-guard now checks all three KMP legs, not just `-jvm`**

The release workflow's idempotency probe (used to skip `publishToMavenCentral` on a workflow
re-run) previously checked only the `-jvm` leg of a representative module. A partial publish
failure (e.g. `-jvm`/`-js` succeed but `-wasm-js` is rejected by Central's async validator)
would have made a retry falsely report "already published" and skip the entire publish step,
permanently orphaning the missing legs for that immutable version. The guard now requires all
three legs (`jvm`/`js`/`wasm-js`) to be present before skipping.

**MCP documentation corrections (D-1/D-2/D-3/D-5/D-7 from the 2026-07-01 audit)**

`README.adoc` no longer references a nonexistent `kuml.diagram.*` tool prefix (the real 5
authoring tools are `kuml.render`/`validate`/`list_elements`/`describe`/`generate`). The
Behaviour-Runtime-MCP handbook page's parameter names now match the actual tool schemas
(`sessionId`, `source`, `element`, `event`, `variables`/`forceState`, the real `run.stop`
response shape). The nonexistent `kuml ai mcp-stdio` command is replaced with the real
`kuml-mcp` binary launch path. The website's MCP feature card and a new
`authoring-mcp.adoc` handbook page now correctly describe all 10 tools (5 authoring + 5
runtime).

## [0.22.0] — 2026-07-01

### Added

**Animated APNG / WebP export (V3.2 addendum)**

New module `kuml-io-anim`. `kuml render --animated -f apng` / `-f webp` renders SMIL-animated
diagrams to a real animated raster file — no browser required. Frame extraction defaults to a
Batik clock-freeze pipeline (`BatikFrameSampler`, painting the GVT tree directly) with a
dependency-free `SmilTimelineFrameSampler` fallback (string-based SVG mutation, avoiding a JAXP
namespace-reprefixing bug that silently produced transparent frames, plus a `Locale.ROOT` fix for
German-locale float formatting, plus correct SMIL "sandwich" resolution so only the
latest-started animation among overlapping cycles wins). APNG encoding is a from-scratch
`acTL`/`fcTL`/`fdAT` assembler; WebP goes through `ffmpeg`. DoS guards: 500 frames / 30 s / 50 MB
via `FrameBudget` + `SizeLimitedByteArrayOutputStream`. Wired into the CLI (`-f apng`/`-f webp`,
requires `--animated`) and the JetBrains export dropdown (WebP greyed out when `ffmpeg` is
missing).

**BPMN Choreography — dedicated grid layout and constraint checks**

Choreography diagrams no longer reuse the generic ELK-based BPMN layout. A new
`ChoreographyGridLayout` lays out participant bands on a purpose-built grid (topological
ranking, per-column lane assignment, loop back-edge routing below all lanes), wired into the
CLI, desktop, Gradle, and web render pipelines. Adds `BpmnConstraintChecker` rules for
choreography diagrams (dangling flow refs, unreachable elements, gateway condition mismatches,
participant-band continuity). Fixes a layout bug where message-envelope glyphs on adjacent
choreography tasks could visually collide with neighboring lanes — vertical reserve is now
scoped per originating column instead of applied globally.

**Core and renderer modules migrated to Kotlin Multiplatform — jvm/js/wasmJs**

`kuml-core-model`, `kuml-metamodel-uml`, `kuml-metamodel-c4`, `kuml-profile-api`,
`kuml-core-dsl`, `kuml-core-expr`, `kuml-metamodel-kerml`, `kuml-metamodel-sysml2`,
`kuml-metamodel-bpmn`, `kuml-metamodel-blueprint`, `kuml-layout-api`, `kuml-themes-core`,
`kuml-layout-bridge`, and `kuml-io-svg` are now Kotlin Multiplatform modules targeting `jvm`,
`js`, and `wasmJs`, using `expect`/`actual` declarations (`ServiceLoader`, hex/number
formatting) and `kotlinx-atomicfu` in place of JVM-only concurrency primitives. `kuml-render-smil`
and `kuml-runtime-core` remain JVM-only, wired as `jvmMain`-only dependencies where still needed.
Maven Central publishing was extended to multi-target coordinates (`-jvm`/`-js`/`-wasm-js`) for
the migrated modules via `vanniktech`'s `KotlinMultiplatform` publication, alongside the existing
`KotlinJvm` publication for JVM-only modules (publishing config only — no production Maven
Central publish has been run yet for the new coordinates).

**Client-side WASM rendering in the kuml.dev Playground**

`KumlDiagram` (and the UML element hierarchy) is now `kotlinx.serialization`-serializable. A new
`kuml-wasm-playground` module exposes `renderDiagramJson(diagramJson, layoutJson): String`,
decoding a real `KumlDiagram` + `LayoutResult` and rendering SVG entirely in Kotlin/Wasm — no JVM,
no CLI. A new `kuml dump-json` CLI command dumps a UML script's parsed diagram + computed layout
as JSON in the exact shape the wasm entry point expects. Scope is UML-only for now (C4, BPMN,
SysML2, KerML, and Blueprint element types are not yet registered in the serializers module).
The kuml.dev Playground gained a "Render via WASM (experimental)" toggle on the UML class-diagram
example that swaps the pre-rendered SVG for a live client-side WASM render, and
`render-playground.mjs` gained a `KUML_PLAYGROUND_ENGINE=wasm` build-time mode (only active when
the configured theme is `plain`, since the wasm renderer does not yet take a theme parameter).

## [0.21.0] — 2026-06-30

### Added

**BPMN 2.0 Choreography diagrams — metamodel, DSL, and SVG renderer (V3.2.1–V3.2.2)**

New BPMN Choreography notation: `ChoreographyTask`, `ChoreographyGateway`, and `ChoreographyEvent`
nodes connected by `MessageFlow` and `ChoreographySequenceFlow`. The SVG renderer draws
ChoreographyTasks with the characteristic double border and participant bands (initiator pinned to
the top band, responder to the bottom band) per the BPMN 2.0 spec.

**BPMN 2.0 Conversation diagrams — metamodel, DSL, and SVG renderer (V3.2.3)**

New BPMN Conversation notation: `ConversationNode`, `ConversationLink`, and `CallConversation`,
rendered with hexagon shapes for the conversation nodes.

**BPMN Choreography + Conversation wired into the CLI with vault examples and tests (V3.2.4)**

Both new BPMN sub-notations are now reachable through the CLI render pipeline, backed by new vault
examples (`36 BPMN Conversation – PdV Kommunikation`, `37 BPMN Choreography – Bestellprozess`) and
render smoke tests.

**UML Sequence Diagram animation — animated message dots (SMIL)**

`kuml render --animated` now animates UML sequence diagrams: messages travel as `animateMotion`
dots along the message arrows. Built on a new `TraceEntry` model (`MessageSent` / `MessageReceived`
sealed subclasses), `SequenceMessageTimelineBuilder`, `SequenceSmilRenderer`,
`AnimatedSequenceRenderResult`, and `SequenceAnimationContext`. Includes a DoS-guard and injection
tests. New vault example `19 UML Sequence animiert – API Submit`.

**JetBrains plugin — theme selection and SVG/PNG/TeX export**

The JetBrains preview toolbar gains a theme combobox (`kuml`, `plain`, `elegant`, `playful`),
persisted via `PropertiesComponent` (key `dev.kuml.jetbrains.theme`, default `kuml`), and an export
dropdown (SVG / PNG / TeX) that auto-saves the result via a background CLI invocation with balloon
notifications (new `kUML Export` `NotificationGroup` in `plugin.xml`). Covered by
`KumlPreviewPanelThemeTest` and `KumlExportActionTest`.

### Fixed

**fix(cli): wire `SequenceSmilRenderer` into the animated render dispatch**

`RenderPipeline`'s animated dispatch now routes UML sequence diagrams to `SequenceSmilRenderer`;
previously the renderer existed but was never invoked from the CLI path.

**fix(smil): BPMN task pulse animation via overlay-rect**

BPMN task highlighting now uses a dedicated transparent overlay rect (`fill=none`, `stroke-width=0`,
`pointer-events=none`) targeting `-box-pulse` instead of `-box`, fixing browser-inconsistent SMIL
`stroke-width` animation behaviour.

### Changed

**chore: dependency updates, divider refactor, and BPMN example refresh**

Updated build dependencies, refactored divider rendering, replaced outdated `xmlEscapeText` calls,
streamlined Gradle task registration, and refreshed several BPMN vault examples.

## [0.20.5] — 2026-06-29

### Changed

**Default theme switched from `plain` to `kuml` across all render pipelines**

Rendering without an explicit `--theme` flag or `kuml.config.kts` now uses the full-featured
`kuml` house theme (brand colours, blue accents, Inter font) instead of the minimal grayscale
`plain` theme. This affects the CLI (`RenderPipeline`), Web/Server pipeline (`WebRenderPipeline`,
used by the Obsidian plugin's auto mode), the Gradle plugin (`KumlExtension` convention), and the
Desktop app (`AppSettings`, `DesktopRenderPipeline`). The Obsidian plugin's server-mode default
(`KumlServerRenderer.ts`) was aligned to `kuml` as well, so CLI and server render paths now share
the same default. Set `--theme plain` (or `theme.set("plain")`) to restore the old grayscale look.

### Fixed

**fix(bpmn): MessageFlow label overlapped by the dashed edge line**

MessageFlow labels (e.g. "Purchase Order" in the `32 BPMN Collaboration – Customer und Supplier`
vault example) were anchored at the array midpoint of the route — for an L-shaped two-pool flow
that is the bend corner, so the label was crammed 4 px next to the line and its glyphs collided
with the dashed edge. `renderBpmnMessageFlow` now reuses `EdgeLabelGeometry.midAnchor` (the same
path C4/UML edges take): the label is placed at the midpoint of the *longest* polyline segment,
offset perpendicular to it (10 px beside a vertical run, above a horizontal run), and drawn with a
background halo so it stays readable even where it crosses the line.

**fix(bpmn): event and gateway labels covered by ELK-routed edges**

Events and gateways render labels below their shape (`y + shapeH + 12 px`); ELK routed edges from
the node bounds, ending directly in the label area. Layout bounds are now inflated to include label
space (`DEFAULT_EVENT_SIZE` 36×36→36×56, `DEFAULT_GATEWAY_SIZE` 50×50→50×70) so ELK routes edges
safely below the labels. Affected the `31 BPMN Process – Sub-Process Loop` example ("Start Review",
"OK?" now fully readable).

**fix(bpmn): SVG renderer respects the active theme instead of hardcoded colours**

All BPMN node/edge renderers were suppressing the `KumlTheme` parameter and writing hardcoded
`fill="white"`/`stroke="#333"` into the SVG, so BPMN diagrams always rendered black-and-white
regardless of the selected theme — visually inconsistent next to UML diagrams. All BPMN renderers
(`BpmnActivitySvg`, `BpmnEventSvg`, `BpmnGatewaySvg`, `BpmnDataSvg`, `BpmnPoolSvg`,
`BpmnTaskMarkersSvg`, `BpmnSequenceFlowSvg`, `BpmnMessageFlowSvg`, `EdgeRendererDispatcher`) now
read fill/stroke/text/font from `theme.colors` and `theme.typography`.

**fix(c4): boundary label (name + stereotype) now rendered in Component and Container diagrams**

The C4 group rendering loop drew only a plain `<rect>` for Container/System boundaries — the 36 px
top inset reserved by `C4LayoutBridge.C4_BOUNDARY_INSETS` was never filled with text. Component
diagrams now show `[Container: <technology>]` + container name; Container diagrams show
`[Software System]` + system name at the top of the boundary box.

**fix(stm): back-edge labels repositioned to avoid node overlap and border overflow**

In a top-to-bottom UML state machine, ELK routes back-edges (e.g. Yellow→Red in the Traffic Light
STM) as a U-shape around the left side; placing the label at the longest-segment midpoint overlapped
an intermediate state and could overflow the SVG viewBox. Back-edges are now detected in
`renderUmlStateDiagram` (`source.y > target.y`) and their labels anchored at 8 % of the arc length
from the source via `EdgeLabelGeometry.anchorAt(route, 0.08f)` — in the short upward stub that exits
the source state, always inside the diagram frame.

## [0.20.4] — 2026-06-29

### Added

**BPMN Animation v3.1.33 — Variant B highlighting, infinite loop, ID-targeting fixes**

Comprehensive overhaul of BPMN animated rendering: type-specific node highlighting for tasks
(light-blue `#e3f2fd` fill) and events (light-green start / light-red end fill), gateway amber
highlight with automatic reset, infinite looping (`loopCount = LOOP_INFINITE`, practical cap
`LOOP_PRACTICAL_MAX = 200` ≈ 23 min at 1× speed), and corrected SVG ID-targeting so fill animations
actually recolour the shapes (Task-rect and Event-circles now carry unique `-box`/`-circle` IDs;
child `fill="white"` no longer blocks parent-group fill propagation). 307 SMIL animation tests, full
clean check + ktlint green.

**Vault example 35 — AUTOSAR Classic SW-Komponenten**

New AUTOSAR Classic SWC diagram with a staircase grid layout that prevents U-routes through component
boxes and frame clipping. Plus vault-example sync: examples 07/08 (BPMN/STM) gained `kuml-animated`
blocks, example 13 (Composite Structure) an outward delegation connector, example 24 (C4 Component)
completed REST and DB relationships.

## [0.20.3] — 2026-06-29

### Fixed

**fix(bpmn): edge piercing expanded SubProcess frame + event/gateway labels clipped at canvas edge**

Two visual rendering bugs in BPMN Process diagrams, both affecting the `31 BPMN Process – Sub-Process Loop`
vault example (and any BPMN diagram with expanded sub-processes or events/gateways near the canvas boundary).

#### Bug 1 — Edge routed through SubProcess frame interior

Outer `SequenceFlow` edges whose `sourceRef`/`targetRef` was the ID of an expanded `SubProcess` were
routed straight through the interior of the subprocess frame instead of connecting to its border.

Root cause: `BpmnLayoutBridge` emitted a 0×0 "phantom" `LayoutNode` *inside* the ELK compound group
for every expanded SubProcess and wired outer edges to that phantom. ELK then routed the edge to the
interior coordinate rather than the frame boundary.

Fix: phantom node removed entirely. Outer edges now resolve to the compound group boundary via the
existing ELK `groupMap` fallback in `ElkGraphBuilder.resolveEndpoint()` — the same convention already
used for C4 container/system boundaries. `expandedSubProcessGroupIds` are added to `nodeIdSet` so the
outer SequenceFlow edges are still emitted into the layout graph and ELK connects them to the compound
group border.

#### Bug 2 — Event/gateway labels and SubProcess name clipped at canvas edge

Two sub-causes:

1. **Canvas size ignored external label extents.** BPMN event and gateway labels render *below and
   outside* the node bounds (at `y + h + 12 px`). `ResultMapper.computeNormalizedCanvas()` computed
   the viewBox from node/group/edge geometry only, so labels near the bottom or sides were cut off.
   Fix: `renderBpmnProcess` now calls `bpmnLabelMargins()` before rendering to estimate per-side
   overflow, then `applyCanvasMargins()` inflates the `LayoutResult` canvas and shifts all node/group/
   edge geometry accordingly. Result: all event and gateway labels are fully visible with comfortable
   padding on all sides.

2. **Expanded SubProcess name centred vertically (collided with child nodes).** The subprocess frame
   name was drawn at the vertical centre of the frame — the same position occupied by child flow-nodes.
   BPMN convention places the expanded subprocess name at the *top* of the frame.
   Fix: `renderBpmnSubProcess` now branches on `sp.expanded`. If expanded: draw the frame without a
   label, then emit a separate `<text>` element at `y + 16 px`. If collapsed: keep the existing
   vertically centred behaviour.

#### Test alignment

- `VaultExampleRenderer.kt`: switched from `process.flowNodes + process.sequenceFlows + process.dataObjects`
  to `process.renderableElements()`, which recursively flattens expanded SubProcess children into the
  element index — matching the CLI `RenderPipeline.renderBpmn()` path exactly.
- `BpmnLayoutBridgeTest.kt`: updated assertion from `phantomNode shouldNotBe null` to
  `phantomNode shouldBe null`, with explanatory comment describing the group-boundary approach.

## [0.20.2] — 2026-06-28

### Fixed

**fix(bpmn): `kuml render --animated --trace` now works for BPMN process diagrams**

`BpmnSmilRenderer` was fully implemented and tested but never wired into the CLI render
pipeline: `RenderPipeline.renderBpmn()` did not accept `animated`/`traceFile`/`speed`
parameters, and `BpmnSmilRenderer.render()` was never called from the CLI path.

Changes:
- `RenderPipeline.renderBpmn()`: added `animated`, `traceFile`, `speed` parameters.
- Call site updated: `is ExtractedDiagram.Bpmn -> renderBpmn(…, animated, traceFile, speed)`.
- When `animated=true` and a `--trace` file is supplied, `BpmnSmilRenderer.render()` is called
  with the loaded `TraceFile` and a `BpmnAnimationContext` that honours `--speed`.
- When `animated=true` but no `--trace` is given, a clear warning is emitted and the output
  falls back to static SVG (BPMN does not synthesise a demo trace without a trace file, unlike
  STM/Activity diagrams).
- Imports: `BpmnSmilRenderer` and `BpmnAnimationContext` added to `RenderPipeline.kt`.

## [0.20.1] — 2026-06-28

### Fixed

**fix(smil): SMIL animations not playing in Chrome and Safari — xlink:href + xmlns:xlink**

Animated SVGs generated by `kuml render --animated` appeared static in Chrome, Safari and
Obsidian because `SmilEmitter` used the SVG-2 bare `href` attribute on `<animate>`,
`<animateMotion>`, `<animateTransform>` and `<set>` elements. Browser SMIL implementations
are based on SVG 1.1, which requires `xlink:href` (with the xlink namespace). Firefox, which
has the broadest SVG-2 SMIL support, played the animations correctly; all other runtimes
silently ignored them.

Changes:
- `SmilEmitter.renderElement()`: attribute renamed from `href` to `xlink:href`.
- `SmilEmitter.inject()`: now calls `ensureXlinkNamespace()` before appending the SMIL
  fragment, which inserts `xmlns:xlink="http://www.w3.org/1999/xlink"` into the `<svg>` root
  tag if not already present. Idempotent — SVGs that already carry the declaration are
  unchanged.
- `SmilEmitterTest`: `href=` assertions updated to `xlink:href=`; three new tests added:
  namespace injection, no-duplicate-namespace guard, and cross-type xlink:href assertion.

Also bumps project version from `0.19.2` (erroneously left after v0.20.0 release) to `0.20.1`.

## [0.20.0] — 2026-06-26

### Added

**V3.1.43 — M2M Bridge: BPMN Process ⇌ UML Activity**

New module `kuml-codegen/kuml-transform-bpmn-to-uml` providing a bidirectional model-to-model
bridge between BPMN Process models and UML Activity diagrams. Both share the same Petri-net /
token-flow foundation (ADR-0015), making a structurally lossless bridge possible.

New files in `kuml-codegen/kuml-transform-bpmn-to-uml/src/main/kotlin/dev/kuml/transform/bpmnuml/`:
- `BpmnToUmlActivityTransformer` — transformer id `"bpmn-to-uml-activity"`. Converts a
  `BpmnProcess` to a kUML Activity diagram script. `BpmnTask` → `ACTION`, `startEvent` →
  `INITIAL`, `endEvent` → `ACTIVITY_FINAL`, `exclusiveGateway` → `DECISION`/`MERGE`,
  `parallelGateway` → `FORK`/`JOIN`, `inclusiveGateway` → `DECISION` (best-effort, marked in
  metadata). `conditionExpression` → edge `guard`.
- `BpmnToUmlActivityMapper` — pure structural mapping; handles the central pitfall: BPMN
  gateways with both multiple-incoming AND multiple-outgoing (MIXED) are split into two UML
  nodes (MERGE→DECISION or JOIN→FORK) sharing the same `"bpmn.sourceId"` metadata for
  round-trip reconstruction.
- `UmlActivityModel` — typed intermediate holder (`name`, `nodes: List<UmlActivityNode>`,
  `edges: List<UmlActivityEdge>`) decoupling the mapper from the script renderer.
- `UmlActivityScriptRenderer` — emits `activityDiagram(name = "…") { … }` script using the
  kUML Activity DSL.
- `UmlActivityToBpmnTransformer` — transformer id `"uml-activity-to-bpmn"`. Reverses a
  `KumlDiagram` (type = ACTIVITY) back to a `BpmnProcess` script. Collapses DECISION+MERGE (and
  FORK+JOIN) pairs sharing the same `"bpmn.sourceId"` back into a single MIXED gateway.
  Fails with `TransformResult.Failure` for non-ACTIVITY diagrams.
- `UmlActivityToBpmnMapper` — reverse mapping; populates `incoming`/`outgoing` lists by
  scanning sequence flows; detects split-pair collapse via metadata.
- `BpmnProcessScriptRenderer` — emits `bpmnModel { process { … } }` scripts per kUML BPMN DSL.
- `BpmnUmlBridgeRegistry` — convenience `registerAll()` for programmatic (non-ServiceLoader)
  registration, mirrors `AutosarProfile.registerAll()` pattern.
- `BpmnToUmlActivityTransformerProvider` / `UmlActivityToBpmnTransformerProvider` — ServiceLoader
  providers registered via `META-INF/services/dev.kuml.codegen.m2m.KumlTransformerProvider`.

Modified:
- `settings.gradle.kts` — added `kuml-codegen:kuml-transform-bpmn-to-uml` include.
- `kuml-cli/build.gradle.kts` — added `implementation` dependency so ServiceLoader discovers
  both providers at runtime.
- `TransformCommand.kt` — added `--from` / `--to` options (`bpmn`/`uml-activity`) as sugar for
  `--transformer`; added BPMN dispatch branch using `DiagramExtractor.extractAny()` →
  `ExtractedDiagram.Bpmn` → `BpmnProcess` source.

Limitation: Pool/Lane → ActivityPartition is best-effort only. Lane names are recorded in node
metadata key `"uml.partition"` and emitted as Kotlin comments. The kUML UML Activity metamodel
has no PARTITION node kind.

Tests: 29 tests across 4 suites (all green):
`BpmnToUmlActivityTransformerTest` (11), `BpmnUmlRoundTripTest` (5),
`UmlActivityToBpmnTransformerTest` (8), `BpmnUmlBridgeRegistryTest` (5).

Vault example: `03 Bereiche/kUML/Beispiele/10 BPMN zu UML-Aktivität – PdV Prozess.md`.

**V3.1.42 — `kuml run --adapter chain-evm`: Wire EVM Chain Adapter into the Run Command**

New files in `kuml-cli/src/main/kotlin/dev/kuml/cli/run/`:
- `EvmUrlValidator` — validates EVM RPC URLs (http/https only; rejects private IP ranges
  10.x, 172.16–31.x, 192.168.x, 127.x, ::1 via `RpcUrlValidator.Default` SSRF guard)
  and contract addresses (40 hex chars, optional 0x prefix). `normalizeContract()` ensures
  the required 0x prefix before calling `EvmChainAdapter.connect()`.
- `ChainEvmCliOptions` — value holder (`data class`) for `--rpc`, `--contract`,
  `--from-block`, and `--chain-id` CLI options.
- `ChainEvmAdapterRunner` — bridges `RunCommand` to `EvmChainAdapter`. Connects, verifies
  on-chain `modelHash` against the local script hash (exit code 50 `CHAIN_HASH_MISMATCH` on
  mismatch), then feeds chain events into the running `RunSessionManager` session. Uses
  `replay(fromBlock)` when `--from-block` is set, otherwise the infinite `subscribe()` Cold
  Flow (guarded by `takeWhile { !manager.isTerminated }` to ensure clean termination).
  `EvmChainAdapterException.ReorgDetected` exits with `CHAIN_CONNECT_ERROR` (51).

Modified:
- `RunCommand.kt` — adds `"chain-evm"` to the `--adapter` choice; adds `--rpc`,
  `--contract`, `--from-block (.long())`, and `--chain-id (.int())` options; dispatches to
  `ChainEvmAdapterRunner` with full validation before connect.

New tests in `kuml-cli/src/test/kotlin/dev/kuml/cli/run/`:
- `EvmUrlValidatorTest` — 15 unit tests covering https/http accept, file:// reject, all
  private-range IP literals, IPv6 loopback, contract address format variants, and prefix
  normalization.
- `ChainEvmRunCommandTest` — integration tests using `FakeChainAdapter` (no network/testnet):
  subscribe vs replay dispatch, hash mismatch exit code, network error friendly message,
  SSRF and contract validation.

**V3.1.41 — EMF Profile Conversion: kUML Profile ⇌ Eclipse UML2 `.profile.uml`**

New source files in `kuml-io/kuml-io-emf`:
- `KumlProfileToEmfConverter` — converts a `KumlProfile` (from `kuml-profile-api`) into
  an Eclipse UML2 `Profile` model. Encodes each stereotype's `targetMetaclass` as a
  sentinel owned attribute (`_kuml_metaclass_<Name>`) because the Eclipse P2 resource
  `org.eclipse.uml2.uml.resources` (required for real metaclass proxies) is not available
  on Maven Central. All metadata (namespace, version, description, extendsProfiles, property
  required/default/min) is preserved via EAnnotations with source `dev.kuml.profile`.
- `EmfProfileToKumlConverter` — reads an Eclipse UML2 `Profile` back into a `KumlProfile`
  via the existing profile DSL builder. Recovers metaclass from the sentinel attribute,
  tag properties from remaining owned attributes, and types via explicit `when`-dispatch
  (String/Int/Long/Double/Boolean). Enum-typed properties fall back to `String::class`
  (documented limitation — enum class may not be on the classpath at import time).
- `ProfileXmiExporter` — writes a `KumlProfile` to a `.profile.uml` XMI file with a
  `uml:Profile` root element (distinct from `XmiWriter` which uses `uml:Model`). Public
  no-arg constructor enables CLI reflection-loading.
- `ProfileXmiImporter` — reads a `.profile.uml` XMI file via `ResourceSetImpl` and delegates
  to `EmfProfileToKumlConverter`. Provides `import(File): KumlProfile` (throws) and
  `importResult(File): ProfileResult` (catches all `Throwable` → `ProfileResult.Failure`).
- `ProfileResult` — sealed class `Success(profile)` / `Failure(message, cause)` for
  safe error handling on malformed files.
- `build.gradle.kts` of `kuml-io-emf` gains `implementation(project(":kuml-profile:kuml-profile-api"))`
  and test deps on `kuml-profile-autosar`, `-spring`, `-javaee` for round-trip tests.
- 47 new tests across `KumlProfileToEmfConverterTest`, `EmfProfileToKumlConverterTest`,
  `AutosarProfileRoundtripTest`, `SpringProfileRoundtripTest`, `JavaEeProfileRoundtripTest`,
  `ProfileXmiExporterTest`, `ProfileXmiImporterTest`, `ProfileXmiSerializationTest`.
- `kuml export --format profile-uml <script>` CLI hook — script must return a `KumlProfile`
  as its last expression; the profile is written to a `.profile.uml` XMI file via
  `ProfileXmiExporter` (loaded via reflection; Fat-JAR only, degrades to exit code 24 on
  Native Image). `ExportCommandProfileUmlCliTest` covers the happy path, wrong-type-script,
  default output extension, and FORMAT_NOT_AVAILABLE degradation.
- `kuml-cli/build.gradle.kts` gains `testRuntimeOnly(project(":kuml-io:kuml-io-emf"))` for
  the profile-uml CLI tests.

**V3.1.40 — C# Reverse-Engineering Plugin (Handwritten Structural Parser)**

New Drittanbieter-Plugin `kuml-plugin-examples/plugin-reverse-csharp`:
- `CsharpReversePlugin` — implements `KumlReversePlugin` SPI with id
  `dev.kuml.plugins.reverse-csharp`, capability `REVERSE`, permission `FS_READ`.
- `CsharpReverseEngine` — analyses `.cs` source files in a directory tree and produces
  a `KumlModel` with a `KumlDiagram(type=CLASS)`. Safety limits: 10 MB per file (REV-CS-004),
  2000 files per run (REV-CS-003), symlink-escape guard, `StackOverflowError` catch (REV-CS-005).
- `CsharpLexer` — 4-phase handwritten lexer: strip preprocessor (#if/#region/#pragma),
  strip string literals (regular, verbatim @"...", interpolated $"..."), strip comments,
  tokenise into `CsharpToken` stream.
- `CsharpReverseParser` — recursive-descent structural parser. Supports file-scoped
  namespaces (C# 10: `namespace X.Y;`) and block namespaces; class / abstract class /
  sealed class / static class / interface / struct / record / enum; auto-properties
  (`T Name { get; set; }`); methods; fields; readonly fields; generic type parameters;
  `[Attribute]` lists; base list (`class C : Base, IFace1, IFace2`). Max namespace depth
  guard → REV-CS-002. Never throws on malformed input.
- `CsharpTypeMapper` — maps C# primitive aliases (string, int, bool, …), BCL types
  (Int32, Boolean, …), and generic collections (List<T>, IEnumerable<T>, T[], Dictionary<K,V>,
  HashSet<T>) to UML-friendly names. Depth-guarded (MAX_RECURSION_DEPTH=32).
- `CsharpUmlMapper` — two-pass mapper: first pass collects all declared interface names
  for accurate base-list classification; second pass builds `UmlClass` / `UmlInterface` /
  `UmlEnumeration` / `UmlGeneralization` / `UmlInterfaceRealization`. Duplicate-definition
  guard → REV-CS-006. Base-type classification: known-interface set first, then
  `I`+uppercase heuristic (IShape, IDisposable) as fallback.
- Note: ANTLR4 was evaluated but rejected — no reliable ANTLR4 C# grammar artifact is
  available on Maven Central. Option B (handwritten structural parsing) mirrors the approach
  proven in V3.1.39 for C++.
- 24 Kotest `FunSpec` tests covering: plugin descriptor, engine id, capabilities,
  permissions, simple class, auto-property, method with params, abstract class, interface,
  `UmlInterfaceRealization`, `UmlGeneralization`, mixed inheritance, file-scoped namespace,
  block namespace, dotted namespace, enum, sealed class, record (positional params),
  readonly field, static method, attribute (best-effort), generic property `List<string>`,
  and malformed-input no-crash guard.

**V3.1.36 — ARXML CLI Integration + Comprehensive Roundtrip Tests + Vault Example**

CLI export:
- `kuml export --format arxml <script> [-o output.arxml]` — exports UML/AUTOSAR models to
  AUTOSAR Classic ARXML R22-11 via the Fat-JAR `kuml-io-arxml` module (JVM-only, reflection-loaded).
  Supports `componentDiagram { ... }` scripts (elements wrapped into a synthetic UmlPackage) and
  scripts returning a `UmlPackage` root directly. C4 / SysML 2 / BPMN / Blueprint rejected with
  a clear `SCRIPT_ERROR` message. Derives `.arxml` extension when `-o` is omitted.

CLI reverse:
- `kuml reverse --format arxml <dir> [-o output.kuml.kts]` — reads all `*.arxml` files in the
  given directory (sorted by name), imports each via `ArxmlClassicImporter` (reflection), and
  merges them into a single `KumlModel` via `ArxmlModelMerge`. Packages with the same AR-PACKAGE
  name across files are merged recursively (no duplicate package declarations). Output is a
  `*.kuml.kts` script using raw UML metamodel constructors with AUTOSAR stereotypes preserved.
  Empty directory exits `REVERSE_NO_SOURCES`. Source-language reverse is fully backwards-compatible.

New internal classes:
- `dev.kuml.cli.reverse.ArxmlModelMerge` — pure-Kotlin merge of `List<KumlModel>` into one
  consolidated model; deduplicates `UmlPackage`s by name recursively; no `dev.kuml.io.arxml.*`
  compile-time dependency (GraalVM-safe).
- `dev.kuml.cli.reverse.ArxmlPackageDslPrinter` — prints `KumlModel` (root = `UmlPackage`) as
  a `*.kuml.kts` source with AUTOSAR imports and full metadata preservation.

New tests (20+ total):
- `ArxmlCompositionRoundtripTest` (6 tests) — 3 SWCs / 6 ports / 2 interfaces / 4 runnables;
  import←export←import structural equivalence, zero unresolved TREFs, trigger-type preservation,
  deterministic byte-identical export, no raw XML entities.
- `ArxmlVersionMatrixTest` (5 parametrised cases) — R19_11 through R23_11 parse and round-trip
  with correct schema-label detection.
- `ArxmlAdaptiveManifestRoundtripTest` (3 tests) — SERVICE-MANIFEST / MACHINE-MANIFEST /
  mixed classic+adaptive document.
- `ArxmlComponentRenderTest` (2 tests, kuml-vault-examples-tests) — imported ARXML composition
  renders as non-empty SVG containing all SWC names; interface names present in SVG.
- `ExportCommandArxmlCliTest` (4 tests) — CLI export to ARXML; C4 rejection; extension derivation;
  FORMAT_NOT_AVAILABLE guard.
- `ReverseCommandArxmlCliTest` (4 tests) — multi-file merge without duplicate packages; empty-dir;
  single file; source-language reverse regression guard.

Vault example:
- `03 Bereiche/kUML/Beispiele/35 AUTOSAR Classic – SW-Komponenten.md` — sensor-brake-diag
  SWC composition with 3 components, ports, interfaces, connect() calls; DSL-Anatomie table;
  ARXML export/import shell examples; AUTOSAR background explanation.

**V3.1.32 — SMIL Vault Examples + Vault-Examples SMIL Tests**

Two new animated vault example notes added to `03 Bereiche/kUML/Beispiele/` and synced
into `kuml-tests/kuml-vault-examples-tests/src/test/resources/vault-examples/`:

- `07 BPMN animiert – PdV Mitgliedsantrag.md` — BPMN process diagram showing a PdV
  membership application (Antrag-Prüfung → [Vollständig?] → Bestätigung/Nachforderung)
  with embedded `kuml.trace.v1` JSON for the happy path (Start → Prüfung → Bestätigung → End).
- `08 STM animiert – Traffic Light.md` — UML state machine diagram (via `stateDiagram { }` DSL,
  not SysML 2) for a traffic light (Red/Green/Yellow cycle) with a two-cycle trace.
  Uses the UML path because `StmSmilRenderer` requires a `UmlStateMachine`.

New test spec `VaultExamplesSmilTest` (4 test cases):
  1. *rendert animiert: BPMN PdV Mitgliedsantrag (SMIL)* — asserts `hasAnimation=true`,
     `<animateMotion` present, animated SVG written to `build/sample-output/vault-examples/smil/`.
  2. *rendert animiert: STM Traffic Light (SMIL)* — asserts `hasAnimation=true`,
     `<animate` present, animated SVG written to `build/sample-output/vault-examples/smil/`.
  3. *SMIL strip ist deterministisch: BPMN* — `SmilEmitter.inject(STRIPPED)` removes all
     `<animate*` and `<set ` elements from the animated BPMN SVG.
  4. *SMIL strip ist deterministisch: STM* — same strip assertion for the animated STM SVG.

New helper `AnimatedExampleRenderer` in the test source set: evaluates kUML scripts via
`KumlScriptHost`, routes BPMN to `BpmnSmilRenderer` and UML STM to `StmSmilRenderer`,
parses traces via `KumlRuntimeJson.decodeFromString(TraceFile.serializer(), …)`.

`build.gradle.kts` of `kuml-vault-examples-tests` adds
`testImplementation(project(":kuml-io:kuml-render-smil"))` to expose `SmilEmitter`,
`SmilTimeline`, and `StaticSnapshotMode` on the test classpath.

`scripts/sync-vault-examples.sh` extended with two new case entries:
  - `07 BPMN animiert – PdV Mitgliedsantrag.md` → `bpmn-pdv-mitgliedsantrag-animiert.kuml.kts`
  - `08 STM animiert – Traffic Light.md` → `stm-traffic-light-animiert.kuml.kts`

**V3.1.31 — STM + Activity SMIL Renderers**

- `StmSmilRenderer` — renders UML State Machine diagrams as optionally animated SVGs.
  Injects overlay `<rect>` elements (stable ids `smil-stm-hl-<vertexId>`) and `<path>` elements
  per fired transition; animates via `SmilEmitter`. Static fallback is byte-identical to
  `KumlSvgRenderer.toSvg` when trace is null/empty/produces no animations.
- `ActivitySmilRenderer` — renders UML Activity diagrams with token-flow SMIL animations.
- `TraceFileLoader` — loads `TraceFile` from disk with a 5 MB size cap and schema validation.
  Wraps `SerializationException` without leaking raw file bytes.
- `StmTransitionPathResolver`, `StmStateTimelineBuilder` — build STM overlay geometry and
  animation timelines from `StateEntered` / `TransitionFired` trace entries.

**V3.1.30 — BPMN SMIL Renderer**

- `BpmnSmilRenderer` — renders BPMN process diagrams as optionally animated SVGs.
  Token `<circle>` elements follow SequenceFlow paths via `<animateMotion>`. Gateway
  highlights use `<animate attributeName="fill">` (ADR-0014: never `<animateColor>`).
  Task activation uses `<animate attributeName="stroke-width">` pulse. Start/end events
  dim via `<animate attributeName="opacity">`. Static fallback is byte-identical.
- `BpmnFlowPathResolver`, `BpmnTokenTimelineBuilder` — build edge paths and animation
  timelines from `TokenPlaced` / `TokenConsumed` / `DecisionTaken` trace entries.
- `BpmnAnimationContext` — color/speed tuning with CSS-color allowlist injection protection.

**V3.1.29 — SMIL Timeline API**

- `SmilTimeline` / `SmilEmitter` / `SmilTimelineBuilder` — core SMIL timeline model and
  SVG injection infrastructure. All animations are injected before `</svg>`.
- ADR-0014: `<animateColor>` is never emitted — `SmilAnimation.Fill` emits
  `<animate attributeName="fill" …/>` instead (deprecated in SVG 1.2, removed in SVG 2.0).
- ADR-0015: opacity-pulse for `TransitionFired` overlays — overlay rects/paths appear at
  `opacity=0` and are revealed via `<animate attributeName="opacity">` triggered at the
  correct `begin` time.
- `StaticSnapshotMode.STRIPPED` — `SmilEmitter.inject(svg, timeline, STRIPPED)` removes all
  SMIL elements from the SVG and suppresses injection of new ones; safe for PNG rendering.
- `SpeedFactor` — type-safe speed multiplier; applied by `SmilTimeline.scaledBy(factor)`.
  The emitter is speed-neutral — callers pre-scale the timeline before calling inject.

### Security

**V3.1.42 — chain-evm SSRF and DoS hardening (post-review)**

- `EvmUrlValidator`: tightened private-range rejection to cover APIPA (169.254.x.x), IPv6
  `::1` loopback, and all RFC-1918 subnets; scheme whitelist enforces `http`/`https` only.
- `EvmJsonRpcClient`: added per-request HTTP timeouts (connect 5 s, read 10 s) and a
  response-size cap (4 MB) to prevent unbounded memory allocation from malicious RPC nodes.
- `ChainEvmAdapterRunner`: `takeWhile { !manager.isTerminated }` guards the infinite
  subscribe() Cold Flow so no goroutine leaks on session shutdown.
- `ExitCodes`: added `CHAIN_HASH_MISMATCH` (50) and `CHAIN_CONNECT_ERROR` (51) for
  unambiguous exit-code signalling from the EVM adapter path.

## [0.19.2] — 2026-06-25

### Fixed

**JetBrains Plugin — Marketplace Verifier (second pass)**

The 0.19.1 verifier run revealed that two of the previous replacements had merely
traded one finding for another: `PluginManager.getPluginByClass(Class)` is itself
`@ApiStatus.Internal` in the 2026.2 EAP, and `createSingleFileDescriptor()` is
deprecated there. Both are now resolved without depending on a moving target.

- **Internal API fully eliminated**: `KumlScriptDefinitionsSource` no longer touches the
  IntelliJ `PluginManager`/`PluginManagerCore` API at all. The plugin's bundled DSL
  classpath is resolved purely through the JDK — `Class.getResource(<own .class>)` yields a
  `jar:` URL into the plugin's `lib/` directory, whose sibling jars are the kUML model + DSL
  modules. This is immune to future platform reclassifications of plugin-lookup APIs.
- Replaced deprecated `FileChooserDescriptorFactory.createSingleFileDescriptor()` with the
  documented `FileChooserDescriptor(true, false, false, false, false, false)` constructor
  plus `.withTitle()` / `.withDescription()` in `KumlPreviewConfigurable`.

### Known accepted warnings

- `ScriptDefinitionsSource` is reported as a deprecated interface by the verifier. It is the
  **only** script-definition extension point that works in both K1 and K2 mode; the suggested
  replacement (`scriptDefinitionsProvider`) fails to instantiate in K2 mode. Suppressed at the
  source until JetBrains ships a stable K2-compatible replacement. This is a warning, not a
  compatibility problem.

## [0.19.1] — 2026-06-25

### Fixed

**JetBrains Plugin — Marketplace API Compliance (first pass)**

- Replaced deprecated-for-removal `TextFieldWithBrowseButton.addBrowseFolderListener(String, String, Project, FileChooserDescriptor)`
  with the non-deprecated 2-arg `addBrowseFolderListener(Project?, FileChooserDescriptor)` form in
  `KumlPreviewConfigurable`.
- Fixed deprecated `Document.addDocumentListener(DocumentListener)` call in `KumlSplitEditorProvider`:
  the editor wrapper (`KumlSplitEditorWrapper`) is now passed as a `Disposable` parent so the listener
  is automatically removed when the editor is closed — no more potential memory leak.
- (Superseded by 0.19.2) Initial attempts at the internal-API and file-chooser findings still relied
  on `PluginManager.getPluginByClass()` and `createSingleFileDescriptor()`, both flagged by the
  2026.2 EAP verifier.

## [0.19.0] — 2026-06-25

### Added

**JetBrains Plugin — Scroll Pane for the SVG Preview**

- The preview area in the split editor is now embedded in a `JScrollPane`. Horizontal
  and vertical scrollbars appear automatically whenever a diagram exceeds the visible
  viewport — no more clipping of large communication, class, or SysML diagrams.
- **Zoom model revised**: All fit/zoom actions (Fit to Window, Fit Width, Fit Height,
  100%, Zoom In/Out) now control the preferred size of the `JSVGCanvas` instead of the
  Batik rendering transform. Batik scales the SVG automatically to the actual canvas
  size — the result is identical but scroll-compatible.
- After each new render, `svgNaturalSize` (native pixel dimensions of the SVG) is read
  from the freshly parsed `SVGDocument` and used for fit-width/height calculations.
- **Hand-drag interactor**: Left-click + drag pans the view (hand cursor on hover, grab
  cursor while dragging). Mouse wheel scrolls vertically; Ctrl+mouse wheel zooms using
  the same preferred-size mechanism as the toolbar buttons. Batik's built-in interactors
  (Zoom, Pan, Rotate, Reset, ImageZoom) are disabled as they operate on the Batik
  rendering transform and would be incompatible with the scroll pane model.
- Two new unit tests in `KumlPreviewPanelBatikTest` (now 10 tests): `scrollPane` is
  accessible without throwing; `svgNaturalSize` is initially `null`.

**JetBrains Marketplace Publishing**

- Plugin published to JetBrains Marketplace as `dev.kuml.ide`.
- `organizationId="kuml"` and `email="info@kuml.dev"` added to vendor descriptor.
- Plugin signing configured via `intellijPlatform.signing {}` (certificate chain + private key via CI secrets).
- Automated Marketplace upload added to `release.yml` as Job 7 (`publish-jetbrains-plugin`), triggered on every `v*.*.*` tag push.

### Fixed

**Renderer:**

- Outer UML diagram frame rendered for all 33 diagram types.

## [0.18.0] — 2026-06-24

### Added

**Chain Adapters — CosmWasm, Substrate, ink!**

- **`kuml-runtime-chain-cosmos`**: Chain adapter for CosmWasm and Substrate RPC. Enables
  kUML diagrams to be generated directly from live on-chain state via CosmWasm smart
  contract queries and Substrate RPC endpoints. Supports contract introspection, state
  diffing, and architecture diagrams derived from deployed contract schemas.
- **`kuml-runtime-chain-wasm`**: Chain adapter for ink! smart contracts with ABI parsing
  and SCALE codec support. Decodes ink! ABI metadata into kUML metamodel elements,
  enabling automatic class and interaction diagrams from deployed ink! contracts on
  Substrate-based chains.

**User Journey / Service Blueprint**

- **`kuml-metamodel-blueprint`**: New metamodel module introducing `Actor`, `Phase`,
  `Step`, `Touchpoint`, `Emotion`, and `BackstageAction` as first-class metamodel
  elements for User Journey Maps and full Service Blueprints.
- **`blueprint{}` DSL**: Kotlin builder DSL for composing journey maps and service
  blueprints inline in `.kuml.kts` scripts. Supports nested phase/step/touchpoint
  hierarchies, emotion curves, and frontstage/backstage lane separation.
- **SVG renderer — Journey Map + Full Blueprint**: Two new SVG render modes:
  `JourneyMapRenderer` (swimlane layout with emotion curve overlay) and
  `FullBlueprintRenderer` (five-lane layout: Actor / Frontstage / Backstage /
  Support Processes / Physical Evidence). Both integrate with the existing
  `KumlSvgRenderer` dispatch pipeline.
- **CLI integration**: `kuml render --type blueprint` and `kuml render --type journey`
  route to the new renderers. Output format flags (`--svg`, `--png`, `--pdf`) are
  fully supported.
- **`BlueprintConstraintChecker`**: Validation pass that enforces blueprint well-formedness
  rules (every step must belong to a phase, touchpoints must reference a declared actor,
  emotion values clamped to −2 … +2). Errors are reported via the standard
  `KumlConstraintViolation` pipeline.
- **PdV Mitglieder-Journey example**: End-to-end example blueprint modelling the
  Partei der Vernunft member onboarding journey from first contact through active
  membership. Included in `kuml-vault-examples-tests` as a smoke-test fixture.
- **LaTeX/TikZ renderer**: `BlueprintTikzRenderer` emits a compilable `.tex` file
  using TikZ/PGF for high-quality print output. Swim lanes are rendered as TikZ
  matrices; the emotion curve uses a `\draw` spline. Requires a local LaTeX installation;
  invoked via `kuml render --type blueprint --format tex`.

## [0.17.0] — 2026-06-23

### Added

**Plugin Ecosystem — V3.1.9–V3.1.14**

- **AST-based TypeScript reverse engineering** (`V3.1.9`): replaced the regex-based
  TypeScript parser in `kuml-plugin-api` with a full AST parser. Correctly handles
  nested generics, union/intersection types, decorators, and type aliases that tripped
  up the old approach.
- **`kuml plugin init` scaffolding command** (`V3.1.10`): new CLI sub-command that
  generates a ready-to-publish plugin project from one of five category templates
  (Theme / Renderer / Layout / Codegen / Reverse). Produces `build.gradle.kts`,
  `plugin.json`, stub source file, and README from the `kuml-dev/plugin-template` repo.
- **Update-check and upgrade commands + Desktop badge** (`V3.1.11`): `kuml plugin update`
  polls the registry for newer versions of installed plugins; `kuml plugin upgrade <id>`
  downloads and hot-swaps the new JAR. The Desktop Plugin Manager shows an orange badge
  on the toolbar when updates are available.
- **Ratings, reviews, and download statistics** (`V3.1.12`): the registry schema now
  carries per-plugin aggregate ratings (0–5 stars), review snippets, and a download
  counter. The Desktop Plugin Manager and `kuml plugin search` output display this data.
- **Screenshot gallery in plugin marketplace** (`V3.1.13`): plugins can declare up to
  five screenshot URLs in `plugin.json`; the Desktop Plugin Manager renders them in a
  scrollable carousel in the detail pane.
- **Signature-key rotation with multi-key registry** (`V3.1.14`): the plugin signing
  infrastructure now supports a registry of active public keys identified by `kid`.
  Old signatures remain verifiable during a configurable rotation window; the CLI
  and Desktop warn if a plugin was signed with a key outside the active window.

**AI Assistant — V3.1.15–V3.1.20**

- **`KumlLlmProviderSpi` with ServiceLoader discovery and runtime tree-shaking** (`V3.1.15`):
  custom LLM provider backends are now registered via `ServiceLoader`. Providers not
  referenced in `kuml.config.kts` are excluded from the GraalVM Native Image, keeping
  binary size minimal.
- **`KumlToolSetFactory` SPI with ServiceLoader discovery** (`V3.1.16`): external modules
  can contribute named `@Tool` sets to the AI agent without modifying `kuml-ai-core`.
  The CLI and MCP bridge discover and load tool sets at startup via `ServiceLoader`.
- **`kuml ai bench` sub-command and live provider pricing** (`V3.1.17`): runs the
  existing 10-task LLM benchmark against any registered provider, streams per-task
  pass/fail and token counts to stdout, and displays live cost estimates using
  provider-reported pricing. `--budget <USD>` aborts the run if the estimate exceeds
  the cap.
- **Multi-agent orchestration with UML/C4/SysML 2 specialist routing** (`V3.1.18`):
  the AI agent now spins up specialist sub-agents for each modelling language (UML,
  C4, SysML 2, BPMN) and routes diagram generation requests to the appropriate
  specialist. An orchestrator agent merges partial results and resolves cross-language
  references.
- **Compliance audit log** (`V3.1.19`): every AI-generated model edit is appended to
  a structured JSONL audit log (`~/.kuml/audit.jsonl`) containing timestamp, provider,
  model ID, prompt hash, patch diff, and the agent's reasoning summary. The log is
  append-only; `kuml ai audit tail` streams recent entries.
- **Master-password vault, CodeGenAiTools, and Koog 1.40.0 upgrade** (`V3.1.20`):
  the API-key store is now encrypted with AES-256-GCM behind a user-supplied master
  password (PBKDF2/SHA-256, 310 000 iterations). New `CodeGenAiTools` `@Tool` set
  lets the AI agent invoke `kuml generate` and `kuml reverse` inline during a session.
  Koog dependency bumped from 0.7.3 to 1.40.0 (streaming improvements, tool-call
  parallelism, native-image compatibility).

**Distribution**

- **Chocolatey packaging for Windows** (`choco install kuml`): self-contained NuGet
  package bundles a Java 21 runtime; no JDK required on the target machine. Published
  automatically by the release CI workflow. First-time submissions enter Chocolatey
  community moderation (typically 1–3 days).

### Fixed

**State Machine Renderer**

- **Composite states render substates inside parent box**: sub-states were previously
  laid out outside or overlapping the composite-state boundary; `layoutAsCompound` now
  correctly nests the inner ELK graph inside the parent node with proper padding.
- **Composite-state overflow eliminated via compound-frame propagation**: title-band
  height and compound-frame dimensions are now propagated through the layout pipeline
  so deeply nested state machines no longer overflow their enclosing box.
- **Node/edge spacing increased for legibility**: default ELK node-node and edge-edge
  spacing in state machine diagrams raised to prevent transition labels from colliding
  on graphs with dense outgoing edges.

**Deployment Diagram**

- **Nested `UmlNode` children and artifacts rendered**: nested nodes (e.g., an
  `ExecutionEnvironment` inside a `Device`) and deployed `UmlArtifact` elements were
  silently dropped by the renderer; they are now drawn recursively with correct
  indentation and dashed-border styling.

**Internal Block Diagram (IBD)**

- **Boundary-port squares on IBD Part-Usage boxes**: flow ports on the boundary of
  Part-Usage boxes in SysML 2 IBDs were rendered without their characteristic solid
  square indicator; the square is now drawn at the correct anchor point.

**BPMN Renderer**

- **Event symbols clipped by circle boundary**: event-type symbols (message envelope,
  timer clock, error lightning bolt, etc.) were rendered with coordinates relative to
  the SVG origin rather than the event circle centre, causing them to appear outside
  or half-clipped. Symbol coordinates are now offset by the circle's `cx`/`cy`.

**Composite-Structure Diagram**

- **`provides`/`requires` interface edges synthesized** (supersedes v0.16.1 hotfix):
  `CompositeStructureDiagramBuilder` now calls `synthesizeInterfaceRelationships()` at
  build time, matching the behaviour already present in `ComponentDiagramBuilder`.
  `UmlInterfaceRealization` and `UmlDependency(name = "use")` are emitted for each
  `provides`/`requires` declaration whose interface appears as a node in the diagram.
- **Orthogonal routing for internal connectors** (supersedes v0.16.2 hotfix):
  `UmlComponentSvg.drawInternalConnectors()` now emits `<polyline>` elements with
  gap-routing (vertical bridge through the inter-component gap) for opposite-side
  port pairs and U-form routing for same-side port pairs, replacing the diagonal
  `<line>` that cut through component boxes.

## [0.16.2] — 2026-06-23

### Fixed

**Composite Structure: assembly connector routed diagonally through component boxes** (`UmlComponentSvg`)

Internal connectors in Composite Structure diagrams were rendered as plain `<line>`
elements — without orthogonal routing. An assembly connector from a RIGHT-side port
(e.g. `Validator::out`) to a LEFT-side port (e.g. `Persistence::in`) on vertically
stacked components produced a diagonal line that cut through both component rectangles.

- `drawInternalConnectors()` now draws `<polyline fill="none">` instead of `<line>`.
- `resolvePortCenter()` replaced by `resolvePortAnchor()` — additionally returns
  `isLeft` and `compId` for routing.
- New `buildInternalRoute()`: detects the port sides and selects:
  - **Same side** → U-shape: shared corridor outside both boxes.
  - **Opposite sides** → gap routing: the vertical bridge runs through the gap between
    the component boxes (no intersection through rectangles). When horizontal overlap
    exists (no gap): simple midpoint as fallback.

## [0.16.1] — 2026-06-23

### Fixed

**Composite Structure diagram: `provides`/`requires` edges were missing** (`CompositeStructureDiagramBuilder`)

`compositeStructureDiagram { }` showed interfaces as standalone nodes without any
visual connection to the components that provide or require them.
`ComponentDiagramBuilder` already had `synthesizeInterfaceRelationships()`;
`CompositeStructureDiagramBuilder` did not.

- `synthesizeInterfaceRelationships()` added to `CompositeStructureDiagramBuilder.build()`:
  emits `UmlInterfaceRealization` for `provides(iface)` and
  `UmlDependency(name = "use")` for `requires(iface)`, provided the interface exists as
  a node in the diagram and the relationship has not already been declared explicitly.
  Nested parts are visited recursively.
- `addRelationship()` now also accepts `UmlInterfaceRealization` explicitly
  (for manual declarations).

## [0.16.0] — 2026-06-22

### BPMN 2.0 — New Modelling Language (V3.1.1–V3.1.8)

Full BPMN 2.0 support as a standalone metamodel (pure-Kotlin metamodel, analogous to
SysML 2). Covers Process, Collaboration, CLI integration, XML I/O, and the LaTeX
renderer. Choreography and Conversation will follow in V3.2.

**Metamodel (`kuml-metamodel-bpmn`) — V3.1.1+V3.1.4**

- Sealed interface hierarchy: `BpmnElement` → `BpmnFlowElement` → `BpmnFlowNode`
- `BpmnEvent` (event-matrix design): single class with `(EventPosition × EventDefinition × EventBehaviour)` triplet + `init{}` guards (13 EventDefinitions, 3 Positions, 2 Behaviours)
- `BpmnGateway`: 5 types (EXCLUSIVE, INCLUSIVE, PARALLEL, EVENT_BASED, COMPLEX)
- `BpmnTask`, `BpmnSubProcess` (expanded/collapsed/transactional/triggeredByEvent), `BpmnCallActivity`, `LoopCharacteristics` (Standard + MultiInstance)
- `SequenceFlow` as Pattern-A edge: on the model with `sourceRef`/`targetRef` + `conditionExpression`
- `BpmnDataObject`, `BpmnDataStore`, `DataAssociation`
- `BpmnProcess` with `elementById()`
- Collaboration types: `BpmnCollaboration`, `BpmnParticipant` (Pool), `BpmnLane` (nested via `childLanes`, lane references FlowNodes via `flowNodeRefs`), `MessageFlow` (Pattern A)
- `BpmnModel` + `ProcessDiagram` + `CollaborationDiagram` as `BpmnDiagram sealed interface`

**DSL (`@BpmnDsl`) — V3.1.2+V3.1.4**

- `bpmnModel { }` — top-level builder function
- `ProcessBuilder`: `startEvent()`, `endEvent()`, `intermediateEvent()`, `boundaryEvent()`, `task()`, `subProcess { }`, `callActivity()`, `gateway()`, `dataObject()`, `dataAssociation()`, `sequenceFlow()`
- Infix syntax: `"sourceId" flowsTo "targetId"`
- Auto-IDs: `{processId}_{type}_{counter}` (deterministic)
- `CollaborationBuilder`: `pool { }`, `blackBoxPool()`, `messageFlow()`
- `PoolBuilder`: `lane { }`, `process()`; `LaneBuilder`: `contains()`, nested `lane { }`

**SVG Renderer (`kuml-io-svg`) — V3.1.3+V3.1.5**

- All OMG BPMN symbols: Events (thin ring START, double ring INTERMEDIATE, thick ring END), Gateways (diamond + 5 type symbols), Tasks (rounded rectangles + 7 type markers), SubProcess (`+` marker), CallActivity (bold border)
- Loop/multi-instance markers (↻ / ≡ / ‖)
- `BpmnSequenceFlowSvg`: filled arrowhead, default slash, condition label, marker ID sanitised via regex
- Boundary events: `stroke-dasharray` for non-interrupting, `attachedToRef` positioning
- Event symbols for all 13 `EventDefinition` types (catching = outline, throwing = filled)
- `BpmnPoolSvg`: swimlane frame + rotated title band (horizontal left, vertical top)
- `BpmnLaneSvg`: lane dividers + lane titles, recursive for nested lanes
- `BpmnMessageFlowSvg`: dashed line + open arrowhead + circle at source
- `BpmnLayoutBridge`: FlowNodes → LayoutGraph (Task 120×60, Gateway 50×50, Event 36×36, DataObject 40×55); Pools as container nodes; Boundary Events as child nodes

**CLI Integration, Constraint Checker, Vault Examples — V3.1.6**

- `BpmnConstraintChecker` with 7 rules: missing start/end events (WARNING), unknown SequenceFlow references (ERROR), XOR/OR gateway without defaultFlow (WARNING), invalid BoundaryEvent attachedToRef (ERROR), MessageFlow source == target (ERROR), Participant.processRef pointing to a non-existent process (ERROR)
- CLI recognises `BpmnModel` as the script return type and invokes the BPMN renderer
- Constraint violations are surfaced as warnings in the CLI output
- 3 new Vault examples: Order Fulfillment (Process), Document Review (SubProcess+Loop), Customer-Supplier (Collaboration, 2 Pools)

**BPMN 2.0 XML Import/Export (`kuml-io-bpmn`) — V3.1.7**

- New module `kuml-io-bpmn` (analogous to `kuml-io-arxml`)
- `BpmnXmlExporter`: BPMN 2.0 XML without JAXB (Kotlin stdlib), namespace `http://www.omg.org/spec/BPMN/20100524/MODEL`; all FlowNode types, SequenceFlow + ConditionExpression, Collaboration
- `BpmnXmlImporter`: namespace-aware DOM parser, XXE protection (`disallow-doctype-decl` + external entities disabled), unknown tags ignored
- `BpmnXml`: convenience API (`export()`, `import()`)
- Roundtrip consistency: Export → Import → same ids/names/types

**LaTeX/TikZ Renderer (`kuml-io-latex`) — V3.1.8**

- `BpmnLatexRenderer`: ProcessDiagram + CollaborationDiagram as TikZ output
- 15 new TikZ styles: `kuml-bpmn-start/end/intermediate/boundary`, `kuml-bpmn-gateway`, `kuml-bpmn-task/subprocess/callactivity`, `kuml-bpmn-pool/lane/pool-header/lane-header`, `kuml-bpmn-flow/msgflow`
- Event symbols via LaTeX math characters (`\bowtie`, `\bullet`, `\lightning`, `\triangle` etc.)
- Gateway type symbols (`\times`, `+`, `\bigcirc` etc.)
- Pool header with `\rotatebox{90}`
- LaTeX injection protection: all model fields passed through `LatexEscape.escape()`
- TikZ ID sanitising: `[^a-zA-Z0-9]` → `_`
- 3 new `KumlLatexRenderer.toLatex()` overloads for BPMN

### C4 LaTeX/TikZ Renderer (`kuml-io-latex`) — V3.1

- `C4LatexRenderer`: all 6 C4 element types (Person, System, Container, Component, ExternalSystem, DeploymentNode) for all 5 C4 diagram types as TikZ output; 10 new TikZ styles (`kuml-c4-person`, `kuml-c4-system` etc.); monochrome/white as default, overridable

### Composite Structure Renderer

- **Nested parts rendering fix**: `UmlComponent.nestedComponents` are now taken into account by `UmlContentSizeProvider` and `UmlComponentSvg` — composite components previously rendered as an empty box. Recursive rendering of nested parts as stacked boxes; port clearance indents parts when the parent has boundary ports.
- **Port-to-part connectors**: Delegation connectors (boundary port → inner part port) and assembly connectors (part port → part port) in Composite Structure diagrams. Connector routing is handled entirely in the SVG renderer (without ELK); `UmlLayoutBridge` filters these connectors out of the ELK graph. Guards: cycle/depth protection, connector cap (500).

### UML Association Decoration

- Role names are now rendered together with the multiplicity at each association end (`UmlEdgesSvg`) — role names were previously missing from the output. Regression test against the Order Domain example.

### BPMN Process Renderer Fix

- BPMN **Process** diagrams rendered as an empty canvas through the CLI/web pipeline when the DSL used `diagram(name, processId)` without an explicit `include()` block. Three stacked root causes fixed: empty `elementIds` = "show all elements" (convention matching `Sysml2LayoutBridge`), expanded sub-process children + inner flows now correctly included, new recursive `BpmnProcess.renderableElements()` helper for the renderer index (CLI + Web).

### Examples & Documentation

- **Named parameter sweep**: all DSL examples (`kuml-examples`, Vault examples, handbook snippets) migrated to named parameters — consistent with kUML's LLM-first design principle.
- 3 new BPMN Vault examples (Order Fulfillment, Sub-Process Loop, Customer-Supplier Collaboration) added to the CI smoke tests (now 33 examples).
- READMEs + Antora handbook extended with BPMN 2.0 DSL and XML I/O reference.

## [0.15.0] — 2026-06-21

### Blockchain-backed Models — Chain-Adapter-Linie (V3.0.1–6, V3.0.20–21)

Full blockchain integration for kUML: any `.kuml.kts` model can now be anchored
on-chain (Ethereum/L2, Sui, Aptos), its canonical hash stored in a smart contract
slot, its history replayed from chain events, and its authorship proved via
EIP-712 signatures. Covers EVM + Move (Sui/Aptos) out of the box, extensible
to any chain via the `KumlChainAdapter` SPI.

**`kuml-runtime-chain-api` — Chain-Adapter SPI + ModelHasher (V3.0.1)**
- New module (pure Kotlin, GraalVM-Native-Image-compatible).
- `KumlChainAdapter` interface: `connect()`, `subscribe(): Flow<ChainEvent>`,
  `replay(fromBlock)`, `blockClock(): BlockClock`.
- `ModelHasher`: `canonicalize()` (CRLF→LF, tab→spaces, blank-line removal),
  `hashCanonical()` (SHA-256), `hashTransitive()` (cycle-safe import traversal).
- `kuml fmt --canonical` — new flag that writes the normalised canonical form
  instead of the standard formatted output.
- `KumlBackedContractSpec.V1` + ABI-JSON resource + `ContractTestVector.STANDARD_VECTORS`
  (chain-agnostic contract specification, V3.0.3).
- `MultiChainAdapter` + `ConflictResolver` (EarliestBlock / PriorityChain / FirstObserved)
  for deterministic multi-chain event merge with configurable conflict resolution (V3.0.21).

**`kuml-runtime-chain-evm` — Ethereum / L2 Adapter (V3.0.2)**
- JVM-only adapter using raw `java.net.http.HttpClient` — no Web3j.
- `EvmChainAdapter`: `eth_getLogs`-based event replay, finality-aware `EvmBlockClock`,
  SSRF-protected URL validation (http/https + RFC 1918 + APIPA + ::1 blocklist).
- `AbiCodec`: pure-Kotlin Keccak-256 (no Bouncy Castle).
- `Eip712Verifier`: EIP-712 typed-data `domainSeparator` + `hashStruct` + `ecrecover`
  via `java.security.Signature` with null/all-ones protection.

**`kuml-runtime-chain-move` — Sui + Aptos Move-VM Adapters (V3.0.20)**
- New JVM-only module, no native Move SDK.
- `SuiChainAdapter`: `suix_queryEvents` + `sui_getObject` + checkpoint-based `BlockClock`;
  Base64-BCS payload decoding; `SuiRpcUrlValidator` SSRF guard.
- `AptosChainAdapter`: `/v1/accounts/.../events` + `.../resource` REST API;
  `event.data` JSON → UTF-8 `payloadAbi`; `AptosUrlValidator`.
- `MoveAddress`: value class, 0x + 64 hex with leading-zero normalisation.

**EIP-712 Model Signatures + `*.kuml.kts.sig` (V3.0.5)**
- `ModelSigner.sign(modelSource, privateKeyHex)`: EIP-712 TypedData over
  `ModelCommit { modelHash: bytes32, timestamp: uint256 }` via secp256k1 ECDSA.
- `ModelSigner.recover()`: ecrecover → EIP-55 checksummed Ethereum address.
- `Eip712Verifier.verifyModelSignature()`: Boolean.
- Signature-malleability guard (s ≤ secp256k1 half-N, EIP-2); null/all-ones protection.

**`kuml chain` CLI subcommands (V3.0.4–5)**
- `kuml chain connect --rpc URL --contract ADDR`: shows `ContractIdentity` from chain.
- `kuml chain verify --rpc URL --contract ADDR <model.kuml.kts>`: hash-match check;
  exit 0 = match, exit 50 = `CHAIN_HASH_MISMATCH`.
- `kuml chain events --rpc URL --contract ADDR [--from-block N] [--limit N]`.
- `kuml chain sign <model.kuml.kts> --private-key <hex>`: writes `<model>.kuml.kts.sig`.
- `kuml chain verify-sig <model.kuml.kts> [--expected-signer ADDR]`:
  exit 0 = valid, exit 52 = `CHAIN_INVALID_SIGNATURE`, exit 53 = `CHAIN_SIGNER_MISMATCH`.

**DAP Constitution Showcase (V3.0.6)**
- `kuml-examples/dap/` — three `.kuml.kts` scripts modelling a DAP governance constitution:
  class diagram (`VerfassungsArtikel` + `Abstimmung` + OCL guards), article lifecycle STM
  (8 states, OCL-guarded transitions), amendment lifecycle STM.
- Two event-trace JSON fixtures: happy path (→ IN_KRAFT) and quorum-fail (→ ABGELEHNT).
- 14-test showcase (`DapConstitutionShowcaseTest`) demonstrating hash, signing, and
  offline `EvmChainAdapter` round-trip against a `MockRpcServer`.

### Plugin Registry — `kuml plugin search` (V3.0.18+)

- `kuml plugin search [query]` — browses `plugins.kuml.dev` registry with optional keyword
  filter. Prints id, version, type, description, and homepage for each match.
- `kuml plugin search --type <category>` — filter by plugin type (theme, renderer, layout,
  codegen, reverse).
- `PluginRegistryClient` uses the live `https://plugins.kuml.dev/index.json` feed.

## [0.14.0] — 2026-06-17

### Structurizr Migration Showcase (V3.0.19)

Adds the canonical **Big Bank Plc** reference architecture (Simon Brown,
https://structurizr.com/share/36141) as a committed DSL fixture and a
comprehensive showcase for `kuml import --format structurizr`.

**Test fixture (`bigbankplc.dsl`)**
- Full workspace with 3 persons (Personal Banking Customer, Customer Service
  Staff, Back Office Staff), 4 software systems (Internet Banking System,
  Mainframe Banking System, E-mail System, ATM), 5 containers inside the
  Internet Banking System, 6 components inside API Application, and 31
  top-level relationships across all elements.
- Covers all four Structurizr view types: System Landscape, System Context,
  Container, Component.
- Uses only `//` line comments — the `StructurizrDslParser` tokeniser
  handles only line comments, not `/* */` block comments.

**19 new tests (`StructurizrBigBankPlcShowcaseTest`)**
- Workspace metadata: name, description.
- Element counts: 3 persons, ≥ 7 top-level elements, Internet Banking System
  with exactly 5 containers, API Application with ≥ 5 components.
- Relationship coverage: ≥ 10 relationships; customer → internetBankingSystem
  present.
- View structure: 4 views; SystemContext and Container views reference the
  correct system identifier.
- `KumlDslGenerator` roundtrip: non-empty output, `c4Model` entry point,
  no Structurizr-specific `workspace` keyword in output.

**Handbook page (`showcases/structurizr-migration.adoc`)**
- Step-by-step walkthrough: source workspace summary, `kuml import` command,
  generated kUML C4 DSL excerpt, feature-gap table (tags, styles, deployment
  environments, dynamic views), rendering and next-steps sections.
- Added to the handbook sidebar navigation under *Showcases*.

## [0.13.0] — 2026-06-17

### Plugin Ecosystem

A full **plugin SPI + loader + CLI + signature verification + desktop UI** stack
allowing third-party extensions to add themes, renderers, layout engines, codegen
engines, and reverse engines without modifying the core codebase.

**`kuml-plugin-api` SPI Module Group (V3.0.27)**

Six new independently-versionable SPI modules define stable binary contracts:

- `kuml-plugin-api-core`: `PluginDescriptor`, `PluginVersion`, `KumlVersionRange`,
  `PluginCapability`, `PluginPermission`, `KumlPlugin` — the root extension-point
  interface implemented by all plugin categories.
- `kuml-plugin-api-theme`: `KumlThemePlugin` — implement to ship custom themes.
- `kuml-plugin-api-renderer`: `KumlRendererPlugin` + `RendererCapabilities` — for
  new output formats (PDF, SVG variants, …).
- `kuml-plugin-api-layout`: `KumlLayoutPlugin` — alternate layout engines.
- `kuml-plugin-api-codegen`: `KumlCodegenPlugin` — source-code generation targets.
- `kuml-plugin-api-reverse`: `KumlReversePlugin` — new reverse-engineering engines.

Built-in themes, codegen engines and reverse engines are migrated to implement
the new SPI. Binary-compatibility guard via `japicmp` enforced in CI.

**`kuml-plugin-loader` (V3.0.28)**

- `kuml-plugin.json` manifest schema (`schemaVersion`, `id`, `name`, `version`,
  `kumlVersionRange`, `extensions[]`, `permissions[]`, `maintainer`,
  `licenseSpdx`, `signature`).
- `PluginManifestParser` with Jackson + JSON Schema validation.
- `PluginLoader`: scans `~/.kuml/plugins/`, `$KUML_HOME/plugins/`, and classpath;
  enforces `kumlVersionRange` on load.
- Isolated `URLClassLoader` per plugin (parent = `kuml-plugin-api` class-loader,
  not the application class-loader — prevents version conflicts).
- `kumlVersionRange` parser: Maven-style range syntax (`[1.0,2.0)`, `>=3.0.27`).
- Plugin lifecycle: `onLoad()` / `onUnload()` hooks called by the loader.

**`kuml plugin` CLI + Permission Enforcement (V3.0.29)**

- New top-level `kuml plugin` subcommand group:
  - `list [--installed|--available]`
  - `install <id|maven-coords|jar-path>`
  - `remove <id>`
  - `info <id>`
  - `permissions <id>`
  - `reload`
- `PluginPermissionEnforcer` (`require` / `has` / `withPermission`); integrates the
  V2.0.40 Sandbox for Codegen/Reverse plugins.
- Permission model: `render.read-resources`, `fs.read`, `fs.write`,
  `network.http`, `process.exec`.
- New exit codes: `PLUGIN_NOT_FOUND=40`, `PLUGIN_VERSION_INCOMPATIBLE=41`,
  `PLUGIN_PERMISSION_DENIED=42`, `PLUGIN_SIGNATURE_INVALID=43`.

**Signature Verification + Registry Client (V3.0.30)**

- `PluginSignatureVerifier`: EdDSA (Ed25519) via Java 21 built-in
  `java.security`; verifies `sha256(jar-bytes)` against the plugin's registered
  public key in the registry.
- `PluginRegistryClient`: Java `HttpClient` fetch of
  `plugins.kuml.dev/plugins/index.json`; `PluginRegistryIndex` data class.
- `kuml plugin install` defaults to `--verify-signature=true`; opt-out via
  `--skip-signature-check` shows a prominent warning banner.

**Desktop Plugin Manager UI (V3.0.31 — extends V3.0.13)**

- `PluginManagerPane` extended from 3 to 5 tabs: **Theme / Renderer / Layout /
  Codegen / Reverse**.
- New **Browse Registry** tab: fetches `PluginRegistryIndex`, lists available
  plugins with a one-click Install button.
- Install flow: Click → `PermissionsDialog` (human-readable permission
  explanations) → Confirm → progress bar → hot-reload.
- Plugin detail card: manifest metadata, signature status (✅/⚠️/❌),
  maintainer, public-key fingerprint.

**Five Reference Plugins (`kuml-plugin-examples`) (V3.0.32)**

- `plugin-theme-pdv`: PdV Branding theme — Aureolin / Biscay / Ucla-Gold
  palette, Inter typography, Light + Dark variants.
- `plugin-renderer-pdf`: PDF renderer via Apache PDFBox 3.x; all UML / SysML 2 /
  C4 diagram types → single-page vector PDF.
- `plugin-layout-elk-bridge`: Eclipse Layout Kernel bridge (`elk-alg-layered`,
  `elk-alg-mrtree`, `elk-alg-radial`); selectable via `layout: elk-layered`
  frontmatter.
- `plugin-codegen-typescript`: UML Class / Interface / Enum → TypeScript `.ts`
  skeletons with JSDoc; requires `fs.write` permission.
- `plugin-reverse-typescript`: regex-based TypeScript → UML reverse engine;
  `kuml reverse --format typescript`; requires `fs.read` permission.

### Theme Overhaul

- **`KumlColors.nodeFill`**: new colour slot separating canvas background from
  node fill colour, preventing node-on-node bleed in themes where canvas ≠ white.
- **`ElegantTheme` redesign**: editorial-classical aesthetic — cream canvas, dark
  slate nodes, amber accent; now visually distinct from the kUML brand theme.
- **`KumlBrandTheme`**: updated to pure white canvas; logo-colour elements carry
  the brand identity on a neutral field.
- **`SvgDocument`**: background rendering updated to honour the new
  `nodeFill` / `canvasBackground` split.
- **Vault-examples test suite**: all examples are now rendered in every registered
  theme (`plain`, `kuml`, `elegant`, `playful`) with per-theme outputs stored under
  `build/sample-output/vault-examples/<theme>/`.

## [0.12.0] — 2026-06-16

### Reverse Engineering (`kuml reverse`)

New end-to-end **Source → UML** pipeline via three new modules under
`kuml-codegen/`. Java sources are parsed with JavaParser, Kotlin sources with
`kotlin-compiler-embeddable` PSI, and a new `kuml reverse` CLI command wraps
both engines to emit `.kuml.kts` scripts via `UmlModelDslPrinter`.

**Java → UML via JavaParser (`kuml-codegen-reverse-java`)**
- `JavaReverseEngine` maps Java source trees to `UmlClass`, `UmlInterface`,
  `UmlEnum`, `UmlOperation`, `UmlProperty`, `UmlAssociation`, and
  `UmlGeneralization` model elements.
- Visibility, multiplicity (`1`, `0..1`, `*`), generic type parameters,
  method signatures, and field types are preserved in the output model.
- 30 new tests: mapper unit tests + three end-to-end corpora (bank, library,
  edge-case class hierarchies).

**Kotlin → UML via Kotlin Compiler PSI (`kuml-codegen-reverse-kotlin`)**
- `KotlinReverseEngine` uses `kotlin-compiler-embeddable` to parse `.kt` source
  files and map them to the same `kuml-codegen-reverse-api` output model.
- Handles `data class`, `sealed class`, `object`, `companion object`, `interface`,
  `enum class`, nullable types (`?`), and standard visibility modifiers.
- ~30 new tests covering the full Kotlin type hierarchy and nullability.

**`kuml reverse` CLI (`kuml-codegen-reverse-api` + CLI integration)**
- New `kuml-codegen-reverse-api` module: language-agnostic `KumlReverseEngine`
  interface, `ReverseRequest` / `ReverseResult` DTOs, `ReverseDiagnostic`
  (ERROR/WARN/INFO), and `ReverseEngineRegistry` (`ServiceLoader` wrapper with
  `byId`, `all`, `detectLanguage`). Native-Image-compatible, publishable on
  Maven Central.
- `kuml reverse <dir> [--lang java|kotlin|auto] [--transformer <id>]
  [--out-dir <path>]` — new top-level CLI subcommand wired into `KumlCli`.
- `--lang auto` heuristically detects language from file extensions.
- `UmlModelDslPrinter` serialises the in-memory `UmlModel` back to a formatted
  `.kuml.kts` script.
- ~12 new CLI integration tests.

### Desktop App (`kuml-desktop`)

**File I/O & Persistence (V3.0.12)**
- OS-native Open/Save/Save-As dialogs via `JFileChooser` (AWT fallback on Linux).
- MRU recent-files list (max 10 entries) persisted across restarts.
- Atomic JSON `app-settings.json` written to the OS-appropriate config directory
  (`XDG_CONFIG_HOME` on Linux, `~/Library/Application Support` on macOS,
  `%APPDATA%` on Windows).
- Theme (`LIGHT`/`DARK`) and UI language (`DE`/`EN`) survive restarts.
- Window geometry (size + position) restored on next launch.
- ~75 new tests covering dialog state, settings serialisation, and MRU logic.

**Plugin Manager UI (V3.0.13)**
- New `PluginManagerDialog` — `DialogWindow` with three tabs: **Themes**,
  **Transformers**, and **Reverse Engines**.
- `ServiceLoader`-based introspection: lists all registered `KumlTheme`,
  `KumlTransformer`, and `KumlReverseEngine` implementations at runtime.
- Hot-reload: activating a theme or transformer from the dialog applies it
  immediately to the current editor/preview pane without restart.
- ~10 new tests (tab rendering, ServiceLoader mock, hot-reload state machine).

**jpackage Distribution (V3.0.14)**
- `kuml-packaging` Gradle module produces native installers via `jpackage`:
  DMG (macOS), MSI (Windows), DEB + RPM (Linux).
- macOS `CFBundleShortVersionString` requires first component ≥ 1; pre-1.0
  versions map `0.x.y → x.y.0` automatically (e.g. `0.12.0 → 12.0.0`).
- `kuml-packaging` Exec tasks use `object : Action<Task>` + plain-String vals
  to satisfy Gradle 9 Configuration Cache serialisation rules.
- ~12 new tests (version-mapping, DMG path computation, multi-OS matrix).

### AI Assistant (`kuml-ai`)

Koog-based multi-LLM AI assistant embedded in the Desktop editor, with a
secure key vault, DSL-builder tool suite, MCP bridge, streaming UI, patch
apply flow, privacy mode, and Langfuse telemetry.

**Koog Integration & Multi-LLM Executor (V3.0.22)**
- New `kuml-ai/kuml-ai-core` module: `KumlAiExecutor` wraps JetBrains Koog
  `KoogAgent` and dispatches to OpenAI, Anthropic, Google (Gemini), or a local
  Ollama endpoint based on `AiProvider` configuration.
- `ApiKeyVault`: platform-aware secure storage — macOS Keychain, Windows
  Credential Manager, plain-file fallback (Linux / CI).
- `AiSettings` JSON config stored alongside `app-settings.json`; editable via
  the new Settings dialog.
- ~37 new tests (executor dispatch, key-vault platform matrix, settings
  serialisation).

**DSL Builder Tools (V3.0.23)**
- New `kuml-ai/kuml-ai-tools` module: `@Tool`-annotated Kotlin functions
  covering the full kUML DSL surface:
  - **Context tools**: `getScript`, `getLastSvg`, `getLastError`, `listOpenFiles`.
  - **UML tools**: `addClass`, `addInterface`, `addEnum`, `addAssociation`,
    `addGeneralization`, `addOperation`, `addProperty`.
  - **C4 tools**: `addPerson`, `addSystem`, `addContainer`, `addComponent`,
    `addC4Relation`.
  - **SysML 2 tools**: `addBlock`, `addPort`, `addConnector`, `addFlow`,
    `addState`, `addTransition`.
  - **Inspection tools**: `validateScript`, `renderPreview`, `listDiagramTypes`.
- `McpBridge`: exposes all tools as an MCP server so external agents (Claude,
  Copilot, Cursor, etc.) can drive the editor via the Model Context Protocol.
- `AgentEditingContext`: snapshot-based undo/redo aware state carrier for
  tool-call sequences.
- `AnyKumlModel` sealed union + `ModelPatch` sealed hierarchy + `DeepCopy`.
- 91 new tests (context, UML, C4, SysML 2, inspection, MCP, registry).

**AI Panel UI (V3.0.24)**
- `AiPanel` composable: streaming chat UI embedded in the Desktop right sidebar.
- `ToolTraceCard`: expandable card showing tool name, input JSON, output JSON,
  and timing for each tool call in the current conversation turn.
- `PricingTable`: real-time token cost estimate per provider/model.
- `TokenUsageTracker`: cumulative input/output/cache token counters per session.
- `ConversationStore`: persists the full conversation history (messages +
  tool traces) in JSON alongside `app-settings.json`.
- ~32 new tests (streaming state machine, trace serialisation, token arithmetic).

**Patch Apply & Sandbox (V3.0.25)**
- `PatchApplyEngine`: captures a pre-session snapshot of the open script, then
  applies `ModelPatch` operations one-by-one with rollback on failure.
- `PatchValidator`: structural checks (`StructuralPatchChecks`), type checks
  (`TypeCheckPatchChecks`), and a `RenderSmokeCheck` that fast-renders the
  patched model before accepting.
- `PatchPreviewDialog`: shows diff between current and patched script; Accept /
  Reject buttons commit or discard the pending patch.
- `ModelMutationRouter`: routes `ModelPatch` to the correct DSL builder mutator.
- `AiTraceSink` injection for OTLP-compatible trace capture per patch step.
- ~25 new tests (validator, patch engine, dialog state, trace serialisation).

**Ollama Local Mode, Privacy Mode & Langfuse Telemetry (V3.0.26)**
- Ollama local-mode showcase: auto-detects a running Ollama daemon at
  `http://localhost:11434` and lists available models in the Settings dialog.
- Privacy mode: when enabled, no script content or diagram data is sent to
  remote LLM providers; only Ollama local calls are allowed.
- Langfuse integration: optional observability backend — each AI conversation
  turn is traced as a `LangfuseSpan` with token counts, latency, and tool
  call metadata. Opt-in via `AiSettings.langfuseEnabled`.
- ~30 new tests (Ollama discovery, privacy-mode gate, Langfuse span builder).

### XMI Import/Export (`kuml-io-emf`)

Full bidirectional XMI/EMF round-trip for UML models, with CLI integration
and compatibility filters for Enterprise Architect and Papyrus.

**EMF/UML2 Module Skeleton (V3.0.15)**
- New `kuml-io-emf` Gradle module bootstraps Eclipse EMF + UML2 via the
  `org.eclipse.emf.ecore` / `org.eclipse.uml2.uml` Maven artifacts (JVM-only,
  reflection-guarded so Native Image builds are unaffected).
- MVP converters: `EmfToUmlConverter` and `UmlToEmfConverter` with round-trip
  coverage for `UmlClass` ↔ EMF `Class`.
- ~15 new tests.

**Bidirectional UML ↔ EMF Conversion (V3.0.16)**
- Full classifier support: `Class`, `Interface`, `Enum` (with literals).
- Full feature support: `Property` (attribute + association end), `Operation`
  (with `Parameter` in/out/return), static/abstract modifiers.
- Full relationship support: `Association` (unidirectional + bidirectional),
  `Generalization`, `InterfaceRealization`, `Dependency`.
- Package namespacing: nested `UmlPackage` structures map to EMF `Package`
  hierarchies and back.
- 54 new tests (39 net-new on top of V3.0.15), covering the full classifier /
  feature / relationship matrix.

**XMI CLI Integration (V3.0.17)**
- `kuml import --format xmi <file>` reads an XMI/UML2 file and emits a
  `.kuml.kts` script.
- `kuml export --format xmi <file>` renders a `.kuml.kts` script and writes
  an XMI/UML2 file.
- `XmiReader` / `XmiWriter` wrap the EMF resource layer; both handle multi-root
  XMI documents.
- `XmiToolFilter`: post-processing pass that strips tool-specific artefacts:
  EA `EAStub` prefix removal, Papyrus `_x` encoding normalisation, VP
  version-prefix stripping.
- Sample XMI files for EA, Papyrus, and plain EMF/UML2 checked into
  `kuml-io-emf/src/test/resources/`.
- `ExitCodes.FORMAT_NOT_AVAILABLE = 24` — returned when XMI support is
  unavailable (Native Image build without the EMF shim).
- ~75 new tests (21 net-new), including round-trip tests for all three XMI
  flavours.

### Infrastructure

**Vault Examples CI Tests (`kuml-tests/kuml-vault-examples-tests`)**
- New test module `kuml-tests/kuml-vault-examples-tests` with 31 Kotest specs
  that render all 30 active Vault example diagrams as SVG + PNG.
- CI-safe: examples are committed as Classpath resources under
  `src/test/resources/vault-examples/` — no direct Vault file-system access,
  no absolute paths. Loads via `getResourceAsStream`.
- Gradle input hashing: any change to a resource file automatically invalidates
  the test cache and triggers a re-run (`@InputFiles` on the resource directory).
- `afterSpec` hook writes a rendered index (`build/sample-output/vault-examples-index.md`)
  listing every example with its render time and output file paths — avoids the
  Gradle Configuration Cache serialisation issues that `CustomTask` lambdas would
  cause.
- Sync tooling: `scripts/sync-vault-examples.sh` mirrors Vault `.md` files →
  Classpath resources and extracts ` ```kuml ` blocks →
  `kuml.dev/playground-sources/*.kuml.kts`. `scripts/watch-vault-examples.sh`
  wraps `fswatch` for continuous syncing during edit sessions.

## [0.11.0] — 2026-06-15

### Renderer & Layout Improvements

A broad pass on the SVG renderer and layout bridge driven by visual defects
surfaced in the vault example notes (`03 Bereiche/kUML/Beispiele/*`). Each
fix is paired with new bridge or SVG-renderer tests so the geometry stays
stable on the next refactor.

**SysML 2 SEQ — Create-Message Visual Anchoring + Guard-Text Repositioning**
- `MessageKind.Create` arrow tip now lands on the target lifeline's head
  box corner. `renderLifelineHead` gains an optional `createOffsetY` parameter;
  the SEQ driver in `KumlSvgRenderer.toSvg(SeqDiagram, …)` shifts each Create
  target's head box (plus stereotype, name, dashed time-axis start) down by
  `(createSeqNo + 1) * SEQ_MESSAGE_ROW_HEIGHT`. `bounds.origin.y` stays uniform
  so message Y references remain consistent across all lifelines.
- Combined-Fragment operand guard labels now use `anchor="end"` at
  `minLifelineX - 4f`; text grows leftward into the frame's left padding zone.
  `sysml2SeqFragmentLeftPad(fragment)` computes
  `max(FRAGMENT_PADDING_H, longestGuardWidth + 12)` per fragment; SEQ canvas
  padding bumps to the max so the frame left edge is never clipped.
  Right padding stays at `FRAGMENT_PADDING_H` (asymmetric frame).
- New `internal const SYSML2_SEQ_MESSAGE_ROW_HEIGHT` mirrors the bridge
  constant so `kuml-io-svg` need not depend on `kuml-layout-bridge`.

**SEQ Fragment-Frame asymmetric outsets (UML + SysML 2)**
- `FRAGMENT_TOP_OUTSET = 24f` / `FRAGMENT_BOTTOM_OUTSET = 8f`: the frame now
  reaches into the corridor *above* the first contained arrow by 24 px but
  only 8 px below the last. Roots in the asymmetric message-label baseline
  geometry (labels sit 4 px above the arrow line; free corridor between two
  arrows is centered at `arrow_n + 8`, not `arrow_n + 16`). Stops adjacent
  messages from being swallowed by the frame.
- `drawLabelWithWhiteBackground()` helper draws message/self-call/guard
  labels with a white rect underlay so frame strokes never cut through text.
- `FRAGMENT_PADDING` raised 8 → 24 px (UML + SysML 2).

**SysML 2 STM — Connection-aware node sizing**
- New `Sysml2LayoutBridge.stmContentAwareSizeProvider(model, diagram,
  layoutDirection)` mirrors the V0.10 UML heuristic: each visible transition
  on a state adds 14 px to the docking side (capped at 112 px). Self-loops
  count twice. Pseudo-states (Initial/Final) stay at 24×24 px. Vertical
  layouts grow box width; horizontal layouts grow box height. Six new bridge
  tests pin the cap, the self-loop doubling, and the V2.0.9 backwards-compat
  single-arg overload.
- Fixes the Traffic-Light example where `Red` had 4 incident transitions and
  `timer60s` / `timer5s` / `powerOff` labels stacked on the same pixel row.

**Activity + Interaction-Overview pseudo-node edge clipping**
- New `Sysml2ActivityEdgeClipper` snaps every routed edge endpoint to the
  actual visible shape boundary: diamonds for Decision/Merge, fixed-radius
  circles for Initial/Final/FlowFinal, rectangles for Action/Object/Bar.
  ELK's bounding-box endpoints overshoot non-rectangular shapes, producing
  "floating" arrows. Applies to Activity diagrams and Interaction-Overview
  diagrams (same shape vocabulary + same `UmlActivityEdge` type).

**UML Component diagrams — Port edge clipping + Contracts**
- New `ComponentPortEdgeClipper` clips required/provided-interface lollipops
  and socket arcs at the component port boundary so connector arrowheads land
  on the port symbol, not on the component body.
- New `UmlComponentContracts` SVG layer renders required/provided-interface
  contracts as separate lollipop/socket shapes attached to ports.
- `ComponentDiagramBuilder` gains DSL extensions for declaring ports and
  contracts inline.

**UML Package diagrams — Edge endpoint snapping**
- ELK anchors inter-package edges at the compound-node outer boundary (top
  of the folder-tab area). The tab is narrower than the body, so arrowheads
  often landed in the empty "notch" between tab end and body start. Post-
  processing now snaps every package-dependency route to a Direct line that
  enters/exits the body rectangle (`y = groupOrigin + tabH`), which is
  always full-width.
- New flat `(id → KumlElement)` index recurses into `UmlPackage.members`
  so classes/interfaces declared inside `packageOf { … }` reach the SVG
  dispatcher.

**C4 — Deployment, Interaction, and description wrapping**
- New `C4DeploymentNodeSvg`: deployment-node boxes with technology stereotype
  + nested-container rendering.
- New `C4InteractionSvg`: dynamic-diagram interaction rendering with numbered
  call-sequence labels.
- New `C4DescriptionWrap`: greedy word-wrap helper that respects max-width
  per C4 element type so descriptions don't overflow the box.
- New `C4ContentSizeProvider` mirrors the UML connection-aware heuristic for
  C4 boxes — Person, SoftwareSystem, Container, Component, DeploymentNode
  grow with their connection count.

**SysML 2 par edges (Block/Internal-Block diagrams)**
- New `Sysml2ParEdgeLabelSvgTest` + `Sysml2EdgeRendererStackIndexTest`:
  multi-port connector labels stack at deterministic offsets instead of
  overprinting.

**Activity partition lane-gap fix**
- Activity diagrams with partitions now maintain a readable gap between lanes;
  previously, adjacent action boxes could butt directly against the lane separator.

**Shared rendering utilities**
- New `SvgInlineArrow` produces SVG `<defs>`-free inline arrowheads so
  arrows can be embedded into HTML excerpts (handbook, docs) without losing
  their markers.
- New `TextWrap` (in `kuml-layout-api`) — language-agnostic word-wrap
  primitive shared by all C4/UML/SysML-2 size providers.

### Examples

- `c4/checkout-dynamic` — C4 dynamic diagram with numbered interactions,
  exercises the new `C4InteractionSvg` + `C4DescriptionWrap` paths.

### CLI / Desktop / Gradle / Web Pipeline Alignment

- `kuml-cli/RenderPipeline`, `kuml-gradle/GradlePipeline`,
  `kuml-desktop/DesktopRenderPipeline`, and `kuml-web/WebRenderPipeline`
  all now wire through the new edge clippers + size providers, so every
  embedding path produces the same SVG output for the same source.

## [0.10.0] — 2026-06-15

### kuml-desktop — Desktop Editor with Live Preview (Track C: V3.0.10 + V3.0.11)

New standalone **kuml-desktop** module: a Swing/Compose Multiplatform Desktop
application that bundles the kUML render pipeline and lets you edit `.kuml.kts`
scripts with syntax highlighting and watch the SVG re-render in real time — no
Ktor server required.

**New module: `kuml-desktop`**
- `Main.kt` — Compose `application { Window { MainWindow(state) } }` with macOS
  properties (`apple.laf.useScreenMenuBar`, `apple.awt.application.name`)
- `AppState.kt` — Compose state-holder: `script`, `lastSvg`, `lastError`,
  `theme`, `language`, `isRendering`
- `MainWindow.kt` — native `MenuBar {}` (Datei / Bearbeiten / Ansicht / Hilfe)
  + Row layout with editor left / preview right
- `editor/EditorPane.kt` — RSyntaxTextArea with Kotlin syntax highlighting,
  code folding, line numbers via `SwingPanel`
- `preview/PreviewPane.kt` — `JSVGCanvas` (Apache Batik) + `CircularProgressIndicator`
  + error Card overlay
- `render/DesktopRenderPipeline.kt` — standalone SVG pipeline (all 8 diagram
  types: UML Class/Sequence/State/Activity/UseCase/Component, C4, SysML 2);
  no Ktor dependency
- `render/DesktopRenderController.kt` — 300 ms debounce via Kotlin Coroutines;
  cancels in-flight render on next keystroke
- `render/DesktopEngineInit.kt` — idempotent ELK + Grid + ThemeRegistry setup
- `i18n/Strings.kt` — DE/EN data class with `forLanguage()` factory
- 34 new tests (AppState 4 + Strings 4 + DesktopRenderController 6 +
  DesktopRenderPipeline 16 + DesktopRenderResult 4)

### Renderer Improvements (V2.x)

- **Connection-aware node sizing** (`UmlContentSizeProvider`): node boxes grow
  with the number of connected edges — 12–16 px per edge per side, capped.
  Prevents edge-label and multiplicity stacking on hub classes (e.g. PZB
  `BankUsers` with 20+ FKs). Horizontal growth for top/bottom edges, vertical
  growth for left/right edges.
- **`SelfLoopRouter`** (new): replaces ELK's flat 10-px self-loop with a
  visible C-shaped arc so FK self-references (e.g. `UserPosts.parent →
  UserPosts`) remain legible.
- **`EdgeLabelGeometry`** (new): dedicated geometry helpers for accurate
  edge-label placement alongside the new routing.
- **Sequence diagram z-order fix** (`KumlSvgRenderer`): combined fragments
  (alt/opt/loop) are now rendered into the nodes layer before lifeline heads
  and dashed verticals, so fragment frames never overpaint the time axes.
- **ELK integration**: `ElkGraphBuilder`, `HintsMapper`, `ResultMapper` updated
  to support the new sizing hints and routing metadata.

### DSL & Examples

- `ContainerDiagramBuilder`: C4 container DSL extensions
- `ClassDiagramBuilder`: UML class DSL extensions
- `LayoutMetadataKeys`: new metadata key constants
- New example: **PZB database schema** (`pzb/pzb-database-schema.kuml.kts`) —
  a real-world association-heavy schema that stress-tests the connection-aware
  sizing heuristic

## [0.9.0] — 2026-06-14

### Reverse Engineering — Track B complete (V3.0.7 + V3.0.8 + V3.0.9)

New end-to-end **Source → UML** pipeline. Java sources are parsed with
JavaParser (V3.0.7), Kotlin sources with `kotlin-compiler-embeddable` PSI
(V3.0.8), and a new `kuml reverse` CLI command (V3.0.9) wraps both engines
and emits a `*.kuml.kts` script via a new `UmlModelDslPrinter`.

End-to-end smoke: `kuml reverse kuml-core-model/src/main/kotlin --lang kotlin`
turns 10 production Kotlin files into a 267-line `*.kuml.kts` script in
~550 ms.

**New modules:**
- `kuml-codegen/kuml-codegen-reverse-api` (V3.0.7) — language-agnostic
  `KumlReverseEngine` interface, `ReverseRequest` / `ReverseResult` DTOs,
  `ReverseDiagnostic` (ERROR/WARN/INFO), `ReverseEngineRegistry`
  (`ServiceLoader` wrapper with `byId`, `all`, `detectLanguage`). Pure
  Kotlin, Native-Image-compatible, publishable.
- `kuml-codegen/kuml-codegen-reverse-java` (V3.0.7) — JavaParser-based
  Java source engine (id = `"java"`). 30 tests, three end-to-end corpora
  (`bank`, `library`, `edge`).
- `kuml-codegen/kuml-codegen-reverse-kotlin` (V3.0.8) — Kotlin PSI
  engine (id = `"kotlin"`) on top of `kotlin-compiler-embeddable` (K2).
  15 mappers (class, interface, object, enumeration, property, function,
  parameter, type resolver, visibility, multiplicity, generalization,
  association, data-class classifier, sealed-hierarchy, stereotype). 34
  tests including a real-world snapshot test against `kuml-core-model`.

**Kotlin → UML mapping coverage** (full table in
`kuml-codegen-reverse-kotlin/README.adoc`):
- `class` / `abstract` / `data` / `sealed` / `value` / `inner` → `UmlClass`
  with corresponding stereotypes.
- `interface` / `fun interface` / `sealed interface` → `UmlInterface`.
- `enum class` → `UmlEnumeration` with literals.
- `object` / `companion object` → `UmlClass <<object>> [<<companion>>]`.
- Properties (`val`/`var`/`lateinit`/`const`/`by lazy`) → `UmlProperty`
  with `isReadOnly` and stereotypes.
- Functions with `suspend` / `inline` / `operator` / `infix` / `tailrec` /
  `extension` stereotypes; primary and secondary constructors as
  `UmlOperation <<constructor>>`.
- Supertype edges → `UmlGeneralization` or `UmlInterfaceRealization`.
- Properties whose type resolves to an internal classifier become a
  `UmlAssociation` in addition to the attribute.
- Multiplicity inference: `List`/`Set`/`Flow`/`Array<T>` → `0..*`,
  `T?` → `0..1`, otherwise `1..1`.
- Top-level `fun` / `val` / `typealias` emit informational diagnostics
  (`REV-K-011` / `REV-K-012` / `REV-K-013`) and are skipped — UML has no
  free-floating functions.

**Diagnostic codes:**
- `REV-CORE-001` (ERROR — no source files) / `REV-CORE-002` (WARN — parse
  failure) — engine-agnostic.
- `REV-J-NNN` — Java engine (e.g. `REV-J-003` for `Map<K,V>` skip,
  `REV-J-011` for anonymous inner classes).
- `REV-K-NNN` — Kotlin engine (e.g. `REV-K-020` for nested classifiers
  emitted as top-level, `REV-K-030` for enum-entry bodies dropped,
  `REV-K-050` for supertypes outside the source set).

**New CLI:** `kuml reverse <source-dir>` (V3.0.9).
- `--lang java|kotlin|auto` — `auto` uses `ReverseEngineRegistry.detectLanguage()`
  (≥ 60 % file-extension majority).
- `--output <file>` — write the generated `*.kuml.kts`; defaults to stdout.
- `--include "<glob>"` / `--exclude "<glob>"` (repeatable) — file filters.
- `--model-name <name>` — name of the generated model.
- `--list-engines` — print available reverse engines and exit.
- `--verbose-diagnostics` — print every WARN/INFO on stderr (default:
  one-line summary).
- The engines are wired into `kuml-cli` via `runtimeOnly` — they live in
  the Fat-JAR / `distTar` / `runtimeZip` distributions but stay out of
  the CLI's compile classpath.

**New `UmlModelDslPrinter`** (`kuml-cli/src/main/kotlin/dev/kuml/cli/reverse/`):
- Deterministic output order: enums → interfaces → classes →
  generalizations → realizations → associations.
- Multiplicity printed only when ≠ default (`1..1`).
- Stereotypes emitted as `stereotypes = listOf("data", …)`.
- Idempotent in spirit to `kuml fmt`.

**New CLI exit codes:**
- `14` — `REVERSE_ENGINE_NOT_FOUND` (`--lang foo` unknown).
- `15` — `REVERSE_ANALYSIS_FAILED` (engine returned ERROR diagnostics).
- `16` — `REVERSE_NO_SOURCES` (no `.java`/`.kt` files in directory).

**Notes:**
- Both engines are **JVM-only**. The Kotlin engine pulls in
  `kotlin-compiler-embeddable` (~50 MB). Both are excluded from the
  GraalVM Native Image build but bundled with the JVM distribution.
- 82 new tests across the three waves, all green.
  `./gradlew check` BUILD SUCCESSFUL (608 actionable tasks).

## [0.8.0] — 2026-06-11

### Renderer Validation 2026-06-11 — 15 of 17 visual defects fixed

Systematic visual inspection of all 25 sample PNGs under
`kuml-cli/build/sample-output/examples/` found 17 defects across
ports, content-aware sizing and specific renderer bugs. Squash commit
covers eight sub-waves. Backup branch `backup/pre-squash-renderer-2026-06-11`
holds the granular history.

**Category A — Port Rendering:**
- `UmlComponentSvg.renderUmlComponent` now renders `element.ports` as
  12×12 black-filled squares on the component border (UML 2.x
  notation), alternating left/right, with port-name labels inside.
- New CSS classes `.kuml-port` and `.kuml-port-label` in
  `SvgDocument`.
- `xmlEscapeContent()` added to `SvgBuilder` and wired into
  `UmlClassSvg` / `UmlComponentSvg` / `UmlInterfaceSvg` /
  `StereotypeHelper` to fix angle-bracket escaping in operation
  signatures like `List<Order>` that previously broke SVG parsing.

**Category B — Content-aware sizing:**
- New `UmlContentSizeProvider` in `kuml-layout-bridge` measures
  `UmlClass`, `UmlInterface` and `UmlComponent` width/height from
  title, stereotype header and feature compartments, replacing the
  fixed `160 × 80` default that truncated feature text.
- New `Sysml2LayoutBridge.parContentAwareSizeProvider()` for
  ConstraintDefinition height in PAR diagrams.
- Wired into `RenderPipeline.renderUml()` and the SysML 2 `ParDiagram`
  branch.

**Category C — Specific renderer bugs:**
- `.kuml-collaboration` CSS rule added (SoaML black-ellipse fix).
- `Sysml2SequenceSvg`: SEQ self-call label now left-anchored to avoid
  canvas clipping; ALT-fragment separator-Y uses `max(naturalSep,
  prevEndSeqNo+1)` so guard labels of empty operands don't overlap
  the previous operand's last message.
- `UmlEdgesSvg.renderUmlAssociation` now renders source/target
  multiplicity labels (e.g. `0..*`), skipping trivial "1".
- Activity-Partitions (Swimlanes) made visible: id-collision-safe
  kind-typed lookups in `Sysml2LayoutBridge`, action nodes parented
  under ELK root (not their group), `ResultMapper.buildGroupLayouts`
  computes group bounds post-layout from member node positions.
- `C4LayoutBridge.isChildOfGroup` checks the structural parent
  reference (`C4Container.system` / `C4Component.container`) instead
  of treating every non-anchor diagram element as a child; anchor
  element no longer rendered as a regular node inside its own
  boundary.
- `StereotypeHelper.headerLabel` combines `appliedStereotypes` and
  the plain `UmlNamedElement.stereotypes: List<String>` so DSLs like
  `stereotypes += "service"` show up.
- `StmDiagram` branch in `RenderPipeline.renderSysml2()` uses tuned
  `LayoutHints` (nodeToNode=80, edgeToEdge=28, groupPadding=24) to
  reduce edge-label crowding in state machines.

**Known deferred (separate polish wave):**
- `c4/landscape.png` person-description / edge-label overlap (ELK
  label-placement strategy).
- `autosar/autosar-engine-control.png` and `autosar-runnable.png`
  port-label-vs-title overlap when ELK enlarges the box beyond
  content needs.

Full validation note: `[[04 Ressourcen/Diagramm Layout/Renderer-Validierung 2026-06-11]]`.

### Layout — ELK back as default engine

`kuml.grid` was the default for Class, Component, and UseCase diagrams since V2.0.26.
It is now **opt-in** (`--layout=grid`); ELK (`elk.layered`) is the default for all
diagram types again until the grid engine reaches feature parity.

**Changed:**
- `RenderPipeline`: removed `GRID_DEFAULT_KINDS`; `pickEngine()` now always requests
  `elk.layered` unless the user passes `--layout=grid` or the DSL sets
  `kuml.layout.engine = "kuml.grid"`.
- `WebRenderPipeline`: same change; `GRID_DEFAULT_KINDS` removed.
- Engine registration order flipped: ELK is now registered before Grid so that
  `LayoutEngineRegistry.pickFor(kind, null)` also returns ELK.
- `RenderCommand` help text updated to reflect ELK as the default.
- Grid layout can still be activated per-diagram via the DSL:
  ```kotlin
  classDiagram(name = "...") {
      metadata { put(LayoutMetadataKeys.ENGINE, KumlMetaValue.Text("kuml.grid")) }
  }
  ```
  or globally via `--layout=grid`.

### Executable Behaviour Widget (V2.0.43) — MVP

New Compose Desktop widget `kuml-widget/kuml-widget-compose` for live
in-IDE STM behaviour inspection.

- `BehaviourWidgetState` holds model + runtime + instance + trace + scrub
  position; `HighlightHelpers.replayActiveVertices` derives the currently
  active vertex set from `StateEntered` / `StateExited` events.
- `EditPolicy` sealed class (`None` / `GuardsOnly` / `FullStructural`)
  governs which model edits the widget surfaces.
- `kuml-io-svg`: `SvgRenderOptions` gains `highlightVertexIds`,
  `highlightStrokeColor`, `highlightStrokeWidthPx`,
  `highlightRingOffsetPx`; `KumlSvgRenderer.renderUmlStateDiagram`
  injects highlight-ring rects around active vertices.

### Activity-Trace-Replay Stufe B (V2.0.42)

`kuml-runtime-trace` gains an activity-diagram replay path complementing
the V2.0.39 STM replay.

- `TraceFlavourDetector` classifies traces as `STM` / `ACTIVITY` / `EMPTY`
  / `MIXED`.
- `ActivityContextFromTrace` extracts decision-path diagnostics; the
  `ActivityTraceReplayer` runs `ActivityRuntime.start()`+`run()`
  deterministically and diffs against the original via `TraceDiff`.
- `ActivityReplayReport` exposes `isMatch`, `diff`, `finalClock`,
  `eventContext` and verbose output.
- The existing `TraceReplayer` was refactored to use
  `TraceFlavourDetector` (no behaviour change).

### JetBrains Autocomplete + Rename Refactoring (V2.0.41)

IntelliJ-side ergonomics for the `*.kuml.kts` DSL.

- `KumlCompletionItems` (pure Kotlin) defines 38 DSL completion items
  grouped by `ENTRY` / `UML` / `SYSML2` / `C4` / `SHARED` with insert
  text, tail hints and descriptions.
- `KumlCompletionContributor` (IntelliJ extension point) injects items
  in `*.kuml.kts` files; the insert handler replaces the typed prefix
  and positions the caret inside the lambda body.
- `KumlRenameExtractor` (pure Kotlin) finds all rename candidates for a
  DSL identifier; powers the IntelliJ rename refactoring action.

### Sandbox Guarantees (V2.0.40)

New module `kuml-runtime/kuml-runtime-sandbox` provides bounded,
isolated execution for guards and effects.

- `SandboxPolicy`: `guardTimeoutMs`, `maxVariableCount`,
  `maxStringLength`, `allowedFunctions` whitelist; ships `Strict` and
  `Permissive` presets.
- `SandboxException`: sealed hierarchy
  (`DisallowedFunction`, `VariableLimitExceeded`, `StringLengthExceeded`,
  `TooManyEffects`, `ExpressionTooDeep`, `ParseFailure`,
  `ReservedVariableName`).
- `BuiltInFunctions`: `log.*`, `math.*`, `str.*`, `list.*`, `map.*`,
  `convert.*` fully implemented.
- `EffectExecutor` runs `KumlEffect` sequences against
  `instance.variables`, enforcing the function whitelist and
  variable / string / effect / depth limits.
- `TimeLimitedGuardEvaluator` wraps the V2.0.36 evaluator with a
  configurable timeout and surfaces sandbox exceptions cleanly.
- `SandboxValidator` lints models against a policy at validation time
  rather than at run time.

### Runtime-Trace + STM Trace-Replay + OTLP-JSON export (V2.0.39)

New module `kuml-runtime/kuml-runtime-trace`.

- `TraceReplayer` re-executes a state machine from recorded events and
  diffs the replay against the original.
- `OtlpExporter` converts a `TraceFile` to OpenTelemetry OTLP-JSON
  without an external OTel dependency.
- `OtlpModel` (`@Serializable` data classes for OTLP resource / scope /
  spans / events / attributes), `OtlpIds` (deterministic FNV-1a span /
  trace IDs for golden-file tests), `OtlpJson` (dedicated `Json`
  instance without `classDiscriminator`, OTel-collector safe).
- `EventsFromTrace` extracts the canonical `Event` sequence from a
  `TraceFile` and filters synthetic events.

## [0.7.0] — 2026-06-10

### Behaviour Runtime — Snapshot/Restore + MigrationPolicy (V2.0.35)
Full snapshot/restore cycle for `StateMachineInstance` and `ActivityInstance` with
configurable migration strategies.

**New API** in `kuml-runtime-core` (package `dev.kuml.runtime.snapshot`):
- `StateMachineRuntime.snapshotFull(instance)` — captures current vertices, variable
  scope, internal event queue, trace, sequence counter, and termination flag
- `StateMachineRuntime.restoreFrom(model, snapshot, policy)` — rebuilds an instance
  from a snapshot; validates with the chosen `MigrationPolicy`
- `ActivityRuntime.snapshotFull(instance, …)` / `restoreFrom(snapshot, policy)` — same
  contract for activity diagrams
- `MigrationPolicy` — sealed interface: `Reject` (default — any model change throws),
  `AcceptIfFingerprintMatches`, `AcceptIfVerticesPresent` (allows additive changes),
  `Custom`
- `SnapshotIo` — `writeStateMachineSnapshot` / `readStateMachineSnapshot` helpers

**Bug fix**: the previous `snapshot()`/`restore()` path silently lost the internal event
queue and the sequence counter on round-trip. `snapshotFull` preserves both. The old API
is retained for MCP compatibility.

### Web UI — LaTeX Download (V2.0.36)
`POST /api/render` in `kuml-web` now accepts `format = "latex"`.

- All 10 diagram types supported (UML, C4, all 8 SysML 2 diagram types)
- `standaloneTex = true` wraps output in a `\documentclass{standalone}` preamble
- Browser SPA gains a third download button "↓ LaTeX (.tex)" and a standalone-mode
  checkbox alongside the existing SVG and PNG buttons
- No breaking change: `standaloneTex` defaults to `false`; existing clients unaffected

### JetBrains IDE Plugin — Code Folding (V2.0.37)
Code folding for all kUML DSL blocks in `.kuml.kts` files.

- Folds `umlModel`, `classOf`, `interfaceOf`, `enumOf`, `componentOf`, `stateMachine`,
  `c4Model`, `sysml2Model`, `diagram`, `actDiagram`, `stmDiagram`, `bdd`, `ibd`, `uc`,
  `req`, `seq`, `par`, and 7 definition-level blocks (`partDef`, `stateDef`, …)
- Placeholder text shows the first string argument: `classOf("User") {…}`
- Guard: only activates on `*.kuml.kts` files; no impact on other Kotlin files
- `DumbAware` — works during project indexing

### CLI — `kuml run` (V2.0.38)
New subcommand for interactive and live-mirror execution of state machines and activity
diagrams.

**Three adapters**:
- `--adapter stdin` *(default)* — interactive REPL; reads events as `eventName {payload}`
  lines; built-in commands `snapshot`, `status`, `quit`
- `--adapter mcp` — starts a JDK `HttpServer` (no new dependencies) on `--port N` (0 =
  random free port). Five REST endpoints:
  - `POST /run/event` — fire an event; returns fired transitions + active states
  - `GET  /run/snapshot` — current state + variable scope
  - `POST /run/patch` — update variables or force-transition to a named state
  - `POST /run/stop` — terminate session and shut down the server
  - `GET  /run/health` — liveness probe
- `--adapter batch` — loads `--events <file.json>`, runs to completion, writes trace via
  `--out`

**Options**:
- `--restore <snapshot.json>` — resume from a `StateMachineSnapshot` (V2.0.35) instead of
  starting fresh
- `--migration reject|fingerprint|vertices` — MigrationPolicy when restoring (default:
  `fingerprint`)
- `--snapshot-out <path>` — persist snapshot on session end

**New exit codes**: `RUN_PORT_BUSY = 20`, `RUN_MIGRATION_REJECTED = 21`

**Supports**: UML state machines, SysML 2 STM, SysML 2 ACT

### Web UI — `kuml-web` (V2.0.34)
New executable module `kuml-web` provides a Ktor/Netty HTTP server with a browser-based
editing and preview environment for kUML scripts.

**REST API**:
- `POST /api/render` — evaluates a `*.kuml.kts` script source (UML, C4, or SysML 2) and
  returns SVG or PNG; supports `theme` and `layout` overrides
- `GET /api/themes` — lists registered theme names
- `GET /api/examples` / `GET /api/examples/{name}` — three bundled example scripts
  (UML class diagram, C4 container diagram, SysML 2 BDD)
- `GET /api/health`

**Browser SPA**:
- CodeMirror 6 editor (ESM from esm.sh CDN — no build step required)
- Live SVG preview with 300 ms debounce
- Theme and layout (auto / grid / elk) dropdowns
- One-click SVG and PNG download
- Examples picker to load any bundled script into the editor

**CLI**: `kuml serve [--port N] [--host H]` — new subcommand that starts the web server

### Dependency and toolchain updates
- Kotlin upgraded from 2.3.21 to 2.4.0; K2 strictness fixes in example scripts
- All library dependencies updated to latest stable versions

## [0.6.0] — 2026-06-09

### M2M Transformation (V2.0.22–V2.0.25)
Four new transformers join `uml-to-jpa` (V2.0.21):
- `uml-to-rest` — OpenAPI 3.0 YAML from UML class diagrams
- `uml-to-k8s` — Kubernetes Deployment + Service manifests per component
- `uml-to-docker` — Dockerfile per component
- `c4-to-uml` — C4 model → UML class diagram script
`kuml transform --list-transformers` now lists all five.

### Layout (V2.0.26)
Grid layout is now the default engine for Class, Component, and UseCase diagrams.
State diagrams continue to use ELK for compact vertical layouts with curved back-edges.
`kuml render --layout=grid|elk|auto` overrides the per-diagram default.
New `LayoutHintWriter` API for drag-and-drop editor round-trips.

### Behaviour Runtime via MCP (V2.0.27)
Five new MCP tools expose the headless runtime to external agents:
`kuml.run.start`, `kuml.run.event`, `kuml.run.snapshot`, `kuml.run.patch`, `kuml.run.stop`.
Both STM (state machines) and ACT (activity diagrams) are supported.

### JetBrains IDE Plugin — full authoring experience (V2.0.28a/b, V2.0.30)
- Annotator: inline error squiggles in `.kuml.kts` files
- Four IntentionAction quick fixes (missing parameter, unknown parameter, rename, suppress)
- Live SVG preview pane in split editor (Batik JSVGCanvas, 300 ms debounce, zoom/pan)
- Structure view showing diagram element tree

### CLI improvements (V2.0.31)
- `kuml validate` now includes structural checks: duplicate IDs, circular inheritance, dangling references. Flag `--no-check-structure` to opt out.
- `kuml render --latex-standalone` produces a compilable `.tex` file (was library-only before).

### Distribution Phase 1 (V2.0.32)
Native installers via `jpackage`:
- `packageDeb` / `packageRpm` (Linux, unsigned)
- `packageDmg` (macOS, unsigned — signing in Phase 2)
- `packageMsi` (Windows, unsigned — signing in Phase 2)
- `dockerBuildCli` — `ghcr.io/kuml-dev/kuml-cli:<version>` Docker image
New CI workflow `release-installers.yml` builds all four on push to version tags.

### SDKMAN! — Windows + Linux ARM64
The `package-runtime` matrix and SDKMAN! release matrix now include:
- `windows-x86_64` → `WINDOWS_64`
- `linux-aarch64` → `LINUX_ARM64` (via QEMU on ubuntu-latest)

### Showcases (V2.0.29, V2.0.19)
- Keysight Car2x V2X intersection scenario: 5-state SysML 2 STM with V2X message exchanges, three event files, runnable via `kuml simulate`
- Pepela Smart Home thermostat: STM + ACT, Golden-Trace tests

### UML Sequence and State Machine renderer
Native UML `sequenceDiagram` and `stateDiagram` scripts now render correctly end-to-end:

- **SEQ**: `UmlInteraction` bridge computes lifeline heights from message count (reusing SysML 2 SEQ constants). Renderer uses the same renderer-direct path as SysML 2 SEQ — messages, combined fragments, and execution specs are drawn without edge routing through ELK.
- **STATE**: `UmlStateMachine` bridge creates a LayoutGroup frame + LayoutNodes for all vertices (states, pseudostates, final states) + LayoutEdges for transitions. Renderer dispatches per vertex kind: filled circle (initial), donut (final), rounded box (state), with `trigger [guard] / effect` transition labels.
- `NodeRendererDispatcher` extended with `UmlLifeline`, `UmlPseudostate`, `UmlFinalState` dispatch cases.
- New `.kuml-frame` CSS class for SVG state machine frame borders.

### Handbook
All reference documentation updated for V2.x: SysML 2 diagram types, runtime-MCP tools, `kuml validate` page, CLI command table, IntelliJ plugin sections.

## [0.5.1] — 2026-06-07

### SysML 2 polish (post-v0.5.0)

#### Edge labels & arrowheads (V2.0.13)
All five stereotype-bearing diagram types now render proper labels on edges:
- UC: «include» (dashed + open angle) / «extend» (dashed + open angle)
- REQ: «satisfy» / «verify» / «deriveReqt» / «containment» (all dashed + open angle)
- STM: `trigger [guard] / effect` above transition arrows
- ACT: `[guard]` on ControlFlow / `[ObjectType]` on ObjectFlow
- PAR: binding connectors with correct solid line style

Implemented via a shared `Sysml2EdgeAdapter` interface in `kuml-metamodel-sysml2` so both SVG and LaTeX renderers share the same metadata mapping.

#### PNG export for all SysML 2 diagram types (V2.0.14)
`kuml render --format png` no longer throws for SysML 2 scripts. All 8 diagram types produce valid PNG output via the existing Batik transcoder path.

#### SEQ: Combined Fragments + Execution Specifications + Create/Destroy (V2.0.15)
- Combined Fragments (`alt`, `opt`, `loop`, `par`, `break`, `critical`, `strict`, `seq`) rendered as dashed frames with operator-tag pentagon and operand guard labels
- Execution Specifications rendered as thin vertical activation bars on lifelines
- `Create` message kind: arrow to lifeline head box with «create» stereotype
- `Destroy` message kind: arrow to lifeline with «destroy» stereotype + X marker

#### ACT: Activity Partitions (Swimlanes) + Pins (V2.0.16)
- Activity Partitions rendered as vertical lanes with dashed borders and header bars
- Actions can be assigned to partitions via `partition = myPartition` parameter
- Action Pins (typed input/output ports) rendered as small squares on action box edges

#### STM: Behaviour-Runtime hookup (V2.0.17)
`kuml simulate` now accepts SysML 2 scripts in addition to UML scripts. A new `Sysml2StateMachineAdapter` translates `StateDefinition` + `TransitionUsage` into the existing `StateMachineRuntime` — guards, triggers, entry/exit actions and trace output all work as expected.

## [0.5.0] — 2026-06-06

### SysML 2 — complete diagram-type series (8/8)

This release closes the SysML 2 diagram-type series. All eight SysML 2 diagram kinds
are now supported end-to-end (metamodel → DSL → layout bridge → SVG + LaTeX renderer
→ CLI). Twelve atomic waves (V2.0.1 → V2.0.12) delivered over the V2 line.

#### Diagram types added

- **BDD** (Block Definition Diagram) — V2.0.3 + V2.0.4
- **IBD** (Internal Block Diagram) — V2.0.6
- **UC** (Use Case Diagram) — V2.0.7
- **REQ** (Requirement Diagram) — V2.0.8
- **STM** (State Transition Diagram) — V2.0.9
- **ACT** (Activity Diagram) — V2.0.10
- **SEQ** (Sequence Diagram) — V2.0.11
- **PAR** (Parametric Diagram) — V2.0.12

#### Other V2 additions

- `kuml update check` / `kuml update notes` — version + release-notes subcommands (V2.0.1)
- LaTeX / TikZ export pipeline via `kuml-io-latex` (V2.0.2)
- SDKMAN! release pipeline (V2.0.5; vendor-onboarding async)

#### Architecture notes

- `Sysml2Model.usages` is now the typed view of all usages parallel to the KerML
  feature view on definitions (V2.0.6 architecture bonus)
- SEQ renders messages directly from the model instead of via LayoutGraph edges —
  ELK is unsuited to axis-constrained sequence layouts (V2.0.11)
- All eight `Sysml2Diagram` sealed sub-types are exhaustively dispatched across
  `RenderPipeline`, `GradlePipeline`, and `DiagramExtractor` — Kotlin compiler
  guarantees no consumer can miss a diagram kind

#### Test coverage

~263 new tests across the twelve V2 waves. Full `./gradlew check` green on every commit.

#### V2.x-deferred polish

Edge labels (UC/REQ/STM/ACT/PAR stereotypes), PNG export for SysML 2, typed
constraint-expression AST, SEQ Combined Fragments + Execution Specs, ACT Activity
Partitions / Swimlanes, Behaviour-Runtime hookup — all explicitly deferred to V2.x
waves.

> Once a `v*.*.*` tag is pushed, the release workflow re-generates this file
> automatically from the Conventional-Commit history via `cliff.toml`.
