package de.heinzdanner.produktkompass.user.dto;

import jakarta.validation.constraints.NotBlank;
import de.heinzdanner.produktkompass.validation.StrongPassword;
import jakarta.validation.constraints.Size;

public record UserRegistrationRequest(
        @NotBlank
        @Size(min = 3, max = 50)
        String username,

        @StrongPassword
        String password
) {
}
