package com.github.raduw.mocksmarty.claims

import com.github.raduw.mocksmarty.common.PageDto
import com.github.raduw.mocksmarty.common.toDto
import jakarta.persistence.EntityManager
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Past
import jakarta.validation.constraints.PastOrPresent
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.PositiveOrZero
import jakarta.validation.constraints.Size
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.Year

// ---- requests ----

/** A client: everything that can be set on creation, and changed later (PUT replaces all of it). */
data class ClientRequest(
    @field:NotBlank @field:Size(max = 80) val firstName: String,
    @field:NotBlank @field:Size(max = 80) val lastName: String,
    @field:Past val birthDate: LocalDate,
    @field:Email @field:Size(max = 200) val email: String? = null,
    @field:Size(max = 40) val phone: String? = null,
    @field:NotBlank @field:Size(max = 200) val street: String,
    @field:NotBlank @field:Size(max = 10) val zipCode: String,
    @field:NotBlank @field:Size(max = 80) val city: String,
    @field:Pattern(regexp = "[A-Z]{2}", message = "must be a two-letter country code") val country: String = "AT",
)

data class PolicyRequest(
    @field:NotBlank val clientNumber: String,
    val mandant: Int,
    val product: Product,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    @field:Positive val annualPremium: BigDecimal,
)

data class CreateClaimRequest(
    @field:NotBlank val policyNumber: String,
    @field:PastOrPresent val lossDate: LocalDate,
    @field:NotBlank val description: String,
    @field:PositiveOrZero val estimatedAmount: BigDecimal? = null,
)

/** A change to a claim (PUT replaces these fields); `version` from the claim as read, for optimistic locking. */
data class UpdateClaimRequest(
    val status: ClaimStatus,
    @field:PastOrPresent val lossDate: LocalDate,
    @field:NotBlank val description: String,
    @field:PositiveOrZero val estimatedAmount: BigDecimal? = null,
    val version: Int? = null,
)

// ---- responses ----

data class ClientDto(
    val clientNumber: String,
    val firstName: String,
    val lastName: String,
    val birthDate: LocalDate,
    val email: String?,
    val phone: String?,
    val street: String,
    val zipCode: String,
    val city: String,
    val country: String,
    val createdAt: Instant?,
    val lastModifiedAt: Instant?,
)

data class PolicyDto(
    val policyNumber: String,
    val clientNumber: String,
    val mandant: Int,
    val product: Product,
    val status: PolicyStatus,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val annualPremium: BigDecimal,
    val currency: String,
)

data class ClaimDto(
    val claimNumber: String,
    val policyNumber: String,
    val clientNumber: String,
    val mandant: Int,
    val status: ClaimStatus,
    val lossDate: LocalDate,
    val reportedAt: Instant,
    val description: String,
    val estimatedAmount: BigDecimal?,
    val currency: String,
    val version: Int?,
    val createdAt: Instant?,
    val lastModifiedAt: Instant?,
)

fun Client.toDto() = ClientDto(
    clientNumber, firstName, lastName, birthDate, email, phone, street, zipCode, city, country, createdAt, lastModifiedAt,
)

fun Policy.toDto() =
    PolicyDto(policyNumber, client.clientNumber, mandant, product, status, startDate, endDate, annualPremium, currency)

fun Claim.toDto() = ClaimDto(
    claimNumber, policy.policyNumber, policy.client.clientNumber, mandant, status, lossDate, reportedAt, description,
    estimatedAmount, currency, version, createdAt, lastModifiedAt,
)

/**
 * Clients, their policies and the claims made on them. Numbers follow the sample data: client `C-00013`,
 * policy `POL-0000021`, claim `CL-<year>-<112000 + id>`.
 */
