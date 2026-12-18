package io.github.hirannor.hexadocs.domain.receipt;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentFingerprintTest {

    @Test
    void fingerprintIsTheLowerCaseHexSha256OfTheContent() {
        // FIPS 180-2 test vectors
        assertThat(ContentFingerprint.of("abc".getBytes(StandardCharsets.US_ASCII)).value())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(ContentFingerprint.of(new byte[0]).value())
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void identicalContentHasTheSameFingerprintAndAnyChangeAnotherOne() {
        assertThat(ContentFingerprint.of(new byte[]{1, 2, 3})).isEqualTo(ContentFingerprint.of(new byte[]{1, 2, 3}));
        assertThat(ContentFingerprint.of(new byte[]{1, 2, 3})).isNotEqualTo(ContentFingerprint.of(new byte[]{1, 2, 4}));
    }

    @Test
    void storedValueIsRestoredAsItIs() {
        final String placeholder = "legacy:" + ReceiptId.generate().asText();

        assertThat(ContentFingerprint.from(placeholder).value()).isEqualTo(placeholder);
    }

    @Test
    void valueMustBePresentAndFitTheColumn() {
        assertThatThrownBy(() -> ContentFingerprint.from(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContentFingerprint.from(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContentFingerprint.from("a".repeat(65))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ContentFingerprint.of(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
