package com.github.raduw.mocksmarty.documents

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import kotlin.random.Random

/**
 * Fills smarty-document-provider with made-up documents, through the same service as the API: files in the
 * bucket, rows in the database, each for a recent open claim of smarty-claims (asked over HTTP).
 *
 * - `POST /api/populate?documents=10` → the new documents
 */
@RestController
@RequestMapping("/api/populate")
@ConditionalOnBooleanProperty(DOCUMENTS_ENABLED)
@Validated
class DocumentsPopulator(private val service: DocumentsService, private val claims: ClaimsClient) {
    private val random = Random.Default

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun populate(@RequestParam(defaultValue = "10") @Min(0) @Max(1000) documents: Int): List<DocumentDto> {
        val open = claims.recentClaims(200).filter { it.status !in setOf("REJECTED", "PAID") }.map { it.claimNumber }
        if (documents > 0 && open.isEmpty()) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "smarty-claims has no open claim: populate it first")
        }
        return (1..documents).map {
            val claim = open.random(random)
            val (type, fileName, contentType) = FILES.random(random)
            val content = sampleContent(type, claim)
            service.upload(claim, type, fileName, contentType, content, UPLOADERS.random(random))
        }
    }

    /** Small made-up content; a text that says what it stands for (the real ones would be images and PDFs). */
    private fun sampleContent(type: DocumentType, claim: String): ByteArray {
        val text = when (type) {
            DocumentType.REPAIR_ESTIMATE ->
                """{"claimNumber":"$claim","items":[{"item":"labour","amount":${random.nextInt(100, 2000)}},{"item":"parts","amount":${random.nextInt(50, 5000)}}]}"""
            else -> "${type.name.lowercase().replace('_', ' ')} for claim $claim\n" + "x".repeat(random.nextInt(200, 4000))
        }
        return text.toByteArray()
    }

    private companion object {
        val FILES = listOf(
            Triple(DocumentType.PHOTO, "damage-photo.jpg", "image/jpeg"),
            Triple(DocumentType.POLICE_REPORT, "police-report.pdf", "application/pdf"),
            Triple(DocumentType.INVOICE, "invoice.pdf", "application/pdf"),
            Triple(DocumentType.REPAIR_ESTIMATE, "repair-estimate.json", "application/json"),
            Triple(DocumentType.MEDICAL_REPORT, "medical-report.pdf", "application/pdf"),
        )
        val UPLOADERS = listOf("clerk.mueller", "clerk.novak", "clerk.berger", "portal")
    }
}
