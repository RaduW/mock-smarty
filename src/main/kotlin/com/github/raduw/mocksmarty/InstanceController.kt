package com.github.raduw.mocksmarty

import org.springframework.core.env.Environment
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** [port] is the port the server listens on; absent without a running server (tests with MockMvc). */
data class InstanceInfo(val name: String, val port: Int?)

/** `GET /api/instance`: which instance answered, to tell several running instances apart. */
@RestController
class InstanceController(
    private val properties: MockSmartyProperties,
    private val environment: Environment,
) {
    @GetMapping("/api/instance")
    fun instance() = InstanceInfo(properties.instanceName, environment.getProperty("local.server.port", Int::class.java))
}
