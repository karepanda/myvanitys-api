package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.infrastructure.persistence.repository.JpaOAuthTransactionRepository;
import com.myvanitys.api.auth.infrastructure.security.OAuthTransactionCrypto;
import com.myvanitys.api.common.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import reactor.test.StepVerifier;

/**
 * Adapter-level integration test that drives the real {@link OAuthTransactionRepositoryAdapter}
 * and the real {@link JpaOAuthTransactionRepository} against a PostgreSQL 16 Testcontainer where
 * Flyway owns the schema (V12).
 *
 * <p>This exercises the actual JPQL consume query, so the {@code expires_at} guard and the
 * {@code ck_oauth_transaction_consumed_at} CHECK constraint are real, not simulated.</p>
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "spring.docker.compose.enabled=false",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
    })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class OAuthTransactionRepositoryAdapterIT extends AbstractIntegrationTest {

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String BASE64_KEY = Base64.getEncoder().encodeToString(new byte[32]);

  private final OAuthTransactionCrypto encryptor = new OAuthTransactionCrypto(BASE64_KEY);

  @Autowired
  private OAuthTransactionRepositoryAdapter adapter;

  @Autowired
  private JpaOAuthTransactionRepository jpaRepository;

  @AfterEach
  void deleteTransactionsCreatedByThisTest() {
    jpaRepository.deleteAll();
  }

  @Nested
  class SaveAndFind {

    @Test
    void when_saved_then_findByStateHashRoundTripsEveryField() {
      // Given - a real ciphertext produced by the real encryptor
      String verifier = "round-trip-verifier";
      byte[] ciphertext = encryptor.encrypt(verifier).getBytes(StandardCharsets.UTF_8);
      byte[] stateHash = randomHash();
      byte[] browserBindingHash = randomHash();
      Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
      Instant expiresAt = createdAt.plusSeconds(300);
      OAuthTransaction transaction = new OAuthTransaction(
          UUID.randomUUID(),
          stateHash,
          browserBindingHash,
          ciphertext,
          OAuthTransactionMode.REGISTER,
          createdAt,
          expiresAt,
          null);

      // When
      saveThroughAdapter(transaction);
      Optional<OAuthTransaction> found = adapter.findByStateHash(stateHash).block();

      // Then - every column round-trips, and the reloaded ciphertext decrypts back to the verifier
      assertThat(found).isPresent();
      OAuthTransaction reloaded = found.get();
      assertThat(reloaded.getTransactionId()).isEqualTo(transaction.getTransactionId());
      assertThat(reloaded.getStateHash()).isEqualTo(stateHash);
      assertThat(reloaded.getBrowserBindingHash()).isEqualTo(browserBindingHash);
      assertThat(reloaded.getPkceVerifierEncrypted()).isEqualTo(ciphertext);
      assertThat(reloaded.getMode()).isEqualTo(OAuthTransactionMode.REGISTER);
      assertThat(reloaded.getCreatedAt().truncatedTo(ChronoUnit.MICROS)).isEqualTo(createdAt);
      assertThat(reloaded.getExpiresAt().truncatedTo(ChronoUnit.MICROS)).isEqualTo(expiresAt);
      assertThat(reloaded.getConsumedAt()).isNull();

      String decrypted = encryptor.decrypt(
          new String(reloaded.getPkceVerifierEncrypted(), StandardCharsets.UTF_8));
      assertThat(decrypted).isEqualTo(verifier);
    }
  }

  @Nested
  class Consume {

    @Test
    void when_eightConcurrentConsumes_then_exactlyOneSucceeds() throws Exception {
      // Given - one persisted, active transaction
      Instant now = Instant.now();
      UUID transactionId = saveThroughAdapter(
          newTransaction(now, now.plus(5, ChronoUnit.MINUTES))).getTransactionId();

      int attempts = 8;
      ExecutorService pool = Executors.newFixedThreadPool(attempts);
      CountDownLatch ready = new CountDownLatch(attempts);
      CountDownLatch startGate = new CountDownLatch(1);
      List<Future<Boolean>> results = new ArrayList<>();

      try {
        for (int i = 0; i < attempts; i++) {
          results.add(pool.submit(() -> {
            ready.countDown();
            startGate.await();
            return adapter.consume(transactionId, now).block();
          }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        startGate.countDown();

        int consumedCount = 0;
        for (Future<Boolean> result : results) {
          if (Boolean.TRUE.equals(result.get(15, TimeUnit.SECONDS))) {
            consumedCount++;
          }
        }

        // Then - the atomic UPDATE lets exactly one caller win
        assertThat(consumedCount).isEqualTo(1);
      } finally {
        pool.shutdownNow();
      }
    }

    @Test
    void when_unknownTransaction_then_returnsFalse() {
      // When
      Boolean consumed = adapter.consume(UUID.randomUUID(), Instant.now()).block();

      // Then
      assertThat(consumed).isFalse();
    }

    @Test
    void when_replayedAfterConsume_then_secondConsumeReturnsFalse() {
      // Given
      Instant now = Instant.now();
      UUID transactionId = saveThroughAdapter(
          newTransaction(now, now.plus(5, ChronoUnit.MINUTES))).getTransactionId();

      // When
      Boolean first = adapter.consume(transactionId, now).block();
      Boolean replay = adapter.consume(transactionId, now).block();

      // Then
      assertThat(first).isTrue();
      assertThat(replay).isFalse();
    }

    @Test
    void when_nowAfterExpiry_then_returnsFalseWithoutThrowing() {
      // Given - the row is already past expires_at
      Instant createdAt = Instant.now().minus(10, ChronoUnit.MINUTES);
      Instant expiresAt = Instant.now().minus(5, ChronoUnit.MINUTES);
      UUID transactionId = saveThroughAdapter(
          newTransaction(createdAt, expiresAt)).getTransactionId();

      // When - the guarded UPDATE matches no row instead of writing consumed_at past expires_at
      Boolean consumed = adapter.consume(transactionId, Instant.now()).block();

      // Then - false, and no CHECK-constraint violation propagated
      assertThat(consumed).isFalse();
    }

    @Test
    void when_nowEqualsExpiresAt_then_consumeReturnsTrue() {
      // Given - expires_at is exactly the instant passed to the guarded UPDATE
      Instant expiresAt = Instant.now().truncatedTo(ChronoUnit.MICROS).plusSeconds(60);
      UUID transactionId = saveThroughAdapter(
          newTransaction(expiresAt.minusSeconds(300), expiresAt)).getTransactionId();

      // When
      Boolean consumed = adapter.consume(transactionId, expiresAt).block();

      // Then - the inclusive "expires_at >= now" boundary still allows the consume
      assertThat(consumed).isTrue();
    }

    @Test
    void when_nowIsOneMicrosecondAfterExpiresAt_then_consumeReturnsFalse() {
      // Given - one microsecond past expiry (the finest PostgreSQL TIMESTAMPTZ resolution)
      Instant expiresAt = Instant.now().truncatedTo(ChronoUnit.MICROS).plusSeconds(60);
      UUID transactionId = saveThroughAdapter(
          newTransaction(expiresAt.minusSeconds(300), expiresAt)).getTransactionId();

      // When
      Boolean consumed = adapter.consume(transactionId, expiresAt.plus(1, ChronoUnit.MICROS)).block();

      // Then
      assertThat(consumed).isFalse();
    }
  }

  private OAuthTransaction saveThroughAdapter(OAuthTransaction transaction) {
    AtomicReference<OAuthTransaction> saved = new AtomicReference<>();
    StepVerifier.create(adapter.save(transaction))
        .assertNext(saved::set)
        .verifyComplete();
    return saved.get();
  }

  private static OAuthTransaction newTransaction(Instant createdAt, Instant expiresAt) {
    return new OAuthTransaction(
        UUID.randomUUID(),
        randomHash(),
        randomHash(),
        new byte[]{1, 2, 3},
        OAuthTransactionMode.LOGIN,
        createdAt,
        expiresAt,
        null);
  }

  private static byte[] randomHash() {
    byte[] hash = new byte[32];
    RANDOM.nextBytes(hash);
    return hash;
  }
}
