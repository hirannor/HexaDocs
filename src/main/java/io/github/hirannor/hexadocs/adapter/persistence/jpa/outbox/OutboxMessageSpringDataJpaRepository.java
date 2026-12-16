package io.github.hirannor.hexadocs.adapter.persistence.jpa.outbox;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboxMessageSpringDataJpaRepository extends Repository<OutboxMessageEntity, Long> {

    /**
     * Inserts a pending row with an id from {@code outbox_message_seq}. Native SQL because of PostgreSQL's
     * {@code ON CONFLICT}: a duplicate message id inserts nothing instead of failing the caller's transaction.
     *
     * @return 1 if the row was inserted, 0 if the message id already exists
     */
    @Modifying
    @Query(value = """
            INSERT INTO HEX_OUTBOX_MESSAGES
                (ID, MESSAGE_ID, MESSAGE_TYPE, PAYLOAD, CREATED_AT, ATTEMPTS, NEXT_ATTEMPT_AT)
            VALUES (nextval('outbox_message_seq'), :messageId, :messageType, :payload, :createdAt, 0, :createdAt)
            ON CONFLICT (MESSAGE_ID) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("messageId") String messageId, @Param("messageType") String messageType,
                       @Param("payload") String payload, @Param("createdAt") Instant createdAt);

    Optional<OutboxMessageEntity> findByMessageId(String messageId);

    Optional<OutboxMessageEntity> findById(Long id);

    /**
     * Locks due pending rows in insertion order. Native SQL because of PostgreSQL's {@code SKIP LOCKED}: rows locked
     * by another relay are skipped instead of waited for. The returned entities are managed, and their locks are held
     * until the surrounding transaction ends.
     */
    @Query(value = """
            SELECT * FROM HEX_OUTBOX_MESSAGES
            WHERE PUBLISHED_AT IS NULL
              AND NEXT_ATTEMPT_AT <= :now
            ORDER BY ID
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxMessageEntity> findDuePendingForUpdate(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying
    @Query("DELETE FROM OutboxMessageEntity m WHERE m.publishedAt IS NOT NULL AND m.publishedAt < :cutoff")
    int deletePublishedBefore(@Param("cutoff") Instant cutoff);
}
