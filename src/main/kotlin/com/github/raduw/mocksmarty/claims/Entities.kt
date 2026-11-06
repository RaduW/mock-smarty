package com.github.raduw.mocksmarty.claims

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.Version
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.type.SqlTypes
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

// Tables of db/migration/claims/V2__create_tables.sql. Ids come from the tables' sequences before the row
// is inserted (the repositories' nextId), so the numbers derived from them (C-00013, POL-0000021,
// CL-2026-112061) can be set right away, in the format of the sample data.

enum class ClaimStatus { OPEN, IN_REVIEW, APPROVED, REJECTED, PAID }

enum class Product { HOUSEHOLD, CAR, LIABILITY, LEGAL_PROTECTION }

enum class PolicyStatus { ACTIVE, CANCELLED, EXPIRED }

@Entity
@Table(name = "clients")
class Client(
    @Id var id: Long,
    @Column(nullable = false, unique = true, length = 20) var clientNumber: String,
    @Column(nullable = false, length = 80) var firstName: String,
    @Column(nullable = false, length = 80) var lastName: String,
    @Column(nullable = false) var birthDate: LocalDate,
    @Column(length = 200) var email: String?,
    @Column(length = 40) var phone: String?,
    @Column(nullable = false, length = 200) var street: String,
    @Column(nullable = false, length = 10) var zipCode: String,
    @Column(nullable = false, length = 80) var city: String,
    @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 2) var country: String,
) {
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}

@Entity
@Table(name = "policies")
class Policy(
    @Id var id: Long,
    @Column(nullable = false, unique = true, length = 20) var policyNumber: String,
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "client_id") var client: Client,
    @Column(nullable = false) var mandant: Int,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) var product: Product,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: PolicyStatus,
    @Column(nullable = false) var startDate: LocalDate,
    var endDate: LocalDate?,
    @Column(nullable = false, precision = 10, scale = 2) var annualPremium: BigDecimal,
    @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 3) var currency: String = "EUR",
) {
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}

@Entity
@Table(name = "claims")
class Claim(
    @Id var id: Long,
    @Column(nullable = false, unique = true, length = 20) var claimNumber: String,
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "policy_id") var policy: Policy,
    @Column(nullable = false) var mandant: Int,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: ClaimStatus,
    @Column(nullable = false) var lossDate: LocalDate,
    @Column(nullable = false) var reportedAt: Instant,
    @Column(nullable = false) var description: String,
    @Column(precision = 12, scale = 2) var estimatedAmount: BigDecimal?,
    @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 3) var currency: String = "EUR",
) {
    /** Optimistic locking: a change made from a stale version fails (409). */
    @Version @Column(nullable = false) var version: Int? = null
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}
