package com.github.raduw.mocksmarty.common

import org.apache.kafka.clients.producer.ProducerRecord
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.config.TopicBuilder
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import tools.jackson.databind.ObjectMapper
import java.util.UUID

// Kafka messages between the smarty services. Each is sent as JSON, keyed by the claim number, with an
// `eventType` header naming the message class.

object Topics {
    /** smarty-document-provider → smarty-claims: [DocumentAdded]. */
    const val DOCUMENT_ADDED = "document-added"

    /** smarty-claims → smarty-integration: [DocumentModified]. */
    const val DOCUMENT_MODIFIED = "document-modified"
}

/** A document was stored for a claim (smarty-document-provider). */
data class DocumentAdded(
    val documentId: UUID,
    val claimNumber: String,
    val documentType: String,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val uploadedBy: String,
)

enum class DocumentChange { ADDED }

/** The documents of a claim changed (smarty-claims, after a [DocumentAdded]). */
data class DocumentModified(
    val claimNumber: String,
    val claimStatus: String,
    val documentId: UUID,
    val documentType: String,
    val fileName: String,
    val change: DocumentChange,
)

/** The topics, created on startup if missing (by whichever service starts first). */
@Configuration
class TopicsConfig {
    @Bean
    fun documentAddedTopic() = TopicBuilder.name(Topics.DOCUMENT_ADDED).partitions(3).replicas(1).build()

    @Bean
    fun documentModifiedTopic() = TopicBuilder.name(Topics.DOCUMENT_MODIFIED).partitions(3).replicas(1).build()
}

/** Sends the messages above. */
@Component
class MessageSender(private val kafka: KafkaTemplate<String, String>, private val mapper: ObjectMapper) {
    private val log = LoggerFactory.getLogger(javaClass)

    /**
     * Sends once the current transaction has committed (right away without one), so that no message
     * announces a change that was rolled back.
     */
    fun sendAfterCommit(topic: String, key: String, message: Any) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = send(topic, key, message)
            })
        } else {
            send(topic, key, message)
        }
    }

    fun send(topic: String, key: String, message: Any) {
        val eventType = message::class.simpleName ?: "Message"
        val record = ProducerRecord(topic, key, mapper.writeValueAsString(message))
        record.headers().add("eventType", eventType.toByteArray())
        kafka.send(record).whenComplete { _, error ->
            if (error != null) log.error("Sending {} for {} to {} failed", eventType, key, topic, error)
            else log.info("Sent {} for {} to {}", eventType, key, topic)
        }
    }

    /** A received message's JSON value as [type]. */
    fun <T : Any> read(value: String, type: Class<T>): T = mapper.readValue(value, type)
}
