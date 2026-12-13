package de.heinzdanner.produktkompass.product;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OffLabelVisibilityTest {

    @Test
    void automaticRuleNeedsThresholdAndNonTechnicalLabel() {
        assertThat(OffLabelVisibility.AUTO.visible(3, false, 3)).isTrue();
        assertThat(OffLabelVisibility.AUTO.visible(2, false, 3)).isFalse();
        assertThat(OffLabelVisibility.AUTO.visible(0, false, 0)).isTrue();
        assertThat(OffLabelVisibility.AUTO.visible(100, true, 3)).isFalse();
    }

    @Test
    void manualSettingsOverrideTheRule() {
        assertThat(OffLabelVisibility.SHOW.visible(0, true, 3)).isTrue();
        assertThat(OffLabelVisibility.HIDE.visible(100, false, 3)).isFalse();
    }

    @Test
    void statusTextNamesTheAutomaticOutcome() {
        var auto = new OffLabelService.LabelStatus(1L, "en:x", "x", 5, false, OffLabelVisibility.AUTO, true);
        var hiddenAuto = new OffLabelService.LabelStatus(2L, "en:y", "y", 1, false, OffLabelVisibility.AUTO, false);
        var forced = new OffLabelService.LabelStatus(3L, "en:z", "z", 1, false, OffLabelVisibility.SHOW, false);
        assertThat(auto.statusText()).isEqualTo("Automatisch – derzeit sichtbar");
        assertThat(hiddenAuto.statusText()).isEqualTo("Automatisch – derzeit ausgeblendet");
        assertThat(hiddenAuto.visible()).isFalse();
        assertThat(forced.statusText()).isEqualTo("Immer zeigen");
        assertThat(forced.visible()).isTrue();
        assertThat(forced.optionText(OffLabelVisibility.AUTO)).isEqualTo("Automatisch – derzeit ausgeblendet");
    }
}
