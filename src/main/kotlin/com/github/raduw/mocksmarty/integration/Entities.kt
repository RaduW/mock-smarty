package com.github.raduw.mocksmarty.integration

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.annotations.UpdateTimestamp
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

// Tables of db/migration/integration/V2__create_tables.sql. Ids come from the tables' sequences before the
// row is inserted (nextId), like in smarty-claims.

enum class Direction { OUTBOUND, INBOUND }

enum class NexaMessageType { CLAIM_REPORTED, ASSESSMENT_REQUESTED, ASSESSMENT_RECEIVED, PAYMENT_CONFIRMED }

enum class NexaStatus { PENDING, SENT, ACKNOWLEDGED, FAILED }

enum class ArchiveStatus { QUEUED, TRANSFERRED, ARCHIVED, FAILED }

/** A message exchanged with Nexa, the external claims-handling partner. */
@Entity
@Table(name = "nexa")
class NexaMessage(
    @Id var id: Long,
    @Column(nullable = false, unique = true) var messageId: UUID,
    @Column(nullable = false, length = 20) var claimNumber: String,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) var direction: Direction,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) var messageType: NexaMessageType,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: NexaStatus,
    @Column(nullable = false) var attempts: Int,
    var lastError: String?,
    /** The message as sent, JSON. */
    @JdbcTypeCode(SqlTypes.JSON) @Column(nullable = false) var payload: String,
) {
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}

/** A document handed to the DMS (document management system) for archiving. */
@Entity
@Table(name = "dms")
class DmsEntry(
    @Id var id: Long,
    @Column(unique = true, length = 20) var dmsDocumentId: String?,
    @Column(nullable = false) var documentId: UUID,
    @Column(nullable = false, length = 20) var claimNumber: String,
    @Column(nullable = false, length = 40) var documentClass: String,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var archiveStatus: ArchiveStatus,
    var archivedAt: Instant?,
    @Column(nullable = false) var retentionUntil: LocalDate,
) {
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}

interface NexaRepository : JpaRepository<NexaMessage, Long> {
    fun findAllByOrderByIdDesc(): List<NexaMessage>

    fun findAllByClaimNumberOrderByIdDesc(claimNumber: String): List<NexaMessage>

    @Query(value = "SELECT nextval('nexa_id_seq')", nativeQuery = true)
    fun nextId(): Long
}

interface DmsRepository : JpaRepository<DmsEntry, Long> {
    fun findAllByOrderByIdDesc(): List<DmsEntry>

    fun findAllByClaimNumberOrderByIdDesc(claimNumber: String): List<DmsEntry>

    fun findFirstByDocumentIdAndArchiveStatus(documentId: UUID, archiveStatus: ArchiveStatus): DmsEntry?

    @Query(value = "SELECT nextval('dms_id_seq')", nativeQuery = true)
    fun nextId(): Long
}
