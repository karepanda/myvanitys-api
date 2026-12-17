package com.myvanitys.api.auth.domain.port.secondary;

import com.myvanitys.api.auth.domain.model.User;
import reactor.core.publisher.Mono;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

  /** Looks up a user synchronously on the caller's thread, participating in the caller's transaction. */
  Optional<User> findById(UUID userId);

  Mono<User> save(User user);

  Mono<User> findByAuthorizationId(String authorizationId);
}
