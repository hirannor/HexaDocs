package io.github.hirannor.hexadocs.adapter.ai.receipt;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ExtractedReceipt;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ReceiptExtractor;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Extracts a receipt's printed values with the chat model, using Spring AI structured output: the JSON schema of
 * {@link ReceiptExtractionOutput} is sent with the prompt, and the answer is converted back with the same
 * {@link BeanOutputConverter}. The prompt asks for printed values only and never for calculations.
 * <p>
 * The output is parsed strictly. Output that is not JSON of that structure, an invalid date, time or currency code,
 * or an entry without its required value fails the extraction with a message saying what was wrong, instead of
 * storing a guess. A purchase date whose day and month order the receipt leaves open is not stored as one reading:
 * {@link PurchaseDateOrderCheck} settles it from the receipt text or makes it {@code null}. A receipt text longer
 * than the configured maximum fails too, rather than being cut. Failures of the model call itself are not caught, so
 * the pipeline stage fails.
 */
@Component
class SpringAiReceiptExtractor implements ReceiptExtractor {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiReceiptExtractor.class);

    private static final Pattern REASONING_PATTERN = Pattern.compile("(?is)<think>.*?</think>");

    private final ChatClient chatClient;
    private final PromptProvider promptProvider;
    private final SpringAiConfigurationProperties.ReceiptExtractorProperties properties;
    private final BeanOutputConverter<ReceiptExtractionOutput> converter;
    private final PurchaseDateOrderCheck purchaseDateOrderCheck;

    SpringAiReceiptExtractor(final ChatClient chatClient, final PromptProvider promptProvider,
                             final SpringAiConfigurationProperties properties) {
        this.chatClient = chatClient;
        this.promptProvider = promptProvider;
        this.properties = properties.receiptExtractor();
        this.converter = new BeanOutputConverter<>(ReceiptExtractionOutput.class);
        this.purchaseDateOrderCheck = new PurchaseDateOrderCheck();
    }

    @Override
    public ExtractedReceipt extract(final String text) {
        if (text.length() > properties.maxInputCharacters()) {
            throw new IllegalArgumentException("Receipt text has " + text.length()
                    + " characters, more than the receipt extractor's maximum of "
                    + properties.maxInputCharacters());
        }

        final String systemPrompt = promptProvider.get(PromptType.RECEIPT_EXTRACTOR_SYSTEM);
        final String userPrompt = promptProvider.get(PromptType.RECEIPT_EXTRACTOR_USER)
                .formatted(text, converter.getFormat());

        final String output = chatClient.prompt()
                .options(ChatOptions.builder().temperature(properties.temperature())
                        .maxTokens(properties.maxTokens()).model(properties.model()))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();

        LOGGER.trace("Receipt extraction output | raw={}", output);

        final ExtractedReceipt receipt = toReceipt(parse(output), text);

        LOGGER.debug("Receipt extraction output parsed | inputCharacters={} | lineItems={} | adjustments={} | "
                        + "taxes={}", text.length(), receipt.lineItems().size(), receipt.adjustments().size(),
                receipt.taxes().size());

        return receipt;
    }

    private ReceiptExtractionOutput parse(final String output) {
        if (output == null || output.isBlank()) {
            throw new IllegalStateException("Receipt extraction returned no output");
        }

        final String json = REASONING_PATTERN.matcher(output).replaceAll("").strip();

        final ReceiptExtractionOutput parsed;

        try {
            parsed = converter.convert(json);
        } catch (final RuntimeException e) {
            throw new IllegalStateException("Receipt extraction output is not valid receipt JSON: " + e.getMessage(),
                    e);
        }

        if (parsed == null) {
            throw new IllegalStateException("Receipt extraction output is not valid receipt JSON: null");
        }

        return parsed;
    }

    private ExtractedReceipt toReceipt(final ReceiptExtractionOutput output, final String text) {
        return new ExtractedReceipt(textOrNull(output.merchantName()), purchaseDate(output.purchaseDate(), text),
                time(output.purchaseTime()), currency(output.currency()),
                entries(output.lineItems(), "line item", SpringAiReceiptExtractor::lineItem),
                entries(output.adjustments(), "adjustment", SpringAiReceiptExtractor::adjustment),
                entries(output.taxes(), "tax", SpringAiReceiptExtractor::tax), output.total());
    }

    private static ReceiptLineItem lineItem(final ReceiptExtractionOutput.LineItem item) {
        final String description = textOrNull(item.description());

        if (description == null) {
            throw new IllegalStateException("Receipt extraction returned a line item without a description");
        }

        return ReceiptLineItem.of(description, item.quantity(), item.unitPrice(), item.discount(), item.lineTotal());
    }

    private static ReceiptAdjustment adjustment(final ReceiptExtractionOutput.Adjustment adjustment) {
        if (adjustment.amount() == null) {
            throw new IllegalStateException("Receipt extraction returned an adjustment without an amount");
        }

        return ReceiptAdjustment.of(textOrNull(adjustment.description()), adjustment.amount());
    }

    private static ReceiptTax tax(final ReceiptExtractionOutput.Tax tax) {
        if (tax.amount() == null) {
            throw new IllegalStateException("Receipt extraction returned a tax line without an amount");
        }

        return ReceiptTax.of(textOrNull(tax.label()), tax.rate(), tax.amount());
    }

    private static <A, B> List<B> entries(final List<A> entries, final String kind, final Function<A, B> mapper) {
        if (entries == null) {
            return List.of();
        }

        if (entries.stream().anyMatch(Objects::isNull)) {
            throw new IllegalStateException("Receipt extraction returned an empty " + kind + " entry");
        }

        return entries.stream().map(mapper).toList();
    }

    private LocalDate purchaseDate(final String value, final String text) {
        final LocalDate extracted = date(value);
        final LocalDate checked = purchaseDateOrderCheck.apply(extracted, text);

        if (!Objects.equals(extracted, checked)) {
            LOGGER.debug("Receipt purchase date order checked | extracted={} | stored={}", extracted, checked);
        }

        return checked;
    }

    private static LocalDate date(final String value) {
        final String date = textOrNull(value);

        if (date == null) {
            return null;
        }

        try {
            return LocalDate.parse(date);
        } catch (final DateTimeParseException e) {
            throw new IllegalStateException("Receipt extraction returned an invalid purchase date: " + date, e);
        }
    }

    private static LocalTime time(final String value) {
        final String time = textOrNull(value);

        if (time == null) {
            return null;
        }

        try {
            return LocalTime.parse(time);
        } catch (final DateTimeParseException e) {
            throw new IllegalStateException("Receipt extraction returned an invalid purchase time: " + time, e);
        }
    }

    private static Currency currency(final String value) {
        final String code = textOrNull(value);

        if (code == null) {
            return null;
        }

        try {
            return Currency.getInstance(code.toUpperCase(Locale.ROOT));
        } catch (final IllegalArgumentException e) {
            throw new IllegalStateException("Receipt extraction returned an invalid currency code: " + code, e);
        }
    }

    private static String textOrNull(final String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
