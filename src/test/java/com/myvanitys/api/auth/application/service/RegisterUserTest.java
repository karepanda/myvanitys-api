package com.myvanitys.api.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.RegisterUserCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.domain.exception.AuthenticationFailedException;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.exception.UserAlreadyExistsException;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.TokenClaims;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.domain.port.secondary.TokenGenerator;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.valueobject.EntityId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class RegisterUserTest {

  @Mock
  private GoogleAuthClient googleAuthClient;

  @Mock
  private OAuthTransactionUseCase oAuthTransactionUseCase;

  @Mock
  private UserRepository userRepository;

  @Mock
  private TokenGenerator tokenGenerator;

  private RegisterUser registerUser;

  private final String authCode = "test-auth-code";

  private final String state = "test-oauth-state";

  private final BrowserBindingHash browserBindingHash = new BrowserBindingHash(new byte[32]);

  private final String codeVerifier = "test-code-verifier";

  private final UUID requestId = UUID.randomUUID();

  private final UUID flowId = UUID.randomUUID();

  private final String googleUserId = "google-user-id";

  private final String userEmail = "test@example.com";

  private final String userName = "Test User";

  private final String jwtToken = "jwt-token";

  private GoogleUserInfo googleUserInfo;

  private User user;

  private RegisterUserCommand command;

  private TokenClaims tokenClaims;

  @BeforeEach
  void setUp() {
    registerUser = new RegisterUser(googleAuthClient, oAuthTransactionUseCase, userRepository, tokenGenerator);

    String pictureUrl = "https://example.com/picture.jpg";
    googleUserInfo = new GoogleUserInfo(googleUserId, userEmail, userName, pictureUrl);

    EntityId userId = EntityId.newId();
    Instant now = Instant.now();
    user = new User(userId, googleUserId, userEmail, userName, now);

    command = new RegisterUserCommand("google", authCode, state, browserBindingHash, now);

    Instant issuedAt = Instant.now();
    Instant expiresAt = issuedAt.plusSeconds(3600);
    tokenClaims = new TokenClaims(user, issuedAt, expiresAt);
  }

  @Test
  @DisplayName("Should successfully register a new user")
  void shouldRegisterNewUser() {
    // Arrange
    givenConsumedTransaction(OAuthTransactionMode.REGISTER, codeVerifier);
    when(googleAuthClient.exchangeCodeForUserInfo(authCode, codeVerifier))
        .thenReturn(Mono.just(googleUserInfo));
    when(userRepository.findByAuthorizationId(googleUserId))
        .thenReturn(Mono.empty());
    when(userRepository.save(any(User.class)))
        .thenReturn(Mono.just(user));
    when(tokenGenerator.createClaimsFromUser(any(User.class)))
        .thenReturn(tokenClaims);
    when(tokenGenerator.generateToken(any(TokenClaims.class)))
        .thenReturn(jwtToken);

    // Act & Assert
    StepVerifier.create(registerUser.execute(command, requestId, flowId))
        .expectNextMatches(result -> {
          UserSession session = result.session();
          return session.token().equals(jwtToken)
              && session.user().getEmail().equals(userEmail)
              && session.user().getName().equals(userName);
        })
        .verifyComplete();

    verify(oAuthTransactionUseCase).consumeTransaction(any(CallbackOAuthTransactionCommand.class));
    verify(googleAuthClient).exchangeCodeForUserInfo(authCode, codeVerifier);
  }

  @Test
  @DisplayName("Should throw UserAlreadyExistsException when user exists")
  void shouldThrowExceptionWhenUserExists() {
    // Arrange
    givenConsumedTransaction(OAuthTransactionMode.REGISTER, codeVerifier);
    when(googleAuthClient.exchangeCodeForUserInfo(authCode, codeVerifier))
        .thenReturn(Mono.just(googleUserInfo));
    when(userRepository.findByAuthorizationId(googleUserId))
        .thenReturn(Mono.just(user));

    // Act & Assert
    StepVerifier.create(registerUser.execute(command, requestId, flowId))
        .expectError(UserAlreadyExistsException.class)
        .verify();
  }

  @Test
  @DisplayName("Should throw AuthenticationFailedException for unsupported provider")
  void shouldThrowExceptionForUnsupportedProvider() {
    // Arrange
    givenConsumedTransaction(OAuthTransactionMode.REGISTER, codeVerifier);
    RegisterUserCommand invalidCommand = new RegisterUserCommand(
        "facebook", authCode, state, browserBindingHash, Instant.now());

    // Act & Assert
    StepVerifier.create(registerUser.execute(invalidCommand, requestId, flowId))
        .expectError(AuthenticationFailedException.class)
        .verify();

    verifyNoInteractions(googleAuthClient);
  }

  @Test
  @DisplayName("Should throw OAuthTransactionException when transaction mode is not REGISTER")
  void shouldRejectNonRegisterTransactionWithoutCallingGoogle() {
    // Arrange
    givenConsumedTransaction(OAuthTransactionMode.LOGIN, codeVerifier);

    // Act & Assert
    StepVerifier.create(registerUser.execute(command, requestId, flowId))
        .expectErrorSatisfies(error -> {
          assertThat(error).isInstanceOf(OAuthTransactionException.class);
          assertThat(error).hasMessage("OAuth transaction is invalid");
        })
        .verify();

    verifyNoInteractions(googleAuthClient, userRepository, tokenGenerator);
  }

  @Test
  @DisplayName("Should propagate consume failure without calling Google")
  void shouldPropagateConsumeFailureWithoutCallingGoogle() {
    // Arrange
    OAuthTransactionException consumeError = new OAuthTransactionException("Invalid or expired OAuth state");
    when(oAuthTransactionUseCase.consumeTransaction(any(CallbackOAuthTransactionCommand.class)))
        .thenReturn(Mono.error(consumeError));

    // Act & Assert
    StepVerifier.create(registerUser.execute(command, requestId, flowId))
        .expectErrorMatches(error -> error == consumeError)
        .verify();

    verifyNoInteractions(googleAuthClient, userRepository, tokenGenerator);
  }

  @Test
  @DisplayName("Should throw AuthenticationFailedException when Google authentication fails")
  void shouldThrowExceptionWhenGoogleAuthFails(CapturedOutput output) {
    // Arrange
    givenConsumedTransaction(OAuthTransactionMode.REGISTER, codeVerifier);
    String secret = "synthetic-provider-secret";
    when(googleAuthClient.exchangeCodeForUserInfo(authCode, codeVerifier))
        .thenReturn(Mono.error(new RuntimeException(secret)));

    // Act & Assert
    StepVerifier.create(registerUser.execute(command, requestId, flowId))
        .expectError(AuthenticationFailedException.class)
        .verify();

    assertThat(output.getAll()).doesNotContain(secret);
    assertThat(output.getAll()).contains(RuntimeException.class.getName());
  }

  private void givenConsumedTransaction(OAuthTransactionMode mode, String verifier) {
    when(oAuthTransactionUseCase.consumeTransaction(any(CallbackOAuthTransactionCommand.class)))
        .thenReturn(Mono.just(new ConsumedOAuthTransaction(
            UUID.randomUUID(), mode, verifier)));
  }
}
