package io.github.hirannor.hexadocs.adapter.ai.prompt;

import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptProvider;
import io.github.hirannor.hexadocs.application.chat.port.prompt.PromptType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

/**
 * Loads chat, document classification, receipt extraction and product normalization prompts from the application
 * classpath.
 * <p>
 * Public so that the tests of the document and receipt adapters can assert against the real prompts.
 */
@Component
public class ClasspathPromptProvider implements PromptProvider {

    private static final Map<PromptType, String> PROMPT_PATHS = createPromptPaths();

    private final Map<PromptType, String> prompts;

    public ClasspathPromptProvider() {
        prompts = loadPrompts();
    }

    @Override
    public String get(final PromptType promptType) {
        final String prompt = prompts.get(promptType);

        if (prompt == null) {
            throw new IllegalArgumentException("No prompt registered for type: " + promptType);
        }

        return prompt;
    }

    private Map<PromptType, String> loadPrompts() {
        final Map<PromptType, String> loadedPrompts = new EnumMap<>(PromptType.class);

        PROMPT_PATHS.forEach((promptType, path) -> loadedPrompts.put(promptType, load(path)));

        return Map.copyOf(loadedPrompts);
    }

    private String load(final String path) {
        try {
            final ClassPathResource resource = new ClassPathResource(path);

            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load prompt: " + path, exception);
        }
    }

    private static Map<PromptType, String> createPromptPaths() {
        final Map<PromptType, String> paths = new EnumMap<>(PromptType.class);

        paths.put(PromptType.SYSTEM, "prompts/chat/system.txt");
        paths.put(PromptType.SPECIFIC_QUESTION, "prompts/chat/specific-question.txt");
        paths.put(PromptType.DOCUMENT_ANALYSIS, "prompts/chat/document-analysis.txt");
        paths.put(PromptType.DOCUMENT_WIDE, "prompts/chat/document-wide.txt");

        paths.put(PromptType.QUERY_REWRITER_SYSTEM, "prompts/chat/query-rewriter/system.txt");
        paths.put(PromptType.QUERY_REWRITER_USER, "prompts/chat/query-rewriter/user.txt");

        paths.put(PromptType.DOCUMENT_CLASSIFIER_SYSTEM, "prompts/document-classifier/system.txt");
        paths.put(PromptType.DOCUMENT_CLASSIFIER_USER, "prompts/document-classifier/user.txt");

        paths.put(PromptType.RECEIPT_EXTRACTOR_SYSTEM, "prompts/receipt-extractor/system.txt");
        paths.put(PromptType.RECEIPT_EXTRACTOR_USER, "prompts/receipt-extractor/user.txt");

        paths.put(PromptType.PRODUCT_NORMALIZER_SYSTEM, "prompts/product-normalizer/system.txt");
        paths.put(PromptType.PRODUCT_NORMALIZER_USER, "prompts/product-normalizer/user.txt");

        return Map.copyOf(paths);
    }
}