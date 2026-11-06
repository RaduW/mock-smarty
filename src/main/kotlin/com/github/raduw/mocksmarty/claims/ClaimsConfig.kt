package com.github.raduw.mocksmarty.claims

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Configuration
import org.springframework.data.jpa.repository.config.EnableJpaRepositories

/** smarty-claims (profile `claims`): its entities and repositories, in schema `claims`. */
@Configuration
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
@EntityScan(basePackageClasses = [Claim::class])
@EnableJpaRepositories(basePackageClasses = [ClaimRepository::class])
class ClaimsConfig

/** Set by application-claims.yaml; the components of this package only exist in smarty-claims. */
const val CLAIMS_ENABLED = "mock-smarty.claims.enabled"
