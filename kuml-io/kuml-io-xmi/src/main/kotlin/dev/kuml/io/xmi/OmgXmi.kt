package dev.kuml.io.xmi

/** Constants of the OMG XMI output. */
internal object OmgXmi {
    const val XMI_NS = "http://www.omg.org/spec/XMI/20131001"
    const val UML_NS = "http://www.omg.org/spec/UML/20161101"

    /** The UML metamodel document that profiles refer to for metaclasses (`UML.xmi#Class`). Not checked against a real file. */
    const val UML_METAMODEL = "http://www.omg.org/spec/UML/20161101/UML.xmi"
    const val PRIMITIVE_TYPES = "http://www.omg.org/spec/UML/20161101/PrimitiveTypes.xmi#"

    /** The primitive types of the UML standard library; they are referenced by `href`. */
    val STANDARD_PRIMITIVES = setOf("Boolean", "Integer", "Real", "String", "UnlimitedNatural")

    /**
     * Type names that become a local `uml:PrimitiveType`. A copy of `BUILT_IN_PRIMITIVES` in
     * `kuml-io-emf` (`UmlToEmfConverter`) without the five standard types, so both exports know the same names.
     */
    val LOCAL_PRIMITIVES: Set<String> =
        setOf(
            "Int",
            "Long",
            "Double",
            "Float",
            "Byte",
            "Short",
            "Char",
            "Any",
            "Unit",
            "Void",
            "Number",
            "Nothing",
            "Object",
            "Date",
            "LocalDate",
            "LocalDateTime",
            "Instant",
            "UUID",
            "BigDecimal",
            "BigInteger",
            "string",
            "int",
            "integer",
            "long",
            "double",
            "float",
            "boolean",
            "bool",
            "void",
            "char",
            "byte",
            "short",
        )

    /** Attribute types whose slot values become a `uml:LiteralInteger`. A copy of the set in `kuml-io-emf`. */
    val INTEGER_TYPES = setOf("Integer", "Int", "Long", "Short", "Byte", "int", "integer", "long", "short", "byte", "UnlimitedNatural")

    /** Attribute types whose slot values become a `uml:LiteralBoolean`. A copy of the set in `kuml-io-emf`. */
    val BOOLEAN_TYPES = setOf("Boolean", "boolean", "bool")

    const val MAX_PACKAGE_DEPTH = 256

    /** What the OMG export covers; the same words stand in the summary warning, the CLI help and the handbook. */
    const val SCOPE_TEXT =
        "static structure, instances, state machines, activities, interactions, components, composite structures and deployments"

    /** What the OMG import covers; the same words stand in the summary warning, the CLI help and the handbook. */
    const val IMPORT_SCOPE_TEXT =
        "packages, classifiers, attributes, operations, associations, generalizations, realizations, " +
            "dependencies, comments, constraints, profiles, stereotype applications and state machines"

    /** Copy of the private constants of [OmgModelBuilder] and [OmgProfileBuilder]; the reader skips what the writer rebuilds. */
    const val RECONSTRUCTED_NOTE = "Reconstructed by kUML from instance data; not declared in the diagram."
    const val RECONSTRUCTED_STEREOTYPE_NOTE = "Reconstructed by kUML from stereotype applications; not declared in the diagram."

    /** Longest NCName written from a stereotype, profile or tag name. */
    const val MAX_NAME_LENGTH = 64
}
