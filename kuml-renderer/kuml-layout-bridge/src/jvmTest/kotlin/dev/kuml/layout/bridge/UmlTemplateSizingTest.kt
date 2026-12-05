package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlTemplateBinding
import dev.kuml.uml.UmlTemplateParameter
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.floats.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe

/** UML-0003: sizing and endpoints of template classes. */
class UmlTemplateSizingTest :
    FunSpec(body = {
        val name = "AVeryLongTemplateContainerClassName"
        val params =
            listOf(
                UmlTemplateParameter(name = "Element", constrainingType = "Comparable"),
                UmlTemplateParameter(name = "K"),
                UmlTemplateParameter(name = "V", default = "String"),
            )

        fun size(cls: UmlClass) =
            UmlContentSizeProvider(
                diagram = KumlDiagram(name = "d", elements = listOf(cls)),
            ).sizeOf(elementId = "C", elementKind = "UmlClass")

        test("a template class grows and keeps the title clear of the box; others are unchanged") {
            val plain = size(UmlClass(id = "C", name = name))
            val template = size(UmlClass(id = "C", name = name, templateParameters = params))
            size(UmlClass(id = "C", name = name, templateParameters = emptyList())) shouldBe plain
            template.height shouldBeGreaterThan plain.height
            val box = UmlTemplateGeometry.boxSize(params)
            val titleW = (name.length * UmlContentSizeProvider.TITLE_CHAR_PX).toInt()
            val titleRight = (template.width + titleW) / 2f
            val boxLeft = template.width + UmlTemplateGeometry.TEMPLATE_OUT - box.width
            boxLeft shouldBeGreaterThanOrEqual titleRight + UmlTemplateGeometry.TEMPLATE_TITLE_GAP
        }

        test("a binding runs from the bound element to the template") {
            EndpointResolver.resolve(UmlTemplateBinding(id = "b", boundId = "A", templateId = "B")) shouldBe ("A" to "B")
        }
    })
