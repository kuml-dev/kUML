classDiagram(name = "Trees") {
    val tree = classOf(name = "Tree")
    val oak = classOf(name = "Oak")
    val pine = classOf(name = "Pine")
    generalizationSet(
        name = "kind",
        style = GeneralizationSetStyle.PER_ARROW,
        constraints = "incomplete",
        powertypeText = "TreeSpecies",
    ) {
        generalization(specific = oak, general = tree)
        generalization(specific = pine, general = tree, label = "conifer")
    }
}
