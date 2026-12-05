package com.github.raduw.mocksmarty.integration

import com.github.raduw.mocksmarty.common.DocumentModified
import com.github.raduw.mocksmarty.common.MessageSender
import com.github.raduw.mocksmarty.common.Topics
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

/** Changes to claims' documents (from smarty-claims, topic `document-modified`). Only logged, for now. */
@Component("integrationDocumentsListener")
@ConditionalOnBooleanProperty(INTEGRATION_ENABLED)
class DocumentsListener(private val messages: MessageSender) {
    private val log = LoggerFactory.getLogger(javaClass)

    @KafkaListener(topics = [Topics.DOCUMENT_MODIFIED])
    fun documentModified(record: ConsumerRecord<String, String>) {
        val modified = messages.read(record.value(), DocumentModified::class.java)
        log.info(
            "Claim {}: processed document {} ({}, {})",
            modified.claimNumber, modified.fileName, modified.documentType, modified.change,
        )
    }
}
