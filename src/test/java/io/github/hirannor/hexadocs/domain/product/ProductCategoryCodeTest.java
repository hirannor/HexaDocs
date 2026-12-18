package io.github.hirannor.hexadocs.domain.product;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductCategoryCodeTest {

    @ParameterizedTest
    @ValueSource(strings = {"FOOD", "PERSONAL_CARE", "OTHER"})
    void upperCaseCodesAreAccepted(final String value) {
        assertThat(ProductCategoryCode.of(value).value()).isEqualTo(value);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"food", "_FOOD", "FOOD ", "FOOD-1", "ABCDEFGHIJKLMNOPQRSTUVWXYZABCDEFG"})
    void otherValuesAreRejected(final String value) {
        assertThatThrownBy(() -> ProductCategoryCode.of(value)).isInstanceOf(IllegalArgumentException.class);
    }
}
