package com.smarthome.ai.common.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordHasherTest {

    @Test
    void shouldHashAndMatch() {
        String stored = PasswordHasher.hash("secret123");

        assertThat(stored).startsWith("pbkdf2$");
        assertThat(PasswordHasher.matches("secret123", stored)).isTrue();
        assertThat(PasswordHasher.matches("wrong", stored)).isFalse();
    }

    @Test
    void shouldRejectMalformedStoredValue() {
        assertThat(PasswordHasher.matches("secret123", "bad-format")).isFalse();
        assertThat(PasswordHasher.matches("secret123", null)).isFalse();
    }
}
