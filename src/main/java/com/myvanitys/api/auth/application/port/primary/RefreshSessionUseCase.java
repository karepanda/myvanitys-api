package com.myvanitys.api.auth.application.port.primary;

import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore.Issued;
import com.myvanitys.api.auth.domain.model.UserSession;
import java.util.Optional;
import java.util.UUID;

public interface RefreshSessionUseCase {
  Issued issue(UUID userId);
  Optional<Result> refresh(String token);
  void logout(String token);

  record Result(UserSession session, Issued refresh) {}
}
