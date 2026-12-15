package dev.kuml.layout.bridge

/**
 * What [ActOrthogonalRouter] needs to know about a node: how an edge leaves and enters it. Neutral between the SysML 2
 * and the UML activity diagram; every other node kind is a plain [BOX].
 */
internal enum class ActRouteNodeKind {
    BOX,
    DECISION,
    MERGE,
    FINAL,
    FLOW_FINAL,
}
