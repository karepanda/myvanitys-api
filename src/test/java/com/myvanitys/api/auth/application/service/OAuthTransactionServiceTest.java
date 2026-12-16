package com.myvanitys.api.auth.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.InitiateOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.Sha256;
import com.myvanitys.api.auth.domain.port.secondary.OAuthTransactionRepository;
import com.myvanitys.api.auth.infrastructure.security.OAuthTransactionCrypto;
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
class OAuthTransactionServiceTest {

  private static final String BASE64_KEY = Base64.getEncoder()
      .encodeToString(new byte[32]);

  private static final BrowserBindingHash BROWSER_BINDING = new BrowserBindingHash(hash((byte) 1));

  @Mock
  private OAuthTransactionRepository repository;

  private OAuthTransactionService target;
  private OAuthTransactionCrypto crypto;

  @BeforeEach
  void setUp() {
    crypto = new OAuthTransactionCrypto(BASE64_KEY);
    target = new OAuthTransactionService(repository, crypto, Clock.systemUTC());
  }

  private OAuthTransactionService targetWithClock(Clock clock) {
    return new OAuthTransactionService(repository, crypto, clock);
  }

  @Nested
  class CreateTransaction {

    @Test
    void when_initiate_then_generatesStateAndCodeChallengeAndStoresEncryptedVerifier() {
      // Given
      InitiateOAuthTransactionCommand command = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.LOGIN, Duration.ofMinutes(5));
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      // When
      OAuthTransactionResult result = target.createTransaction(command).block();

      // Then
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository).save(captor.capture());
      OAuthTransaction stored = captor.getValue();

      assertThat(result).isNotNull();
      assertThat(result.state()).isNotBlank();
      assertThat(result.codeChallenge()).isNotBlank();
      assertThat(result.mode()).isEqualTo(OAuthTransactionMode.LOGIN);
      assertThat(result.transactionId()).isEqualTo(stored.getTransactionId());

