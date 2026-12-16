package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * SQL access to {@code HEX_OUTBOX_MESSAGES}. Every method joins the caller's transaction.
 */
@Component
class OutboxStore {

    private static final int MAX_ERROR_LENGTH = 1000;

    private static final String APPEND_SQL = """
            INSERT INTO HEX_OUTBOX_MESSAGES (ID, MESSAGE_ID, MESSAGE_TYPE, PAYLOAD, CREATED_AT, ATTEMPTS, NEXT_ATTEMPT_AT)
            VALUES (nextval('outbox_message_seq'), :messageId, :type, :payload, :createdAt, 0, :createdAt)
            ON CONFLICT (MESSAGE_ID) DO NOTHING
            """;

    private static final String FIND_SQL = """
            SELECT ID, MESSAGE_ID, MESSAGE_TYPE AS TYPE, PAYLOAD, ATTEMPTS
            FROM HEX_OUTBOX_MESSAGES
            WHERE MESSAGE_ID = :messageId
            """;

    private static final String CLAIM_PENDING_SQL = """
            SELECT ID, MESSAGE_ID, MESSAGE_TYPE AS TYPE, PAYLOAD, ATTEMPTS
            FROM HEX_OUTBOX_MESSAGES
            WHERE PUBLISHED_AT IS NULL
              AND NEXT_ATTEMPT_AT <= :now
            ORDER BY ID
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """;

    private static final String MARK_PUBLISHED_SQL = """
            UPDATE HEX_OUTBOX_MESSAGES
            SET PUBLISHED_AT = :publishedAt, LAST_ERROR = NULL
            WHERE ID = :id
            """;

    private static final String MARK_FAILED_SQL = """
            UPDATE HEX_OUTBOX_MESSAGES
            SET ATTEMPTS = :attempts, NEXT_ATTEMPT_AT = :nextAttemptAt, LAST_ERROR = :error
            WHERE ID = :id
            """;

    private static final String DELETE_PUBLISHED_SQL = """
            DELETE FROM HEX_OUTBOX_MESSAGES
            WHERE PUBLISHED_AT IS NOT NULL
              AND PUBLISHED_AT < :cutoff
            """;

    private final JdbcClient jdbc;

    OutboxStore(final JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts a pending row, due immediately.
     *
     * @return {@code false} if a row with the same message id already exists; nothing is changed then
     */
    boolean append(final String messageId, final String type, final String payload, final Instant createdAt) {
        return jdbc.sql(APPEND_SQL)
                .param("messageId", messageId)
                .param("type", type)
                .param("payload", payload)
                .param("createdAt", Timestamp.from(createdAt))
                .update() == 1;
    }

    Optional<OutboxMessage> findByMessageId(final String messageId) {
        return jdbc.sql(FIND_SQL)
                .param("messageId", messageId)
                .query(OutboxMessage.class)
                .optional();
    }

    /**
     * Locks and returns due pending rows in insertion order. Rows locked by another relay are skipped.
     */
    List<OutboxMessage> claimPending(final Instant now, final int limit) {
        return jdbc.sql(CLAIM_PENDING_SQL)
                .param("now", Timestamp.from(now))
                .param("limit", limit)
                .query(OutboxMessage.class)
                .list();
    }

    void markPublished(final long id, final Instant publishedAt) {
        jdbc.sql(MARK_PUBLISHED_SQL)
                .param("id", id)
                .param("publishedAt", Timestamp.from(publishedAt))
                .update();
    }

    void markFailed(final long id, final int attempts, final Instant nextAttemptAt, final String error) {
        jdbc.sql(MARK_FAILED_SQL)
                .param("id", id)
                .param("attempts", attempts)
                .param("nextAttemptAt", Timestamp.from(nextAttemptAt))
                .param("error", truncate(error))
                .update();
    }

    /**
     * Deletes published rows older than the cutoff. Pending rows are never deleted.
     *
     * @return the number of deleted rows
     */
    int deletePublishedBefore(final Instant cutoff) {
        return jdbc.sql(DELETE_PUBLISHED_SQL)
                .param("cutoff", Timestamp.from(cutoff))
                .update();
    }

    private static String truncate(final String error) {
        if (error == null || error.length() <= MAX_ERROR_LENGTH) {
            return error;
        }

        return error.substring(0, MAX_ERROR_LENGTH);
    }
}
