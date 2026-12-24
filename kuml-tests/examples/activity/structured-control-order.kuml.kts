// structured-control-order.kuml.kts — UML 2.5.1 activity diagram with the three structured control nodes (wave D7).
// A conditional node holds clauses; each clause has a test section, a body section and a decider (an output pin of a test
// node). A loop node has setup, test and body sections, a decider and loop variables (the input pin is the start value; the
// current value is the output pin `<name>.var`, which is not drawn). A sequence node runs its direct children in the order they
// are created; the badges 1..n show it. The keywords, the section labels (`[1] test`, `body`, ...) and the badges are a kUML
// presentation extension, not UML notation. The nodes created in a `test { }`, `body { }` or `setup { }` block become the nodes of
// that section; the DSL writes both the parent link and the section list, and validation (E084 to E093) keeps them consistent.

activityDiagram(name = "Order fulfilment") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var steps: dev.kuml.uml.UmlActivityNode
    lateinit var end: dev.kuml.uml.UmlActivityNode

    activity(name = "Fulfil order") {
        start = initial()
        steps =
            sequence(name = "Fulfilment steps") {
                conditional(name = "Choose carrier", assured = true) {
                    result(name = "label", type = "Label")
                    val express =
                        clause {
                            var express: dev.kuml.uml.UmlActivityNode? = null
                            var book: dev.kuml.uml.UmlActivityNode? = null
                            test { express = action("Express order?") { outputPin("ok", "Boolean") } }
                            body { book = action("Book express") { outputPin("label", "Label") } }
                            decider(express!!.pins.single())
                            bodyOutputs(book!!.pins.single())
                        }
                    clause {
                        var standard: dev.kuml.uml.UmlActivityNode? = null
                        var post: dev.kuml.uml.UmlActivityNode? = null
                        test { standard = action("Domestic order?") { outputPin("ok", "Boolean") } }
                        body { post = action("Book standard") { outputPin("label", "Label") } }
                        decider(standard!!.pins.single())
                        bodyOutputs(post!!.pins.single())
                        after(express)
                    }
                }
                loop(name = "Pack items", testedFirst = true) {
                    loopVariable(name = "left", type = "Integer")
                    result(name = "packed", type = "Integer")
                    var more: dev.kuml.uml.UmlActivityNode? = null
                    var pack: dev.kuml.uml.UmlActivityNode? = null
                    setup { action("Fetch box") }
                    test { more = action("Items left?") { outputPin("ok", "Boolean") } }
                    body { pack = action("Pack next item") { outputPin("left", "Integer") } }
                    decider(more!!.pins.single())
                    bodyOutputs(pack!!.pins.single())
                }
                action("Hand over to carrier")
            }
        end = activityFinal()
    }

    edge(from = start, to = steps)
    edge(from = steps, to = end)
}
