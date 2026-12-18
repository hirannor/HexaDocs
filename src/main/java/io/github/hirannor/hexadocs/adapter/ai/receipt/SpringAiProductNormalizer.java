package io.github.hirannor.hexadocs.adapter.ai.receipt;

import io.github.hirannor.hexadocs.adapter.ai.SpringAiConfigurationProperties;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import io.github.hirannor.hexadocs.application.receipt.port.normalization.NormalizedProductName;
import io.github.hirannor.hexadocs.application.receipt.port.normalization.ProductNormalizer;
import io.github.hirannor.hexadocs.domain.product.ProductCategory;
import io.github.hirannor.hexadocs.domain.product.ProductCategoryCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Normalizes printed product names with the chat model, using Spring AI structured output: the JSON schema of
 * {@link ProductNormalizationOutput} is sent with the prompt, and the answer is converted back with the same
 * {@link BeanOutputConverter}. The printed names are numbered in the prompt, and the model answers each with its
 * number and a copy of the name.
 * <p>
 * The output is parsed strictly. Output that is not JSON of that structure, a missing, repeated or unexpected number,
 * a copied name that differs from the printed name (other than in letter case and spacing), or an entry without a
 * product name fails the normalization instead of guessing. A category code outside the given set is no failure: its
 * result has no category, so the caller can file it under {@code OTHER} without storing it as a mapping. Failures of
 * the model call itself are not caught, so the pipeline stage fails.
 */
@Component
class SpringAiProductNormalizer implements ProductNormalizer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SpringAiProductNormalizer.class);

    private static final Pattern REASONING_PATTERN = Pattern.compile("(?is)<think>.*?</think>");
    private static final Pattern WHITESPACE = Pattern.compile("(?U)\\s+");
    private static final String MERCHANT_NOT_PRINTED = "(not printed)";

    private final ChatClient chatClient;
    private final PromptProvider promptProvider;
    private final SpringAiConfigurationProperties.ProductNormalizerProperties properties;
    private final BeanOutputConverter<ProductNormalizationOutput> converter;

    SpringAiProductNormalizer(final ChatClient chatClient, final PromptProvider promptProvider,
                              final SpringAiConfigurationProperties properties) {
        this.chatClient = chatClient;
        this.promptProvider = promptProvider;
        this.properties = properties.productNormalizer();
        this.converter = new BeanOutputConverter<>(ProductNormalizationOutput.class);
    }

    @Override
    public List<NormalizedProductName> normalize(final String merchantName, final List<String> printedNames,
                                                 final List<ProductCategory> categories) {
        if (printedNames.isEmpty()) {
            throw new IllegalArgumentException("No printed product names to normalize");
        }

        final String systemPrompt = promptProvider.get(PromptType.PRODUCT_NORMALIZER_SYSTEM);
        final String userPrompt = promptProvider.get(PromptType.PRODUCT_NORMALIZER_USER).formatted(
                merchantName == null || merchantName.isBlank() ? MERCHANT_NOT_PRINTED : singleLine(merchantName),
                categories.stream().map(category -> category.code().value() + ": " + category.name())
                        .collect(Collectors.joining("\n")),
                IntStream.range(0, printedNames.size())
                        .mapToObj(index -> (index + 1) + ". " + singleLine(printedNames.get(index)))
                        .collect(Collectors.joining("\n")),
                converter.getFormat());

        final String output = chatClient.prompt()
                .options(ChatOptions.builder().temperature(properties.temperature())
                        .maxTokens(properties.maxTokens()).model(properties.model()))
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();

        LOGGER.trace("Product normalization output | raw={}", output);

        final List<NormalizedProductName> results = toResults(parse(output), printedNames,
                categories.stream().map(ProductCategory::code).collect(Collectors.toSet()));

        LOGGER.debug("Product normalization output parsed | names={} | outsideCategorySet={}", results.size(),
                results.stream().filter(result -> result.category() == null).count());

        return results;
    }

    private ProductNormalizationOutput parse(final String output) {
        if (output == null || output.isBlank()) {
            throw new IllegalStateException("Product normalization returned no output");
        }

        final String json = REASONING_PATTERN.matcher(output).replaceAll("").strip();

        final ProductNormalizationOutput parsed;

        try {
            parsed = converter.convert(json);
        } catch (final RuntimeException e) {
            throw new IllegalStateException("Product normalization output is not valid product JSON: "
                    + e.getMessage(), e);
        }

        if (parsed == null || parsed.products() == null) {
            throw new IllegalStateException("Product normalization output has no product list");
        }

        return parsed;
    }

    private static List<NormalizedProductName> toResults(final ProductNormalizationOutput output,
                                                         final List<String> printedNames,
                                                         final Set<ProductCategoryCode> categories) {
        final Map<Integer, ProductNormalizationOutput.Product> byIndex = new HashMap<>();

        for (final ProductNormalizationOutput.Product product : output.products()) {
            if (product == null || product.index() == null) {
                throw new IllegalStateException("Product normalization returned an entry without a number");
            }

            if (product.index() < 1 || product.index() > printedNames.size()) {
                throw new IllegalStateException("Product normalization returned an unexpected entry number: "
                        + product.index());
            }

            if (byIndex.put(product.index(), product) != null) {
                throw new IllegalStateException("Product normalization returned entry number " + product.index()
                        + " more than once");
            }
        }

        return IntStream.rangeClosed(1, printedNames.size()).mapToObj(index -> {
            final String printedName = printedNames.get(index - 1);
            final ProductNormalizationOutput.Product product = byIndex.get(index);

            if (product == null) {
                throw new IllegalStateException("Product normalization returned no entry for number " + index
                        + ": " + printedName);
            }

            if (!comparable(printedName).equals(comparable(product.printedName()))) {
                throw new IllegalStateException("Product normalization entry number " + index
                        + " names a different printed name: expected '" + printedName + "', got '"
                        + product.printedName() + "'");
            }

            if (product.productName() == null || product.productName().isBlank()) {
                throw new IllegalStateException("Product normalization returned no product name for: "
                        + printedName);
            }

            return new NormalizedProductName(printedName, product.productName().strip(),
                    category(product.category(), categories));
        }).toList();
    }

    private static ProductCategoryCode category(final String value, final Set<ProductCategoryCode> categories) {
        if (value == null || value.isBlank()) {
            return null;
        }

        final String code = value.strip().toUpperCase(Locale.ROOT);

        return categories.stream().filter(category -> category.value().equals(code)).findFirst().orElse(null);
    }

    private static String singleLine(final String value) {
        return WHITESPACE.matcher(value).replaceAll(" ").strip();
    }

    private static String comparable(final String value) {
        return value == null ? "" : singleLine(value).toLowerCase(Locale.ROOT);
    }
}
