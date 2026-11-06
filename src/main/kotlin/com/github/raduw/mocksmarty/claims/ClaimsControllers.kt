package com.github.raduw.mocksmarty.claims

import com.github.raduw.mocksmarty.common.PageDto
import jakarta.validation.Valid
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.http.ResponseEntity
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.net.URI

/**
 * Clients of smarty-claims.
 *
 * - `GET /api/clients?page=0&size=20` → newest first
 * - `GET /api/clients/{clientNumber}`, `GET /api/clients/{clientNumber}/policies`
 * - `POST /api/clients` ([ClientRequest]) → 201 with the client (`clientNumber` assigned)
 * - `PUT /api/clients/{clientNumber}` ([ClientRequest]) → the changed client
 */
@RestController
@RequestMapping("/api/clients")
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
@Validated
class ClientsController(private val service: ClaimsService) {

    @GetMapping
    fun list(
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(500) size: Int,
    ): PageDto<ClientDto> = service.clients(page, size)

    @GetMapping("/{clientNumber}")
    fun get(@PathVariable clientNumber: String) = service.client(clientNumber)

    @GetMapping("/{clientNumber}/policies")
    fun policies(@PathVariable clientNumber: String) = service.policiesOf(clientNumber)

    @PostMapping
    fun create(@Valid @RequestBody request: ClientRequest): ResponseEntity<ClientDto> {
        val client = service.createClient(request)
        return ResponseEntity.created(URI("/api/clients/${client.clientNumber}")).body(client)
    }

    @PutMapping("/{clientNumber}")
    fun update(@PathVariable clientNumber: String, @Valid @RequestBody request: ClientRequest) =
        service.updateClient(clientNumber, request)
}

/**
 * Policies of smarty-claims (a claim is made on a policy).
 *
 * - `GET /api/policies/{policyNumber}`
 * - `POST /api/policies` ([PolicyRequest]) → 201 with the policy (`policyNumber` assigned, ACTIVE)
 */
@RestController
@RequestMapping("/api/policies")
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
class PoliciesController(private val service: ClaimsService) {

    @GetMapping("/{policyNumber}")
    fun get(@PathVariable policyNumber: String) = service.policy(policyNumber)

    @PostMapping
    fun create(@Valid @RequestBody request: PolicyRequest): ResponseEntity<PolicyDto> {
        val policy = service.createPolicy(request)
        return ResponseEntity.created(URI("/api/policies/${policy.policyNumber}")).body(policy)
    }
}

/**
 * Claims of smarty-claims.
 *
 * - `GET /api/claims?status=OPEN&page=0&size=20` → newest first
 * - `GET /api/claims/{claimNumber}`
 * - `POST /api/claims` ([CreateClaimRequest]) → 201 with the claim (`claimNumber` assigned, OPEN)
 * - `PUT /api/claims/{claimNumber}` ([UpdateClaimRequest]) → the changed claim; 409 if `version` is stale
 */
@RestController
@RequestMapping("/api/claims")
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
@Validated
class ClaimsController(private val service: ClaimsService) {

    @GetMapping
    fun list(
        @RequestParam(required = false) status: ClaimStatus?,
        @RequestParam(defaultValue = "0") @Min(0) page: Int,
        @RequestParam(defaultValue = "20") @Min(1) @Max(500) size: Int,
    ): PageDto<ClaimDto> = service.claims(status, page, size)

    @GetMapping("/{claimNumber}")
    fun get(@PathVariable claimNumber: String) = service.claim(claimNumber)

    @PostMapping
    fun create(@Valid @RequestBody request: CreateClaimRequest): ResponseEntity<ClaimDto> {
        val claim = service.createClaim(request)
        return ResponseEntity.created(URI("/api/claims/${claim.claimNumber}")).body(claim)
    }

    @PutMapping("/{claimNumber}")
    fun update(@PathVariable claimNumber: String, @Valid @RequestBody request: UpdateClaimRequest) =
        service.updateClaim(claimNumber, request)
}
