package com.github.raduw.mocksmarty

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import kotlin.test.Test

/**
 * Web layer only: needs no PostgreSQL, Kafka or S3 storage. The whole application runs with `docker compose up`
 * (see compose.yaml).
 */
@WebMvcTest(InstanceController::class)
@TestPropertySource(properties = ["spring.application.name=smarty-test"])
class InstanceControllerTest(@Autowired private val mockMvc: MockMvc) {

    /** @WebMvcTest leaves out @ConfigurationPropertiesScan. */
    @TestConfiguration
    @EnableConfigurationProperties(MockSmartyProperties::class)
    class Config

    @Test
    fun `tells which instance answered`() {
        mockMvc.get("/api/instance").andExpect {
            status { isOk() }
            jsonPath("$.name") { value("smarty-test") }
        }
    }
}
