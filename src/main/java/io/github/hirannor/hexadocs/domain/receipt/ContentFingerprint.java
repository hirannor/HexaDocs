package io.github.hirannor.hexadocs.domain.receipt;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Identifies the exact bytes of the file a receipt was extracted from: the lower-case hex SHA-256 of the file. Two
 * files have the same fingerprint only if their content is identical, so a re-saved, re-scanned or re-photographed
 * receipt has a different one.
 * <p>
 * A stored value is restored as it is. A receipt stored before duplicate detection existed carries a placeholder
 * that is not a SHA-256 digest and therefore never equals the fingerprint of a file.
 *
 * @param value the fingerprint, at most 64 characters
 */
public record ContentFingerprint(String value) {

    private static final String ALGORITHM = "SHA-256";
    private static final int MAX_LENGTH = 64;

    public ContentFingerprint {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Content fingerprint can't be null or blank");
        }

        if (value.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("Content fingerprint can't be longer than " + MAX_LENGTH
                    + " characters: " + value.length());
        }
    }

    /**
     * Computes the fingerprint of a file's content.
     *
     * @param content the file's bytes
     */
    public static ContentFingerprint of(final byte[] content) {
        if (content == null) {
            throw new IllegalArgumentException("Content to fingerprint can't be null");
        }

        try {
            return new ContentFingerprint(HexFormat.of().formatHex(MessageDigest.getInstance(ALGORITHM)
                    .digest(content)));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(ALGORITHM + " is not available", e);
        }
    }

    /**
     * Restores a stored fingerprint.
     */
    public static ContentFingerprint from(final String value) {
        return new ContentFingerprint(value);
    }
}
