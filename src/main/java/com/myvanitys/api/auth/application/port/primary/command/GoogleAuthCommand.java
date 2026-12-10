package com.myvanitys.api.auth.application.port.primary.command;

public record GoogleAuthCommand(String code, String codeVerifier) {

  public GoogleAuthCommand {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("Authorization code cannot be null or blank");
    }

  }

  public static GoogleAuthCommand of(String code, String codeVerifier) {
    return new GoogleAuthCommand(code, codeVerifier);
  }

  public static GoogleAuthCommand of(String code) {
    return new GoogleAuthCommand(code, null);
  }
}
