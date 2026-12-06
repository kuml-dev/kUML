package dev.kuml.layout.bridge

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlClass
import dev.kuml.uml.UmlProperty
import dev.kuml.uml.UmlSubstitution
import dev.kuml.uml.UmlTypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/** UML-0016, UML-0017: endpoints and size estimation. */
class UmlSubstitutionBridgeTest :
    FunSpec(body = {
        test("a substitution runs from client to supplier") {
            EndpointResolver.resolve(UmlSubstitution(id = "s", clientId = "A", supplierId = "B")) shouldBe ("A" to "B")
        }

        test("a redefinition widens the class box") {
            fun width(redefined: String?): Float {
                val property =
                    UmlProperty(id = "p", name = "value", type = UmlTypeRef(name = "Long"), redefinedProperty = redefined)
                return UmlContentSizeProvider(
                    diagram = KumlDiagram(name = "d", elements = listOf(UmlClass(id = "C", name = "C", attributes = listOf(property)))),
                ).sizeOf(elementId = "C", elementKind = "UmlClass").width
            }
            width("aVeryLongInheritedPropertyName") shouldBeGreaterThan width(null)
        }
    })
