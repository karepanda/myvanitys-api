package com.myvanitys.api.auth.application.port.primary.command;

import java.util.Objects;

public record CallbackOAuthTransactionCommand(
    String state,
    byte[] browserBindingHash
) {

  public CallbackOAuthTransactionCommand {
    Objects.requireNonNull(state, "state cannot be null");
    if (state.isBlank()) {
      throw new IllegalArgumentException("state cannot be blank");
    }
    Objects.requireNonNull(browserBindingHash, "browserBindingHash cannot be null");
    if (browserBindingHash.length != 32) {
      throw new IllegalArgumentException("browserBindingHash must be exactly 32 bytes");
    }
  }
}
