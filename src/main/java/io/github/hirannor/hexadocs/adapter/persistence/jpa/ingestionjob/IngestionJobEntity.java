package io.github.hirannor.hexadocs.adapter.persistence.jpa.ingestionjob;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "HEX_INGESTION_JOBS")
public class IngestionJobEntity {

    private static final int ALLOCATION_SIZE = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE,
            generator = "ingestion_job_seq")
    @SequenceGenerator(name = "ingestion_job_seq",
            sequenceName = "ingestion_job_seq",
            allocationSize = ALLOCATION_SIZE)
    private Long id;

    @Column(name = "JOB_ID",
            nullable = false,
            unique = true)
    private String ingestionJobId;

    @Column(name = "DOCUMENT_ID",
            nullable = false,
            unique = true)
    private String documentId;

    @Column(name = "KNOWLEDGE_BASE_ID",
            nullable = false)
    private String knowledgeBaseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS",
            nullable = false)
    private JobStatusEntity status;

    @Column(name = "ERROR")
    private String error;

    @Column(name = "TEXT_EXTRACTED",
            nullable = false)
    private boolean textExtracted;

    @Column(name = "DOCUMENT_CLASSIFIED",
            nullable = false)
    private boolean documentClassified;

    @Column(name = "STRUCTURED_DATA_STORED",
            nullable = false)
    private boolean structuredDataStored;

    @Column(name = "CREATED_AT",
            nullable = false)
    private Instant createdAt;

    @Column(name = "UPDATED_AT",
            nullable = false)
    private Instant updatedAt;

    @Column(name = "RECOVERY_ATTEMPTS",
            nullable = false)
    private int recoveryAttempts;

    public IngestionJobEntity() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getIngestionJobId() {
        return ingestionJobId;
    }

    public void setIngestionJobId(final String ingestionJobId) {
        this.ingestionJobId = ingestionJobId;
    }

    public String getDocumentId() {
        return documentId;
    }

    public void setDocumentId(final String documentId) {
        this.documentId = documentId;
    }

    public String getKnowledgeBaseId() {
        return knowledgeBaseId;
    }

    public void setKnowledgeBaseId(final String knowledgeBaseId) {
        this.knowledgeBaseId = knowledgeBaseId;
    }

    public JobStatusEntity status() {
        return status;
    }

    public void setStatus(final JobStatusEntity status) {
        this.status = status;
    }

    public String error() {
        return error;
    }

    public void setError(final String error) {
        this.error = error;
    }

    public boolean isTextExtracted() {
        return textExtracted;
    }

    public void setTextExtracted(final boolean textExtracted) {
        this.textExtracted = textExtracted;
    }

    public boolean isDocumentClassified() {
        return documentClassified;
    }

    public void setDocumentClassified(final boolean documentClassified) {
        this.documentClassified = documentClassified;
    }

    public boolean isStructuredDataStored() {
        return structuredDataStored;
    }

    public void setStructuredDataStored(final boolean structuredDataStored) {
        this.structuredDataStored = structuredDataStored;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(final Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public int getRecoveryAttempts() {
        return recoveryAttempts;
    }

    public void setRecoveryAttempts(final int recoveryAttempts) {
        this.recoveryAttempts = recoveryAttempts;
    }
}