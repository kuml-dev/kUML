// link-actions-order.kuml.kts — UML 2.5.1 activity diagram with the four link actions (wave D6).
// The association is written by name and stored as a name, not as a reference; each end is named like its role (or, without
// a role, like its classifier). `Places` is meant to be an association between Order (role `order`) and Customer (role
// `customer`). The DSL creates the pins: one input pin per end (named like the end), `<end>.insertAt` / `<end>.destroyAt`
// on request, `result` on a read link, `object` on a clear association. Model the classes and the association in a class
// diagram of the same model so that validation can resolve them; in this stand-alone script it reports the warning
// KUML-UML-W040 and checks only the structure. The keywords are a kUML presentation extension, not UML notation.

activityDiagram(name = "Order ownership") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var place: dev.kuml.uml.UmlActivityNode
    lateinit var lookUp: dev.kuml.uml.UmlActivityNode
    lateinit var cancel: dev.kuml.uml.UmlActivityNode
    lateinit var forget: dev.kuml.uml.UmlActivityNode
    lateinit var end: dev.kuml.uml.UmlActivityNode

    activity(name = "Place order") {
        start = initial()
        place =
            createLink(association = "Places", name = "Place order") {
                end(endName = "order", type = "Order")
                end(endName = "customer", type = "Customer", replaceAll = true)
            }
        lookUp =
            readLink(association = "Places", open = "customer", openType = "Customer", name = "Who ordered?") {
                end(endName = "order", type = "Order")
            }
        cancel =
            destroyLink(association = "Places", name = "Cancel order") {
                end(endName = "order", type = "Order")
                end(endName = "customer", type = "Customer", destroyDuplicates = true)
            }
        forget = clearAssociation(association = "Places", objectType = "Customer", name = "Forget customer")
        end = activityFinal()
    }

    edge(from = start, to = place)
    edge(from = place, to = lookUp)
    edge(from = lookUp, to = cancel)
    edge(from = cancel, to = forget)
    edge(from = forget, to = end)
}
