package com.myvanitys.api.auth.infrastructure.persistence;

import com.myvanitys.api.auth.infrastructure.config.AuthPersistenceProperties;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AuthPersistenceCleanupIT {

  private static EmbeddedPostgres postgres;
  private static JdbcTemplate jdbcTemplate;
  private static AuthPersistenceCleanup cleanup;
  private static AuthPersistenceProperties properties;

  @BeforeAll
  static void startPostgres() throws IOException {
    Path workingDirectory = Path.of("target", "embedded-postgres").toAbsolutePath();
    Files.createDirectories(workingDirectory);
    Path dataDirectory = Files.createTempDirectory(workingDirectory, "sec21-cleanup-pg-");
    postgres = EmbeddedPostgres.builder()
        .setDataDirectory(dataDirectory)
        .setCleanDataDirectory(true)
        .setOverrideWorkingDirectory(workingDirectory.toFile())
        .start();

    var dataSource = postgres.getPostgresDatabase();
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .load()
        .migrate();
    jdbcTemplate = new JdbcTemplate(dataSource);
    properties = new AuthPersistenceProperties();
    properties.setCleanupBatchSize(2);
    cleanup = new AuthPersistenceCleanup(
        jdbcTemplate,
        properties,
        new DataSourceTransactionManager(dataSource));
  }

  @AfterAll
  static void stopPostgres() throws IOException {
    if (postgres != null) {
      postgres.close();
    }
  }

  private UUID userId;

  @BeforeEach
  void setUp() {
    properties.setCleanupBatchSize(2);
    properties.setCleanupMaxBatches(10);
    jdbcTemplate.update(
        "TRUNCATE TABLE auth_rate_limit_counter, refresh_token, refresh_token_family, "
            + "oauth_transaction, \"user\" CASCADE");

    userId = UUID.randomUUID();
    jdbcTemplate.update("""
        INSERT INTO "user" (user_id, token, version, email, name, created_at)
        VALUES (?, ?, 0, ?, 'Cleanup Test', CURRENT_TIMESTAMP)
        """, userId, "cleanup-" + userId, userId + "@example.com");
  }

  @Test
  @DisplayName("Cleanup drains multiple batches and retains all tokens belonging to an active family")
  void cleanupDrainsMultipleBatchesAndPreservesActiveFamilyTokens() {
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    UUID activeFamily = insertFamily(now.plusHours(1), null);
    insertRefreshToken(activeFamily, now.minusMinutes(1), now.minusSeconds(1));
    insertUnconsumedRefreshToken(activeFamily, now.minusSeconds(30), now.plusMinutes(30));

    for (int i = 0; i < 5; i++) {
      insertOauthTransaction(i, now.minusMinutes(1));
      UUID terminalFamily = i == 0
          ? insertFamily(now.plusHours(1), now.minusSeconds(1))
          : insertFamily(now.minusSeconds(1), null);
      for (int token = 0; token < 3; token++) {
        insertRefreshToken(terminalFamily, now.minusMinutes(2), now.minusMinutes(1));
      }
      insertCounter(i, now.minusSeconds(1));
    }

    cleanup.cleanExpiredRecords();

    assertThat(count("oauth_transaction")).isZero();
    assertThat(count("refresh_token_family")).isEqualTo(1);
    assertThat(count("refresh_token")).isEqualTo(2);
    assertThat(count("auth_rate_limit_counter")).isZero();
    assertThat(countTokensOfFamily(activeFamily)).isEqualTo(2);
  }

  @Test
  @DisplayName("Cleanup stops every delete loop at the configured maximum number of batches")
  void cleanupStopsAtMaximumBatches() {
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    properties.setCleanupMaxBatches(2);

    for (int i = 0; i < 5; i++) {
      insertOauthTransaction(i, now.minusMinutes(1));
      UUID expiredFamily = insertFamily(now.minusSeconds(1), null);
      insertRefreshToken(expiredFamily, now.minusMinutes(2), now.minusMinutes(1));
      insertCounter(i, now.minusSeconds(1));
    }

    cleanup.cleanExpiredRecords();

    assertThat(count("oauth_transaction")).isEqualTo(1);
    assertThat(count("refresh_token_family")).isEqualTo(1);
    assertThat(count("refresh_token")).isEqualTo(1);
    assertThat(count("auth_rate_limit_counter")).isEqualTo(1);
  }

  @Test
  @DisplayName("A failure cleaning one record type does not roll back or block the others")
  void cleanupIsolatesFailuresBetweenRecordTypes() {
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    UUID expiredFamily = insertFamily(now.minusSeconds(1), null);
    insertRefreshToken(expiredFamily, now.minusMinutes(2), now.minusMinutes(1));
    insertCounter(1, now.minusSeconds(1));

    jdbcTemplate.execute("ALTER TABLE oauth_transaction RENAME TO unavailable_oauth_transaction");
    try {
      cleanup.cleanExpiredRecords();

      assertThat(count("refresh_token_family")).isZero();
      assertThat(count("refresh_token")).isZero();
      assertThat(count("auth_rate_limit_counter")).isZero();
    } finally {
      jdbcTemplate.execute("ALTER TABLE unavailable_oauth_transaction RENAME TO oauth_transaction");
    }
  }

  private void insertOauthTransaction(int discriminator, OffsetDateTime expiresAt) {
    OffsetDateTime createdAt = expiresAt.minusMinutes(5);
    jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at
        ) VALUES (?, ?, ?, ?, 'LOGIN', ?, ?)
        """,
        UUID.randomUUID(), hash(discriminator), hash(discriminator + 20), new byte[]{1}, createdAt, expiresAt);
  }

  private UUID insertFamily(OffsetDateTime expiresAt, OffsetDateTime revokedAt) {
    UUID familyId = UUID.randomUUID();
    OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).minusHours(2);
    jdbcTemplate.update("""
        INSERT INTO refresh_token_family (
          family_id, user_id, created_at, expires_at, revoked_at, revocation_reason
        ) VALUES (?, ?, ?, ?, ?, ?)
        """,
        familyId, userId, createdAt, expiresAt, revokedAt, revokedAt == null ? null : "LOGOUT");
    return familyId;
  }

  private void insertRefreshToken(UUID familyId, OffsetDateTime issuedAt, OffsetDateTime expiresAt) {
    UUID tokenId = UUID.randomUUID();
    jdbcTemplate.update("""
        INSERT INTO refresh_token (token_id, family_id, token_hash, issued_at, expires_at, consumed_at)
        VALUES (?, ?, ?, ?, ?, ?)
        """,
        tokenId, familyId, hash(tokenId), issuedAt, expiresAt, issuedAt.plusSeconds(1));
  }

  private void insertUnconsumedRefreshToken(UUID familyId, OffsetDateTime issuedAt, OffsetDateTime expiresAt) {
    UUID tokenId = UUID.randomUUID();
    jdbcTemplate.update("""
        INSERT INTO refresh_token (token_id, family_id, token_hash, issued_at, expires_at)
        VALUES (?, ?, ?, ?, ?)
        """, tokenId, familyId, hash(tokenId), issuedAt, expiresAt);
  }

  private void insertCounter(int discriminator, OffsetDateTime expiresAt) {
    jdbcTemplate.update("""
        INSERT INTO auth_rate_limit_counter (
          counter_id, counter_scope, subject_hash, window_started_at, request_count, expires_at
        ) VALUES (?, 'OAUTH_IP', ?, ?, 1, ?)
        """,
        UUID.randomUUID(), hash(discriminator + 40), expiresAt.minusMinutes(1), expiresAt);
  }

  private static final String COUNT_TOKENS_OF_FAMILY_SQL =
      "SELECT count(*) FROM refresh_token WHERE family_id = ?";

  private int count(String table) {
    return Objects.requireNonNull(
        jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class));
  }

  private int countTokensOfFamily(UUID familyId) {
    return Objects.requireNonNull(
        jdbcTemplate.queryForObject(COUNT_TOKENS_OF_FAMILY_SQL, Integer.class, familyId));
  }

  private static byte[] hash(int discriminator) {
    byte[] hash = new byte[32];
    Arrays.fill(hash, (byte) discriminator);
    return hash;
  }

  private static byte[] hash(UUID value) {
    return ByteBuffer.allocate(32)
        .putLong(value.getMostSignificantBits())
        .putLong(value.getLeastSignificantBits())
        .putLong(~value.getMostSignificantBits())
        .putLong(~value.getLeastSignificantBits())
        .array();
  }
}
