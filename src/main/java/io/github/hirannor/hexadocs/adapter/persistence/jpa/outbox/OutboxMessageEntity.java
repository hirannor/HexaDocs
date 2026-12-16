package io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * A row of {@code HEX_OUTBOX_MESSAGES}.
 *
 * <p>The id has no {@code @GeneratedValue} on purpose: rows are only inserted by the native
 * {@code INSERT … ON CONFLICT DO NOTHING} in {@link OutboxMessageSpringDataJpaRepository}, which takes the id from
 * {@code nextval('outbox_message_seq')}. Hibernate never inserts this entity, so native and Hibernate-generated ids
 * are never mixed. Loaded entities are updated through dirty checking.</p>
 */
@Entity
@Table(name = "HEX_OUTBOX_MESSAGES")
public class OutboxMessageEntity {

    @Id
    private Long id;

    @Column(name = "MESSAGE_ID",
            nullable = false,
            unique = true)
    private String messageId;

    @Column(name = "MESSAGE_TYPE",
            nullable = false)
    private String messageType;

    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "PAYLOAD",
            nullable = false,
            columnDefinition = "TEXT")
    private String payload;

    @Column(name = "CREATED_AT",
            nullable = false)
    private Instant createdAt;

    @Column(name = "PUBLISHED_AT")
    private Instant publishedAt;

    @Column(name = "ATTEMPTS",
            nullable = false)
    private int attempts;

    @Column(name = "NEXT_ATTEMPT_AT",
            nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "LAST_ERROR",
            length = 1000)
    private String lastError;

    public OutboxMessageEntity() {
    }

    public Long getId() {
        return id;
    }

    public void setId(final Long id) {
        this.id = id;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(final String messageId) {
        this.messageId = messageId;
    }

    public String getMessageType() {
        return messageType;
    }

    public void setMessageType(final String messageType) {
        this.messageType = messageType;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(final String payload) {
        this.payload = payload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(final Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public void setAttempts(final int attempts) {
        this.attempts = attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public void setNextAttemptAt(final Instant nextAttemptAt) {
        this.nextAttemptAt = nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(final String lastError) {
        this.lastError = lastError;
    }
}
