package com.myvanitys.api.auth.application.service;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.StartOAuthUseCase;
import com.myvanitys.api.auth.application.port.primary.command.InitiateOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.StartOAuthCommand;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.net.URI;

@Slf4j
@Service
@RequiredArgsConstructor
public class StartOAuth implements StartOAuthUseCase {

  private final OAuthTransactionUseCase oAuthTransactionUseCase;
  private final GoogleAuthClient googleAuthClient;

  @Override
  public Mono<URI> start(StartOAuthCommand command) {
    InitiateOAuthTransactionCommand initiate = new InitiateOAuthTransactionCommand(
        command.browserBindingHash(), command.mode(), command.ttl());
    return oAuthTransactionUseCase.createTransaction(initiate)
        .flatMap(result -> Mono.just(
            googleAuthClient.buildAuthorizationUri(result.state(), result.codeChallenge())))
        .doOnError(error -> log.error("OAuth start failed. type={}", error.getClass().getName()));
  }
}
