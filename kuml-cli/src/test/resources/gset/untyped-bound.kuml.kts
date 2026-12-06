classDiagram(name = "Untyped") {
    val counter = classOf(name = "Counter") {
        attribute(name = "n")
        attribute(name = "m", defaultValue = "5")
        attribute(name = "k", multiplicity = "0..1")
    }
    val car = classOf(name = "Car") { templateParameter(name = "E") }
    val diesel = classOf(name = "DieselCar")
    templateBinding(bound = diesel, template = car, "E" to "Diesel", style = TemplateBindingStyle.BOUND_NAME)
}
