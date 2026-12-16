package com.myvanitys.api.auth.application.port.primary.command;

import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import lombok.NonNull;

import java.time.Instant;
import java.util.Objects;

public record RegisterUserCommand(
    @NonNull String provider,
    @NonNull String code,
    String state,
    BrowserBindingHash browserBindingHash,
    Instant registrationDate
) {

  public RegisterUserCommand {
    Objects.requireNonNull(provider, "provider is marked non-null but is null");
    Objects.requireNonNull(code, "code is marked non-null but is null");
    if (state == null || state.isBlank()) {
      throw new IllegalArgumentException("OAuth state cannot be null or blank");
    }
    if (browserBindingHash == null) {
      throw new IllegalArgumentException("Browser binding hash cannot be null");
    }
  }

  public static RegisterUserCommand of(
      String provider, String code, String state, BrowserBindingHash browserBindingHash) {
    return new RegisterUserCommand(provider, code, state, browserBindingHash, null);
  }

  public static RegisterUserCommand of(
      String provider, String code, String state, BrowserBindingHash browserBindingHash,
      Instant registrationDate) {
    return new RegisterUserCommand(provider, code, state, browserBindingHash, registrationDate);
  }
}
