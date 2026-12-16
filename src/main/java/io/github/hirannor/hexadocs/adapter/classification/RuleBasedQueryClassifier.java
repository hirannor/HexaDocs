package io.github.hirannor.hexadocs.adapter.classification;

import io.github.hirannor.hexadocs.application.chat.port.query.classifier.QueryClassifier;
import io.github.hirannor.hexadocs.application.chat.port.query.classifier.QueryType;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
class RuleBasedQueryClassifier implements QueryClassifier {

    private static final Pattern DOCUMENT_SUMMARY_PATTERN = Pattern.compile("""
            \\b(
                (summarize|summarise|describe)\\s+(this|the|entire|whole|full)\\s+
                    ((entire|whole|full)\\s+)?document|
                (summary|overview)\\s+of\\s+(this|the)\\s+((entire|whole|full)\\s+)?document|
                what\\s+is\\s+(this|the)\\s+document\\s+about|
                explain\\s+the\\s+(main|key|important)\\s+(points|ideas)|
                (summarize|summarise)\\s+(everything|all)|
                throughout\\s+the\\s+document|
                across\\s+the\\s+document
            )\\b
            """, Pattern.CASE_INSENSITIVE | Pattern.COMMENTS);

    private static final Pattern GENERAL_SUMMARY_PATTERN = Pattern.compile("""
            ^\\s*(
                (please\\s+)?(summarize|summarise)|
                (please\\s+)?(give|provide)\\s+(me\\s+)?(a\\s+)?(summary|overview)
            )\\s*[.!?]?\\s*$
            """, Pattern.CASE_INSENSITIVE | Pattern.COMMENTS);

    private static final Pattern COMPREHENSIVE_REQUEST_PATTERN = Pattern.compile("""
            \\b(
                (list|identify|extract|collect|enumerate|describe|explain)\\s+
                    (all|every)|
                (create|generate|provide|prepare|give)\\s+
                    (me\\s+)?(a\\s+)?(complete|comprehensive|exhaustive|full)|
                (all|every)\\s+(sections|chapters|pages)|
                (entire|whole|full)\\s+document
            )\\b
            """, Pattern.CASE_INSENSITIVE | Pattern.COMMENTS);

    @Override
    public QueryType classify(final String question) {
        if (DOCUMENT_SUMMARY_PATTERN.matcher(question).find()
                || GENERAL_SUMMARY_PATTERN.matcher(question).matches()
                || COMPREHENSIVE_REQUEST_PATTERN.matcher(question).find()) {
            return QueryType.DOCUMENT_WIDE;
        }

        return QueryType.SPECIFIC;
    }
}