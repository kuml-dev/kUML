classDiagram(name = "Faulty") {
    val device = classOf(name = "Device")
    val phone = classOf(name = "Phone")
    generalizationSet(name = "broken") {
        generalization(specific = phone, general = device)
        include(generalizationId = "doesNotExist")
    }
    generalizationSet(name = "nothing")
}
