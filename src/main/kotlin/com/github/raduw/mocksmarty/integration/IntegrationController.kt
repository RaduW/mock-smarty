package com.github.raduw.mocksmarty.integration

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/**
 * smarty-integration.
 *
 * - `POST /api/nexa/claims/{claimNumber}/report` → 201 with the message sent to Nexa (status SENT, or FAILED
 *   now and then); 404 if smarty-claims doesn't know the claim
 * - `GET /api/nexa/messages?claimNumber=…` → messages exchanged with Nexa, newest first
 * - `POST /api/dms/documents/{documentId}/archive` → 201 with the DMS entry (ARCHIVED, `dmsDocumentId`); 404 if
 *   smarty-document-provider doesn't know the document, 409 if it is archived already
 * - `GET /api/dms?claimNumber=…` → DMS entries, newest first
 */
@RestController
@ConditionalOnBooleanProperty(INTEGRATION_ENABLED)
class IntegrationController(private val service: IntegrationService) {

    @PostMapping("/api/nexa/claims/{claimNumber}/report")
    @ResponseStatus(HttpStatus.CREATED)
    fun reportClaim(@PathVariable claimNumber: String) = service.reportClaim(claimNumber)

    @GetMapping("/api/nexa/messages")
    fun nexaMessages(@RequestParam(required = false) claimNumber: String?) = service.nexaMessages(claimNumber)

    @PostMapping("/api/dms/documents/{documentId}/archive")
    @ResponseStatus(HttpStatus.CREATED)
    fun archiveDocument(@PathVariable documentId: UUID) = service.archiveDocument(documentId)

    @GetMapping("/api/dms")
    fun dmsEntries(@RequestParam(required = false) claimNumber: String?) = service.dmsEntries(claimNumber)
}
