package dev.kuml.codegen.kotlin

import dev.kuml.core.model.KumlDiagram
import dev.kuml.uml.UmlDeploymentInstanceKind
import dev.kuml.uml.UmlInstanceSpecification
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import java.nio.file.Files

/** UML-0055: node and artifact instances are modelling notation; no code is generated for them. */
class DeploymentInstanceKotlinTest :
    FunSpec(body = {
        test("a node instance with a nested artifact instance generates no file") {
            val dir = Files.createTempDirectory("kuml-deploy-kotlin").toFile()
            try {
                val app = UmlInstanceSpecification(id = "a", name = "a", deploymentKind = UmlDeploymentInstanceKind.ARTIFACT)
                val server =
                    UmlInstanceSpecification(
                        id = "s",
                        name = "s",
                        deploymentKind = UmlDeploymentInstanceKind.NODE,
                        deployedInstances = listOf(app),
                    )
                KotlinCodeGenerator()
                    .generate(diagram = KumlDiagram(name = "D", elements = listOf(server)), outputDir = dir, options = emptyMap())
                    .shouldBeEmpty()
            } finally {
                dir.deleteRecursively()
            }
        }
    })
