package com.github.raduw.mocksmarty

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import org.springframework.context.ApplicationListener

@SpringBootApplication
@ConfigurationPropertiesScan
class MockSmartyApplication

/** The services of smarty this application can be; each is a profile (application-<profile>.yaml). */
val SERVICE_PROFILES = listOf("claims", "document-provider", "integration")

fun main(args: Array<String>) {
    runApplication<MockSmartyApplication>(*args) {
        // Without a service profile there is no service name, port or database schema: say so right away.
        addListeners(
            ApplicationListener<ApplicationEnvironmentPreparedEvent> { event ->
                check(event.environment.containsProperty("mock-smarty.database-schema")) {
                    "Start mock-smarty with one of the service profiles $SERVICE_PROFILES, " +
                        "e.g. SPRING_PROFILES_ACTIVE=claims or --spring.profiles.active=claims"
                }
            },
        )
    }
}
