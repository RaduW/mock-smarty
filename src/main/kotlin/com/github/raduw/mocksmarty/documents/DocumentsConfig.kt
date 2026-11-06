package com.github.raduw.mocksmarty.documents

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories
import org.springframework.web.client.RestClient

/** smarty-document-provider (profile `document-provider`): its entity, repository, and its client for smarty-claims. */
@Configuration
@ConditionalOnBooleanProperty(DOCUMENTS_ENABLED)
@EntityScan(basePackageClasses = [Document::class])
@EnableJpaRepositories(basePackageClasses = [DocumentRepository::class])
class DocumentsConfig {

    /** HTTP client for smarty-claims (`mock-smarty.documents.claims-url`). */
    @Bean
    fun claimsRestClient(builder: RestClient.Builder, @Value("\${mock-smarty.documents.claims-url}") claimsUrl: String): RestClient =
        builder.baseUrl(claimsUrl).build()
}

/** Set by application-document-provider.yaml; the components of this package only exist in smarty-document-provider. */
const val DOCUMENTS_ENABLED = "mock-smarty.documents.enabled"
