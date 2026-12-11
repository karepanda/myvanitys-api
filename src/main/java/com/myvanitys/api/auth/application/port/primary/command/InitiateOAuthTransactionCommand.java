package com.myvanitys.api.auth.application.port.primary.command;

import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;

import java.time.Duration;
import java.util.Objects;

public record InitiateOAuthTransactionCommand(
    BrowserBindingHash browserBindingHash,
    OAuthTransactionMode mode,
    Duration ttl
) {

  public InitiateOAuthTransactionCommand {
    Objects.requireNonNull(browserBindingHash, "browserBindingHash cannot be null");
    Objects.requireNonNull(mode, "mode cannot be null");
    Objects.requireNonNull(ttl, "ttl cannot be null");
    if (ttl.isZero() || ttl.isNegative()) {
      throw new IllegalArgumentException("ttl must be positive");
    }
  }
}
