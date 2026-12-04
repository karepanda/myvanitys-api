package com.myvanitys.api.auth.infrastructure.persistence;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthPersistenceMigrationIT {

  private static final Set<String> AUTH_TABLES = Set.of(
      "oauth_transaction",
      "refresh_token_family",
      "refresh_token",
      "auth_rate_limit_counter");

  private static final Set<String> EXPIRY_INDEXES = Set.of(
      "idx_oauth_transaction_expires_at",
      "idx_refresh_token_family_expires_at",
      "idx_refresh_token_expires_at",
      "idx_auth_rate_limit_counter_expires_at");

  private static final Set<String> SECURITY_CONSTRAINTS = Set.of(
      "ck_oauth_transaction_state_hash_length",
      "ck_oauth_transaction_mode",
      "ck_refresh_token_hash_length",
      "ck_refresh_token_family_revocation_reason",
      "ck_auth_rate_limit_counter_subject_hash_length",
      "ck_auth_rate_limit_counter_request_count");

  private static EmbeddedPostgres postgres;

  @BeforeAll
  static void startPostgres() throws IOException {
    Path workingDirectory = Path.of("target", "embedded-postgres").toAbsolutePath();
    Files.createDirectories(workingDirectory);
    Path dataDirectory = Files.createTempDirectory(workingDirectory, "sec21-migration-pg-");
    postgres = EmbeddedPostgres.builder()
        .setDataDirectory(dataDirectory)
        .setCleanDataDirectory(true)
        .setOverrideWorkingDirectory(workingDirectory.toFile())
        .start();
  }

  @AfterAll
  static void stopPostgres() throws IOException {
    if (postgres != null) {
      postgres.close();
    }
  }

  @Test
  @DisplayName("A clean database receives the auth schema, constraints and expiry indexes")
  void cleanInstallCreatesAuthPersistence() throws Exception {
    DataSource dataSource = createDatabase("sec21_clean");

    migrate(dataSource, null);

    try (Connection connection = dataSource.getConnection()) {
      assertThat(readNames(connection, """
          SELECT table_name
          FROM information_schema.tables
          WHERE table_schema = 'public' AND table_name IN (
            'oauth_transaction', 'refresh_token_family', 'refresh_token', 'auth_rate_limit_counter'
          )
          """)).containsExactlyInAnyOrderElementsOf(AUTH_TABLES);
      assertThat(readNames(connection, """
          SELECT indexname
          FROM pg_indexes
          WHERE schemaname = 'public' AND indexname LIKE '%expires_at%'
          """)).containsAll(EXPIRY_INDEXES);
      assertThat(readNames(connection, """
          SELECT constraint_name
          FROM information_schema.table_constraints
          WHERE constraint_schema = 'public' AND constraint_type = 'CHECK'
          """)).containsAll(SECURITY_CONSTRAINTS);
      assertThat(countSuccessfulV12Migration(connection)).isEqualTo(1);
    }
  }

  @Test
  @DisplayName("An existing version 11 database upgrades additively without changing existing data")
  void upgradeFromPreviousVersionPreservesData() throws Exception {
    DataSource dataSource = createDatabase("sec21_upgrade");
    migrate(dataSource, "11");

    UUID existingUserId = UUID.randomUUID();
    try (Connection connection = dataSource.getConnection();
         var statement = connection.prepareStatement("""
             INSERT INTO "user" (user_id, token, version, email, name, created_at)
             VALUES (?, ?, 0, ?, 'Existing User', CURRENT_TIMESTAMP)
             """)) {
      statement.setObject(1, existingUserId);
      statement.setString(2, "upgrade-user-" + existingUserId);
      statement.setString(3, existingUserId + "@example.com");
      statement.executeUpdate();
      assertThat(readNames(connection, """
          SELECT table_name
          FROM information_schema.tables
          WHERE table_schema = 'public' AND table_name = 'oauth_transaction'
          """)).isEmpty();
    }

    migrate(dataSource, null);

    try (Connection connection = dataSource.getConnection();
         var statement = connection.prepareStatement("SELECT count(*) FROM \"user\" WHERE user_id = ?")) {
      statement.setObject(1, existingUserId);
      try (ResultSet resultSet = statement.executeQuery()) {
        assertThat(resultSet.next()).isTrue();
        assertThat(resultSet.getInt(1)).isEqualTo(1);
      }
      assertThat(readNames(connection, """
          SELECT table_name
          FROM information_schema.tables
          WHERE table_schema = 'public' AND table_name IN (
            'oauth_transaction', 'refresh_token_family', 'refresh_token', 'auth_rate_limit_counter'
          )
          """)).containsExactlyInAnyOrderElementsOf(AUTH_TABLES);
    }
  }

  @Test
  @DisplayName("Database constraints reject invalid auth records and multiple current family tokens")
  void constraintsRejectInvalidRecords() throws Exception {
    DataSource dataSource = createDatabase("sec21_constraints");
    migrate(dataSource, null);
    var jdbcTemplate = new JdbcTemplate(dataSource);
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at
        ) VALUES (?, ?, ?, ?, 'LOGIN', ?, ?)
        """, UUID.randomUUID(), new byte[31], hash(1), new byte[]{1}, now, now.plusMinutes(5)))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO oauth_transaction (
          transaction_id, state_hash, browser_binding_hash, pkce_verifier_encrypted,
          mode, created_at, expires_at
        ) VALUES (?, ?, ?, ?, 'INVALID', ?, ?)
        """, UUID.randomUUID(), hash(6), hash(7), new byte[]{1}, now, now.plusMinutes(5)))
        .isInstanceOf(DataIntegrityViolationException.class);

    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO refresh_token_family (family_id, user_id, created_at, expires_at)
        VALUES (?, ?, ?, ?)
        """, UUID.randomUUID(), UUID.randomUUID(), now, now.plusHours(1)))
        .isInstanceOf(DataIntegrityViolationException.class);

    UUID userId = UUID.randomUUID();
    jdbcTemplate.update("""
        INSERT INTO "user" (user_id, token, version, email, name, created_at)
        VALUES (?, ?, 0, ?, 'Constraint Test', ?)
        """, userId, "constraint-" + userId, userId + "@example.com", now);
    UUID familyId = UUID.randomUUID();
    jdbcTemplate.update("""
        INSERT INTO refresh_token_family (family_id, user_id, created_at, expires_at)
        VALUES (?, ?, ?, ?)
        """, familyId, userId, now, now.plusHours(1));

    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO refresh_token (token_id, family_id, token_hash, issued_at, expires_at)
        VALUES (?, ?, ?, ?, ?)
        """, UUID.randomUUID(), UUID.randomUUID(), hash(2), now, now.plusMinutes(30)))
        .isInstanceOf(DataIntegrityViolationException.class);

    jdbcTemplate.update("""
        INSERT INTO refresh_token (token_id, family_id, token_hash, issued_at, expires_at)
        VALUES (?, ?, ?, ?, ?)
        """, UUID.randomUUID(), familyId, hash(3), now, now.plusMinutes(30));
    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO refresh_token (token_id, family_id, token_hash, issued_at, expires_at)
        VALUES (?, ?, ?, ?, ?)
        """, UUID.randomUUID(), familyId, hash(4), now, now.plusMinutes(30)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("uq_refresh_token_family_active");

    assertThatThrownBy(() -> jdbcTemplate.update("""
        INSERT INTO auth_rate_limit_counter (
          counter_id, counter_scope, subject_hash, window_started_at, request_count, expires_at
        ) VALUES (?, 'TEST', ?, ?, -1, ?)
        """, UUID.randomUUID(), hash(5), now, now.plusMinutes(1)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private static DataSource createDatabase(String databaseName) throws SQLException {
    try (Connection connection = postgres.getPostgresDatabase().getConnection();
         Statement statement = connection.createStatement()) {
      statement.execute("CREATE DATABASE " + databaseName);
    }
    return postgres.getDatabase("postgres", databaseName);
  }

  private static void migrate(DataSource dataSource, String target) {
    var configuration = Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration");
    if (target != null) {
      configuration.target(target);
    }
    configuration.load().migrate();
  }

  private static Set<String> readNames(Connection connection, String sql) throws SQLException {
    var names = new java.util.HashSet<String>();
    try (Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(sql)) {
      while (resultSet.next()) {
        names.add(resultSet.getString(1));
      }
    }
    return names;
  }

  private static int countSuccessfulV12Migration(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement();
         ResultSet resultSet = statement.executeQuery(
             "SELECT count(*) FROM flyway_schema_history WHERE version = '12' AND success")) {
      assertThat(resultSet.next()).isTrue();
      return resultSet.getInt(1);
    }
  }

  private static byte[] hash(int discriminator) {
    byte[] hash = new byte[32];
    Arrays.fill(hash, (byte) discriminator);
    return hash;
  }
}
