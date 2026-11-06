package com.github.raduw.mocksmarty.documents

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RequestPart
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.net.URI
import java.util.UUID

/**
 * Claim documents of smarty-document-provider.
 *
 * - `POST /api/claims/{claimNumber}/documents` (multipart: `file`, `documentType`, optional `uploadedBy`) →
 *   201 with the document; 404 if smarty-claims doesn't know the claim, 409 if it is closed (REJECTED, PAID)
 * - `GET /api/claims/{claimNumber}/documents` → the claim's documents, newest first
 * - `GET /api/documents/{id}` → the document's description; `GET /api/documents/{id}/content` → its file
 */
@RestController
@ConditionalOnBooleanProperty(DOCUMENTS_ENABLED)
class DocumentsController(private val service: DocumentsService) {

    @PostMapping("/api/claims/{claimNumber}/documents", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE])
    fun upload(
        @PathVariable claimNumber: String,
        @RequestPart file: MultipartFile,
        @RequestParam documentType: DocumentType,
        @RequestParam(defaultValue = "api") uploadedBy: String,
    ): ResponseEntity<DocumentDto> {
        val document = service.upload(
            claimNumber, documentType, file.originalFilename?.substringAfterLast('/')?.ifBlank { null } ?: "document",
            file.contentType ?: MediaType.APPLICATION_OCTET_STREAM_VALUE, file.bytes, uploadedBy,
        )
        return ResponseEntity.created(URI("/api/documents/${document.id}")).body(document)
    }

    @GetMapping("/api/claims/{claimNumber}/documents")
    fun ofClaim(@PathVariable claimNumber: String) = service.ofClaim(claimNumber)

    @GetMapping("/api/documents/{id}")
    fun get(@PathVariable id: UUID) = service.document(id)

    @GetMapping("/api/documents/{id}/content")
    fun content(@PathVariable id: UUID): ResponseEntity<ByteArray> {
        val content = service.content(id)
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(content.contentType))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(content.fileName).build().toString())
            .body(content.bytes)
    }
}
