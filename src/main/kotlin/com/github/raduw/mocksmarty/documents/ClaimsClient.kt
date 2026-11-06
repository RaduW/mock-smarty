package com.github.raduw.mocksmarty.documents

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.body
import org.springframework.web.server.ResponseStatusException

/** What smarty-document-provider needs to know about a claim of smarty-claims. */
data class ClaimRef(val claimNumber: String, val status: String)

private data class ClaimPage(val items: List<ClaimRef>)

/** smarty-claims, over HTTP: whether a claim exists, and recent claim numbers (for populating). */
@Component
@ConditionalOnBooleanProperty(DOCUMENTS_ENABLED)
class ClaimsClient(@Qualifier("claimsRestClient") private val client: RestClient) {

    /** The claim, null if smarty-claims doesn't know it; 502 if smarty-claims can't be asked. */
    fun claim(claimNumber: String): ClaimRef? = call {
        try {
            client.get().uri("/api/claims/{claimNumber}", claimNumber).retrieve().body<ClaimRef>()
        } catch (_: HttpClientErrorException.NotFound) {
            null
        }
    }

    /** The newest claims (at most `size`). */
    fun recentClaims(size: Int): List<ClaimRef> = call {
        client.get().uri("/api/claims?size={size}", size).retrieve().body<ClaimPage>()?.items.orEmpty()
    }

    private fun <T> call(request: () -> T): T = try {
        request()
    } catch (e: RestClientException) {
        if (e is HttpClientErrorException.NotFound) throw e
        throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "smarty-claims is not available: ${e.message}")
    }
}
