package io.github.hirannor.hexadocs.adapter.chunking.nlp;

import com.ibm.icu.text.BreakIterator;
import io.github.hirannor.hexadocs.application.document.port.chunking.Chunk;
import io.github.hirannor.hexadocs.application.document.port.chunking.ChunkText;
import io.github.hirannor.hexadocs.application.document.port.chunking.TextChunker;
import io.github.hirannor.hexadocs.domain.document.DocumentLanguage;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

@Component
class NlpTextChunker implements TextChunker {

    private static final int MAX_TOKENS = 250;
    private static final int OVERLAP_TOKENS = 40;
    private static final String PARAGRAPH_SEPARATOR_REGEX = "(\\r?\\n){2,}";

    private final JTokkitTokenCountEstimator tokenCountEstimator;
    private final Function<DocumentLanguage, Locale> languageToLocaleMapper;

    NlpTextChunker() {
        this.tokenCountEstimator = new JTokkitTokenCountEstimator();
        this.languageToLocaleMapper = new DocumentLanguageToLocaleMapper();
    }

    @Override
    public List<Chunk> chunk(final ChunkText command) {
        if (command.text() == null || command.text().isBlank()) {
            return List.of();
        }

        final Locale locale = languageToLocaleMapper.apply(command.language());
        final List<String> sentences = extractSentences(command.text(), locale);
        final List<String> segments = normalizeSentences(sentences);
        final List<Chunk> chunks = new ArrayList<>();

        int start = 0;
        int order = 0;

        while (start < segments.size()) {
            final ChunkWindow window = createChunkWindow(segments, start);
            final String content = String.join(" ", window.sentences());

            chunks.add(Chunk.of(command.document(), command.pageNumber(), content, order++, command.extractionMethod()));

            if (window.end() >= segments.size()) {
                break;
            }

            final int nextStart = calculateNextStart(segments, start, window.end());
            start = Math.max(start + 1, nextStart);
        }

        return chunks;
    }

    private List<String> normalizeSentences(final List<String> sentences) {
        final List<String> segments = new ArrayList<>();

        for (final String sentence : sentences) {
            if (countTokens(sentence) <= MAX_TOKENS) {
                segments.add(sentence);
            } else {
                segments.addAll(splitOversizedSentence(sentence));
            }
        }

        return segments;
    }

    private ChunkWindow createChunkWindow(final List<String> segments, final int start) {
        final List<String> buffer = new ArrayList<>();

        String content = "";
        int end = start;

        while (end < segments.size()) {
            final String segment = segments.get(end);
            final String candidate = content.isEmpty() ? segment : content + " " + segment;

            if (countTokens(candidate) > MAX_TOKENS) {
                break;
            }

            buffer.add(segment);
            content = candidate;
            end++;
        }

        if (buffer.isEmpty()) {
            throw new IllegalStateException("Unable to create chunk within token limit");
        }

        return new ChunkWindow(buffer, end);
    }

    private int calculateNextStart(final List<String> segments, final int start, final int end) {
        String overlap = "";
        int nextStart = end;

        for (int index = end - 1; index > start; index--) {
            final String segment = segments.get(index);
            final String candidate = overlap.isEmpty() ? segment : segment + " " + overlap;

            if (countTokens(candidate) > OVERLAP_TOKENS) {
                break;
            }

            if (end < segments.size() && countTokens(candidate + " " + segments.get(end)) > MAX_TOKENS) {
                break;
            }

            overlap = candidate;
            nextStart = index;
        }

        return nextStart;
    }

    private List<String> extractSentences(final String text, final Locale locale) {
        final BreakIterator iterator = BreakIterator.getSentenceInstance(locale);
        final List<String> sentences = new ArrayList<>();
        final String[] paragraphs = text.split(PARAGRAPH_SEPARATOR_REGEX);

        for (final String paragraph : paragraphs) {
            if (paragraph.isBlank()) {
                continue;
            }

            iterator.setText(paragraph);

            int start = iterator.first();

            for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
                final String sentence = paragraph.substring(start, end).trim();

                if (!sentence.isBlank()) {
                    sentences.add(sentence);
                }
            }
        }

        return sentences;
    }

    private List<String> splitOversizedSentence(final String sentence) {
        final List<String> segments = new ArrayList<>();
        final StringBuilder current = new StringBuilder();
        final String[] words = sentence.split("\\s+");

        for (final String word : words) {
            if (word.isBlank()) {
                continue;
            }

            if (countTokens(word) > MAX_TOKENS) {
                flush(current, segments);
                segments.addAll(splitOversizedWord(word));
                continue;
            }

            final String candidate = current.isEmpty() ? word : current + " " + word;

            if (countTokens(candidate) > MAX_TOKENS) {
                flush(current, segments);
            }

            if (!current.isEmpty()) {
                current.append(' ');
            }

            current.append(word);
        }

        flush(current, segments);

        return segments;
    }

    private List<String> splitOversizedWord(final String word) {
        final List<String> segments = new ArrayList<>();
        final StringBuilder current = new StringBuilder();

        for (int offset = 0; offset < word.length();) {
            final int codePoint = word.codePointAt(offset);
            final String character = new String(Character.toChars(codePoint));
            final String candidate = current + character;

            if (countTokens(candidate) > MAX_TOKENS) {
                flush(current, segments);
            }

            current.appendCodePoint(codePoint);
            offset += Character.charCount(codePoint);
        }

        flush(current, segments);

        return segments;
    }

    private void flush(final StringBuilder buffer, final List<String> segments) {
        if (buffer.isEmpty()) {
            return;
        }

        segments.add(buffer.toString());
        buffer.setLength(0);
    }

    private int countTokens(final String text) {
        return tokenCountEstimator.estimate(text);
    }
}