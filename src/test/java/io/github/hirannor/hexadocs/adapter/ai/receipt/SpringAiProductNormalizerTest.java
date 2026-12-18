package io.github.hirannor.hexadocs.adapter.ai.receipt;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.adapter.ai.prompt.ClasspathPromptProvider;
import io.github.hirannor.hexadocs.application.receipt.port.normalization.NormalizedProductName;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpringAiProductNormalizerTest {

    private static final ProductCategoryCode FOOD = ProductCategoryCode.of("FOOD");
    private static final ProductCategoryCode HOUSEHOLD = ProductCategoryCode.of("HOUSEHOLD");

    private static final List<ProductCategory> CATEGORIES = List.of(ProductCategory.of(FOOD, "Food"),
            ProductCategory.of(HOUSEHOLD, "Household and cleaning supplies"),
            ProductCategory.of(ProductCategoryCode.OTHER, "Other"));

    private static final List<String> NAMES = List.of("TEJ 2,8% 1L", "JAR MOSOGATO");

    private ChatClient.ChatClientRequestSpec request;
    private ChatClient.CallResponseSpec response;
    private SpringAiProductNormalizer normalizer;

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
                null, null, null, null,
                new SpringAiConfigurationProperties.ProductNormalizerProperties("normalizer-model", 0.0, 4096));

        normalizer = new SpringAiProductNormalizer(chatClient, new ClasspathPromptProvider(), properties);
    }

    @Test
    void eachPrintedNameGetsItsProductAndCategoryInTheRequestedOrder() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": " Dish soap ", "category": "HOUSEHOLD"},
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"}
                ]}
                """);

        final List<NormalizedProductName> results = normalizer.normalize("SHOP LTD", NAMES, CATEGORIES);

        assertThat(results).containsExactly(
                new NormalizedProductName("TEJ 2,8% 1L", "Milk", FOOD),
                new NormalizedProductName("JAR MOSOGATO", "Dish soap", HOUSEHOLD));
    }

    @Test
    void promptListsTheMerchantTheCategoriesAndTheNumberedNames() {
        when(response.content()).thenReturn(valid());

        normalizer.normalize("SHOP   LTD", NAMES, CATEGORIES);

        final ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(request).user(user.capture());
        assertThat(user.getValue())
                .contains("<merchant>\nSHOP LTD\n</merchant>")
                .contains("FOOD: Food\nHOUSEHOLD: Household and cleaning supplies\nOTHER: Other")
                .contains("1. TEJ 2,8% 1L\n2. JAR MOSOGATO")
                .contains("\"products\"");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void merchantThatIsNotPrintedIsSaidSo(final String merchant) {
        when(response.content()).thenReturn(valid());

        normalizer.normalize(merchant, NAMES, CATEGORIES);

        final ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(request).user(user.capture());
        assertThat(user.getValue()).contains("<merchant>\n(not printed)\n</merchant>");
    }

    @Test
    void explicitOtherIsAValidCategory() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "OTHER"},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "household"}
                ]}
                """);

        assertThat(normalizer.normalize(null, NAMES, CATEGORIES)).extracting(NormalizedProductName::category)
                .containsExactly(ProductCategoryCode.OTHER, HOUSEHOLD);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DAIRY", "Food and drinks", "\"\""})
    void categoryOutsideTheSetHasNoCategory(final String category) {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": CATEGORY},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"}
                ]}
                """.replace("CATEGORY", category.startsWith("\"") ? category : "\"" + category + "\""));

        assertThat(normalizer.normalize(null, NAMES, CATEGORIES)).extracting(NormalizedProductName::category)
                .containsExactly(null, HOUSEHOLD);
    }

    @Test
    void copiedNameMayDifferInLetterCaseAndSpacingOnly() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "tej  2,8% 1l", "productName": "Milk", "category": "FOOD"},
                  {"index": 2, "printedName": "JAR MOSOGATO ", "productName": "Dish soap", "category": "HOUSEHOLD"}
                ]}
                """);

        assertThat(normalizer.normalize(null, NAMES, CATEGORIES)).extracting(NormalizedProductName::printedName)
                .containsExactlyElementsOf(NAMES);
    }

    @Test
    void reasoningAndMarkdownFencesAroundTheJsonAreIgnored() {
        when(response.content()).thenReturn("<think>Milk and soap.</think>\n```json\n" + valid() + "\n```");

        assertThat(normalizer.normalize(null, NAMES, CATEGORIES)).hasSize(2);
    }

    @Test
    void missingEntryFails() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"}
                ]}
                """);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization returned no entry for number 2: JAR MOSOGATO");
    }

    @Test
    void repeatedEntryFails() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"},
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"}
                ]}
                """);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization returned entry number 1 more than once");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3, -1})
    void unexpectedEntryFails(final int index) {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"},
                  {"index": INDEX, "printedName": "BREAD", "productName": "Bread", "category": "FOOD"}
                ]}
                """.replace("INDEX", String.valueOf(index)));

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization returned an unexpected entry number: " + index);
    }

    @Test
    void entryWithoutANumberFails() {
        when(response.content()).thenReturn("""
                {"products": [{"printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"}]}
                """);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization returned an entry without a number");
    }

    @Test
    void entryForADifferentPrintedNameFails() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"},
                  {"index": 2, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"}
                ]}
                """);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization entry number 1 names a different printed name: expected "
                        + "'TEJ 2,8% 1L', got 'JAR MOSOGATO'");
    }

    @Test
    void entryWithoutAProductNameFails() {
        when(response.content()).thenReturn("""
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": " ", "category": "FOOD"},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"}
                ]}
                """);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Product normalization returned no product name for: TEJ 2,8% 1L");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not json", "{\"products\": null}", "{}"})
    void outputThatIsNotAProductListFails(final String output) {
        when(response.content()).thenReturn(output);

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Product normalization");
    }

    @Test
    void modelCallFailureIsNotCaught() {
        when(request.call()).thenThrow(new IllegalStateException("connection refused"));

        assertThatThrownBy(() -> normalizer.normalize(null, NAMES, CATEGORIES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("connection refused");
    }

    @Test
    void noNamesIsRejectedWithoutAModelCall() {
        assertThatThrownBy(() -> normalizer.normalize(null, List.of(), CATEGORIES))
                .isInstanceOf(IllegalArgumentException.class);
        verify(request, never()).call();
    }

    private static String valid() {
        return """
                {"products": [
                  {"index": 1, "printedName": "TEJ 2,8% 1L", "productName": "Milk", "category": "FOOD"},
                  {"index": 2, "printedName": "JAR MOSOGATO", "productName": "Dish soap", "category": "HOUSEHOLD"}
                ]}
                """;
    }
}
