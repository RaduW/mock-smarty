package com.github.raduw.mocksmarty.integration

import jakarta.persistence.EntityManager
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.LocalDate
import java.util.UUID
import kotlin.random.Random

data class NexaMessageDto(
    val messageId: UUID,
    val claimNumber: String,
    val direction: Direction,
    val messageType: NexaMessageType,
    val status: NexaStatus,
    val attempts: Int,
    val lastError: String?,
    val payload: JsonNode,
    val createdAt: Instant?,
    val lastModifiedAt: Instant?,
)

data class DmsEntryDto(
    val dmsDocumentId: String?,
    val documentId: UUID,
    val claimNumber: String,
    val documentClass: String,
    val archiveStatus: ArchiveStatus,
    val archivedAt: Instant?,
    val retentionUntil: LocalDate,
    val createdAt: Instant?,
    val lastModifiedAt: Instant?,
)

/** The parts of a smarty-document-provider document the DMS needs. */
private data class DocumentRef(val id: UUID, val claimNumber: String, val documentType: String, val fileName: String, val sha256: String)

/**
 * What smarty exchanges with external systems: claims reported to Nexa, documents archived in the DMS. The
 * external systems are simulated (Nexa answers 503 now and then); the data comes from smarty-claims and
 * smarty-document-provider over HTTP.
 */
@Service
@ConditionalOnBooleanProperty(INTEGRATION_ENABLED)
@Transactional
class IntegrationService(
    private val nexa: NexaRepository,
    private val dms: DmsRepository,
    @Qualifier("integrationClaimsClient") private val claims: RestClient,
    @Qualifier("integrationDocumentsClient") private val documents: RestClient,
    private val mapper: ObjectMapper,
    private val entityManager: EntityManager,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = Random.Default

    /** Sends the claim (as smarty-claims has it) to Nexa: a CLAIM_REPORTED message, SENT or FAILED. */
    fun reportClaim(claimNumber: String): NexaMessageDto {
        val claim = call("smarty-claims") {
            claims.get().uri("/api/claims/{claimNumber}", claimNumber).retrieve().body<JsonNode>()
        } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Claim $claimNumber not found")
        // the external call to Nexa, simulated
        val failed = random.nextInt(10) == 0
        val message = NexaMessage(
            nexa.nextId(), UUID.randomUUID(), claimNumber, Direction.OUTBOUND, NexaMessageType.CLAIM_REPORTED,
            if (failed) NexaStatus.FAILED else NexaStatus.SENT, 1, if (failed) "Nexa returned 503 Service Unavailable" else null,
            mapper.writeValueAsString(claim),
        )
        entityManager.persist(message)
        entityManager.flush()
        if (failed) log.warn("Reporting claim {} to Nexa failed: {}", claimNumber, message.lastError)
        else log.info("Reported claim {} to Nexa (message {})", claimNumber, message.messageId)
        return message.toDto()
    }

    /** Archives the document (as smarty-document-provider has it) in the DMS, for 10 years. */
    fun archiveDocument(documentId: UUID): DmsEntryDto {
        dms.findFirstByDocumentIdAndArchiveStatus(documentId, ArchiveStatus.ARCHIVED)?.let {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Document $documentId is archived already (${it.dmsDocumentId})")
        }
        val document = call("smarty-document-provider") {
            documents.get().uri("/api/documents/{id}", documentId).retrieve().body<DocumentRef>()
        } ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Document $documentId not found")
        val id = dms.nextId()
        val now = Instant.now()
        val entry = DmsEntry(
            id, "DMS-%07d".format(4700 + id), document.id, document.claimNumber, "CLAIM/${document.documentType}",
            ArchiveStatus.ARCHIVED, now, LocalDate.now().plusYears(10),
        )
        entityManager.persist(entry)
        entityManager.flush()
        log.info("Archived {} of claim {} in the DMS as {}", document.fileName, document.claimNumber, entry.dmsDocumentId)
        return entry.toDto()
    }

    @Transactional(readOnly = true)
    fun nexaMessages(claimNumber: String?): List<NexaMessageDto> =
        (if (claimNumber == null) nexa.findAllByOrderByIdDesc() else nexa.findAllByClaimNumberOrderByIdDesc(claimNumber)).map { it.toDto() }

    @Transactional(readOnly = true)
    fun dmsEntries(claimNumber: String?): List<DmsEntryDto> =
        (if (claimNumber == null) dms.findAllByOrderByIdDesc() else dms.findAllByClaimNumberOrderByIdDesc(claimNumber)).map { it.toDto() }

    /** Calls another smarty service: null for 404, 502 if it can't be reached. */
    private fun <T> call(service: String, request: () -> T?): T? = try {
        request()
    } catch (_: HttpClientErrorException.NotFound) {
        null
    } catch (e: RestClientException) {
        throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "$service is not available: ${e.message}")
    }

    private fun NexaMessage.toDto() = NexaMessageDto(
        messageId, claimNumber, direction, messageType, status, attempts, lastError, mapper.readTree(payload), createdAt, lastModifiedAt,
    )

    private fun DmsEntry.toDto() =
        DmsEntryDto(dmsDocumentId, documentId, claimNumber, documentClass, archiveStatus, archivedAt, retentionUntil, createdAt, lastModifiedAt)
}
