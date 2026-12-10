package com.myvanitys.api.auth.application.port.primary.command;

import lombok.NonNull;

import java.time.Instant;
import java.util.Objects;

public record RegisterUserCommand(
    @NonNull String provider,
    @NonNull String code,
    String state,
    byte[] browserBindingHash,
    Instant registrationDate
) {

  private static final int BROWSER_BINDING_HASH_BYTES = 32;

  public RegisterUserCommand {
    Objects.requireNonNull(provider, "provider is marked non-null but is null");
    Objects.requireNonNull(code, "code is marked non-null but is null");
    if (state == null || state.isBlank()) {
      throw new IllegalArgumentException("OAuth state cannot be null or blank");
    }
    if (browserBindingHash == null || browserBindingHash.length != BROWSER_BINDING_HASH_BYTES) {
      throw new IllegalArgumentException("Browser binding hash must be 32 bytes");
    }
  }

  public static RegisterUserCommand of(
      String provider, String code, String state, byte[] browserBindingHash) {
    return new RegisterUserCommand(provider, code, state, browserBindingHash, null);
  }

  public static RegisterUserCommand of(
      String provider, String code, String state, byte[] browserBindingHash, Instant registrationDate) {
    return new RegisterUserCommand(provider, code, state, browserBindingHash, registrationDate);
  }
}
