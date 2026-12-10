package com.myvanitys.api.auth.application.port.primary.command;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GoogleAuthCommandTest {

    @Test
    @DisplayName("Should create GoogleAuthCommand when code and codeVerifier are valid")
    void shouldCreateCommandWhenValid() {
        // Arrange
        String validCode = "valid-auth-code";
        String validCodeVerifier = "valid-code-verifier";

        // Act
        GoogleAuthCommand command = new GoogleAuthCommand(validCode, validCodeVerifier);

        // Assert
        assertNotNull(command);
        assertEquals(validCode, command.code());
        assertEquals(validCodeVerifier, command.codeVerifier());
    }

    @Test
    @DisplayName("Should throw exception when code is null")
    void shouldThrowWhenCodeIsNull() {
        // Arrange
        String codeVerifier = "valid-code-verifier";

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand(null, codeVerifier)
        );
        assertEquals("Authorization code cannot be null or blank", exception.getMessage());
    }

    @Test
    @DisplayName("Should throw exception when code is blank")
    void shouldThrowWhenCodeIsBlank() {
        // Arrange
        String codeVerifier = "valid-code-verifier";

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                new GoogleAuthCommand("  ", codeVerifier)
        );
        assertEquals("Authorization code cannot be null or blank", exception.getMessage());
    }

    @Test
    void shouldCreateCommandUsingStaticOfMethodWithBothParams(){
        //Arrange
        String validCode = "valid-auth-code";
        String validCodeVerifier = "valid-code-verifier";

        //Act
        GoogleAuthCommand command = GoogleAuthCommand.of(validCode, validCodeVerifier);

        //Assert
        assertNotNull(command.code());
        assertEquals(validCodeVerifier, command.codeVerifier());
        assertNotNull(GoogleAuthCommand.of(validCode, validCodeVerifier));
    }

    @Test
    void shouldCreateCommandUsingStaticOfMethodWithCodeOnly(){
        //Arrange
        String validCode = "valid-auth-code";

        //Act
        GoogleAuthCommand command = GoogleAuthCommand.of(validCode);

        //Assert
        assertNotNull(command.code());
        assertNull(command.codeVerifier());
        assertNotNull(GoogleAuthCommand.of(validCode));
    }

}
