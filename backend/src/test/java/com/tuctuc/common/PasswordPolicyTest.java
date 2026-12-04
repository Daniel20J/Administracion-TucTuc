package com.tuctuc.common;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.usuarios.UserService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {
    @Test void rejectsShortUnicodeEvenWhenItHasTwelveBytes() {
        assertThrows(ApiException.class, () -> UserService.validatePassword("界".repeat(4)));
        assertThrows(ApiException.class, () -> UserService.validatePassword("🚗".repeat(6)));
    }
    @Test void acceptsTwelveUnicodeCharactersWithinBcryptLimit() {
        assertDoesNotThrow(() -> UserService.validatePassword("界".repeat(12)));
    }
    @Test void rejectsOverSeventyTwoUtf8BytesAndBlankInput() {
        assertThrows(ApiException.class, () -> UserService.validatePassword("界".repeat(25)));
        assertThrows(ApiException.class, () -> UserService.validatePassword(" ".repeat(12)));
    }
}
