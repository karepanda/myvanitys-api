package com.myvanitys.api.auth.application.port.primary.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GoogleAuthCommandTest {

    private static final byte[] BROWSER_BINDING_HASH = new byte[32];

    @Test
    @DisplayName("Should create GoogleAuthCommand when code, state and hash are valid")
    void shouldCreateCommandWhenValid() {
        // Arrange
        String validCode = "valid-auth-code";
        String validState = "valid-state";

        // Act
        GoogleAuthCommand command = new GoogleAuthCommand(validCode, validState, BROWSER_BINDING_HASH);

        // Assert
        assertNotNull(command);
        assertEquals(validCode, command.code());
        assertEquals(validState, command.state());
        assertArrayEquals(BROWSER_BINDING_HASH, command.browserBindingHash());
    }

    @Test
    @DisplayName("Should throw exception when code is null")
    void shouldThrowWhenCodeIsNull() {
        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand(null, "valid-state", BROWSER_BINDING_HASH)
        );
        assertEquals("Authorization code cannot be null or blank", exception.getMessage());
    }

    @Test
    @DisplayName("Should throw exception when code is blank")
    void shouldThrowWhenCodeIsBlank() {
        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("  ", "valid-state", BROWSER_BINDING_HASH)
        );
        assertEquals("Authorization code cannot be null or blank", exception.getMessage());
    }

    @Test
    @DisplayName("Should throw exception when state is null or blank")
    void shouldThrowWhenStateIsNullOrBlank() {
        IllegalArgumentException nullException = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("valid-auth-code", null, BROWSER_BINDING_HASH)
        );
        assertEquals("OAuth state cannot be null or blank", nullException.getMessage());

        IllegalArgumentException blankException = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("valid-auth-code", "  ", BROWSER_BINDING_HASH)
        );
        assertEquals("OAuth state cannot be null or blank", blankException.getMessage());
    }

    @Test
    @DisplayName("Should throw exception when browser binding hash is null or not 32 bytes")
    void shouldThrowWhenBrowserBindingHashIsInvalid() {
        IllegalArgumentException nullException = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("valid-auth-code", "valid-state", null)
        );
        assertEquals("Browser binding hash must be 32 bytes", nullException.getMessage());

        IllegalArgumentException shortException = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("valid-auth-code", "valid-state", new byte[31])
        );
        assertEquals("Browser binding hash must be 32 bytes", shortException.getMessage());

        IllegalArgumentException longException = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("valid-auth-code", "valid-state", new byte[33])
        );
        assertEquals("Browser binding hash must be 32 bytes", longException.getMessage());
    }

    @Test
    void shouldCreateCommandUsingStaticOfMethod() {
        // Act
        GoogleAuthCommand command = GoogleAuthCommand.of(
            "valid-auth-code", "valid-state", BROWSER_BINDING_HASH);

        // Assert
        assertEquals("valid-auth-code", command.code());
        assertEquals("valid-state", command.state());
        assertArrayEquals(BROWSER_BINDING_HASH, command.browserBindingHash());
    }
}
