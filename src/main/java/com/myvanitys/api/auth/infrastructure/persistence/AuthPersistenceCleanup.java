package com.myvanitys.api.auth.infrastructure.persistence;

import com.myvanitys.api.auth.infrastructure.config.AuthPersistenceProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

@Slf4j
@Component
public class AuthPersistenceCleanup {

  private static final String DELETE_EXPIRED_OAUTH_TRANSACTIONS = """
      WITH expired AS (
          SELECT transaction_id
          FROM oauth_transaction
          WHERE expires_at <= CURRENT_TIMESTAMP
          ORDER BY expires_at, transaction_id
          LIMIT ?
          FOR UPDATE SKIP LOCKED
      )
      DELETE FROM oauth_transaction target
      USING expired
      WHERE target.transaction_id = expired.transaction_id
      """;

  private static final String DELETE_TERMINAL_REFRESH_TOKENS = """
      WITH terminal AS (
          SELECT token.token_id
          FROM refresh_token token
          JOIN refresh_token_family family ON family.family_id = token.family_id
          WHERE family.expires_at <= CURRENT_TIMESTAMP OR family.revoked_at IS NOT NULL
          ORDER BY COALESCE(family.revoked_at, family.expires_at), family.family_id, token.token_id
          LIMIT ?
          FOR UPDATE OF token SKIP LOCKED
      )
      DELETE FROM refresh_token target
      USING terminal
      WHERE target.token_id = terminal.token_id
      """;

  private static final String DELETE_EMPTY_TERMINAL_REFRESH_FAMILIES = """
      WITH terminal AS (
          SELECT family.family_id
          FROM refresh_token_family family
          WHERE (family.expires_at <= CURRENT_TIMESTAMP OR family.revoked_at IS NOT NULL)
            AND NOT EXISTS (
              SELECT 1
              FROM refresh_token token
              WHERE token.family_id = family.family_id
            )
          ORDER BY COALESCE(family.revoked_at, family.expires_at), family.family_id
          LIMIT ?
          FOR UPDATE OF family SKIP LOCKED
      )
      DELETE FROM refresh_token_family target
      USING terminal
      WHERE target.family_id = terminal.family_id
      """;

  private static final String DELETE_EXPIRED_COUNTERS = """
      WITH expired AS (
          SELECT counter_id
          FROM auth_rate_limit_counter
          WHERE expires_at <= CURRENT_TIMESTAMP
          ORDER BY expires_at, counter_id
          LIMIT ?
          FOR UPDATE SKIP LOCKED
      )
      DELETE FROM auth_rate_limit_counter target
      USING expired
      WHERE target.counter_id = expired.counter_id
      """;

  private final JdbcTemplate jdbcTemplate;
  private final AuthPersistenceProperties properties;
  private final TransactionTemplate transactionTemplate;

  public AuthPersistenceCleanup(
      JdbcTemplate jdbcTemplate,
      AuthPersistenceProperties properties,
      PlatformTransactionManager transactionManager) {
    this.jdbcTemplate = jdbcTemplate;
    this.properties = properties;
    this.transactionTemplate = new TransactionTemplate(transactionManager);
    this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @Scheduled(fixedDelayString = "#{@authPersistenceProperties.cleanupInterval.toMillis()}")
  public void cleanExpiredRecords() {
    int oauthTransactions = cleanInBatches("OAuth transactions", DELETE_EXPIRED_OAUTH_TRANSACTIONS);
    int refreshTokens = cleanInBatches("terminal refresh tokens", DELETE_TERMINAL_REFRESH_TOKENS);
    int refreshFamilies = cleanInBatches("terminal refresh families", DELETE_EMPTY_TERMINAL_REFRESH_FAMILIES);
    int counters = cleanInBatches("authentication counters", DELETE_EXPIRED_COUNTERS);

    if (oauthTransactions + refreshTokens + refreshFamilies + counters > 0) {
      log.info(
          "Cleaned authentication persistence records: oauthTransactions={}, refreshTokens={}, "
              + "refreshFamilies={}, counters={}",
          oauthTransactions,
          refreshTokens,
          refreshFamilies,
          counters);
    }
  }

  private int cleanInBatches(String recordType, String sql) {
    int totalDeleted = 0;
    int batchSize = properties.getCleanupBatchSize();

    try {
      for (int batch = 0; batch < properties.getCleanupMaxBatches(); batch++) {
        int deleted = Objects.requireNonNull(transactionTemplate.execute(
            _ -> jdbcTemplate.update(sql, batchSize)));
        totalDeleted += deleted;
        if (deleted < batchSize) {
          break;
        }
      }
    } catch (RuntimeException exception) {
      log.error("Failed to clean {} after deleting {} records", recordType, totalDeleted, exception);
    }

    return totalDeleted;
  }
}
