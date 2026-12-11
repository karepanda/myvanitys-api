package com.myvanitys.api.auth.application.port.primary.command;

import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import java.util.Objects;

public record CallbackOAuthTransactionCommand(
    String state,
    BrowserBindingHash browserBindingHash
) {

  public CallbackOAuthTransactionCommand {
    Objects.requireNonNull(state, "state cannot be null");
    if (state.isBlank()) {
      throw new IllegalArgumentException("state cannot be blank");
    }
    Objects.requireNonNull(browserBindingHash, "browserBindingHash cannot be null");
  }
}
