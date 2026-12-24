// datastore-orders.kuml.kts — UML 2.5.1 activity diagram with a data store node (wave D1).
// An order is stored in a data store (persistent, as opposed to a plain object node) and read again later.

activityDiagram(name = "Order storage") {
    val start = initialNode()
    val receive = action(name = "Receive order")
    val orders = dataStore(name = "Orders")
    val ship = action(name = "Ship order")
    val end = finalNode()

    edge(from = start, to = receive)
    edge(from = receive, to = orders, objectFlow = true)
    edge(from = orders, to = ship, objectFlow = true)
    edge(from = ship, to = end)
}
