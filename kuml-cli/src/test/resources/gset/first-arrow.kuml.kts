classDiagram(name = "Trees") {
    val tree = classOf(name = "Tree")
    val oak = classOf(name = "Oak")
    val pine = classOf(name = "Pine")
    val fir = classOf(name = "Fir")
    generalizationSet(name = "kind", isCovering = true, isDisjoint = true, style = GeneralizationSetStyle.FIRST_ARROW) {
        generalization(specific = oak, general = tree)
        generalization(specific = pine, general = tree, label = "conifer")
        generalization(specific = fir, general = tree)
    }
}
