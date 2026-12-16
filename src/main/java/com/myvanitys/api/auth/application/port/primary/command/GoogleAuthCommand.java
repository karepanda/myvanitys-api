package com.myvanitys.api.auth.application.port.primary.command;

import com.myvanitys.api.auth.domain.model.BrowserBindingHash;

public record GoogleAuthCommand(String code, String state, BrowserBindingHash browserBindingHash) {

  public GoogleAuthCommand {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("Authorization code cannot be null or blank");
    }
    if (state == null || state.isBlank()) {
      throw new IllegalArgumentException("OAuth state cannot be null or blank");
    }
    if (browserBindingHash == null) {
      throw new IllegalArgumentException("Browser binding hash cannot be null");
    }
  }

  public static GoogleAuthCommand of(String code, String state, BrowserBindingHash browserBindingHash) {
    return new GoogleAuthCommand(code, state, browserBindingHash);
  }
}
