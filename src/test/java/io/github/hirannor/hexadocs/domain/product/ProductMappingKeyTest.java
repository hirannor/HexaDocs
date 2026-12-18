package io.github.hirannor.hexadocs.domain.product;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductMappingKeyTest {

    @Test
    void letterCaseAndWhitespaceAreNormalized() {
        final ProductMappingKey key = ProductMappingKey.of("  Milk\t 1L \n", " LIDL   Kft. ");

        assertThat(key).isEqualTo(new ProductMappingKey("milk 1l", "lidl kft."));
    }

    @Test
    void unicodeWhitespaceCountsAsWhitespace() {
        // No-break space (U+00A0) and em space (U+2003)
        assertThat(ProductMappingKey.of("\u00A0TEJ\u20032,8%\u00A0", null).printedName()).isEqualTo("tej 2,8%");
    }

    @Test
    void punctuationDigitsAndAccentsAreKept() {
        assertThat(ProductMappingKey.of("JAR MOSOGATÓ 450ML.", null).printedName()).isEqualTo("jar mosogató 450ml.");
    }

    @Test
    void lowerCasingIsLocaleIndependent() {
        // In a Turkish locale "I" would become a dotless "ı"
        assertThat(ProductMappingKey.of("TITLE I", null).printedName()).isEqualTo("title i");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\u00A0"})
    void blankMerchantMeansAnyMerchant(final String merchant) {
        final ProductMappingKey key = ProductMappingKey.of("MILK", merchant);

        assertThat(key.merchant()).isNull();
        assertThat(key.anyMerchant()).isTrue();
    }

    @Test
    void withoutMerchantKeepsThePrintedName() {
        assertThat(ProductMappingKey.of("MILK", "SHOP").withoutMerchant())
                .isEqualTo(ProductMappingKey.forAnyMerchant("milk"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void blankPrintedNameIsRejected(final String printedName) {
        assertThatThrownBy(() -> ProductMappingKey.of(printedName, "SHOP"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storedKeyMustAlreadyBeNormalized() {
        assertThatThrownBy(() -> ProductMappingKey.from("Milk", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProductMappingKey.from("milk", " shop")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProductMappingKey.from("milk", "")).isInstanceOf(IllegalArgumentException.class);
        assertThat(ProductMappingKey.from("milk 1l", "shop")).isEqualTo(ProductMappingKey.of("MILK 1L", "SHOP"));
    }
}
