package com.myvanitys.api.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.domain.exception.UserNotFoundException;
import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class GoogleAuthenticationTest {

  @Mock
  private GoogleAuthClient googleAuthClient;

  @Mock
  private TokenGenerator tokenGenerator;

  @Mock
  private UserRepository userRepository;

  @InjectMocks
  private GoogleAuthentication target;

  private static final String CODE_VERIFIER = "test-code-verifier";

  @BeforeEach
  void setUp() {
    target = new GoogleAuthentication(googleAuthClient, userRepository, tokenGenerator);
  }

  @Nested
  class AuthenticateWithGoogle {

    @Test
    void when_userExists_then_returnsUserSession() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = new GoogleAuthCommand("authorization-code", CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo("google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");
      EntityId userId = new EntityId(UUID.randomUUID());
      User existingUser = new User(userId, "google-user-id", "user@example.com", "Jane Doe");
      TokenClaims tokenClaims = new TokenClaims(existingUser, Instant.now(), Instant.now().plusSeconds(3600));

      when(googleAuthClient.exchangeCodeForUserInfo(command.code(), CODE_VERIFIER))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(
              Mono.just(existingUser));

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

      verify(googleAuthClient).exchangeCodeForUserInfo(command.code(), CODE_VERIFIER);
      verify(userRepository).findByAuthorizationId("google-user-id");
      verify(tokenGenerator).createClaimsFromUser(existingUser);
      verify(tokenGenerator).generateToken(any());
    }

    @Test
    void when_userNotFound_then_throwsUserNotFoundException() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = new GoogleAuthCommand("authorization-code", CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo("google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");

      when(googleAuthClient.exchangeCodeForUserInfo(command.code(), CODE_VERIFIER))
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
    void when_commandHasNoCodeVerifier_then_passesNullVerifierToClient() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = GoogleAuthCommand.of("authorization-code");

      GoogleUserInfo googleUserInfo = new GoogleUserInfo("google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");
      EntityId userId = new EntityId(UUID.randomUUID());
      User user = new User(userId, "google-user-id", "user@example.com", "Jane Doe");
      TokenClaims tokenClaims = new TokenClaims(user, Instant.now(), Instant.now().plusSeconds(3600));

      when(googleAuthClient.exchangeCodeForUserInfo(command.code(), null))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(Mono.just(user));

      when(tokenGenerator.createClaimsFromUser(user))
          .thenReturn(tokenClaims);

      when(tokenGenerator.generateToken(any()))
          .thenReturn("dummy-jwt-token");

      // When
      UserSession result = target.authenticateWithGoogle(command, requestId, flowId).block();

      // Then
      assertThat(result).isNotNull();
      assertThat(result.token()).isEqualTo("dummy-jwt-token");
      assertThat(result.user()).isSameAs(user);

      verify(googleAuthClient).exchangeCodeForUserInfo(command.code(), null);
      verify(userRepository).findByAuthorizationId("google-user-id");
    }

    @Test
    void when_repositoryThrowsError_then_propagatesError() {
      // Given
      UUID requestId = UUID.randomUUID();
      UUID flowId = UUID.randomUUID();
      GoogleAuthCommand command = new GoogleAuthCommand("authorization-code", CODE_VERIFIER);

      GoogleUserInfo googleUserInfo = new GoogleUserInfo("google-user-id", "user@example.com", "Jane Doe", "https://example.com/pic.jpg");

      when(googleAuthClient.exchangeCodeForUserInfo(command.code(), CODE_VERIFIER))
          .thenReturn(Mono.just(googleUserInfo));

      when(userRepository.findByAuthorizationId("google-user-id"))
          .thenReturn(Mono.error(new RuntimeException("DB error")));

      // When / Then
      StepVerifier.create(target.authenticateWithGoogle(command, requestId, flowId))
          .expectErrorMatches(e -> e.getMessage().equals("DB error"))
          .verify();
    }
  }
}
