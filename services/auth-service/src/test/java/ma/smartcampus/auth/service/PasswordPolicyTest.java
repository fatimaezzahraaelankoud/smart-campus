package ma.smartcampus.auth.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ma.smartcampus.auth.exception.AuthException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void acceptsStrongPassword() {
        assertDoesNotThrow(() -> policy.validate("Str0ng!Passw0rd#"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Sh0rt!a", "alllowercase1!x", "ALLUPPERCASE1!X", "NoDigitsHere!!x", "NoSpecial1234Abc"})
    void rejectsWeakPasswords(String password) {
        assertThrows(AuthException.class, () -> policy.validate(password));
    }

    @Test
    void rejectsCommonPassword() {
        assertThrows(AuthException.class, () -> policy.validate("Password123!"));
    }

    @Test
    void generatedPasswordRespectsPolicy() {
        for (int i = 0; i < 50; i++) {
            String generated = policy.generate();
            assertDoesNotThrow(() -> policy.validate(generated));
        }
    }
}
