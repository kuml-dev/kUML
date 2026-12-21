// variable-actions-cart.kuml.kts — UML 2.5.1 activity diagram with activity variables and the four variable actions (wave D4).
// `items` is ordered and not unique, `total` is a single Integer. The DSL creates the pins of every action:
// add with insertAt, remove by position (removeAt), add with replaceAll, read and clear. The variables are listed in
// the frame header (a kUML presentation extension, not UML notation).

activityDiagram(name = "Shopping cart") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var addItem: dev.kuml.uml.UmlActivityNode
    lateinit var dropItem: dev.kuml.uml.UmlActivityNode
    lateinit var setTotal: dev.kuml.uml.UmlActivityNode
    lateinit var readTotal: dev.kuml.uml.UmlActivityNode
    lateinit var readItems: dev.kuml.uml.UmlActivityNode
    lateinit var emptyCart: dev.kuml.uml.UmlActivityNode
    lateinit var end: dev.kuml.uml.UmlActivityNode

    activity(name = "Checkout") {
        val items = variable(name = "items", type = "Item", multiplicity = "0..*", ordered = true, unique = false)
        val total = variable(name = "total", type = "Integer")
        start = initial()
        addItem = addVariableValue(variable = items, insertAt = true, name = "Add item")
        dropItem = removeVariableValue(variable = items, name = "Drop item")
        setTotal = addVariableValue(variable = total, replaceAll = true)
        readTotal = readVariable(variable = total)
        readItems = readVariable(variable = items, name = "Show cart")
        emptyCart = clearVariable(variable = items)
        end = activityFinal()
    }

    edge(from = start, to = addItem)
    edge(from = addItem, to = dropItem)
    edge(from = dropItem, to = setTotal)
    edge(from = setTotal, to = readTotal)
    edge(from = readTotal, to = readItems)
    edge(from = readItems, to = emptyCart)
    edge(from = emptyCart, to = end)
}
