// structural-feature-actions-cart.kuml.kts — UML 2.5.1 activity diagram with the four structural feature actions (wave D5).
// The feature is written "Class::attribute" and stored as a name, not as a reference. `Order::items` is meant to be an
// ordered, non-unique attribute: add with insertAt, remove by position (removeAt), read and clear. The DSL creates the
// pins (object, value, insertAt, removeAt, result). Model the class `Order` in a class diagram of the same model so that
// validation can resolve the feature; in this stand-alone script it reports the warning KUML-UML-W038 and checks only
// the structure. The keywords are a kUML presentation extension, not UML notation.

activityDiagram(name = "Shopping cart items") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var addItem: dev.kuml.uml.UmlActivityNode
    lateinit var dropItem: dev.kuml.uml.UmlActivityNode
    lateinit var readItems: dev.kuml.uml.UmlActivityNode
    lateinit var emptyCart: dev.kuml.uml.UmlActivityNode
    lateinit var end: dev.kuml.uml.UmlActivityNode

    activity(name = "Checkout") {
        start = initial()
        addItem = addStructuralFeatureValue(feature = "Order::items", insertAt = true, name = "Add item")
        dropItem = removeStructuralFeatureValue(feature = "Order::items", removeAt = true, name = "Drop item")
        readItems = readStructuralFeature(feature = "Order::items")
        emptyCart = clearStructuralFeature(feature = "Order::items", result = true)
        end = activityFinal()
    }

    edge(from = start, to = addItem)
    edge(from = addItem, to = dropItem)
    edge(from = dropItem, to = readItems)
    edge(from = readItems, to = emptyCart)
    edge(from = emptyCart, to = end)
}
