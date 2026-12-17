package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore;
import com.myvanitys.api.auth.infrastructure.config.RefreshProperties;
import io.micrometer.core.instrument.MeterRegistry;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class RefreshTokenStoreAdapter implements RefreshTokenStore {
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transactions;
  private final RefreshProperties properties;
  private final Clock clock;
  private final MeterRegistry metrics;
  private final SecureRandom random = new SecureRandom();

  public RefreshTokenStoreAdapter(JdbcTemplate jdbc, TransactionTemplate transactions,
      RefreshProperties properties, Clock clock, MeterRegistry metrics) {
    this.jdbc = jdbc;
    // Own the commit boundary, including when a caller already has a transaction.
    this.transactions = new TransactionTemplate(transactions.getTransactionManager());
    this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    this.properties = properties;
    this.clock = clock;
    this.metrics = metrics;
  }

  @Override
  public Issued issue(UUID userId) {
    return transactions.execute(status -> {
      Instant now = clock.instant();
      UUID family = UUID.randomUUID();
      Instant expiry = now.plus(properties.getLifetime());
      jdbc.update("INSERT INTO refresh_token_family (family_id,user_id,created_at,expires_at) VALUES (?,?,?,?)",
          family, userId, Timestamp.from(now), Timestamp.from(expiry));
      return insert(family, userId, now, expiry);
    });
  }

  @Override
  public <T> Optional<T> rotate(String token, Function<Issued, T> prepareSession) {
    if (!valid(token)) {
      count("invalid");
      return Optional.empty();
    }
    Outcome<T> outcome = transactions.execute(status -> {
      Family family = lockFamily(token);
      if (family == null) return new Outcome<>(null, "invalid");
      Instant now = clock.instant();
      if (family.revoked() || !now.isBefore(family.expiry())) return new Outcome<>(null, "revoked_or_expired");
      var consumed = jdbc.queryForList("SELECT consumed_at,expires_at FROM refresh_token WHERE token_hash = ?", hash(token));
      if (consumed.isEmpty()) return new Outcome<>(null, "invalid");
      if (consumed.getFirst().get("consumed_at") != null) {
        revokeFamily(family.id(), now, "REPLAY");
        return new Outcome<>(null, "replay");
      }
      if (!now.isBefore(((Timestamp) consumed.getFirst().get("expires_at")).toInstant())) {
        revokeFamily(family.id(), now, "EXPIRED");
        return new Outcome<>(null, "expired");
      }
      jdbc.update("UPDATE refresh_token SET consumed_at = ? WHERE token_hash = ?", Timestamp.from(now), hash(token));
      Issued issued = insert(family.id(), family.userId(), now, family.expiry());
      T session = java.util.Objects.requireNonNull(prepareSession.apply(issued), "Prepared session must not be null");
      return new Outcome<>(session, "rotated");
    });
    count(outcome.reason());
    return Optional.ofNullable(outcome.session());
  }

  @Override
  public void revoke(String token) {
    if (!valid(token)) return;
    transactions.executeWithoutResult(status -> {
      Family family = lockFamily(token);
      if (family != null && !family.revoked()) revokeFamily(family.id(), clock.instant(), "LOGOUT");
    });
  }

  private Family lockFamily(String token) {
    // All rotation and logout paths take this lock before inspecting or mutating token state.
    var families = jdbc.query("SELECT f.family_id,f.user_id,f.expires_at,f.revoked_at FROM refresh_token_family f "
        + "WHERE f.family_id = (SELECT family_id FROM refresh_token WHERE token_hash = ?) FOR UPDATE",
        (rs, row) -> new Family(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
            rs.getTimestamp(3).toInstant(), rs.getTimestamp(4) != null), hash(token));
    return families.isEmpty() ? null : families.getFirst();
  }

  private Issued insert(UUID family, UUID userId, Instant now, Instant expiry) {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    jdbc.update("INSERT INTO refresh_token (token_id,family_id,token_hash,issued_at,expires_at) VALUES (?,?,?,?,?)",
        UUID.randomUUID(), family, hash(token), Timestamp.from(now), Timestamp.from(expiry));
    return new Issued(token, userId, expiry);
  }

  private void revokeFamily(UUID family, Instant now, String reason) {
    jdbc.update("UPDATE refresh_token_family SET revoked_at = ?,revocation_reason = ? WHERE family_id = ?",
        Timestamp.from(now), reason, family);
  }

  private void count(String reason) {
    metrics.counter("auth.refresh.attempts", "outcome", reason).increment();
    if ("replay".equals(reason)) metrics.counter("auth.refresh.interruptions", "reason", "replay").increment();
  }

  private static boolean valid(String token) {
    return token != null && token.matches("[A-Za-z0-9_-]{43}");
  }

  private static byte[] hash(String token) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException("SHA-256 unavailable", ex);
    }
  }

  private record Family(UUID id, UUID userId, Instant expiry, boolean revoked) {}
  private record Outcome<T>(T session, String reason) {}
}
