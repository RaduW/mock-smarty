package com.github.raduw.mocksmarty.documents

import com.github.raduw.mocksmarty.MockSmartyProperties
import com.github.raduw.mocksmarty.common.DocumentAdded
import com.github.raduw.mocksmarty.common.MessageSender
import com.github.raduw.mocksmarty.common.Topics
import jakarta.persistence.EntityManager
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import java.util.UUID

data class DocumentDto(
    val id: UUID,
    val claimNumber: String,
    val documentType: DocumentType,
    val fileName: String,
    val contentType: String,
    val sizeBytes: Long,
    val bucket: String,
    val objectKey: String,
    val sha256: String,
    val status: DocumentStatus,
    val uploadedBy: String,
    val createdAt: Instant?,
    val lastModifiedAt: Instant?,
)

fun Document.toDto() = DocumentDto(
    id, claimNumber, documentType, fileName, contentType, sizeBytes, bucket, objectKey, sha256, status, uploadedBy,
    createdAt, lastModifiedAt,
)

/** A document's file. */
class DocumentContent(val fileName: String, val contentType: String, val bytes: ByteArray)

/**
 * Claim documents: the file goes to the S3 bucket (`<claim number>/<document id>/<file name>`), its
 * description to table `documents`. Only for claims smarty-claims knows (asked over HTTP). Each upload is
 * announced to smarty-claims on topic `document-added`, once stored.
 */
@Service
@ConditionalOnBooleanProperty(DOCUMENTS_ENABLED)
@Transactional
class DocumentsService(
    private val documents: DocumentRepository,
    private val claims: ClaimsClient,
    private val s3: S3Client,
    private val properties: MockSmartyProperties,
    private val entityManager: EntityManager,
    private val messages: MessageSender,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun upload(
        claimNumber: String,
        type: DocumentType,
        fileName: String,
        contentType: String,
        bytes: ByteArray,
        uploadedBy: String,
    ): DocumentDto {
        val claim = claims.claim(claimNumber) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Claim $claimNumber not found")
        if (claim.status in CLOSED) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Claim $claimNumber is ${claim.status}: no more documents")
        }
        val id = UUID.randomUUID()
        val bucket = properties.s3.bucket
        val key = "$claimNumber/$id/$fileName"
        s3.putObject({ it.bucket(bucket).key(key).contentType(contentType) }, RequestBody.fromBytes(bytes))
        val sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        val document = Document(id, claimNumber, type, fileName, contentType, bytes.size.toLong(), bucket, key, sha256, DocumentStatus.UPLOADED, uploadedBy)
        entityManager.persist(document)
        entityManager.flush()
        log.info("Stored {} ({} bytes) for claim {} as s3://{}/{}", fileName, bytes.size, claimNumber, bucket, key)
        messages.sendAfterCommit(
            Topics.DOCUMENT_ADDED, claimNumber,
            DocumentAdded(id, claimNumber, type.name, fileName, contentType, bytes.size.toLong(), uploadedBy),
        )
        return document.toDto()
    }

    @Transactional(readOnly = true)
    fun ofClaim(claimNumber: String): List<DocumentDto> = documents.findAllByClaimNumberOrderByCreatedAtDesc(claimNumber).map { it.toDto() }

    @Transactional(readOnly = true)
    fun document(id: UUID): DocumentDto = find(id).toDto()

    @Transactional(readOnly = true)
    fun content(id: UUID): DocumentContent {
        val document = find(id)
        val bytes = s3.getObjectAsBytes { it.bucket(document.bucket).key(document.objectKey) }.asByteArray()
        return DocumentContent(document.fileName, document.contentType, bytes)
    }

    private fun find(id: UUID) =
        documents.findById(id).orElseThrow { ResponseStatusException(HttpStatus.NOT_FOUND, "Document $id not found") }

    private companion object {
        val CLOSED = setOf("REJECTED", "PAID")
    }
}
