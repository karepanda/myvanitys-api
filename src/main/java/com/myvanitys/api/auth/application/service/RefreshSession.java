package com.myvanitys.api.auth.application.service;

import com.myvanitys.api.auth.application.port.primary.RefreshSessionUseCase;
import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.domain.port.secondary.TokenGenerator;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RefreshSession implements RefreshSessionUseCase {
  private final RefreshTokenStore store;
  private final UserRepository users;
  private final TokenGenerator tokens;

  @Override
  public RefreshTokenStore.Issued issue(UUID userId) {
    return store.issue(userId);
  }

  @Override
  public Optional<Result> refresh(String token) {
    return store.rotate(token, issued -> users.findById(issued.userId())
        .switchIfEmpty(reactor.core.publisher.Mono.error(new IllegalStateException("Refresh user is unavailable")))
        .map(user -> new Result(new UserSession(tokens.generateToken(tokens.createClaimsFromUser(user)), user), issued))
        .block());
  }

  @Override
  public void logout(String token) {
    store.revoke(token);
  }
}
