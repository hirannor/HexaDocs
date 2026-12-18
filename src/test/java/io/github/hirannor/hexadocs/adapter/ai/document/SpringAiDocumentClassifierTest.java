package io.github.hirannor.hexadocs.adapter.ai.document;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.adapter.ai.prompt.ClasspathPromptProvider;
import io.github.hirannor.hexadocs.domain.document.DocumentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiDocumentClassifierTest {

    private static final int MAX_INPUT_CHARACTERS = 20;

    private ChatClient.ChatClientRequestSpec request;
    private ChatClient.CallResponseSpec response;
    private SpringAiDocumentClassifier classifier;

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
                null, null, new SpringAiConfigurationProperties.DocumentClassifierProperties("classifier-model", 0.0,
                8, MAX_INPUT_CHARACTERS), null, null);

        classifier = new SpringAiDocumentClassifier(chatClient, new ClasspathPromptProvider(), properties);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RECEIPT", "receipt", " Receipt\n", "\"RECEIPT\"", "RECEIPT.", "**RECEIPT**",
            "`RECEIPT`", "<think>Items, prices and a total.</think>\nRECEIPT"})
    void receiptAnswerIsRecognizedDespiteFormatting(final String output) {
        when(response.content()).thenReturn(output);

        assertThat(classifier.classify("SHOP LTD TOTAL 12.50")).isEqualTo(DocumentType.RECEIPT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GENERAL", "general.", " General "})
    void generalAnswerIsRecognized(final String output) {
        when(response.content()).thenReturn(output);

        assertThat(classifier.classify("Annual report")).isEqualTo(DocumentType.GENERAL);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "INVOICE", "UNKNOWN", "This document is a RECEIPT", "Answer: RECEIPT",
            "RECEIPT\nGENERAL", "RECEIPT or GENERAL", "RECEIPTS", "<think>RECEIPT</think>", "I am not sure"})
    void invalidOrUncertainOutputFallsBackToGeneral(final String output) {
        when(response.content()).thenReturn(output);

        assertThat(classifier.classify("SHOP LTD TOTAL 12.50")).isEqualTo(DocumentType.GENERAL);
    }

    @Test
    void onlyTheLeadingCharactersAreSentWithTheConfiguredOptions() {
        when(response.content()).thenReturn("GENERAL");
        final String text = "A".repeat(MAX_INPUT_CHARACTERS) + "TAIL-NOT-SENT";

        classifier.classify(text);

        final ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(request).user(user.capture());
        assertThat(user.getValue()).contains("A".repeat(MAX_INPUT_CHARACTERS)).doesNotContain("TAIL");

        final ArgumentCaptor<ChatOptions.Builder> options = ArgumentCaptor.forClass(ChatOptions.Builder.class);
        verify(request).options(options.capture());
        final ChatOptions sent = options.getValue().build();
        assertThat(sent.getModel()).isEqualTo("classifier-model");
        assertThat(sent.getTemperature()).isEqualTo(0.0);
        assertThat(sent.getMaxTokens()).isEqualTo(8);

        verify(request).system(new ClasspathPromptProvider()
                .get(io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType.DOCUMENT_CLASSIFIER_SYSTEM));
    }

    @Test
    void modelFailureIsNotSwallowed() {
        when(request.call()).thenThrow(new IllegalStateException("Connection refused"));

        assertThatThrownBy(() -> classifier.classify("SHOP LTD TOTAL 12.50"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Connection refused");
    }

    @Test
    void invalidPropertiesAreRejected() {
        assertThatThrownBy(() -> new SpringAiConfigurationProperties.DocumentClassifierProperties(" ", 0.0, 8, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpringAiConfigurationProperties.DocumentClassifierProperties("m", -0.1, 8, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpringAiConfigurationProperties.DocumentClassifierProperties("m", 0.0, 0, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SpringAiConfigurationProperties.DocumentClassifierProperties("m", 0.0, 8, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
