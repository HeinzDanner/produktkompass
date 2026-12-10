package de.heinzdanner.produktkompass.validation;

import de.heinzdanner.produktkompass.user.AccountRecoveryService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {
    @Test
    void resetAndValidationShareCodePointAndUtf8ByteBoundariesWithoutCharacterClasses() {
        for (String password : new String[]{"x".repeat(15), "x".repeat(72), "ä".repeat(36), "😀".repeat(15)}) {
            assertThat(PasswordPolicy.isValid(password)).isTrue();
            assertThatCode(() -> AccountRecoveryService.requireResetPassword(password)).doesNotThrowAnyException();
        }
        for (String password : new String[]{"x".repeat(14), "x".repeat(73), "ä".repeat(37), "😀".repeat(14),
                " ".repeat(15), ""}) {
            assertThat(PasswordPolicy.isValid(password)).isFalse();
            assertThatThrownBy(() -> AccountRecoveryService.requireResetPassword(password))
                    .hasMessageContaining("15").hasMessageContaining("72");
        }
        assertThat(PasswordPolicy.isValid(null)).isFalse();
    }
}
