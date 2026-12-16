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
import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.exception.UserNotFoundException;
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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class GoogleAuthenticationTest {

  @Mock
  private GoogleAuthClient googleAuthClient;

  @Mock
  private OAuthTransactionUseCase oAuthTransactionUseCase;

  @Mock
  private TokenGenerator tokenGenerator;

  @Mock
  private UserRepository userRepository;

  private GoogleAuthentication target;

  private static final String AUTHORIZATION_CODE = "authorization-code";
  private static final String STATE = "oauth-state";
  private static final BrowserBindingHash BROWSER_BINDING_HASH = new BrowserBindingHash(new byte[32]);
  private static final String CODE_VERIFIER = "test-code-verifier";
  private static final String INVALID_TRANSACTION_MESSAGE = "OAuth transaction is invalid";

  @BeforeEach
  void setUp() {
    target = new GoogleAuthentication(
        googleAuthClient, oAuthTransactionUseCase, userRepository, tokenGenerator);
  }

  @Nested
  class AuthenticateWithGoogle {

    @Test
    void when_modeIsLogin_then_consumesTransactionAndReturnsUserSession() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = command();
      givenConsumedTransaction(OAuthTransactionMode.LOGIN, CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo(
          "google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");
      EntityId userId = new EntityId(UUID.randomUUID());
      User existingUser = new User(userId, "google-user-id", "user@example.com", "Jane Doe");
      TokenClaims tokenClaims = new TokenClaims(existingUser, Instant.now(), Instant.now().plusSeconds(3600));

      when(googleAuthClient.exchangeCodeForUserInfo(AUTHORIZATION_CODE, CODE_VERIFIER))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(Mono.just(existingUser));

      when(tokenGenerator.createClaimsFromUser(existingUser))
          .thenReturn(tokenClaims);

      when(tokenGenerator.generateToken(any()))
          .thenReturn("dummy-jwt-token");

      // When
      UserSession result = target.authenticateWithGoogle(command, requestId, flowId).block();

      // Then
      assertThat(result).isNotNull();
      assertThat(result.token()).isEqualTo("dummy-jwt-token");
      assertThat(result.user()).isSameAs(existingUser);

      ArgumentCaptor<CallbackOAuthTransactionCommand> callbackCaptor =
          ArgumentCaptor.forClass(CallbackOAuthTransactionCommand.class);
      verify(oAuthTransactionUseCase).consumeTransaction(callbackCaptor.capture());
      assertThat(callbackCaptor.getValue().state()).isEqualTo(STATE);
      assertThat(callbackCaptor.getValue().browserBindingHash()).isEqualTo(BROWSER_BINDING_HASH);
      verify(googleAuthClient).exchangeCodeForUserInfo(AUTHORIZATION_CODE, CODE_VERIFIER);
      verify(userRepository).findByAuthorizationId("google-user-id");
      verify(tokenGenerator).createClaimsFromUser(existingUser);
      verify(tokenGenerator).generateToken(any());
    }

    @Test
    void when_userNotFound_then_throwsUserNotFoundException() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = command();
      givenConsumedTransaction(OAuthTransactionMode.LOGIN, CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo(
          "google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");

      when(googleAuthClient.exchangeCodeForUserInfo(AUTHORIZATION_CODE, CODE_VERIFIER))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(Mono.empty());

      // When / Then
      StepVerifier.create(target.authenticateWithGoogle(command, requestId, flowId))
          .expectErrorSatisfies(error -> {
            assertThat(error).isInstanceOf(UserNotFoundException.class);
            assertThat(error).hasMessageContaining("not registered");
          })
          .verify();

      verify(userRepository).findByAuthorizationId("google-user-id");
    }

    @Test
    void when_modeIsNotLogin_then_throwsAndNeverCallsGoogle() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = command();
      givenConsumedTransaction(OAuthTransactionMode.REGISTER, CODE_VERIFIER);

      // When / Then
      StepVerifier.create(target.authenticateWithGoogle(command, requestId, flowId))
          .expectErrorSatisfies(error -> {
            assertThat(error).isInstanceOf(OAuthTransactionException.class);
            assertThat(error).hasMessage(INVALID_TRANSACTION_MESSAGE);
          })
          .verify();

      verifyNoInteractions(googleAuthClient, userRepository, tokenGenerator);
    }

    @Test
    void when_consumeFails_then_propagatesAndNeverCallsGoogle() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = command();
      OAuthTransactionException consumeError = new OAuthTransactionException("Invalid or expired OAuth state");
      when(oAuthTransactionUseCase.consumeTransaction(any(CallbackOAuthTransactionCommand.class)))
          .thenReturn(Mono.error(consumeError));

      // When / Then
      StepVerifier.create(target.authenticateWithGoogle(command, requestId, flowId))
          .expectErrorMatches(error -> error == consumeError)
          .verify();

      verifyNoInteractions(googleAuthClient, userRepository, tokenGenerator);
    }

    @Test
    void when_repositoryThrowsError_then_propagatesError() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = command();
      givenConsumedTransaction(OAuthTransactionMode.LOGIN, CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo(
          "google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");

      when(googleAuthClient.exchangeCodeForUserInfo(AUTHORIZATION_CODE, CODE_VERIFIER))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(Mono.error(new RuntimeException("DB error")));

      // When / Then
      StepVerifier.create(target.authenticateWithGoogle(command, requestId, flowId))
          .expectErrorMatches(e -> e.getMessage().equals("DB error"))
          .verify();
    }
  }

  private static GoogleAuthCommand command() {
    return new GoogleAuthCommand(AUTHORIZATION_CODE, STATE, BROWSER_BINDING_HASH);
  }

  private void givenConsumedTransaction(OAuthTransactionMode mode, String codeVerifier) {
    when(oAuthTransactionUseCase.consumeTransaction(any(CallbackOAuthTransactionCommand.class)))
        .thenReturn(Mono.just(new ConsumedOAuthTransaction(
            UUID.randomUUID(), mode, codeVerifier)));
  }
}
