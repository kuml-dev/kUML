@file:Suppress("unused")

/** Interruptible region fixture (UML-0090 CLI test). */
activityDiagram(name = "Region Activity") {
    lateinit var start: dev.kuml.uml.UmlActivityNode
    lateinit var split: dev.kuml.uml.UmlActivityNode
    lateinit var work: dev.kuml.uml.UmlActivityNode
    lateinit var timeout: dev.kuml.uml.UmlActivityNode
    lateinit var cancel: dev.kuml.uml.UmlActivityNode
    lateinit var guarded: dev.kuml.uml.UmlInterruptibleRegion
    activity(name = "A") {
        start = initial()
        guarded =
            region("Guarded") {
                split = fork()
                timeout = action("Timeout")
                work = action("Work")
            }
        cancel = action("Cancel")
    }
    edge(start, split)
    edge(split, timeout)
    edge(split, work)
    interrupts(guarded, edge(timeout, cancel))
}
