package com.myvanitys.api.auth.application.service;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.RegisterUserUseCase;
import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.RegisterUserCommand;
import com.myvanitys.api.auth.application.port.primary.result.UserRegistrationResult;
import com.myvanitys.api.auth.domain.exception.AuthenticationFailedException;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.exception.UserAlreadyExistsException;
import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.TokenClaims;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.domain.port.secondary.TokenGenerator;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.LogSanitizer;
import com.myvanitys.api.common.valueobject.EntityId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RegisterUser implements RegisterUserUseCase {

  private static final String INVALID_TRANSACTION_MESSAGE = "OAuth transaction is invalid";

  private final GoogleAuthClient googleAuthClient;

  private final OAuthTransactionUseCase oAuthTransactionUseCase;

  private final UserRepository userRepository;

  private final TokenGenerator tokenGenerator;

  @Override
  public Mono<UserRegistrationResult> execute(RegisterUserCommand command, UUID requestId, UUID flowId) {
    log.info("Processing user registration. supportedProvider={}, RequestID: {}, FlowID: {}",
        "google".equalsIgnoreCase(command.provider()), requestId, flowId);

    CallbackOAuthTransactionCommand callback = new CallbackOAuthTransactionCommand(
        command.state(), command.browserBindingHash());

    return oAuthTransactionUseCase.consumeTransaction(callback)
        .flatMap(consumed -> {
          if (consumed.mode() != OAuthTransactionMode.REGISTER) {
            return Mono.error(new OAuthTransactionException(INVALID_TRANSACTION_MESSAGE));
          }
          if (!"google".equalsIgnoreCase(command.provider())) {
            return Mono.error(new AuthenticationFailedException(
                "Unsupported authentication provider: " + command.provider()));
          }
          return googleAuthClient.exchangeCodeForUserInfo(command.code(), consumed.codeVerifier());
        })
        .flatMap(googleUserInfo -> {
          log.info("Retrieved user info from Google. User ID: {}, Email: {}",
              LogSanitizer.maskId(), LogSanitizer.maskEmail(googleUserInfo.email()));

          return userRepository.findByAuthorizationId(googleUserInfo.id())
              .flatMap(_ -> {
                log.warn("User with Google ID {} already exists", LogSanitizer.maskId());
                return Mono.<UserRegistrationResult>error(new UserAlreadyExistsException("User already exists"));
              })
              .switchIfEmpty(Mono.defer(() -> createAndSaveUser(googleUserInfo, command.registrationDate())
                  .map(newUser -> {
                    TokenClaims claims = tokenGenerator.createClaimsFromUser(newUser);
                    String token = tokenGenerator.generateToken(claims);

                    UserSession session = new UserSession(token, newUser);

                    log.info("User registered successfully. User ID: {}, Email: {}",
                        LogSanitizer.maskId(),
                        LogSanitizer.maskEmail(newUser.getEmail()));

                    return new UserRegistrationResult(session);
                  }))
              );
        })
        .onErrorResume(e -> {
          if (e instanceof AuthenticationFailedException
              || e instanceof UserAlreadyExistsException
              || e instanceof OAuthTransactionException) {
            return Mono.error(e);
          } else {
            log.error("Error during user registration. RequestID: {}, FlowID: {}, type={}",
                requestId, flowId, e.getClass().getName());
            return Mono.error(new AuthenticationFailedException("Failed to register user", e));
          }
        });
  }

  private Mono<User> createAndSaveUser(GoogleUserInfo googleUserInfo, Instant registrationDate) {
    User newUser;

    if (registrationDate != null) {
      newUser = new User(
          EntityId.newId(),
          googleUserInfo.id(),
          googleUserInfo.email(),
          googleUserInfo.name(),
          registrationDate
      );
    } else {
      newUser = new User(
          EntityId.newId(),
          googleUserInfo.id(),
          googleUserInfo.email(),
          googleUserInfo.name()
      );
    }

    log.info("Creating new user: email={}", LogSanitizer.maskEmail(googleUserInfo.email()));
    return userRepository.save(newUser);
  }

}
