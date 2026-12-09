package com.myvanitys.api.auth.application.port.primary.command;

import java.time.Duration;
import java.util.Objects;

public record OAuthTransactionCommand(
    String state,
    byte[] browserBindingHash,
    String mode,
    Duration ttl
) {

  public OAuthTransactionCommand {
    Objects.requireNonNull(browserBindingHash, "browserBindingHash cannot be null");
    if (browserBindingHash.length != 32) {
      throw new IllegalArgumentException("browserBindingHash must be exactly 32 bytes");
    }
    if (state != null) {
      // Callback: only the state (plus browser binding) is required
      if (state.isBlank()) {
        throw new IllegalArgumentException("state cannot be blank");
      }
    } else {
      // Initiation: require mode and ttl
      Objects.requireNonNull(mode, "mode cannot be null");
      if (!OAuthTransactionMode.isValid(mode)) {
        throw new IllegalArgumentException("mode must be 'LOGIN' or 'REGISTER'");
      }
      Objects.requireNonNull(ttl, "ttl cannot be null");
      if (ttl.isZero() || ttl.isNegative()) {
        throw new IllegalArgumentException("ttl must be positive");
      }
    }
  }

  public static OAuthTransactionCommand initiate(byte[] browserBindingHash, String mode, Duration ttl) {
    return new OAuthTransactionCommand(null, browserBindingHash, mode, ttl);
  }

  public static OAuthTransactionCommand callback(String state, byte[] browserBindingHash) {
    return new OAuthTransactionCommand(state, browserBindingHash, null, null);
  }
}
