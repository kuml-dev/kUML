// deployment-spec.kuml.kts — UML 2.5.1 deployment specification (Figure 19.5, left): the properties that
// configure the deployment of an artifact onto an execution environment.

deploymentDiagram(name = "Deployment specification") {
    val server = device(name = "app-server")
    val jvm = executionEnvironment(name = "JVM 21")
    val jar = artifact(name = "order-service.jar")
    val service = component(name = "OrderService")
    val deployment = deploy(artifact = jar, node = jvm)
    manifest(artifact = jar, element = service)
    deploymentSpec(
        name = "order-service.xml",
        deployment = deployment,
        deploymentLocation = "/opt/app",
        executionLocation = "local",
    ) {
        property(name = "execution", type = "execKind", value = "thread")
        property(name = "transaction", type = "Boolean", value = "true")
    }
}
