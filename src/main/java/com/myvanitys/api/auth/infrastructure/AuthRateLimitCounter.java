package com.myvanitys.api.auth.infrastructure;

import com.myvanitys.api.auth.infrastructure.config.AuthRateLimitProperties;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AuthRateLimitCounter {

  private static final String SQL = buildSql("now()", "clock_timestamp()");

  private static String buildSql(String windowTimeExpression, String retryTimeExpression) {
    return
      "INSERT INTO auth_rate_limit_counter "
          + "(counter_id, counter_scope, subject_hash, window_started_at, request_count, expires_at) "
          + "VALUES (?, ?, ?, date_trunc('minute', " + windowTimeExpression + "), 1, "
          + "date_trunc('minute', " + windowTimeExpression + ") + interval '1 minute') "
          + "ON CONFLICT (counter_scope, subject_hash, window_started_at) "
          + "DO UPDATE SET request_count = auth_rate_limit_counter.request_count + 1 "
          + "RETURNING request_count AS request_count, "
          + "CEIL(EXTRACT(EPOCH FROM (expires_at - " + retryTimeExpression
          + "))) AS retry_after_seconds";
  }

  private final JdbcTemplate jdbcTemplate;
  private final AuthRateLimitProperties properties;
  private final String sql;

  @Autowired
  public AuthRateLimitCounter(JdbcTemplate jdbcTemplate,
      AuthRateLimitProperties properties) {
    this(jdbcTemplate, properties, SQL);
  }

  AuthRateLimitCounter(JdbcTemplate jdbcTemplate,
      AuthRateLimitProperties properties,
      String sql) {
    this.jdbcTemplate = jdbcTemplate;
    this.properties = properties;
    this.sql = sql;
  }

  static String sqlAtDatabaseTime(String sqlTimestampLiteral) {
    return buildSql(sqlTimestampLiteral, sqlTimestampLiteral);
  }

  public RateLimitResult check(AuthRateLimitScope scope, String clientIp) {
    byte[] subjectHash = computeSubjectHash(clientIp);
    UUID counterId = UUID.randomUUID();

    try (Connection conn = jdbcTemplate.getDataSource().getConnection()) {
      try (PreparedStatement ps = conn.prepareStatement(sql)) {
        ps.setQueryTimeout(2);
        ps.setObject(1, counterId);
        ps.setString(2, scope.databaseValue());
        ps.setBytes(3, subjectHash);
        try (ResultSet rs = ps.executeQuery()) {
          if (!rs.next()) {
            throw new IllegalStateException("Rate limit counter query returned no row");
          }

          int requestCount = rs.getInt("request_count");
          long retryAfterSeconds = Math.max(1L, rs.getLong("retry_after_seconds"));
          boolean allowed = requestCount <= getLimitForScope(scope);
          return new RateLimitResult(allowed, requestCount, (int) retryAfterSeconds);
        }
      }
    } catch (SQLException e) {
      throw new IllegalStateException("Rate limit counter query failed", e);
    }
  }

  private int getLimitForScope(AuthRateLimitScope scope) {
    return switch (scope) {
      case LOGIN -> properties.getLoginPerMinute();
      case REGISTER -> properties.getRegisterPerMinute();
      case REFRESH -> properties.getRefreshPerMinute();
      case LOGOUT -> properties.getLogoutPerMinute();
      case OAUTH_START -> properties.getOauthStartPerMinute();
    };
  }

  byte[] computeSubjectHash(String clientIp) {
    byte[] normalized = normalizeIp(clientIp);
    try {
      String secret = properties.getHmacSecret();
      Mac mac = Mac.getInstance("HmacSHA256");
      Key key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
      mac.init(key);
      return mac.doFinal(normalized);
    } catch (Exception e) {
      throw new IllegalStateException("Failed to compute HMAC-SHA-256", e);
    }
  }

  private byte[] normalizeIp(String ip) {
    if (ip == null || ip.isBlank() || ip.indexOf('%') >= 0) {
      throw new IllegalArgumentException("Client IP must be an IPv4 or IPv6 literal");
    }

    final InetAddress address;
    try {
      address = InetAddress.ofLiteral(ip);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Client IP must be an IPv4 or IPv6 literal", e);
    }

    if (address.isLoopbackAddress()) {
      return new byte[]{127, 0, 0, 1};
    }

    byte[] addressBytes = address.getAddress();
    return addressBytes.length == 16
        ? Arrays.copyOf(addressBytes, 8)
        : addressBytes;
  }

  public static class RateLimitResult {
    private final boolean allowed;
    private final int requestCount;
    private final int retryAfterSeconds;

    public RateLimitResult(boolean allowed, int requestCount, int retryAfterSeconds) {
      this.allowed = allowed;
      this.requestCount = requestCount;
      this.retryAfterSeconds = retryAfterSeconds;
    }

    public boolean isAllowed() {
      return allowed;
    }

    public int getRequestCount() {
      return requestCount;
    }

    public int getRetryAfterSeconds() {
      return retryAfterSeconds;
    }
  }
}
