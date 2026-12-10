package de.heinzdanner.produktkompass.validation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    public static final String MESSAGE =
            "Das Passwort braucht mindestens 15 Zeichen und darf höchstens 72 UTF-8-Bytes haben.";

    private PasswordPolicy() {}

    public static boolean isValid(String password) {
        return password != null && !password.isBlank()
                && password.codePointCount(0, password.length()) >= 15
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public static void require(String password) {
        if (!isValid(password)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, MESSAGE);
    }
}
