package com.github.raduw.mocksmarty.claims

import com.github.raduw.mocksmarty.common.DocumentAdded
import com.github.raduw.mocksmarty.common.DocumentChange
import com.github.raduw.mocksmarty.common.DocumentModified
import com.github.raduw.mocksmarty.common.MessageSender
import com.github.raduw.mocksmarty.common.Topics
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

/**
 * Documents added to claims (by smarty-document-provider, topic `document-added`): passed on to
 * smarty-integration as `document-modified`, with the claim's current status. A document of a claim
 * smarty-claims doesn't know is logged and dropped.
 */
@Component
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
class DocumentsListener(private val claims: ClaimRepository, private val messages: MessageSender) {
    private val log = LoggerFactory.getLogger(javaClass)

    @KafkaListener(topics = [Topics.DOCUMENT_ADDED])
    fun documentAdded(record: ConsumerRecord<String, String>) {
        val added = messages.read(record.value(), DocumentAdded::class.java)
        val claim = claims.findByClaimNumber(added.claimNumber)
        if (claim == null) {
            log.warn("Document {} added to unknown claim {}: ignored", added.fileName, added.claimNumber)
            return
        }
        log.info("Claim {}: document {} ({}) added", claim.claimNumber, added.fileName, added.documentType)
        messages.send(
            Topics.DOCUMENT_MODIFIED, claim.claimNumber,
            DocumentModified(claim.claimNumber, claim.status.name, added.documentId, added.documentType, added.fileName, DocumentChange.ADDED),
        )
    }
}