@Service
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
@Transactional
class ClaimsService(
    private val clients: ClientRepository,
    private val policies: PolicyRepository,
    private val claims: ClaimRepository,
    private val entityManager: EntityManager,
    /** Absent unless `mock-smarty.temporal.enabled` (ClaimWorkflow.kt). */
    private val workflows: ClaimWorkflows?,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // ---- clients ----

    @Transactional(readOnly = true)
    fun clients(page: Int, size: Int): PageDto<ClientDto> =
        clients.findAll(PageRequest.of(page, size, Sort.by("id").descending())).toDto { it.toDto() }

    @Transactional(readOnly = true)
    fun client(clientNumber: String): ClientDto = findClient(clientNumber).toDto()

    fun createClient(request: ClientRequest): ClientDto {
        val id = clients.nextId()
        val client = Client(
            id, "C-%05d".format(id), request.firstName, request.lastName, request.birthDate, request.email,
            request.phone, request.street, request.zipCode, request.city, request.country,
        )
        entityManager.persist(client)
        entityManager.flush() // so that the answer has the creation time
        log.info("Created client {} ({} {})", client.clientNumber, client.firstName, client.lastName)
        return client.toDto()
    }

    fun updateClient(clientNumber: String, request: ClientRequest): ClientDto {
        val client = findClient(clientNumber).apply {
            firstName = request.firstName
            lastName = request.lastName
            birthDate = request.birthDate
            email = request.email
            phone = request.phone
            street = request.street
            zipCode = request.zipCode
            city = request.city
            country = request.country
        }
        entityManager.flush() // so that the answer has the new last-modified time
        log.info("Updated client {}", clientNumber)
        return client.toDto()
    }

    // ---- policies ----

    @Transactional(readOnly = true)
    fun policy(policyNumber: String): PolicyDto = findPolicy(policyNumber).toDto()

    @Transactional(readOnly = true)
    fun policiesOf(clientNumber: String): List<PolicyDto> = policies.findAllByClient(findClient(clientNumber)).map { it.toDto() }

    fun createPolicy(request: PolicyRequest): PolicyDto {
        val client = findClient(request.clientNumber)
        val id = policies.nextId()
        val policy = Policy(
            id, "POL-%07d".format(id), client, request.mandant, request.product, PolicyStatus.ACTIVE,
            request.startDate, request.endDate, request.annualPremium,
        )
        entityManager.persist(policy)
        entityManager.flush() // so that the answer has the creation time
        log.info("Created policy {} ({}) for client {}", policy.policyNumber, policy.product, client.clientNumber)
        return policy.toDto()
    }

    // ---- claims ----

    @Transactional(readOnly = true)
    fun claims(status: ClaimStatus?, page: Int, size: Int): PageDto<ClaimDto> {
        val pageable = PageRequest.of(page, size, Sort.by("id").descending())
        val found = if (status == null) claims.findAll(pageable) else claims.findAllByStatus(status, pageable)
        return found.toDto { it.toDto() }
    }

    @Transactional(readOnly = true)
    fun claim(claimNumber: String): ClaimDto = findClaim(claimNumber).toDto()

    /** Creates the claim and, unless [startWorkflow] is false (bulk data), starts its ClaimWorkflow once committed. */
    fun createClaim(request: CreateClaimRequest, startWorkflow: Boolean = true): ClaimDto {
        val policy = findPolicy(request.policyNumber)
        if (policy.status != PolicyStatus.ACTIVE) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Policy ${policy.policyNumber} is ${policy.status}")
        }
        val id = claims.nextId()
        val claim = Claim(
            id, "CL-${Year.now()}-${112000 + id}", policy, policy.mandant, ClaimStatus.OPEN, request.lossDate,
            Instant.now(), request.description, request.estimatedAmount,
        )
        entityManager.persist(claim)
        entityManager.flush() // so that the answer has the creation time
        log.info("Created claim {} on policy {}", claim.claimNumber, policy.policyNumber)
        if (startWorkflow) workflows?.startAfterCommit(claim.claimNumber)
        return claim.toDto()
    }

    fun updateClaim(claimNumber: String, request: UpdateClaimRequest): ClaimDto {
        val claim = findClaim(claimNumber)
        if (request.version != null && request.version != claim.version) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT, "Claim $claimNumber was changed meanwhile (version ${claim.version}, not ${request.version})",
            )
        }
        val previous = claim.status
        claim.status = request.status
        claim.lossDate = request.lossDate
        claim.description = request.description
        claim.estimatedAmount = request.estimatedAmount
        entityManager.flush() // new version and last-modified time in the answer
        if (previous != claim.status) log.info("Claim {}: {} -> {}", claimNumber, previous, claim.status)
        else log.info("Updated claim {}", claimNumber)
        return claim.toDto()
    }

    private fun findClient(clientNumber: String) = clients.findByClientNumber(clientNumber)
        ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Client $clientNumber not found")

    private fun findPolicy(policyNumber: String) = policies.findByPolicyNumber(policyNumber)
        ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Policy $policyNumber not found")

    private fun findClaim(claimNumber: String) = claims.findByClaimNumber(claimNumber)
        ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Claim $claimNumber not found")
}
