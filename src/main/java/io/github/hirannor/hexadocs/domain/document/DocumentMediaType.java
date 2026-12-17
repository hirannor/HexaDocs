package io.github.hirannor.hexadocs.domain.document;

import java.util.Locale;

/**
 * The media type of a document's content, for example {@code application/pdf}. It describes how the bytes are
 * encoded and is independent of what the document is about.
 *
 * @param value the normalized {@code type/subtype}, lower case and without parameters
 */
public record DocumentMediaType(String value) {
    public static final DocumentMediaType PDF = new DocumentMediaType("application/pdf");
    public static final DocumentMediaType JPEG = new DocumentMediaType("image/jpeg");
    public static final DocumentMediaType PNG = new DocumentMediaType("image/png");

    public DocumentMediaType {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Media type is required");
        }

        value = normalize(value);

        if (value.indexOf('/') <= 0 || value.indexOf('/') == value.length() - 1) {
            throw new IllegalArgumentException("Invalid media type: " + value);
        }
    }

    public static DocumentMediaType of(final String value) {
        return new DocumentMediaType(value);
    }

    private static String normalize(final String value) {
        final int parameters = value.indexOf(';');
        final String withoutParameters = parameters < 0 ? value : value.substring(0, parameters);

        return withoutParameters.trim().toLowerCase(Locale.ROOT);
    }
}
