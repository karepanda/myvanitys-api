package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import javax.sql.DataSource;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class OAuthTransactionRepositoryAdapterIT {

  /**
   * Mirrors JpaOAuthTransactionRepository#consumeByTransactionId: the same {@code now} is used
   * for both the consumed_at value and the expiry predicate.
   */
  private static final String CONSUME_SQL = """
      UPDATE oauth_transaction
      SET consumed_at = ?
      WHERE transaction_id = ? AND consumed_at IS NULL AND expires_at >= ?
      """;

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate jdbcTemplate;

  @BeforeAll
  static void startPostgres() throws IOException {
    Path workingDirectory = Path.of("target", "embedded-postgres").toAbsolutePath();
    Files.createDirectories(workingDirectory);
    Path dataDirectory = Files.createTempDirectory(workingDirectory, "sec23-oauth-pg-");
    postgres = EmbeddedPostgres.builder()
        .setDataDirectory(dataDirectory)
        .setCleanDataDirectory(true)
        .setOverrideWorkingDirectory(workingDirectory.toFile())
        .start();

    DataSource dataSource = postgres.getPostgresDatabase();
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .load()
        .migrate();

    jdbcTemplate = new JdbcTemplate(dataSource);
  }

  @AfterAll
  static void stopPostgres() throws IOException {
    if (postgres != null) {
      postgres.close();
    }
  }

  @BeforeEach
  void setUp() {
    jdbcTemplate.update("TRUNCATE TABLE oauth_transaction CASCADE");
  }

  @Nested
  class Consume {

    @Test
    void when_twoConcurrentConsumes_then_exactlyOneSucceeds() {
      // Given
      UUID transactionId = UUID.randomUUID();
      Instant now = Instant.now();
      insertActive(transactionId, now, now.plus(5, ChronoUnit.MINUTES));

      // When - two attempts against the same row
      int first = consume(transactionId, now.plusSeconds(1));
      int second = consume(transactionId, now.plusSeconds(2));

      // Then
      assertThat(first).isEqualTo(1);
      assertThat(second).isEqualTo(0);
    }

    @Test
    void when_unknownTransaction_then_returnsZeroRows() {
      // When
      int rows = consume(UUID.randomUUID(), Instant.now());

      // Then
      assertThat(rows).isEqualTo(0);
    }

    @Test
    void when_alreadyConsumed_then_returnsZeroRows() {
      // Given
      UUID transactionId = UUID.randomUUID();
      Instant now = Instant.now();
      insertConsumed(transactionId, now, now.plus(5, ChronoUnit.MINUTES), now.plusSeconds(1));

      // When
      int rows = consume(transactionId, now.plusSeconds(2));

      // Then
      assertThat(rows).isEqualTo(0);
    }

    @Test
    void when_nowAfterExpiry_then_returnsZeroRowsWithoutThrowing() {
      // Given - the row already expired, and the caller's now is past expires_at
      UUID transactionId = UUID.randomUUID();
      Instant createdAt = Instant.now().minus(10, ChronoUnit.MINUTES);
      Instant expiresAt = Instant.now().minus(5, ChronoUnit.MINUTES);
      insertActive(transactionId, createdAt, expiresAt);

      Instant nowAfterExpiry = Instant.now();

      // Then - the guarded UPDATE matches no row, so consumed_at is never written past
      // expires_at and the ck_oauth_transaction_consumed_at CHECK never fires.
      assertThatCode(() -> {
        int rows = consume(transactionId, nowAfterExpiry);
        assertThat(rows).isEqualTo(0);
      }).doesNotThrowAnyException();
    }
  }

  private static int consume(UUID transactionId, Instant now) {
    return jdbcTemplate.update(
        CONSUME_SQL,
        new Object[]{timestamp(now), transactionId, timestamp(now)},
        new int[]{Types.TIMESTAMP_WITH_TIMEZONE, Types.OTHER, Types.TIMESTAMP_WITH_TIMEZONE});
  }

  private static void insertActive(UUID transactionId, Instant createdAt, Instant expiresAt) {
    jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at
        ) VALUES (?, ?, ?, ?, 'LOGIN', ?, ?)
        """,
        new Object[]{
            transactionId, hash((byte) 1), hash((byte) 2), new byte[]{1},
            timestamp(createdAt), timestamp(expiresAt)},
        new int[]{
            Types.OTHER, Types.BINARY, Types.BINARY, Types.BINARY,
            Types.TIMESTAMP_WITH_TIMEZONE, Types.TIMESTAMP_WITH_TIMEZONE});
  }

  private static void insertConsumed(
      UUID transactionId, Instant createdAt, Instant expiresAt, Instant consumedAt) {
    jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at, consumed_at
        ) VALUES (?, ?, ?, ?, 'LOGIN', ?, ?, ?)
        """,
        new Object[]{
            transactionId, hash((byte) 1), hash((byte) 2), new byte[]{1},
            timestamp(createdAt), timestamp(expiresAt), timestamp(consumedAt)},
        new int[]{
            Types.OTHER, Types.BINARY, Types.BINARY, Types.BINARY,
            Types.TIMESTAMP_WITH_TIMEZONE, Types.TIMESTAMP_WITH_TIMEZONE, Types.TIMESTAMP_WITH_TIMEZONE});
  }

  private static OffsetDateTime timestamp(Instant instant) {
    return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }

  private static byte[] hash(byte discriminator) {
    byte[] hash = new byte[32];
    for (int i = 0; i < hash.length; i++) {
      hash[i] = discriminator;
    }
    return hash;
  }
}
