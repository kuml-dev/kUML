// value-pins-order.kuml.kts — UML 2.5.1 activity diagram with a value pin and action input pins (wave D8).
// A value pin carries a constant (`rate = 0.1`); an action input pin carries the result of an action that the pin owns
// (`subtotal = subtotal`, `total = Add(subtotal, shipping)`). The owned actions have no edges and are not drawn on their own;
// the pin shows them as text after its name. UML has no graphical notation for an action input pin, so this form is a kUML
// presentation. Validation (E094 to E104, W046, W048) keeps the pins and their actions consistent.

activityDiagram(name = "Pricing") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var discount: dev.kuml.uml.UmlActivityNode
    lateinit var end: dev.kuml.uml.UmlActivityNode

    activity(name = "Price order") {
        val subtotal = variable(name = "subtotal", type = "Money")
        val shipping = variable(name = "shipping", type = "Money")
        start = initial()
        discount =
            action("Apply discount") {
                valuePin(name = "rate", value = "0.1", type = "Real")
                actionInputPin(name = "base", type = "Money") { readVariable(variable = subtotal) }
                actionInputPin(name = "total", type = "Money") {
                    action("Add") {
                        actionInputPin(name = "a", type = "Money") { readVariable(variable = subtotal) }
                        actionInputPin(name = "b", type = "Money") { readVariable(variable = shipping) }
                        outputPin(name = "sum", type = "Money")
                    }
                }
                outputPin(name = "price", type = "Money")
            }
        end = activityFinal()
    }

    edge(from = start, to = discount)
    edge(from = discount, to = end)
}