      String verifier = crypto.decrypt(stored.getPkceVerifierEncrypted());
      assertThat(result.codeChallenge()).isEqualTo(computeChallenge(verifier));
      assertThat(result.state()).isNotEqualTo(verifier);
      assertThat(result.codeChallenge()).isNotEqualTo(verifier);
    }

    @Test
    void when_registerMode_then_preservesRegisterModeInSavedTransaction() {
      // Given
      InitiateOAuthTransactionCommand command = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.REGISTER, Duration.ofMinutes(5));
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      // When
      target.createTransaction(command).block();

      // Then
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository).save(captor.capture());
      assertThat(captor.getValue().getMode()).isEqualTo(OAuthTransactionMode.REGISTER);
    }

    @Test
    void when_initiate_then_expiresAtEqualsCreatedAtPlusTtl() {
      // Given
      Duration ttl = Duration.ofMinutes(5);
      InitiateOAuthTransactionCommand command = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.LOGIN, ttl);
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      // When
      target.createTransaction(command).block();

      // Then
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository).save(captor.capture());
      OAuthTransaction stored = captor.getValue();
      assertThat(stored.getExpiresAt()).isEqualTo(stored.getCreatedAt().plus(ttl));
    }

    @Test
    void when_initiate_then_usesInjectedClockForCreatedAtAndExpiresAt() {
      // Given
      Instant fixedNow = Instant.parse("2026-12-10T10:00:00Z");
      Duration ttl = Duration.ofMinutes(5);
      OAuthTransactionService fixedClockTarget =
          targetWithClock(Clock.fixed(fixedNow, ZoneOffset.UTC));
      InitiateOAuthTransactionCommand command = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.LOGIN, ttl);
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      // When
      fixedClockTarget.createTransaction(command).block();

      // Then
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository).save(captor.capture());
      OAuthTransaction stored = captor.getValue();
      assertThat(stored.getCreatedAt()).isEqualTo(fixedNow);
      assertThat(stored.getExpiresAt()).isEqualTo(fixedNow.plus(ttl));
    }

    @Test
    void when_createTransactionTwice_then_stateAndCiphertextDiffer() {
      // Given
      InitiateOAuthTransactionCommand command = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.LOGIN, Duration.ofMinutes(5));
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      // When
      OAuthTransactionResult first = target.createTransaction(command).block();
      OAuthTransactionResult second = target.createTransaction(command).block();

      // Then
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository, times(2)).save(captor.capture());
      OAuthTransaction firstStored = captor.getAllValues().get(0);
      OAuthTransaction secondStored = captor.getAllValues().get(1);

      assertThat(first.state()).isNotEqualTo(second.state());
      assertThat(firstStored.getPkceVerifierEncrypted())
          .isNotEqualTo(secondStored.getPkceVerifierEncrypted());
    }
  }

  @Nested
  class ConsumeTransaction {

    private CallbackOAuthTransactionCommand callbackCommand(String state) {
      return new CallbackOAuthTransactionCommand(state, BROWSER_BINDING);
    }

    private OAuthTransaction storedTransaction(
        String state,
        String verifier,
        OAuthTransactionMode mode,
        Instant createdAt,
        Instant expiresAt,
        Instant consumedAt
    ) {
      return new OAuthTransaction(
          UUID.randomUUID(),
          Sha256.of(state),
          BROWSER_BINDING.value(),
          crypto.encrypt(verifier),
          mode,
          createdAt,
          expiresAt,
          consumedAt
      );
    }

    @Test
    void when_validTransaction_then_consumesAndReturnsDecryptedVerifierForServerSideExchange() {
      // Given - run the real initiation so the challenge and encrypted verifier are consistent
      InitiateOAuthTransactionCommand initiate = new InitiateOAuthTransactionCommand(
          BROWSER_BINDING, OAuthTransactionMode.LOGIN, Duration.ofMinutes(5));
      when(repository.save(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0, OAuthTransaction.class)));

      OAuthTransactionResult initiated = target.createTransaction(initiate).block();
      ArgumentCaptor<OAuthTransaction> captor = ArgumentCaptor.forClass(OAuthTransaction.class);
      verify(repository).save(captor.capture());
      OAuthTransaction stored = captor.getValue();

      when(repository.findByStateHash(stored.getStateHash())).thenReturn(Mono.just(Optional.of(stored)));
      when(repository.consume(eq(stored.getTransactionId()), any(Instant.class))).thenReturn(Mono.just(true));

      // When
      ConsumedOAuthTransaction consumed = target.consumeTransaction(
          callbackCommand(initiated.state())).block();

      // Then
      assertThat(consumed).isNotNull();
      assertThat(consumed.transactionId()).isEqualTo(stored.getTransactionId());
      assertThat(consumed.mode()).isEqualTo(OAuthTransactionMode.LOGIN);
      assertThat(consumed.codeVerifier()).isNotBlank();
      // The returned verifier is exactly the one that derives the S256 challenge sent to the provider
      assertThat(computeChallenge(consumed.codeVerifier())).isEqualTo(initiated.codeChallenge());
      verify(repository).consume(eq(stored.getTransactionId()), any(Instant.class));
    }

    @Test
    void when_stateMismatch_then_throwsOAuthTransactionException() {
      // Given
      when(repository.findByStateHash(any())).thenReturn(Mono.just(Optional.empty()));

      // When / Then
      StepVerifier.create(target.consumeTransaction(callbackCommand("unknown-state")))
          .expectErrorMatches(e -> e instanceof OAuthTransactionException
              && e.getMessage().contains("Invalid or expired OAuth state"))
          .verify();

      verify(repository, never()).consume(any(), any());
    }

    @Test
    void when_replayAlreadyConsumed_then_throwsOAuthTransactionException() {
      // Given
      String state = "replay-state";
      OAuthTransaction transaction = storedTransaction(
          state, "replay-verifier", OAuthTransactionMode.REGISTER,
          Instant.now(), Instant.now().plus(5, ChronoUnit.MINUTES), Instant.now());

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));

      // When / Then
      StepVerifier.create(target.consumeTransaction(callbackCommand(state)))
          .expectErrorMatches(e -> e instanceof OAuthTransactionException
              && e.getMessage().contains("already consumed"))
          .verify();

      verify(repository, never()).consume(any(), any());
    }

    @Test
    void when_browserBindingMismatch_then_throwsOAuthTransactionException() {
      // Given
      String state = "binding-state";
      OAuthTransaction transaction = storedTransaction(
          state, "binding-verifier", OAuthTransactionMode.LOGIN,
          Instant.now(), Instant.now().plus(5, ChronoUnit.MINUTES), null);

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));

      // When / Then - different browser binding
      StepVerifier.create(target.consumeTransaction(
              new CallbackOAuthTransactionCommand(state, new BrowserBindingHash(hash((byte) 2)))))
          .expectErrorMatches(e -> e instanceof OAuthTransactionException
              && e.getMessage().contains("browser binding mismatch"))
          .verify();

      verify(repository, never()).consume(any(), any());
    }

    @Test
    void when_expired_then_throwsOAuthTransactionException() {
      // Given
      String state = "expired-state";
      OAuthTransaction transaction = storedTransaction(
          state, "expired-verifier", OAuthTransactionMode.LOGIN,
          Instant.now().minus(10, ChronoUnit.MINUTES), Instant.now().minus(5, ChronoUnit.MINUTES), null);

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));

      // When / Then
      StepVerifier.create(target.consumeTransaction(callbackCommand(state)))
          .expectErrorMatches(e -> e instanceof OAuthTransactionException
              && e.getMessage().contains("expired"))
          .verify();

      verify(repository, never()).consume(any(), any());
    }

    @Test
    void when_consumedExactlyAtExpiresAt_then_acceptedBecauseExpiryIsStrictlyAfterExpiresAt() {
      // Given - current implementation rejects only when now is strictly after expiresAt
      Instant fixedNow = Instant.parse("2026-12-10T10:00:00Z");
      String state = "boundary-equal-state";
      OAuthTransaction transaction = storedTransaction(
          state, "boundary-verifier", OAuthTransactionMode.LOGIN,
          fixedNow.minusSeconds(300), fixedNow, null);
      OAuthTransactionService fixedClockTarget =
          targetWithClock(Clock.fixed(fixedNow, ZoneOffset.UTC));

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));
      when(repository.consume(eq(transaction.getTransactionId()), any(Instant.class))).thenReturn(Mono.just(true));

      // When / Then
      ConsumedOAuthTransaction consumed = fixedClockTarget.consumeTransaction(callbackCommand(state)).block();

      assertThat(consumed).isNotNull();
      assertThat(consumed.codeVerifier()).isEqualTo("boundary-verifier");
      verify(repository).consume(eq(transaction.getTransactionId()), eq(fixedNow));
    }

    @Test
    void when_consumedBeforeExpiresAt_then_accepted() {
      // Given
      Instant fixedNow = Instant.parse("2026-12-10T10:00:00Z");
      String state = "before-expiry-state";
      OAuthTransaction transaction = storedTransaction(
          state, "before-verifier", OAuthTransactionMode.LOGIN,
          fixedNow.minusSeconds(300), fixedNow.plusSeconds(1), null);
      OAuthTransactionService fixedClockTarget =
          targetWithClock(Clock.fixed(fixedNow, ZoneOffset.UTC));

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));
      when(repository.consume(eq(transaction.getTransactionId()), any(Instant.class))).thenReturn(Mono.just(true));

      // When / Then
      ConsumedOAuthTransaction consumed = fixedClockTarget.consumeTransaction(callbackCommand(state)).block();

      assertThat(consumed).isNotNull();
      assertThat(consumed.codeVerifier()).isEqualTo("before-verifier");
      verify(repository).consume(eq(transaction.getTransactionId()), eq(fixedNow));
    }

    @Test
    void when_consumedOneMillisecondAfterExpiresAt_then_rejectedAsExpired() {
      // Given - the clock is one millisecond past expiresAt
      Instant fixedNow = Instant.parse("2026-12-10T10:00:00Z");
      Instant expiresAt = fixedNow.minusMillis(1);
      String state = "boundary-past-state";
      OAuthTransaction transaction = storedTransaction(
          state, "past-verifier", OAuthTransactionMode.LOGIN,
          expiresAt.minusSeconds(300), expiresAt, null);
      OAuthTransactionService fixedClockTarget =
          targetWithClock(Clock.fixed(fixedNow, ZoneOffset.UTC));

      when(repository.findByStateHash(Sha256.of(state))).thenReturn(Mono.just(Optional.of(transaction)));

      // When / Then
      StepVerifier.create(fixedClockTarget.consumeTransaction(callbackCommand(state)))
          .expectErrorMatches(e -> e instanceof OAuthTransactionException
              && e.getMessage().contains("expired"))
          .verify();

      verify(repository, never()).consume(any(), any());
    }
  }

  private static byte[] hash(byte discriminator) {
    byte[] hash = new byte[32];
    for (int i = 0; i < hash.length; i++) {
      hash[i] = discriminator;
    }
    return hash;
  }

  private static String computeChallenge(String verifier) {
    try {
      byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
