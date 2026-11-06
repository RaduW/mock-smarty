package com.github.raduw.mocksmarty.claims

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ClientRepository : JpaRepository<Client, Long> {
    fun findByClientNumber(clientNumber: String): Client?

    @Query(value = "SELECT nextval('clients_id_seq')", nativeQuery = true)
    fun nextId(): Long
}

interface PolicyRepository : JpaRepository<Policy, Long> {
    fun findByPolicyNumber(policyNumber: String): Policy?

    fun findAllByClient(client: Client): List<Policy>

    @Query(value = "SELECT nextval('policies_id_seq')", nativeQuery = true)
    fun nextId(): Long
}

interface ClaimRepository : JpaRepository<Claim, Long> {
    fun findByClaimNumber(claimNumber: String): Claim?

    fun findAllByStatus(status: ClaimStatus, pageable: Pageable): Page<Claim>

    @Query(value = "SELECT nextval('claims_id_seq')", nativeQuery = true)
    fun nextId(): Long
}
