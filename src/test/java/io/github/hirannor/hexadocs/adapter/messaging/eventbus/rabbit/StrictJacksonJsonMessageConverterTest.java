package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import io.github.hirannor.hexadocs.application.receipt.service.ReceiptExtracted;
import io.github.hirannor.hexadocs.domain.document.DocumentId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobId;
import io.github.hirannor.hexadocs.domain.ingestionjob.IngestionJobStarted;
import io.github.hirannor.hexadocs.domain.knowledgebase.KnowledgeBaseId;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptDuplicateStatus;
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

    @Test
    void receiptExtractedRoundTripsWithItsDuplicateStatus() {
        final StrictJacksonJsonMessageConverter receiptConverter =
                new StrictJacksonJsonMessageConverter(ReceiptExtracted.class.getPackageName());
        final ReceiptExtracted event = ReceiptExtracted.record(IngestionJobId.generate(), DocumentId.generate(),
                KnowledgeBaseId.generate(), ReceiptDuplicateStatus.CONFIRMED);

        assertThat(receiptConverter.fromMessage(receiptConverter.toMessage(event, new MessageProperties())))
                .isEqualTo(event);
    }

    @Test
    void receiptExtractedRecordedWithoutADuplicateStatusIsReadWithNone() {
        final StrictJacksonJsonMessageConverter receiptConverter =
                new StrictJacksonJsonMessageConverter(ReceiptExtracted.class.getPackageName());
        final ReceiptExtracted current = ReceiptExtracted.record(IngestionJobId.generate(), DocumentId.generate(),
                KnowledgeBaseId.generate(), ReceiptDuplicateStatus.UNIQUE);
        final Message written = receiptConverter.toMessage(current, new MessageProperties());
        final String legacyBody = new String(written.getBody(), StandardCharsets.UTF_8)
                .replace(",\"duplicateStatus\":\"UNIQUE\"", "");

        final Object read = receiptConverter.fromMessage(
                new Message(legacyBody.getBytes(StandardCharsets.UTF_8), written.getMessageProperties()));

        assertThat(legacyBody).doesNotContain("duplicateStatus");
        assertThat(read).isInstanceOfSatisfying(ReceiptExtracted.class, event -> {
            assertThat(event.ingestionJobId()).isEqualTo(current.ingestionJobId());
            assertThat(event.duplicateStatus()).isNull();
        });
    }
}
