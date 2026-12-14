package de.heinzdanner.produktkompass.openfoodfacts;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class OpenFoodFactsBrandsTest {
    @ParameterizedTest
    @CsvSource({
            "'Lindt & Sprüngli', lindt-sprungli",
            "'  -Dr. Oetker- ', dr-oetker",
            "xx:enerBIO, enerbio",
            "ja!, ja",
            "---, ''",
            "'', ''",
            "' -- A & / B -- ', a-b",
            "'Cafe\u0301', cafe",
            "'a\u20DDb\u093Ec', abc",
            "'a-\u0301-b', a-b",
            "'\u0301---\u093E', ''",
            "'A\uD801\uDC28 & B', a\uD801\uDC28-b",
            "'A\u216C\u0BF0B', al\u0BF0b",
            "'Crème １２³', creme-123"
    })
    void preservesCanonicalTags(String input, String expected) {
        assertThat(OpenFoodFactsBrands.canonicalTag(input)).isEqualTo(expected);
    }
}
