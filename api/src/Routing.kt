package com.example

import io.ktor.server.application.*
import io.ktor.server.http.content.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.routing.*
import java.io.File

fun Application.configureRouting() {
    routing {
        staticResources("static", "static")

        // The web portal's release build, bundled into the Docker image. Unset in local development.
        environment.config.propertyOrNull("web.directory")?.getString()?.takeIf { it.isNotEmpty() }?.let {
            staticFiles("/", File(it))
        }

        if (developmentMode) {
            swaggerUI(path = "swagger", swaggerFile = "openapi/documentation.yaml")
        }
    }
}
