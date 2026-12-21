// simple-actions-order.kuml.kts — UML 2.5.1 activity diagram with the six simple actions (wave D3).
// Create object, value specification, read self, broadcast signal (with arguments), destroy object (both flags) and
// raise exception. The DSL creates the pins; the keyword line in each node names the kind of action.

activityDiagram(name = "Order handling") {
    val start = initialNode()
    val create = createObject(classifier = "Order")
    val price = valueSpecification(value = "19.90", type = "Money")
    val self = readSelf(name = "Current shop", type = "Shop")
    val announce =
        broadcastSignal(signal = "OrderPlaced") {
            argument(name = "order", type = "Order")
            argument(name = "total", type = "Money")
        }
    val discard = destroyObject(name = "Discard draft", targetType = "Order", destroyLinks = true, destroyOwnedObjects = true)
    val fail = raiseException(exceptionType = "OrderRejected")

    edge(from = start, to = create)
    edge(from = create, to = price)
    edge(from = price, to = self)
    edge(from = self, to = announce)
    edge(from = announce, to = discard)
    edge(from = discard, to = fail)
}
