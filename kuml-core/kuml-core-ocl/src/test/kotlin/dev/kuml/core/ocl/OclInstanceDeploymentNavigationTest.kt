package dev.kuml.core.ocl

import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/** UML-0055: `deploymentKind`, `deployedInstances`, `name` and `classifierName` of an instance in OCL. */
class OclInstanceDeploymentNavigationTest :
    FunSpec({
        fun eval(
            self: Any,
            expr: String,
        ): Any? = OclEvaluator(self = self, model = listOf(self)).eval(expr = OclParser(tokens = OclLexer.tokenize(expr)).parse())

        val app = UmlInstanceSpecification(id = "a", name = "app", deploymentKind = UmlDeploymentInstanceKind.ARTIFACT)
        val server =
            UmlInstanceSpecification(
                id = "s",
                name = "server",
                classifierIds = listOf("Server"),
                classifierNames = listOf("Server"),
                deploymentKind = UmlDeploymentInstanceKind.EXECUTION_ENVIRONMENT,
                deployedInstances = listOf(app),
            )

        test("kind, nesting, name and type navigate") {
            eval(server, "self.deploymentKind") shouldBe "executionEnvironment"
            eval(app, "self.deploymentKind") shouldBe "artifact"
            eval(server, "self.deployedInstances->size()") shouldBe 1
            eval(server, "self.deployedInstances->forAll(i | i.deploymentKind = 'artifact')") shouldBe true
            eval(server, "self.name") shouldBe "server"
            eval(server, "self.classifierName") shouldBe listOf("Server")
        }

        test("an ordinary instance has no kind") {
            eval(UmlInstanceSpecification(id = "p", name = "p"), "self.deploymentKind") shouldBe null
        }
    })
