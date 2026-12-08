package dev.kuml.io.latex.uml

import dev.kuml.core.model.KumlMetaValue
import dev.kuml.core.model.layout.LayoutMetaKeys
import dev.kuml.io.latex.KumlLatexRenderer
import dev.kuml.io.latex.uml.GeneralizationSetLatexFixtures.styled
import dev.kuml.uml.UmlGeneralizationSet
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

/** UML-0068: generalization sets in TikZ. */
class GeneralizationSetLatexTest :
    FunSpec(body = {
        fun render(fixture: GeneralizationSetLatexFixtures.Fixture): String =
            KumlLatexRenderer.toLatex(diagram = fixture.diagram, layoutResult = fixture.layout)

        /** The picture without the `\tikzset` block (the styles are the same for every diagram). */
        fun body(tex: String): String = tex.lines().filterNot { it.trimStart().startsWith("kuml-") }.joinToString("\n")

        fun count(
            text: String,
            what: String,
        ): Int = Regex(Regex.escape(what)).findAll(text).count()

        fun nodesWith(
            tex: String,
            what: String,
        ): List<String> = tex.lines().filter { it.contains("\\node[") && it.contains(what) }

        fun xOf(line: String): Float = Regex("at \\((-?[\\d.]+)pt").find(line)!!.groupValues[1].toFloat()

        val constraint = "{complete, disjoint}"

        test("cross line: dashed line across the three legs, constraint and name") {
            val tex =
                render(
                    GeneralizationSetLatexFixtures.devices(
                        set = { copy(isCovering = true, isDisjoint = true, powertypeId = "Cat") },
                    ),
                )
            tex shouldContain "% generalization-set 1"
            tex shouldContain "\\draw[kuml-genset-crossline]"
            tex shouldContain "kuml-genset-crossline/.style"
            val label = nodesWith(tex = tex, what = "category : DeviceCategory").single()
            label shouldContain "\\{complete, disjoint\\}\\\\category : DeviceCategory"
            label shouldContain "fill=white"
            // Three legs: three stops, plus one overhang point at each end of the line.
            count(tex.lines().single { it.contains("\\draw[kuml-genset-crossline]") }, " -- ") shouldBe 4
            tex shouldNotContain "kuml-generalization-notip,"
        }

        test("per arrow: the name at every arrow, the constraint once") {
            val tex =
                render(
                    GeneralizationSetLatexFixtures.devices(
                        set = { copy(isCovering = true, isDisjoint = true).styled(style = "perArrow") },
                    ),
                )
            nodesWith(tex = tex, what = "category").size shouldBe 3
            count(tex, "complete, disjoint") shouldBe 1
            tex shouldNotContain "\\draw[kuml-genset-crossline]"
        }

        test("first arrow: name and constraint only at the first arrow") {
            val tex =
                render(
                    GeneralizationSetLatexFixtures.devices(
                        set = { copy(isCovering = true, isDisjoint = true).styled(style = "firstArrow") },
                    ),
                )
            nodesWith(tex = tex, what = "category").size shouldBe 1
            count(tex, "complete, disjoint") shouldBe 1
        }

        test("powertype text of the set is in the label") {
            val tex =
                render(
                    GeneralizationSetLatexFixtures.devices(set = { copy(isDisjoint = true, powertypeId = "Cat") }),
                )
            tex shouldContain "category : DeviceCategory"
        }

        test("shared target: one triangle for the group, members without a tip") {
            val tex =
                render(
                    GeneralizationSetLatexFixtures.devices(
                        set = { copy(isCovering = true, isDisjoint = true).styled(shared = true) },
                        sharedTip = true,
                    ),
                )
            count(tex, "\\draw[kuml-generalization] ") shouldBe 1
            count(tex, "\\draw[kuml-generalization-notip") shouldBe 3
            tex shouldNotContain "\\draw[kuml-genset-crossline]"
            tex shouldContain "category"
        }

        test("two sets on one general class: each label stands nearer to the paths of its own set") {
            fun named(
                id: String,
                name: String,
                vararg members: String,
            ) = UmlGeneralizationSet(id = id, name = name, isDisjoint = true, generalizationIds = members.toList())
            val fixture =
                GeneralizationSetLatexFixtures.devices(
                    sets = listOf(named("setA", "alpha", "gPhone", "gTablet"), named("setB", "beta", "gLaptop")),
                )
            val tex = render(fixture)
            val alpha = xOf(nodesWith(tex = tex, what = "alpha").single())
            val beta = xOf(nodesWith(tex = tex, what = "beta").single())
            check(alpha < beta) { "alpha at $alpha should stand left of beta at $beta" }
            tex shouldContain "% generalization-set 1"
            tex shouldContain "% generalization-set 2"
        }

        test("own label of a generalization outside a set") {
            val fixture =
                GeneralizationSetLatexFixtures.devices(
                    sets = emptyList(),
                    memberMetadata = mapOf("Phone" to GeneralizationSetLatexFixtures.ownLabel("is a")),
                )
            val tex = render(fixture)
            nodesWith(tex = tex, what = "{is a}").size shouldBe 1
            tex shouldContain "% generalization labels"
        }

        test("hostile texts are escaped, not interpreted") {
            val hostile = "a_b & 50% {x} #1 \\input{/etc/passwd} \$y\$"
            val fixture =
                GeneralizationSetLatexFixtures.devices(
                    set = {
                        copy(name = hostile, isCovering = true).copy(
                            metadata = mapOf(LayoutMetaKeys.GENERALIZATION_SET_CONSTRAINTS to KumlMetaValue.Text(value = "x_y & #")),
                        )
                    },
                )
            val tex = render(fixture)
            val label = nodesWith(tex = tex, what = "a\\_b").single()
            label shouldContain "a\\_b \\& 50\\% \\{x\\} \\#1 \\textbackslash{}input\\{/etc/passwd\\} \\\$y\\\$"
            label shouldContain "\\{x\\_y \\& \\#\\}"
            label shouldNotContain "\\input{"
            tex shouldNotContain "\\input{/etc"
        }

        test("a diagram without sets draws what it drew before") {
            val tex = render(GeneralizationSetLatexFixtures.devices(sets = emptyList()))
            tex shouldNotContain "% generalization-set"
            tex shouldNotContain "\\draw[kuml-genset-crossline]"
            tex shouldNotContain "kuml-generalization-notip,"
            count(body(tex), "\\draw[kuml-generalization] ") shouldBe 3
            nodesWith(tex = tex, what = "category").size shouldBe 0
        }

        test("every set style is defined once") {
            val tex = render(GeneralizationSetLatexFixtures.devices())
            count(tex, "kuml-genset-crossline/.style") shouldBe 1
            count(tex, "kuml-generalization-notip/.style") shouldBe 1
            count(tex, "kuml-substitution/.style") shouldBe 1
        }
    })
