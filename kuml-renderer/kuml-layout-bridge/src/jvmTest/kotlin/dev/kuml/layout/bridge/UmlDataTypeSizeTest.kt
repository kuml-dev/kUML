package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.layout.LayoutDirection
import dev.kuml.uml.UmlDataType
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlTemplateParameter
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** UML-0047: the size of a data type box mirrors the two header lines the SVG renderer draws. */
class UmlDataTypeSizeTest :
    FunSpec({
        fun sizeOf(dataType: UmlDataType) =
            UmlContentSizeProvider(
                diagram = KumlDiagram(name = "D", elements = listOf(dataType)),
                layoutDirection = LayoutDirection.TopToBottom,
            ).sizeOf(
                elementId = dataType.id,
                elementKind = "UmlDataType",
            )

        val attributes = (1..3).map { UmlProperty(id = "D.a$it", name = "a$it", type = UmlTypeRef(name = "Int")) }

        test("a stereotype grows the box by exactly one header line of 14 px") {
            val plain = UmlDataType(id = "D", name = "D", attributes = attributes)
            val stereotyped = plain.copy(stereotypes = listOf("value"))
            (sizeOf(stereotyped).height - sizeOf(plain).height) shouldBe UmlContentSizeProvider.DATATYPE_STEREO_EXTRA_H
            UmlContentSizeProvider.DATATYPE_STEREO_EXTRA_H shouldBe 14f
        }

        test("a long attribute widens the box") {
            val wide =
                UmlDataType(
                    id = "D",
                    name = "D",
                    attributes =
                        listOf(
                            UmlProperty(id = "D.x", name = "averyveryverylongattributename".repeat(2), type = UmlTypeRef(name = "Int")),
                        ),
                )
            sizeOf(wide).width shouldBeGreaterThan sizeOf(UmlDataType(id = "D", name = "D")).width
        }

        test("a template parameter box makes room in the header") {
            val plain = UmlDataType(id = "D", name = "D")
            val template = plain.copy(templateParameters = listOf(UmlTemplateParameter(name = "T", constrainingType = "Comparable")))
            (sizeOf(template).width >= sizeOf(plain).width) shouldBe true
            (sizeOf(template).height >= sizeOf(plain).height) shouldBe true
        }
    })
