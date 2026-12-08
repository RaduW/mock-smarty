package com.github.raduw.mocksmarty

import org.springframework.boot.context.properties.ConfigurationProperties
import java.net.URI

/** `mock-smarty.*` in application.yaml; environment variables override them in Docker (compose.yaml). */
@ConfigurationProperties("mock-smarty")
data class MockSmartyProperties(
    /** Name of this instance: the service name its profile sets (e.g. `smarty-claims`). */
    val instanceName: String,
    val s3: S3Properties,
    val temporal: TemporalProperties,
)

/** The S3-compatible object storage (RustFS in compose.yaml; MinIO or AWS S3 work the same). */
data class S3Properties(
    val endpoint: URI,
    val region: String,
    val accessKey: String,
    val secretKey: String,
    /** Created on startup if missing. */
    val bucket: String,
)

/** The Temporal server smarty-claims runs its claim workflows on (`temporal` in compose.yaml). */
data class TemporalProperties(
    /** host:port of its gRPC frontend. */
    val target: String,
    val namespace: String,
    /** Where smarty-claims' worker takes its workflows and activities from. */
    val taskQueue: String,
)
