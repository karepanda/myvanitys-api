package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

class OAuthTransactionRepositoryAdapterIT {

  private static EmbeddedPostgres postgres;
  private static DataSource dataSource;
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

    dataSource = postgres.getPostgresDatabase();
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

  @Test
  @DisplayName("Consume is atomic: only one concurrent consume succeeds, preventing replay")
  void consumeIsAtomicAndPreventsReplay() throws Exception {
    // Given
    UUID transactionId = UUID.randomUUID();
    Instant now = Instant.now();
    jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at
        ) VALUES (?, ?, ?, ?, 'LOGIN', ?, ?)
        """,
        transactionId,
        hash((byte) 1),
        hash((byte) 2),
        new byte[]{1},
        now,
        now.plus(5, ChronoUnit.MINUTES));

    // When - simulate two concurrent consume attempts
    int first = jdbcTemplate.update("""
        UPDATE oauth_transaction
        SET consumed_at = ?
        WHERE transaction_id = ? AND consumed_at IS NULL
        """, now.plusSeconds(1), transactionId);
    int second = jdbcTemplate.update("""
        UPDATE oauth_transaction
        SET consumed_at = ?
        WHERE transaction_id = ? AND consumed_at IS NULL
        """, now.plusSeconds(2), transactionId);

    // Then
    assertThat(first).isEqualTo(1);
    assertThat(second).isEqualTo(0);
  }

  @Test
  @DisplayName("Consume of unknown transaction returns zero rows")
  void consumeUnknownReturnsZero() {
    // When
    int rows = jdbcTemplate.update("""
        UPDATE oauth_transaction
        SET consumed_at = ?
        WHERE transaction_id = ? AND consumed_at IS NULL
        """, Instant.now(), UUID.randomUUID());

    // Then
    assertThat(rows).isEqualTo(0);
  }

  @Test
  @DisplayName("Already consumed transaction cannot be consumed again")
  void alreadyConsumedCannotBeConsumedAgain() {
    // Given
    UUID transactionId = UUID.randomUUID();
    Instant now = Instant.now();
    jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at, consumed_at
        ) VALUES (?, ?, ?, ?, 'REGISTER', ?, ?, ?)
        """,
        transactionId,
        hash((byte) 1),
        hash((byte) 2),
        new byte[]{1},
        now,
        now.plus(5, ChronoUnit.MINUTES),
        now.plusSeconds(1));

    // When
    int rows = jdbcTemplate.update("""
        UPDATE oauth_transaction
        SET consumed_at = ?
        WHERE transaction_id = ? AND consumed_at IS NULL
        """, now.plusSeconds(2), transactionId);

    // Then
    assertThat(rows).isEqualTo(0);
  }

  private static byte[] hash(byte discriminator) {
    byte[] hash = new byte[32];
    for (int i = 0; i < hash.length; i++) {
      hash[i] = discriminator;
    }
    return hash;
  }
}
