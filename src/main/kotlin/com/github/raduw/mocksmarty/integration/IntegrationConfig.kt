package com.github.raduw.mocksmarty.integration

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.web.client.RestClient

/**
 * smarty-integration (profile `integration`): its entities and repositories (schema `integration`) and its
 * clients for smarty-claims and smarty-document-provider.
 */
@Configuration
@ConditionalOnBooleanProperty(INTEGRATION_ENABLED)
@EntityScan(basePackageClasses = [NexaMessage::class])
@EnableJpaRepositories(basePackageClasses = [NexaRepository::class])
class IntegrationConfig {

    @Bean
    fun integrationClaimsClient(builder: RestClient.Builder, @Value("\${mock-smarty.integration.claims-url}") url: String): RestClient =
        builder.baseUrl(url).build()

    @Bean
    fun integrationDocumentsClient(builder: RestClient.Builder, @Value("\${mock-smarty.integration.documents-url}") url: String): RestClient =
        builder.baseUrl(url).build()
}

/** Set by application-integration.yaml; the components of this package only exist in smarty-integration. */
const val INTEGRATION_ENABLED = "mock-smarty.integration.enabled"
