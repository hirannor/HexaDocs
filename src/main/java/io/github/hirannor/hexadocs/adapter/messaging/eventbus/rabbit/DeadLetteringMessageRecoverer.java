package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;

/**
 * Called when a message is given up: after the listener's retries are exhausted, or at once for a message that
 * cannot be converted. Logs the message and rejects it without requeueing, so the broker moves the original message,
 * with all its properties and headers, to the dead-letter exchange.
 */
class DeadLetteringMessageRecoverer extends RejectAndDontRequeueRecoverer {

    private static final Logger LOGGER = LoggerFactory.getLogger(DeadLetteringMessageRecoverer.class);

    private static final List<String> JOB_ID_FIELDS = List.of("ingestionJobId", "jobId");
    private static final String ID_COMPONENT_FIELD = "uniqueComponent";

    private final JsonMapper jsonMapper;

    DeadLetteringMessageRecoverer() {
        super("Message dead-lettered");
        this.jsonMapper = JsonMapper.builder().build();
    }

    @Override
    public void recover(final Message message, final Throwable cause) {
        final MessageProperties properties = message.getMessageProperties();

        LOGGER.error("Message dead-lettered | messageId={} | type={} | ingestionJobId={} | reason={}",
                properties.getMessageId(),
                properties.getHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME),
                ingestionJobIdOf(message).orElse(null),
                describe(cause), cause);

        super.recover(message, cause);
    }

    /**
     * Reads the ingestion job id from the JSON body, if there is one. Never throws: an unreadable body has no id.
     */
    Optional<String> ingestionJobIdOf(final Message message) {
        try {
            final JsonNode body = jsonMapper.readTree(message.getBody());

            if (body == null || !body.isObject()) {
                return Optional.empty();
            }

            for (final String field : JOB_ID_FIELDS) {
                final JsonNode id = body.get(field);

                if (id == null) {
                    continue;
                }

                if (id.isString()) {
                    return Optional.of(id.asString());
                }

                final JsonNode component = id.get(ID_COMPONENT_FIELD);

                if (component != null && component.isString()) {
                    return Optional.of(component.asString());
                }
            }

            return Optional.empty();
        } catch (final RuntimeException e) {
            return Optional.empty();
        }
    }

    private static String describe(final Throwable cause) {
        Throwable root = cause;

        while (root != null && root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }

        if (root == null) {
            return "unknown";
        }

        return root.getMessage() != null ? root.getMessage() : root.getClass().getName();
    }
}
