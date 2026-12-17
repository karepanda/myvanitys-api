package com.myvanitys.api.auth.application.port.secondary;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

public interface RefreshTokenStore {
  Issued issue(UUID userId);
  default Optional<Issued> rotate(String token) {
    return rotate(token, Function.identity());
  }

  /** Completes session preparation in the rotation transaction; preparation failures roll back rotation. */
  <T> Optional<T> rotate(String token, Function<Issued, T> prepareSession);
  void revoke(String token);

  record Issued(String token, UUID userId, Instant expiresAt) {}
}
