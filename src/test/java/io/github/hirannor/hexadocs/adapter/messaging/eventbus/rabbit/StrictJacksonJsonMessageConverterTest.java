package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.MessageConversionException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StrictJacksonJsonMessageConverterTest {

    private final StrictJacksonJsonMessageConverter converter =
            new StrictJacksonJsonMessageConverter(IngestionJobStarted.class.getPackageName());

    @Test
    void untrustedTypeIsAConversionFailure() {
        final MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader(DefaultJacksonJavaTypeMapper.DEFAULT_CLASSID_FIELD_NAME, "org.example.NotTrusted");

        assertThatThrownBy(() -> converter.fromMessage(
                new Message("{}".getBytes(StandardCharsets.UTF_8), properties)))
                .isInstanceOf(MessageConversionException.class)
                .hasCauseInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not in the trusted packages");
    }

    @Test
    void trustedTypeRoundTrips() {
        final IngestionJobStarted event =
                IngestionJobStarted.record(IngestionJobId.generate(), DocumentId.generate(),
                        KnowledgeBaseId.generate());

        assertThat(converter.fromMessage(converter.toMessage(event, new MessageProperties()))).isEqualTo(event);
    }
}
