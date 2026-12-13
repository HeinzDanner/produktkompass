package de.heinzdanner.produktkompass.openfoodfacts;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TechnicalOffLabelsTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "en:green-dot", "fr:triman", "en:nutriscore", "de:01 PET", "de:05 PP", "en:02-hdpe", "en:7-other",
            "fr:point-vert", "de:Point Vert", "en:green-dot-india", "en:gelber-sack", "de:Trennen für die Umwelt",
            "de:Glass widely recycled", "en:metal-recycles-forever", "en:iso-9001", "en:iso-22000", "en:haccp",
            "en:eac", "en:fsc-c020428", "en:de-oko-001", "en:be-bio-01", "en:it-bio-006", "en:es-eco-003-an",
            "en:hdpe", "en:pap", "EN:GREEN_DOT"
    })
    void recognisesRecyclingCodesCertificationNumbersAndMarkings(String tag) {
        assertThat(TechnicalOffLabels.isTechnical(tag)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "en:vegan", "en:vegetarian", "en:organic", "en:eu-organic", "en:no-gluten", "en:fsc", "en:fsc-mix",
            "en:fair-trade", "en:de-oko", "en:bio", "de:Soßen", "en:01", "en:pet-food", "en:verified",
            "en:no-preservatives", "en:a-bio-x"
    })
    void keepsConsumerRelevantLabels(String tag) {
        assertThat(TechnicalOffLabels.isTechnical(tag)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "en:", ":"})
    void treatsEmptyInputAsNotTechnical(String tag) {
        assertThat(TechnicalOffLabels.isTechnical(tag)).isFalse();
    }
}
