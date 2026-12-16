package com.myvanitys.api.auth.application.port.primary;

import com.myvanitys.api.auth.application.port.primary.command.StartOAuthCommand;
import reactor.core.publisher.Mono;

import java.net.URI;

public interface StartOAuthUseCase {

  /**
   * Starts the OAuth authorization flow by creating a transaction and building the
   * Google authorization URI.
   *
   * @param command the start command containing browser binding hash, mode and TTL
   * @return the Google authorization endpoint URI
   */
  Mono<URI> start(StartOAuthCommand command);
}
