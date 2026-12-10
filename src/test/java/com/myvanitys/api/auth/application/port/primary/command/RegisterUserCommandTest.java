package com.myvanitys.api.auth.application.port.primary.command;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RegisterUserCommandTest {

    private static final byte[] BROWSER_BINDING_HASH = new byte[32];

    @Nested
    class ConstructorTests {

        @Test
        void shouldCreateCommandSuccessfullyWithAllValidParameters() {
            // Arrange
            String provider = "google";
            String code = "auth-code";
            String state = "oauth-state";
            Instant registrationDate = Instant.now();

            // Act
            RegisterUserCommand command = new RegisterUserCommand(
                provider, code, state, BROWSER_BINDING_HASH, registrationDate);

            // Assert
            assertEquals(provider, command.provider());
            assertEquals(code, command.code());
            assertEquals(state, command.state());
            assertArrayEquals(BROWSER_BINDING_HASH, command.browserBindingHash());
            assertEquals(registrationDate, command.registrationDate());
        }

        @Test
        void shouldRejectNullOrBlankState() {
            IllegalArgumentException nullException = assertThrows(IllegalArgumentException.class, () ->
                new RegisterUserCommand("google", "auth-code", null, BROWSER_BINDING_HASH, null));
            assertEquals("OAuth state cannot be null or blank", nullException.getMessage());

            IllegalArgumentException blankException = assertThrows(IllegalArgumentException.class, () ->
                new RegisterUserCommand("google", "auth-code", " ", BROWSER_BINDING_HASH, null));
            assertEquals("OAuth state cannot be null or blank", blankException.getMessage());
        }

        @Test
        void shouldRejectNullOrWrongSizedBrowserBindingHash() {
            IllegalArgumentException nullException = assertThrows(IllegalArgumentException.class, () ->
                new RegisterUserCommand("google", "auth-code", "oauth-state", null, null));
            assertEquals("Browser binding hash must be 32 bytes", nullException.getMessage());

            IllegalArgumentException wrongSizeException = assertThrows(IllegalArgumentException.class, () ->
                new RegisterUserCommand("google", "auth-code", "oauth-state", new byte[31], null));
            assertEquals("Browser binding hash must be 32 bytes", wrongSizeException.getMessage());
        }
    }

    @Nested
    class FactoryTests {

        @Test
        void shouldCreateCommandWithoutRegistrationDate() {
            RegisterUserCommand command = RegisterUserCommand.of(
                "google", "auth-code", "oauth-state", BROWSER_BINDING_HASH);

            assertNull(command.registrationDate());
        }

        @Test
        void shouldCreateCommandWithRegistrationDate() {
            Instant registrationDate = Instant.now();

            RegisterUserCommand command = RegisterUserCommand.of(
                "google", "auth-code", "oauth-state", BROWSER_BINDING_HASH, registrationDate);

            assertEquals(registrationDate, command.registrationDate());
        }
    }
}
