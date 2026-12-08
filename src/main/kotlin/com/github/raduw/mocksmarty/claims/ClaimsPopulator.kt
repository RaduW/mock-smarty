package com.github.raduw.mocksmarty.claims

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
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.random.Random

data class PopulatedClaims(val clients: List<String>, val policies: List<String>, val claims: List<String>)

/**
 * Fills smarty-claims with made-up data, through the same service as the API (so the logs, and the changes
 * in the database, look like real use).
 *
 * - `POST /api/populate?clients=5&claims=20` → the new client, policy and claim numbers. Each new client gets
 *   one or two policies; the claims are made on random active policies (also existing ones). These claims start
 *   no ClaimWorkflow (thousands of runs would drown the ones being looked at).
 */
@RestController
@RequestMapping("/api/populate")
@ConditionalOnBooleanProperty(CLAIMS_ENABLED)
@Validated
class ClaimsPopulator(
    private val service: ClaimsService,
    private val policies: PolicyRepository,
) {
    private val random = Random.Default

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    fun populate(
        @RequestParam(defaultValue = "5") @Min(0) @Max(1000) clients: Int,
        @RequestParam(defaultValue = "20") @Min(0) @Max(5000) claims: Int,
    ): PopulatedClaims {
        val newClients = (1..clients).map { service.createClient(randomClient()) }
        val newPolicies = newClients.flatMap { client ->
            (1..random.nextInt(1, 3)).map { service.createPolicy(randomPolicy(client.clientNumber)) }
        }
        val active = policies.findAll().filter { it.status == PolicyStatus.ACTIVE }.map { it.policyNumber }
        if (claims > 0 && active.isEmpty()) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "No active policy to make claims on: populate clients first")
        }
        val newClaims = (1..claims).map { service.createClaim(randomClaim(active.random(random)), startWorkflow = false) }
        return PopulatedClaims(newClients.map { it.clientNumber }, newPolicies.map { it.policyNumber }, newClaims.map { it.claimNumber })
    }

    private fun randomClient(): ClientRequest {
        val first = FIRST_NAMES.random(random)
        val last = LAST_NAMES.random(random)
        val (zip, city) = CITIES.random(random)
        return ClientRequest(
            firstName = first,
            lastName = last,
            birthDate = LocalDate.of(random.nextInt(1950, 2005), random.nextInt(1, 13), random.nextInt(1, 29)),
            email = if (random.nextInt(5) == 0) null else "${first.lowercase()}.${last.lowercase()}@example.com",
            phone = if (random.nextInt(4) == 0) null else "+43 660 ${random.nextInt(1_000_000, 10_000_000)}",
            street = "${STREETS.random(random)} ${random.nextInt(1, 120)}",
            zipCode = zip,
            city = city,
        )
    }

    private fun randomPolicy(clientNumber: String) = PolicyRequest(
        clientNumber = clientNumber,
        mandant = listOf(110, 120, 130).random(random),
        product = Product.entries.random(random),
        startDate = LocalDate.now().minusDays(random.nextLong(30, 900)),
        annualPremium = BigDecimal.valueOf(random.nextLong(150_00, 1_800_00), 2),
    )

    private fun randomClaim(policyNumber: String) = CreateClaimRequest(
        policyNumber = policyNumber,
        lossDate = LocalDate.now().minusDays(random.nextLong(0, 60)),
        description = DESCRIPTIONS.random(random),
        estimatedAmount = if (random.nextInt(6) == 0) null else BigDecimal.valueOf(random.nextLong(100_00, 25_000_00), 2),
    )

    private companion object {
        val FIRST_NAMES = listOf("Anna", "Lukas", "Sophie", "Felix", "Marie", "David", "Laura", "Jakob", "Lena", "Paul", "Emma", "Tobias")
        val LAST_NAMES = listOf("Gruber", "Huber", "Wagner", "Bauer", "Pichler", "Steiner", "Moser", "Mayer", "Hofer", "Leitner")
        val STREETS = listOf("Hauptstraße", "Bahnhofstraße", "Kirchengasse", "Schillerstraße", "Wiener Straße", "Lindenweg")
        val CITIES = listOf("1060" to "Wien", "4020" to "Linz", "5020" to "Salzburg", "8010" to "Graz", "6020" to "Innsbruck")
        val DESCRIPTIONS = listOf(
            "Water damage in kitchen", "Rear-end collision on A23", "Storm damage to roof", "Stolen bicycle",
            "Broken window after hail", "Laptop damaged by power surge", "Burst pipe in basement",
            "Parking damage, other party unknown",
        )
    }
}
