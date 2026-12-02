package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.infrastructure.config.RateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PerUserRateLimitFilterTest {

  private static final UUID USER_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72e");

  private final ObjectMapper objectMapper = new ObjectMapper();

  private AuthenticatedUserContext authenticatedUserContext;

  private PerUserRateLimitFilter filter;

  @BeforeEach
  void setUp() {
    authenticatedUserContext = new AuthenticatedUserContext();
    authenticatedUserContext.setUserId(USER_ID);
    filter = new PerUserRateLimitFilter(
        authenticatedUserContext,
        new RateLimitProperties(),
        objectMapper
    );
  }

  @Test
  void doFilter_whenUserExceeds120ReadsPerMinute_thenReturns429WithRetryAfter() throws Exception {
    for (int requestNumber = 1; requestNumber <= 120; requestNumber++) {
      Exchange exchange = exchange("GET");
      assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.OK.value());
      assertThat(exchange.chain().getRequest()).isNotNull();
    }

    Exchange rejected = exchange("GET");

    assertThat(rejected.response().getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(rejected.response().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    assertThat(rejected.chain().getRequest()).isNull();
    assertRetryAfterIsWithinRefillPeriod(rejected.response());

    JsonNode body = objectMapper.readTree(rejected.response().getContentAsByteArray());
    assertThat(body.get("status").asInt()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(body.get("title").asString()).isEqualTo("Too Many Requests");
    assertThat(body.get("type").asString())
        .isEqualTo("https://api.myvanitys.com/problems/too-many-requests");
  }

  @Test
  void doFilter_whenUserExceeds30WritesPerMinute_thenReturns429WithRetryAfter() throws Exception {
    for (int requestNumber = 1; requestNumber <= 30; requestNumber++) {
      Exchange exchange = exchange("POST");
      assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    }

    Exchange rejected = exchange("POST");

    assertThat(rejected.response().getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    assertThat(rejected.chain().getRequest()).isNull();
    assertRetryAfterIsWithinRefillPeriod(rejected.response());
  }

  @Test
  void doFilter_whenWriteLimitIsExhausted_thenReadBucketRemainsAvailable() throws Exception {
    for (int requestNumber = 1; requestNumber <= 31; requestNumber++) {
      exchange("DELETE");
    }

    Exchange read = exchange("GET");

    assertThat(read.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(read.chain().getRequest()).isNotNull();
  }

  @Test
  void doFilter_whenDifferentUserMakesRequest_thenUsesIndependentBuckets() throws Exception {
    for (int requestNumber = 1; requestNumber <= 121; requestNumber++) {
      exchange("GET");
    }
    authenticatedUserContext.setUserId(
        UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72f")
    );

    Exchange otherUser = exchange("GET");

    assertThat(otherUser.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(otherUser.chain().getRequest()).isNotNull();
  }

  @Test
  void doFilter_whenRequestHasNoAuthenticatedUser_thenPassesThrough() throws Exception {
    authenticatedUserContext.setUserId(null);

    Exchange exchange = exchange("POST");

    assertThat(exchange.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(exchange.chain().getRequest()).isNotNull();
  }

  @Test
  void doFilter_whenReadLimitIsExhausted_thenHealthProbeIsStillServed() throws Exception {
    for (int requestNumber = 1; requestNumber <= 121; requestNumber++) {
      exchange("GET");
    }

    Exchange health = exchange("GET", "/actuator/health");
    Exchange readiness = exchange("GET", "/actuator/health/readiness");

    assertThat(health.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(health.chain().getRequest()).isNotNull();
    assertThat(readiness.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(readiness.chain().getRequest()).isNotNull();
  }

  @Test
  void doFilter_whenCorsPreflightRequest_thenSkipsRateLimiting() throws Exception {
    for (int requestNumber = 1; requestNumber <= 31; requestNumber++) {
      exchange("DELETE");
    }

    Exchange preflight = exchange("OPTIONS", "/api/v1/products");

    assertThat(preflight.response().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(preflight.chain().getRequest()).isNotNull();
  }

  private Exchange exchange(String method) throws Exception {
    return exchange(method, "/api/v1/products");
  }

  private Exchange exchange(String method, String path) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, path);
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    filter.doFilter(request, response, chain);
    return new Exchange(response, chain);
  }

  private static void assertRetryAfterIsWithinRefillPeriod(MockHttpServletResponse response) {
    assertThat(response.getHeader(HttpHeaders.RETRY_AFTER))
        .isNotBlank()
        .satisfies(value -> assertThat(Long.parseLong(value)).isBetween(1L, 60L));
  }

  private record Exchange(MockHttpServletResponse response, MockFilterChain chain) {
  }
}
