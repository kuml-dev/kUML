@file:Suppress("unused")

import dev.kuml.c4.dsl.*
import dev.kuml.c4.model.*

// Containers are created inside the softwareSystem block, so they are declared
// as nullable variables first and assigned there (same pattern as the Structurizr import).
var webApp: C4Container? = null
var apiServer: C4Container? = null
var database: C4Container? = null

c4Model("Internet Banking System") {
    val system = softwareSystem("Internet Banking") {
        webApp = container("Web Application")

        apiServer = container("API Server") {
            component("Login Component") {
                technology = "Spring Security"
                description = "Handles user authentication"
            }

            component("Account Component") {
                technology = "Spring MVC"
                description = "Manages account operations"
            }

            component("Transaction Component") {
                technology = "Spring Data"
                description = "Handles money transfers"
            }

            component("Reporting Component") {
                technology = "Spring Reports"
                description = "Generates financial reports"
            }
        }

        database = container("Database")
    }

    relationship(webApp!!, apiServer!!)
    relationship(apiServer!!, database!!)

    componentDiagram("API Server - Components") {
        this.container = apiServer
        showExternalReferences = true
    }
}
