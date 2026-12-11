package com.myvanitys.api.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.domain.port.secondary.TokenGenerator;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.valueobject.EntityId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

@ExtendWith(MockitoExtension.class)
class AuthenticationLogRedactionTest {

  private static final String SYNTHETIC_AUTH_CODE = "synthetic-secret-authorization-code";

  private static final String SYNTHETIC_CODE_VERIFIER = "synthetic-secret-pkce-verifier";

  private static final String SYNTHETIC_EMAIL = "jane.doe@example.com";

  private static final String SYNTHETIC_GOOGLE_ID = "google-oauth-subject-123";

  @Mock
  private GoogleAuthClient googleAuthClient;

  @Mock
  private OAuthTransactionUseCase oAuthTransactionUseCase;

  @Mock
  private TokenGenerator tokenGenerator;

  @Mock
  private UserRepository userRepository;

  private GoogleAuthentication googleAuthentication;

  private ListAppender<ILoggingEvent> appender;

  private Logger logger;

  @BeforeEach
  void setUp() {
    googleAuthentication = new GoogleAuthentication(
        googleAuthClient, oAuthTransactionUseCase, userRepository, tokenGenerator);

    logger = (Logger) LoggerFactory.getLogger(GoogleAuthentication.class);
    logger.setLevel(Level.INFO);
    appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
  }

  @Test
  void shouldNotLogAuthorizationCodeOrEmail() {
    GoogleAuthCommand command = GoogleAuthCommand.of(
        SYNTHETIC_AUTH_CODE, "synthetic-oauth-state", new BrowserBindingHash(new byte[32]));
    GoogleUserInfo googleUserInfo = new GoogleUserInfo(SYNTHETIC_GOOGLE_ID, SYNTHETIC_EMAIL, "Jane Doe", "https://example.com/pic.jpg");

    User user = new User(new EntityId(UUID.randomUUID()), SYNTHETIC_GOOGLE_ID, SYNTHETIC_EMAIL, "Jane Doe");

    when(oAuthTransactionUseCase.consumeTransaction(any(CallbackOAuthTransactionCommand.class)))
        .thenReturn(Mono.just(new ConsumedOAuthTransaction(
            UUID.randomUUID(), OAuthTransactionMode.LOGIN, SYNTHETIC_CODE_VERIFIER)));
    when(googleAuthClient.exchangeCodeForUserInfo(SYNTHETIC_AUTH_CODE, SYNTHETIC_CODE_VERIFIER))
        .thenReturn(Mono.just(googleUserInfo));
    when(userRepository.findByAuthorizationId(SYNTHETIC_GOOGLE_ID)).thenReturn(Mono.just(user));
    when(tokenGenerator.createClaimsFromUser(user)).thenReturn(null);
    when(tokenGenerator.generateToken(any())).thenReturn("synthetic-jwt");

    googleAuthentication.authenticateWithGoogle(command, UUID.randomUUID(), UUID.randomUUID()).block();

    String logged = appender.list.stream()
        .map(ILoggingEvent::getFormattedMessage)
        .reduce("", (a, b) -> a + "\n" + b);

    assertThat(logged).doesNotContain(SYNTHETIC_AUTH_CODE);
    assertThat(logged).doesNotContain(SYNTHETIC_CODE_VERIFIER);
    assertThat(logged).doesNotContain(SYNTHETIC_EMAIL);
    assertThat(logged).doesNotContain(SYNTHETIC_GOOGLE_ID);
    assertThat(logged).contains("***@example.com");
  }
}
