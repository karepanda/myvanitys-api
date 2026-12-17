package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.infrastructure.AuthRateLimitCounter;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitScope;
import com.myvanitys.api.auth.infrastructure.config.AuthRateLimitProperties;
import com.myvanitys.api.common.config.CorsConfig;
import com.myvanitys.api.common.config.FilterOrder;
import jakarta.servlet.FilterChain;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthRateLimitFilterTest {

  private static final String LOGIN_PATH = "/api/v1/auth/google";
  private static final String REGISTER_PATH = "/api/v1/auth/register";
  private static final String START_PATH = "/api/v1/auth/oauth/start";

  private final ObjectMapper objectMapper = new ObjectMapper();

  private AuthRateLimitCounter counter;
  private AuthRateLimitProperties properties;
  private AuthRateLimitFilter filter;

  @BeforeEach
  void setUp() {
    counter = mock(AuthRateLimitCounter.class);
    properties = new AuthRateLimitProperties();
    filter = new AuthRateLimitFilter(counter, properties, objectMapper);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({"refresh,REFRESH", "logout,LOGOUT"})
  void sessionEndpoints_whenLimitExceeded_thenReturn429(String path, AuthRateLimitScope scope) throws Exception {
    when(counter.check(scope, "192.0.2.10"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 61, 30));
    Exchange exchange = exchange("POST", "/api/v1/auth/" + path, "192.0.2.10");
    assertThat(exchange.response().getStatus()).isEqualTo(429);
    assertThat(exchange.response().getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
    assertThat(exchange.chain().getRequest()).isNull();
  }

  @Test
  void rejectedRequestReturnsProblemDetailAndDoesNotReachController() throws Exception {
    when(counter.check(AuthRateLimitScope.LOGIN, "192.0.2.10"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 37));

    Exchange exchange = exchange("POST", LOGIN_PATH, "192.0.2.10");

    assertThat(exchange.chain().getRequest()).isNull();
    assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(exchange.response().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(exchange.response().getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("37");
    JsonNode body = objectMapper.readTree(exchange.response().getContentAsByteArray());
    assertThat(body.get("type").asString())
        .isEqualTo("https://api.myvanitys.com/problems/too-many-requests");
  }

  @Test
  void counterFailureReturnsGeneric503AndDoesNotReachController() throws Exception {
    when(counter.check(AuthRateLimitScope.REGISTER, "192.0.2.11"))
        .thenThrow(new IllegalStateException("database detail must not leak"));

    Exchange exchange = exchange("POST", "/api/v1/auth/register", "192.0.2.11");

    assertThat(exchange.chain().getRequest()).isNull();
    assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
    String body = exchange.response().getContentAsString(StandardCharsets.UTF_8);
    assertThat(body)
        .contains("https://api.myvanitys.com/problems/service-unavailable")
        .doesNotContain("database detail");
  }

  @Test
  void corsHeadersArePresentOn429ForAllowedOrigin() throws Exception {
    when(counter.check(AuthRateLimitScope.LOGIN, "192.0.2.12"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 12));
    MockHttpServletRequest request = request("POST", LOGIN_PATH, "192.0.2.12");
    request.addHeader(HttpHeaders.ORIGIN, "http://localhost:5173");
    MockHttpServletResponse response = new MockHttpServletResponse();
    FilterChain rateLimitChain = (filteredRequest, filteredResponse) ->
        filter.doFilter(filteredRequest, filteredResponse, new MockFilterChain());

    new CorsConfig().corsFilterRegistration().getFilter()
        .doFilter(request, response, rateLimitChain);

    assertThat(response.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
        .isEqualTo("http://localhost:5173");
    assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS))
        .contains(HttpHeaders.RETRY_AFTER);
  }

  @Test
  void controllerReachablePathVariantsCannotSkipLimit() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 10));

    Exchange matrixParameter = exchange(
        "POST", "/api/v1/auth/google;jsessionid=test", "192.0.2.13");
    Exchange encodedCharacter = exchange(
        "POST", "/api/v1/auth/%67oogle", "192.0.2.13");

    assertThat(matrixParameter.response().getStatus())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(encodedCharacter.response().getStatus())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    verify(counter, org.mockito.Mockito.times(2))
        .check(AuthRateLimitScope.LOGIN, "192.0.2.13");
  }

  @Test
  void unrelatedPathAndOptionsAreNeverCounted() throws Exception {
    Exchange unrelated = exchange("POST", "/prefix/api/v1/auth/google", "192.0.2.14");
    Exchange options = exchange("OPTIONS", LOGIN_PATH, "192.0.2.14");

    assertThat(unrelated.chain().getRequest()).isNotNull();
    assertThat(options.chain().getRequest()).isNotNull();
    verify(counter, never()).check(eq(AuthRateLimitScope.LOGIN), anyString());
  }

  @Test
  void unsetHeaderIgnoresForgedForwardingHeaders() throws Exception {
    when(counter.check(AuthRateLimitScope.LOGIN, "192.0.2.15"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(true, 1, 60));
    MockHttpServletRequest request = request("POST", LOGIN_PATH, "192.0.2.15");
    request.addHeader("X-Real-IP", "198.51.100.10");
    request.addHeader("X-Forwarded-For", "198.51.100.11");

    filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

    verify(counter).check(AuthRateLimitScope.LOGIN, "192.0.2.15");
  }

  @Test
  void configuredValidHeaderIsUsedAsClientIp() throws Exception {
    properties.setClientIpHeader("X-Real-IP");
    when(counter.check(AuthRateLimitScope.LOGIN, "198.51.100.12"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(true, 1, 60));
    MockHttpServletRequest request = request("POST", LOGIN_PATH, "192.0.2.16");
    request.addHeader("X-Real-IP", "198.51.100.12");

    filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

    verify(counter).check(AuthRateLimitScope.LOGIN, "198.51.100.12");
  }

  @Test
  void invalidOrRepeatedConfiguredHeaderFallsBackToRemoteAddress() throws Exception {
    properties.setClientIpHeader("X-Real-IP");
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(true, 1, 60));
    MockHttpServletRequest invalid = request("POST", LOGIN_PATH, "192.0.2.17");
    invalid.addHeader("X-Real-IP", "not-an-ip");
    MockHttpServletRequest repeated = request("POST", LOGIN_PATH, "192.0.2.18");
    repeated.addHeader("X-Real-IP", "198.51.100.20");
    repeated.addHeader("X-Real-IP", "198.51.100.21");

    filter.doFilter(invalid, new MockHttpServletResponse(), new MockFilterChain());
    filter.doFilter(repeated, new MockHttpServletResponse(), new MockFilterChain());

    ArgumentCaptor<String> clientIp = ArgumentCaptor.forClass(String.class);
    verify(counter, org.mockito.Mockito.times(2))
        .check(eq(AuthRateLimitScope.LOGIN), clientIp.capture());
    assertThat(clientIp.getAllValues()).containsExactly("192.0.2.17", "192.0.2.18");
  }

  @Test
  void getStartPathResolvesOAuthStartScopeAndRejectsWhenCounterRejects() throws Exception {
    when(counter.check(AuthRateLimitScope.OAUTH_START, "192.0.2.20"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 17));

    Exchange exchange = exchange("GET", START_PATH, "192.0.2.20");

    assertThat(exchange.chain().getRequest()).isNull();
    assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(exchange.response().getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("17");
    JsonNode body = objectMapper.readTree(exchange.response().getContentAsByteArray());
    assertThat(body.get("type").asString())
        .isEqualTo("https://api.myvanitys.com/problems/too-many-requests");
    verify(counter).check(AuthRateLimitScope.OAUTH_START, "192.0.2.20");
  }

  @Test
  void getStartPathAllowedReachesController() throws Exception {
    when(counter.check(AuthRateLimitScope.OAUTH_START, "192.0.2.21"))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(true, 1, 60));

    Exchange exchange = exchange("GET", START_PATH, "192.0.2.21");

    assertThat(exchange.chain().getRequest()).isNotNull();
    verify(counter).check(AuthRateLimitScope.OAUTH_START, "192.0.2.21");
  }

  @Test
  void getStartPathVariantsAreCountedAsOAuthStart() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.OAUTH_START), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 10));

    Exchange matrixParameter = exchange(
        "GET", "/api/v1/auth/oauth/start;jsessionid=test", "192.0.2.22");
    Exchange encodedCharacter = exchange(
        "GET", "/api/v1/auth/%6fauth/start", "192.0.2.22");

    assertThat(matrixParameter.response().getStatus())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(encodedCharacter.response().getStatus())
        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    verify(counter, org.mockito.Mockito.times(2))
        .check(AuthRateLimitScope.OAUTH_START, "192.0.2.22");
  }

  @Test
  void wrongMethodForRateLimitedPathsIsNeverCounted() throws Exception {
    Exchange postStart = exchange("POST", START_PATH, "192.0.2.23");
    Exchange getLogin = exchange("GET", LOGIN_PATH, "192.0.2.23");
    Exchange getRegister = exchange("GET", REGISTER_PATH, "192.0.2.23");

    assertThat(postStart.chain().getRequest()).isNotNull();
    assertThat(getLogin.chain().getRequest()).isNotNull();
    assertThat(getRegister.chain().getRequest()).isNotNull();
    verify(counter, never()).check(any(), anyString());
  }

  @Test
  void filterOrderIsAfterCorsAndBeforeJsonBodyLimit() {
    assertThat(FilterOrder.AUTH_RATE_LIMIT).isGreaterThan(FilterOrder.CORS);
    assertThat(FilterOrder.AUTH_RATE_LIMIT).isLessThan(FilterOrder.JSON_BODY_SIZE_LIMIT);
  }

  private Exchange exchange(String method, String path, String remoteAddress) throws Exception {
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request(method, path, remoteAddress), response, chain);
    return new Exchange(response, chain);
  }

  private MockHttpServletRequest request(String method, String path, String remoteAddress) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    request.setRemoteAddr(remoteAddress);
    return request;
  }

  private record Exchange(MockHttpServletResponse response, MockFilterChain chain) {
  }
}
