package com.myvanitys.api.auth.application.service;

import com.myvanitys.api.auth.application.port.primary.GoogleAuthenticationUseCase;
import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.exception.UserNotFoundException;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.TokenClaims;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.domain.port.secondary.TokenGenerator;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.LogSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class GoogleAuthentication implements GoogleAuthenticationUseCase {

  private static final String INVALID_TRANSACTION_MESSAGE = "OAuth transaction is invalid";

  private final GoogleAuthClient googleAuthClient;

  private final OAuthTransactionUseCase oAuthTransactionUseCase;

  private final UserRepository userRepository;

  private final TokenGenerator tokenGenerator;

  @Override
  public Mono<UserSession> authenticateWithGoogle(GoogleAuthCommand command, UUID requestId, UUID flowId) {
    log.info("Processing Google authentication. RequestID: {}, FlowID: {}", requestId, flowId);

    CallbackOAuthTransactionCommand callback = new CallbackOAuthTransactionCommand(
        command.state(), command.browserBindingHash());

    return oAuthTransactionUseCase.consumeTransaction(callback)
        .flatMap(consumed -> {
          if (consumed.mode() != OAuthTransactionMode.LOGIN) {
            return Mono.error(new OAuthTransactionException(INVALID_TRANSACTION_MESSAGE));
          }
          return googleAuthClient.exchangeCodeForUserInfo(command.code(), consumed.codeVerifier());
        })
        .flatMap(googleUserInfo -> {
          log.info("Retrieved user info from Google. User ID: {}, Email: {}",
              LogSanitizer.maskId(), LogSanitizer.maskEmail(googleUserInfo.email()));

          return userRepository.findByAuthorizationId(googleUserInfo.id())
              .switchIfEmpty(Mono.error(new UserNotFoundException("User not registered in the system")))
              .flatMap(user -> {
                // Generate JWT token
                TokenClaims claims = tokenGenerator.createClaimsFromUser(user);
                String token = tokenGenerator.generateToken(claims);
                return Mono.just(new UserSession(token, user));
              });
        });
  }

}