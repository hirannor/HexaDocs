package io.github.hirannor.hexadocs.adapter.ai.receipt;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.adapter.ai.prompt.ClasspathPromptProvider;
import io.github.hirannor.hexadocs.application.receipt.port.extraction.ExtractedReceipt;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptAdjustment;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptLineItem;
import io.github.hirannor.hexadocs.domain.receipt.ReceiptTax;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiReceiptExtractorTest {

    private static final int MAX_INPUT_CHARACTERS = 200;

    private static final String FULL_RECEIPT = """
            {
              "merchantName": " SHOP LTD ",
              "purchaseDate": "2026-12-17",
              "purchaseTime": "22:52:41",
              "currency": "huf",
              "lineItems": [
                {"description": "MILK 1L", "quantity": 2, "unitPrice": 349.90, "discount": null, "lineTotal": 699.80},
                {"description": "BREAD", "quantity": null, "unitPrice": null, "discount": -100, "lineTotal": 500}
              ],
              "adjustments": [{"description": "COUPON", "amount": -50}],
              "taxes": [{"label": "A", "rate": 27, "amount": 244.13}],
              "total": 1149.80
            }
            """;

    private ChatClient.ChatClientRequestSpec request;
    private ChatClient.CallResponseSpec response;
    private SpringAiReceiptExtractor extractor;

    @BeforeEach
    void setUp() {
        final ChatClient chatClient = mock(ChatClient.class);
        request = mock(ChatClient.ChatClientRequestSpec.class);
        response = mock(ChatClient.CallResponseSpec.class);

        when(chatClient.prompt()).thenReturn(request);
        when(request.options(any(ChatOptions.Builder.class))).thenReturn(request);
        when(request.system(anyString())).thenReturn(request);
        when(request.user(anyString())).thenReturn(request);
        when(request.call()).thenReturn(response);

        final SpringAiConfigurationProperties properties = new SpringAiConfigurationProperties("spring-ai", null,
                null, null, null, new SpringAiConfigurationProperties.ReceiptExtractorProperties("extractor-model",
                0.0, 2048, MAX_INPUT_CHARACTERS), null);

        extractor = new SpringAiReceiptExtractor(chatClient, new ClasspathPromptProvider(), properties);
    }

    @Test
    void printedValuesAreTakenExactlyAsReturned() {
        when(response.content()).thenReturn(FULL_RECEIPT);

        final ExtractedReceipt receipt = extractor.extract("SHOP LTD ...");

        assertThat(receipt.merchantName()).isEqualTo("SHOP LTD");
        assertThat(receipt.purchaseDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(receipt.purchaseTime()).isEqualTo(LocalTime.of(22, 52, 41));
        assertThat(receipt.currency()).isEqualTo(Currency.getInstance("HUF"));
        assertThat(receipt.lineItems()).containsExactly(
                ReceiptLineItem.of("MILK 1L", new BigDecimal("2"), new BigDecimal("349.90"), null,
                        new BigDecimal("699.80")),
                ReceiptLineItem.of("BREAD", null, null, new BigDecimal("-100"), new BigDecimal("500")));
        assertThat(receipt.adjustments()).containsExactly(ReceiptAdjustment.of("COUPON", new BigDecimal("-50")));
        assertThat(receipt.taxes()).containsExactly(ReceiptTax.of("A", new BigDecimal("27"),
                new BigDecimal("244.13")));
        assertThat(receipt.total()).isEqualTo(new BigDecimal("1149.80"));
    }

    @Test
    void reasoningAndMarkdownFencesAroundTheJsonAreIgnored() {
        when(response.content()).thenReturn("<think>Lines and a total.</think>\n```json\n" + FULL_RECEIPT + "\n```");

        assertThat(extractor.extract("text").total()).isEqualTo(new BigDecimal("1149.80"));
    }

    @Test
    void valuesThatAreNotPrintedStayNull() {
        when(response.content()).thenReturn("""
                {"merchantName": null, "purchaseDate": "", "purchaseTime": null, "currency": null,
                 "lineItems": null, "adjustments": [], "taxes": null, "total": 100.00}
                """);

        final ExtractedReceipt receipt = extractor.extract("TOTAL 100.00");

        assertThat(receipt.merchantName()).isNull();
        assertThat(receipt.purchaseDate()).isNull();
        assertThat(receipt.purchaseTime()).isNull();
        assertThat(receipt.currency()).isNull();
        assertThat(receipt.lineItems()).isEmpty();
        assertThat(receipt.adjustments()).isEmpty();
        assertThat(receipt.taxes()).isEmpty();
        assertThat(receipt.total()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    void theReceiptTextAndTheJsonSchemaAreSentWithTheConfiguredOptions() {
        when(response.content()).thenReturn(FULL_RECEIPT);

        extractor.extract("SHOP LTD TOTAL 1149.80");

        final ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(request).user(user.capture());
        assertThat(user.getValue()).contains("<receipt>\nSHOP LTD TOTAL 1149.80\n</receipt>")
                .contains("\"lineItems\"").contains("\"unitPrice\"");

        final ArgumentCaptor<ChatOptions.Builder> options = ArgumentCaptor.forClass(ChatOptions.Builder.class);
        verify(request).options(options.capture());
        final ChatOptions built = options.getValue().build();
        assertThat(built.getModel()).isEqualTo("extractor-model");
        assertThat(built.getMaxTokens()).isEqualTo(2048);
        assertThat(built.getTemperature()).isEqualTo(0.0);
    }

    @Test
    void tooLongTextFailsWithoutCallingTheModel() {
        assertThatThrownBy(() -> extractor.extract("A".repeat(MAX_INPUT_CHARACTERS + 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("more than the receipt extractor's maximum of " + MAX_INPUT_CHARACTERS);

        verify(request, never()).call();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "<think>no answer</think>"})
    void missingOutputFails(final String output) {
        when(response.content()).thenReturn(output);

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Receipt extraction");
    }

    @ParameterizedTest
    @ValueSource(strings = {"This is a receipt from SHOP LTD.", "{\"total\": \"one hundred\"}", "[1, 2]",
            "{\"lineItems\": {\"description\": \"MILK\"}}"})
    void outputThatIsNotReceiptJsonFails(final String output) {
        when(response.content()).thenReturn(output);

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Receipt extraction output is not valid receipt JSON");
    }

    @Test
    void invalidDateFails() {
        when(response.content()).thenReturn("{\"purchaseDate\": \"03/18/2026\", \"total\": 1}");

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Receipt extraction returned an invalid purchase date: 03/18/2026");
    }

    @Test
    void invalidTimeFails() {
        when(response.content()).thenReturn("{\"purchaseTime\": \"10:52 PM\", \"total\": 1}");

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Receipt extraction returned an invalid purchase time: 10:52 PM");
    }

    @Test
    void invalidCurrencyFails() {
        when(response.content()).thenReturn("{\"currency\": \"Ft\", \"total\": 1}");

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Receipt extraction returned an invalid currency code: Ft");
    }

    @Test
    void lineItemWithoutDescriptionFails() {
        when(response.content()).thenReturn("{\"lineItems\": [{\"description\": \" \", \"lineTotal\": 1}]}");

        assertThatThrownBy(() -> extractor.extract("text")).isInstanceOf(IllegalStateException.class)
                .hasMessage("Receipt extraction returned a line item without a description");
    }

    @Test
    void adjustmentOrTaxWithoutAmountFails() {
        when(response.content()).thenReturn("{\"adjustments\": [{\"description\": \"COUPON\"}], \"total\": 1}");
        assertThatThrownBy(() -> extractor.extract("text"))
                .hasMessage("Receipt extraction returned an adjustment without an amount");

        when(response.content()).thenReturn("{\"taxes\": [{\"label\": \"A\", \"rate\": 27}], \"total\": 1}");
        assertThatThrownBy(() -> extractor.extract("text"))
                .hasMessage("Receipt extraction returned a tax line without an amount");
    }

    @Test
    void emptyEntryFails() {
        when(response.content()).thenReturn("{\"lineItems\": [null], \"total\": 1}");

        assertThatThrownBy(() -> extractor.extract("text"))
                .hasMessage("Receipt extraction returned an empty line item entry");
    }

    @Test
    void modelCallFailuresAreNotCaught() {
        when(request.call()).thenThrow(new IllegalStateException("connection refused"));

        assertThatThrownBy(() -> extractor.extract("text")).hasMessage("connection refused");
    }
}
