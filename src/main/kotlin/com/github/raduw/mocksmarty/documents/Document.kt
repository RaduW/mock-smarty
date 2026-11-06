package com.github.raduw.mocksmarty.documents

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
import java.time.Instant
import java.util.UUID

enum class DocumentType { PHOTO, POLICE_REPORT, INVOICE, REPAIR_ESTIMATE, MEDICAL_REPORT }

enum class DocumentStatus { UPLOADED, SCANNED, ARCHIVED, REJECTED }

/**
 * A claim document (table `documents` of db/migration/document_provider): the file is in the S3 bucket
 * (`bucket`, `objectKey`); `claimNumber` refers to smarty-claims (another service's database).
 */
@Entity
@Table(name = "documents")
class Document(
    @Id var id: UUID,
    @Column(nullable = false, length = 20) var claimNumber: String,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) var documentType: DocumentType,
    @Column(nullable = false, length = 255) var fileName: String,
    @Column(nullable = false, length = 100) var contentType: String,
    @Column(nullable = false) var sizeBytes: Long,
    @Column(nullable = false, length = 63) var bucket: String,
    @Column(nullable = false, length = 1024) var objectKey: String,
    @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 64) var sha256: String,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) var status: DocumentStatus,
    @Column(nullable = false, length = 80) var uploadedBy: String,
) {
    @CreationTimestamp @Column(nullable = false, updatable = false) var createdAt: Instant? = null
    @UpdateTimestamp @Column(nullable = false) var lastModifiedAt: Instant? = null
}

interface DocumentRepository : JpaRepository<Document, UUID> {
    fun findAllByClaimNumberOrderByCreatedAtDesc(claimNumber: String): List<Document>
}
