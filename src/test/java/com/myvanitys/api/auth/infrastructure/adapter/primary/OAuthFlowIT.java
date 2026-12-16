package com.myvanitys.api.auth.infrastructure.adapter.primary;

import static org.assertj.core.api.Assertions.assertThat;
import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.valueobject.EntityId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.system.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.reactive.function.client.*;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"auth.oauth.transaction.ttl=10m", "auth.rate-limit.login-per-minute=1000",
        "auth.rate-limit.register-per-minute=1000", "auth.rate-limit.oauth-start-per-minute=1000"})
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
class OAuthFlowIT extends AbstractIntegrationTest {
  private static final String CODE = "synthetic-secret-authorization-code";
  private static final String PATH = "/myvanitys/api/v1/auth";
  @RegisterExtension
  static WireMockExtension google = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort()).build();
  @LocalServerPort int port;
  @Autowired JdbcTemplate jdbc;
  @Autowired UserRepository users;
  @Autowired MutableClock clock;
  private final HttpClient http = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();
  private final List<String> secrets = new ArrayList<>();
  private String subject;
  private final Map<Boolean, byte[]> rejectionBaselines = new HashMap<>();

  @TestConfiguration
  static class Config {
    @Bean @Primary MutableClock testClock() { return new MutableClock(); }
    @Bean @Primary WebClient googleHttpClient() {
      return WebClient.builder().filter((request, next) -> {
        String target = switch (request.url().toString()) {
          case "https://oauth2.googleapis.com/token" -> google.baseUrl() + "/token";
          case "https://www.googleapis.com/oauth2/v3/userinfo" -> google.baseUrl() + "/userinfo";
          default -> throw new IllegalArgumentException("Unexpected provider endpoint");
        };
        return next.exchange(ClientRequest.from(request).url(URI.create(target)).build());
      }).build();
    }
  }

  static class MutableClock extends Clock {
    private volatile Instant now = Instant.parse("2026-12-16T12:00:00Z");
    @Override
    public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override
    public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    @Override
    public Instant instant() { return now; }
  }

  @BeforeEach
  void setUp() {
    google.resetAll();
    clock.now = Instant.parse("2026-12-16T12:00:00Z");
    secrets.add(CODE);
    subject = UUID.randomUUID().toString();
    google.stubFor(post(urlEqualTo("/token")).willReturn(okJson(
        "{\"access_token\":\"synthetic-access-token\",\"token_type\":\"bearer\",\"expires_in\":3600}")));
    google.stubFor(get(urlEqualTo("/userinfo")).willReturn(okJson(
        "{\"sub\":\"" + subject + "\",\"email\":\"" + subject + "@example.com\",\"name\":\"Test User\"}")));
  }

  @AfterEach
  void secretsNeverAppearInLogs(CapturedOutput output) {
    google.findAll(postRequestedFor(urlEqualTo("/token"))).forEach(request ->
        secrets.add(formValue(request.getBodyAsString(), "code_verifier")));
    secrets.forEach(secret -> assertThat(output.getAll()).doesNotContain(secret));
  }

  @Test
  void loginReturnsSessionInSecondsClearsCookieAndSendsPkceVerifier() throws Exception {
    existingUser();
    Flow flow = startFlow("login");
    HttpResponse<byte[]> response = callbackLogin(flow);
    assertThat(response.statusCode()).isEqualTo(200);
    var body = json.readTree(response.body());
    assertThat(body.get("expiresIn").asInt()).isEqualTo(3600);
    assertThat(body.get("token").asText()).isNotBlank();
    assertThat(body.get("email").asText()).isEqualTo(subject + "@example.com");
    assertCleared(response);
    google.verify(1, postRequestedFor(urlEqualTo("/token")));
    google.verify(1, getRequestedFor(urlEqualTo("/userinfo")));
    String verifier = formValue(google.findAll(postRequestedFor(urlEqualTo("/token")))
        .getFirst().getBodyAsString(), "code_verifier");
    assertThat(verifier).matches("[A-Za-z0-9_-]{43,128}");
    String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
        MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    assertThat(query(flow.location(), "code_challenge")).isEqualTo(challenge);
  }

  @Test
  void registrationSucceedsAndClearsCookie() throws Exception {
    var response = callbackRegister(startFlow("register"));
    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(json.readTree(response.body()).get("userId").asText()).isNotBlank();
    assertCleared(response);
    google.verify(1, postRequestedFor(urlEqualTo("/token")));
    google.verify(1, getRequestedFor(urlEqualTo("/userinfo")));
  }

  @Test
  void missingCookieRejectsBeforeGoogle() throws Exception {
    Flow flow = startFlow("login");
    assertRejected(callbackLogin(new Flow(flow.state(), null, flow.location())));
    assertNoGoogle();
  }

  @Test
  void differentBrowserCookieRejectsBeforeGoogle() throws Exception {
    Flow flow = startFlow("login");
    String wrong = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
    secrets.add(wrong);
    assertRejected(callbackLogin(new Flow(flow.state(), OAuthBrowserBindingCookie.COOKIE_NAME + "=" + wrong, flow.location())));
    assertNoGoogle();
  }

  @Test
  void replayRejectsAfterSingleGoogleExchange() throws Exception {
    existingUser();
    Flow flow = startFlow("login");
    assertThat(callbackLogin(flow).statusCode()).isEqualTo(200);
    assertRejected(callbackLogin(flow));
    google.verify(1, postRequestedFor(urlEqualTo("/token")));
    google.verify(1, getRequestedFor(urlEqualTo("/userinfo")));
  }

  @Test
  void wrongModeConsumesTransactionBeforeGoogle() throws Exception {
    Flow flow = startFlow("login");
    assertRejected(callbackRegister(flow));
    assertRejected(callbackLogin(flow));
    assertNoGoogle();
  }

  @Test
  void expiredTransactionRejectsBeforeGoogle() throws Exception {
    Flow flow = startFlow("login");
    clock.now = clock.now.plusSeconds(601);
    assertRejected(callbackLogin(flow));
    assertNoGoogle();
  }

  @Test
  void forgedStateRejectsBeforeGoogle() throws Exception {
    Flow flow = startFlow("login");
    String forged = "forged-state-0123456789abcdef0123456789abcdef";
    secrets.add(forged);
    assertRejected(callbackLogin(new Flow(forged, flow.cookie(), flow.location())));
    assertNoGoogle();
  }

  @Test
  void invalidStartModeSetsNoCookieAndPersistsNoTransaction() throws Exception {
    Long before = jdbc.queryForObject("select count(*) from oauth_transaction", Long.class);
    var response = send(base(PATH + "/oauth/start?mode=admin").GET().build());
    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
    assertThat(jdbc.queryForObject("select count(*) from oauth_transaction", Long.class)).isEqualTo(before);
    assertNoGoogle();
  }

  @Test
  void startRedirectsWithS256AndSecureHostOnlyBindingCookie() throws Exception {
    Flow flow = startFlow("login");
    assertThat(flow.location().getHost()).isEqualTo("accounts.google.com");
    assertThat(query(flow.location(), "code_challenge_method")).isEqualTo("S256");
    assertThat(query(flow.location(), "code_challenge")).isNotBlank();
    assertNoGoogle();
  }

  @Test
  void allInvalidTransactionsReturnByteIdenticalOpaqueBodies() throws Exception {
    existingUser();
    Flow missing = startFlow("login");
    byte[] expected = rejectionBaseline(false);
    assertRejected(callbackLogin(new Flow(missing.state(), null, missing.location())));
    Flow wrong = startFlow("login");
    String otherCookie = "different-browser-cookie-0123456789abcdef";
    secrets.add(otherCookie);
    assertThat(callbackLogin(new Flow(wrong.state(), OAuthBrowserBindingCookie.COOKIE_NAME + "=" + otherCookie,
        wrong.location())).body()).isEqualTo(expected);
    Flow replay = startFlow("login");
    assertThat(callbackLogin(replay).statusCode()).isEqualTo(200);
    assertThat(callbackLogin(replay).body()).isEqualTo(expected);
    assertRejected(callbackRegister(startFlow("login")));
    var loginBody = (tools.jackson.databind.node.ObjectNode) json.readTree(expected);
    var registerBody = (tools.jackson.databind.node.ObjectNode) json.readTree(rejectionBaseline(true));
    loginBody.remove("instance");
    registerBody.remove("instance");
    assertThat(registerBody).isEqualTo(loginBody);
    Flow expired = startFlow("login");
    clock.now = clock.now.plusSeconds(601);
    assertThat(callbackLogin(expired).body()).isEqualTo(expected);
    String forged = "unknown-secret-state-0123456789abcdef";
    secrets.add(forged);
    assertThat(callbackLogin(new Flow(forged, wrong.cookie(), wrong.location())).body()).isEqualTo(expected);
    google.verify(1, postRequestedFor(urlEqualTo("/token")));
    google.verify(1, getRequestedFor(urlEqualTo("/userinfo")));
  }

  @Test
  void successfulCallbacksNeverLogStateCodeVerifierOrBindingCookie() throws Exception {
    assertThat(callbackRegister(startFlow("register")).statusCode()).isEqualTo(200);
    assertThat(callbackLogin(startFlow("login")).statusCode()).isEqualTo(200);
  }
  private Flow startFlow(String mode) throws Exception {
    var response = send(base(PATH + "/oauth/start?mode=" + mode).GET().build());
    assertThat(response.statusCode()).isEqualTo(302);
    URI location = URI.create(response.headers().firstValue("Location").orElseThrow());
    String header = response.headers().firstValue("Set-Cookie").orElseThrow();
    assertThat(header).contains("Secure", "HttpOnly", "SameSite=Lax", "Path=/", "Max-Age=600")
        .doesNotContain("Domain=");
    String cookie = header.split(";", 2)[0];
    String state = query(location, "state");
    assertThat(state).isNotBlank();
    secrets.add(state);
    secrets.add(cookie.substring(cookie.indexOf('=') + 1));
    return new Flow(state, cookie, location);
  }

  private void existingUser() {
    users.save(new User(new EntityId(UUID.randomUUID()), subject, subject + "@example.com", "Test User")).block();
  }

  private HttpResponse<byte[]> callbackLogin(Flow flow) throws Exception { return callback(flow, false); }
  private HttpResponse<byte[]> callbackRegister(Flow flow) throws Exception { return callback(flow, true); }
  private HttpResponse<byte[]> callback(Flow flow, boolean register) throws Exception {
    var request = base(PATH + (register ? "/register" : "/google"))
        .header("Content-Type", "application/json");
    if (flow.cookie() != null) request.header("Cookie", flow.cookie());
    String body = register
        ? "{\"authProvider\":\"google\",\"authCode\":\"" + CODE + "\",\"state\":\"" + flow.state() + "\"}"
        : "{\"code\":\"" + CODE + "\",\"state\":\"" + flow.state() + "\"}";
    return send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build());
  }

  private void assertRejected(HttpResponse<byte[]> response) throws Exception {
    assertThat(response.statusCode()).isEqualTo(400);
    assertCleared(response);
    boolean register = response.uri().getPath().endsWith("/register");
    assertThat(response.body()).isEqualTo(rejectionBaseline(register));
    assertThat(json.readTree(response.body()).get("title").asText()).isEqualTo("Invalid OAuth Transaction");
  }
  private byte[] rejectionBaseline(boolean register) throws Exception {
    byte[] cached = rejectionBaselines.get(register);
    if (cached != null) return cached;
    Flow flow = startFlow(register ? "register" : "login");
    String forged = "baseline-forged-state-0123456789abcdef";
    secrets.add(forged);
    var response = callback(new Flow(forged, flow.cookie(), flow.location()), register);
    assertThat(response.statusCode()).isEqualTo(400);
    assertCleared(response);
    assertThat(json.readTree(response.body()).get("instance").asText())
        .isEqualTo(response.uri().getPath());
    rejectionBaselines.put(register, response.body());
    return response.body();
  }
  private void assertCleared(HttpResponse<byte[]> response) {
    assertThat(response.headers().firstValue("Set-Cookie").orElseThrow())
        .startsWith(OAuthBrowserBindingCookie.COOKIE_NAME + "=").contains("Max-Age=0");
  }
  private void assertNoGoogle() { assertThat(google.getAllServeEvents()).isEmpty(); }
  private HttpRequest.Builder base(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
        .header("X-Request-ID", "01965972-7033-7950-9cb1-56fe1251e72e")
        .header("X-Flow-ID", "01965972-7033-7950-9cb1-56fe1251e72f")
        .header("Accept-Language", "en-US").header("User-Agent", "OAuthFlowIT");
  }
  private HttpResponse<byte[]> send(HttpRequest request) throws Exception {
    return http.send(request, HttpResponse.BodyHandlers.ofByteArray());
  }
  private static String query(URI uri, String name) {
    return UriComponentsBuilder.fromUri(uri).build().getQueryParams().getFirst(name);
  }
  private static String formValue(String body, String key) {
    return Arrays.stream(body.split("&")).filter(part -> part.startsWith(key + "="))
        .map(part -> URLDecoder.decode(part.substring(key.length() + 1), StandardCharsets.UTF_8))
        .findFirst().orElseThrow();
  }
  private record Flow(String state, String cookie, URI location) {}
}
