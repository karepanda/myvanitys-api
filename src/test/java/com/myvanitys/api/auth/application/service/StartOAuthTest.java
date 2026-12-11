package com.myvanitys.api.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.StartOAuthUseCase;
import com.myvanitys.api.auth.application.port.primary.command.InitiateOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.StartOAuthCommand;
import com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

@ExtendWith(MockitoExtension.class)
class StartOAuthTest {

  @Mock
  private OAuthTransactionUseCase oAuthTransactionUseCase;

  @Mock
  private GoogleAuthClient googleAuthClient;

  private StartOAuthUseCase target;

  private static final BrowserBindingHash BROWSER_BINDING_HASH =
      new BrowserBindingHash(new byte[32]);
  private static final Duration TTL = Duration.ofMinutes(5);
  private static final URI AUTHORIZATION_URI = URI.create(
      "https://accounts.google.com/o/oauth2/v2/auth?state=state&code_challenge=challenge");

  @BeforeEach
  void setUp() {
    target = new StartOAuth(oAuthTransactionUseCase, googleAuthClient);
  }

  @Test
  void whenStart_thenCreatesTransactionAndBuildsUri() {
    // Given
    StartOAuthCommand command = new StartOAuthCommand(
        BROWSER_BINDING_HASH, OAuthTransactionMode.LOGIN, TTL);
    OAuthTransactionResult result = new OAuthTransactionResult(
        UUID.randomUUID(), "state", "challenge", OAuthTransactionMode.LOGIN);
    when(oAuthTransactionUseCase.createTransaction(any(InitiateOAuthTransactionCommand.class)))
        .thenReturn(Mono.just(result));
    when(googleAuthClient.buildAuthorizationUri("state", "challenge"))
        .thenReturn(AUTHORIZATION_URI);

    // When
    URI uri = target.start(command).block();

    // Then
    assertThat(uri).isEqualTo(AUTHORIZATION_URI);
    ArgumentCaptor<InitiateOAuthTransactionCommand> captor = ArgumentCaptor.forClass(
        InitiateOAuthTransactionCommand.class);
    verify(oAuthTransactionUseCase).createTransaction(captor.capture());
    assertThat(captor.getValue().browserBindingHash()).isEqualTo(BROWSER_BINDING_HASH);
    assertThat(captor.getValue().mode()).isEqualTo(OAuthTransactionMode.LOGIN);
    assertThat(captor.getValue().ttl()).isEqualTo(TTL);
    verify(googleAuthClient).buildAuthorizationUri("state", "challenge");
  }

  @Test
  void whenCreateTransactionErrors_thenBuildAuthorizationUriNeverCalled() {
    // Given
    StartOAuthCommand command = new StartOAuthCommand(
        BROWSER_BINDING_HASH, OAuthTransactionMode.REGISTER, TTL);
    when(oAuthTransactionUseCase.createTransaction(any()))
        .thenReturn(Mono.error(new RuntimeException("db failure")));

    // When / Then
    assertThatThrownBy(() -> target.start(command).block())
        .isInstanceOf(RuntimeException.class)
        .hasMessage("db failure");
    verify(googleAuthClient, never()).buildAuthorizationUri(any(), any());
  }
}
