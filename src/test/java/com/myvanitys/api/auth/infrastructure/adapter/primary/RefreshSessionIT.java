package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.common.valueobject.EntityId;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "auth.refresh.enabled=true", "jwt.expiration=300",
    "auth.rate-limit.refresh-per-minute=1000", "auth.rate-limit.logout-per-minute=1000"})
@ActiveProfiles("test")
class RefreshSessionIT extends AbstractIntegrationTest {
  @LocalServerPort int port;
  @Autowired RefreshTokenStore store;
  @Autowired UserRepository users;
  @Autowired JdbcTemplate jdbc;
  @Autowired MeterRegistry metrics;
  UUID userId;
  final HttpClient http = HttpClient.newHttpClient();
  final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void createUser() {
    userId = UUID.randomUUID();
    users.save(new User(new EntityId(userId), "refresh-test-" + userId,
        "refresh@example.test", "Refresh Test", Instant.now())).block();
  }

  @AfterEach
  void deleteUser() {
    jdbc.update("DELETE FROM \"user\" WHERE user_id = ?", userId);
  }

  @Test
  void refresh_whenValid_thenRotatesAndReplayRevokesFamily() throws Exception {
    var issued = store.issue(userId);
    byte[] stored = jdbc.queryForObject("SELECT token_hash FROM refresh_token WHERE family_id = "
        + "(SELECT family_id FROM refresh_token_family WHERE user_id = ?)", byte[].class, userId);
    assertThat(stored).hasSize(32);
    assertThat(stored).isNotEqualTo(issued.token().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    var response = post("refresh", issued.token(), "https://myvanitys.com", "XMLHttpRequest");
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
    var body = json.readTree(response.body());
    assertThat(body.get("expiresIn").asInt()).isEqualTo(300);
    assertThat(body.get("userId").asString()).isEqualTo(userId.toString());
    String replacement = token(response);
    assertThat(replacement).isNotEqualTo(issued.token());
    assertThat(post("refresh", issued.token(), "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(401);
    assertThat(post("refresh", replacement, "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(401);
    assertThat(metrics.counter("auth.refresh.interruptions", "reason", "replay").count()).isGreaterThan(0);
  }

  @Test
  void logout_whenOldTokenPresented_thenRevokesCurrentTokenImmediately() throws Exception {
    var old = store.issue(userId);
    var current = store.rotate(old.token()).orElseThrow();
    var response = post("logout", old.token(), "https://myvanitys.com", "XMLHttpRequest");
    assertThat(response.statusCode()).isEqualTo(204);
    assertThat(response.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
    assertThat(post("refresh", current.token(), "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(401);
    assertThat(post("logout", null, "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(204);
    assertThat(post("logout", "invalid", "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(204);
  }

  @Test
  void refreshAndLogout_whenBrowserChecksFail_thenDoNotConsumeToken() throws Exception {
    var issued = store.issue(userId);
    for (String endpoint : List.of("refresh", "logout")) {
      for (String origin : Arrays.asList(null, "null", "*", "https://myvanitys.com.evil.test", "https://myvanitys.com/callback")) {
        assertThat(post(endpoint, issued.token(), origin, "XMLHttpRequest").statusCode()).isEqualTo(403);
      }
      assertThat(post(endpoint, issued.token(), "https://myvanitys.com", null).statusCode()).isEqualTo(403);
      assertThat(post(endpoint, issued.token(), "https://myvanitys.com", "xmlhttprequest").statusCode()).isEqualTo(403);
    }
    assertThat(store.rotate(issued.token())).isPresent();
  }

  @Test
  void refresh_whenMissingOrExpired_thenReturns401AndClearsCookie() throws Exception {
    var missing = post("refresh", null, "https://myvanitys.com", "XMLHttpRequest");
    assertThat(missing.statusCode()).isEqualTo(401);
    assertThat(missing.headers().firstValue("Set-Cookie").orElseThrow()).contains("Max-Age=0");
    var issued = store.issue(userId);
    jdbc.update("UPDATE refresh_token_family SET created_at = now() - interval '2 days', expires_at = now() - interval '1 day' WHERE user_id = ?", userId);
    assertThat(post("refresh", issued.token(), "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(401);
  }

  @Test
  void rotate_whenConcurrentReplay_thenOneWinnerAndFamilyRevoked() throws Exception {
    var issued = store.issue(userId);
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      Callable<Optional<RefreshTokenStore.Issued>> rotate = () -> {
        start.await();
        return store.rotate(issued.token());
      };
      var first = pool.submit(rotate);
      var second = pool.submit(rotate);
      start.countDown();
      var results = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
      assertThat(results.stream().filter(Optional::isPresent).count()).isEqualTo(1);
      var winner = results.stream().flatMap(Optional::stream).findFirst().orElseThrow();
      assertThat(store.rotate(winner.token())).isEmpty();
    }
  }

  @Test
  void logout_whenAccessTokenAlreadyIssued_thenKeepsOriginalExpiry() throws Exception {
    var issued = store.issue(userId);
    var response = post("refresh", issued.token(), "https://myvanitys.com", "XMLHttpRequest");
    String access = json.readTree(response.body()).get("token").asString();
    var claimsBefore = tokens.validateToken(access);
    assertThat(java.time.Duration.between(claimsBefore.issuedAt(), claimsBefore.expiresAt()).getSeconds()).isEqualTo(300);
    assertThat(post("logout", token(response), "https://myvanitys.com", "XMLHttpRequest").statusCode()).isEqualTo(204);
    assertThat(tokens.validateToken(access).expiresAt()).isEqualTo(claimsBefore.expiresAt());
  }

  @Autowired com.myvanitys.api.auth.domain.port.secondary.TokenGenerator tokens;

  @Test
  void logout_whenConcurrentWithRotation_thenNoUsableSuccessorRemains() throws Exception {
    var issued = store.issue(userId);
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var rotate = pool.submit(() -> { start.await(); return store.rotate(issued.token()); });
      var logout = pool.submit(() -> { start.await(); store.revoke(issued.token()); return true; });
      start.countDown();
      var successor = rotate.get(10, TimeUnit.SECONDS);
      logout.get(10, TimeUnit.SECONDS);
      assertThat(store.rotate(issued.token())).isEmpty();
      successor.ifPresent(value -> assertThat(store.rotate(value.token())).isEmpty());
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"lookup", "missing_user", "claims", "signing"})
  void refresh_whenSessionPreparationFails_thenSameTokenCanBeRetried(String failure) {
    var issued = store.issue(userId);
    var userLookup = org.mockito.Mockito.mock(UserRepository.class);
    var generator = org.mockito.Mockito.spy(tokens);
    var user = users.findById(userId).orElseThrow();
    if (failure.equals("lookup")) {
      org.mockito.Mockito.doThrow(new IllegalStateException("Synthetic lookup failure"))
          .when(userLookup).findById(userId);
    } else {
      org.mockito.Mockito.when(userLookup.findById(userId))
          .thenReturn(failure.equals("missing_user") ? Optional.empty() : Optional.of(user));
    }
    if (failure.equals("claims")) {
      org.mockito.Mockito.doThrow(new IllegalStateException("Synthetic claims failure"))
          .when(generator).createClaimsFromUser(org.mockito.ArgumentMatchers.any());
    }
    if (failure.equals("signing")) {
      org.mockito.Mockito.doThrow(new IllegalStateException("Synthetic signing failure"))
          .when(generator).generateToken(org.mockito.ArgumentMatchers.any());
    }
    var service = new com.myvanitys.api.auth.application.service.RefreshSession(store, userLookup, generator);
    double before = metrics.counter("auth.refresh.attempts", "outcome", "rotated").count();

    assertThatIllegalStateException().isThrownBy(() -> service.refresh(issued.token()));

    assertThat(metrics.counter("auth.refresh.attempts", "outcome", "rotated").count()).isEqualTo(before);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_token t JOIN refresh_token_family f USING (family_id) "
        + "WHERE f.user_id = ? AND t.consumed_at IS NULL AND f.revoked_at IS NULL", Integer.class, userId)).isEqualTo(1);
    // Retry through the real application service after the injected failure is gone.
    var recovered = new com.myvanitys.api.auth.application.service.RefreshSession(store, users, tokens)
        .refresh(issued.token()).orElseThrow();
    assertThat(tokens.validateToken(recovered.session().token()).user().getId().getValue()).isEqualTo(userId);
    assertThat(metrics.counter("auth.refresh.attempts", "outcome", "rotated").count()).isEqualTo(before + 1);
  }

  @Test
  void refresh_whenTokenExpired_thenCommitsRevocationWithoutPreparingSession() {
    var issued = store.issue(userId);
    jdbc.update("UPDATE refresh_token SET issued_at = now() - interval '2 days', expires_at = now() - interval '1 day' "
        + "WHERE family_id = (SELECT family_id FROM refresh_token_family WHERE user_id = ?)", userId);

    assertThat(store.rotate(issued.token(), ignored -> { throw new AssertionError("Must not prepare an expired session"); })).isEmpty();

    assertThat(jdbc.queryForObject("SELECT revocation_reason FROM refresh_token_family WHERE user_id = ?", String.class, userId))
        .isEqualTo("EXPIRED");
    assertThat(store.rotate(issued.token())).isEmpty();
  }

  private HttpResponse<String> post(String operation, String token, String origin, String header) throws Exception {
    var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/myvanitys/api/v1/auth/" + operation))
        .header("X-Request-ID", UUID.randomUUID().toString()).header("X-Flow-ID", UUID.randomUUID().toString());
    if (token != null) builder.header("Cookie", RefreshCookie.NAME + "=" + token);
    if (origin != null) builder.header("Origin", origin);
    if (header != null) builder.header("X-Requested-With", header);
    return http.send(builder.POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
  }

  private String token(HttpResponse<String> response) {
    String cookie = response.headers().firstValue("Set-Cookie").orElseThrow();
    assertThat(cookie).contains("Path=/", "Secure", "HttpOnly", "SameSite=Strict").doesNotContain("Domain=");
    return cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';'));
  }
}
