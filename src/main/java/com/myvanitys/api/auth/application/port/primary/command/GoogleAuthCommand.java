package com.myvanitys.api.auth.application.port.primary.command;

public record GoogleAuthCommand(String code, String state, byte[] browserBindingHash) {

  private static final int BROWSER_BINDING_HASH_BYTES = 32;

  public GoogleAuthCommand {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("Authorization code cannot be null or blank");
    }
    if (state == null || state.isBlank()) {
      throw new IllegalArgumentException("OAuth state cannot be null or blank");
    }
    if (browserBindingHash == null || browserBindingHash.length != BROWSER_BINDING_HASH_BYTES) {
      throw new IllegalArgumentException("Browser binding hash must be 32 bytes");
    }
  }

  public static GoogleAuthCommand of(String code, String state, byte[] browserBindingHash) {
    return new GoogleAuthCommand(code, state, browserBindingHash);
  }
}
