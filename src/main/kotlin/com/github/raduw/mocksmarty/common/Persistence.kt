package com.github.raduw.mocksmarty.common

import org.springframework.boot.persistence.autoconfigure.EntityScan
import org.springframework.context.annotation.Configuration
import org.springframework.data.domain.Page

/**
 * Each smarty service manages only its own entities: ClaimsConfig and DocumentsConfig add their package to
 * the entity scan when their service is enabled. This always-present (empty) package keeps Spring Boot from
 * scanning the whole application when no service with entities is enabled (smarty-integration).
 */
@Configuration
@EntityScan(basePackageClasses = [PersistenceConfig::class])
class PersistenceConfig

/** One page of a list. */
data class PageDto<T>(val items: List<T>, val page: Int, val size: Int, val total: Long)

fun <E : Any, T> Page<E>.toDto(map: (E) -> T) = PageDto(content.map(map), number, size, totalElements)
