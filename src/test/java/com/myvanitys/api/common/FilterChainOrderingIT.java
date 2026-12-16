package com.myvanitys.api.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.domain.exception.GoogleAuthException;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.infrastructure.adapter.primary.OAuthBrowserBindingCookie;
import com.myvanitys.api.auth.infrastructure.security.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import reactor.core.publisher.Mono;

/**
 * Exercises the production servlet filter chain on a real embedded Tomcat instance.
 *
 * <p>Unlike MockMvc, this starts the full container, so it covers the ordering between Spring
 * Boot's request-scope filter and the application filters that depend on it.</p>
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "rate-limit.reads-per-minute=2"
)
@ActiveProfiles("test")
class FilterChainOrderingIT extends AbstractIntegrationTest {

  private static final String CONTEXT_PATH = "/myvanitys";

  private static final String API_PATH = CONTEXT_PATH + "/api/v1";

  private static final UUID USER_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72e");

  private static final String AUTH_TOKEN = "integration-test-token";

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @TestConfiguration
  static class TestConfig {

    @Bean
    @Primary
    TokenService tokenServiceForFilterChainTest() {
      TokenService tokenService = mock(TokenService.class);
      when(tokenService.extractUserId(anyString())).thenReturn(USER_ID);
      return tokenService;
    }

    @Bean
    @Primary
    GoogleAuthClient googleAuthClientForFilterChainTest() {
      GoogleAuthClient googleAuthClient = mock(GoogleAuthClient.class);
      when(googleAuthClient.exchangeCodeForUserInfo(any(), any()))
          .thenReturn(Mono.error(new GoogleAuthException("The authorization code is invalid")));
      return googleAuthClient;
    }

    @Bean
    @Primary
    OAuthTransactionUseCase oAuthTransactionUseCaseForFilterChainTest() {
      OAuthTransactionUseCase useCase = mock(OAuthTransactionUseCase.class);
      when(useCase.consumeTransaction(any()))
          .thenReturn(Mono.just(new ConsumedOAuthTransaction(
              UUID.randomUUID(), OAuthTransactionMode.LOGIN, "integration-test-verifier")));
      return useCase;
    }
  }

  @LocalServerPort
  private int port;

  @Test
  void googleAuthenticationWithInvalidCodeReturnsDomainErrorInsteadOfScopeFailure() throws Exception {
    HttpRequest request = baseRequest(API_PATH + "/auth/google")
        .header(HttpHeaders.CONTENT_TYPE, "application/json")
        .header(HttpHeaders.COOKIE, OAuthBrowserBindingCookie.COOKIE_NAME + "=cookie-value")
        .POST(HttpRequest.BodyPublishers.ofString(
            "{\"code\":\"invalid-authorization-code\",\"state\":\"integration-test-state-0123456789\"}"))
        .build();

    HttpResponse<String> response = send(request);

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("Google authentication failed");
  }

  @Test
  void healthProbeIsServedWithoutAuthentication() throws Exception {
    HttpResponse<String> response = send(
        baseRequest(CONTEXT_PATH + "/actuator/health").GET().build());

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("\"status\":\"UP\"");
  }

  @Test
  void authenticatedGetPassesBothFiltersAndIsRateLimitedAfterTheLimit() throws Exception {
    HttpResponse<String> first = send(authenticatedGet("/products/categories"));
    HttpResponse<String> second = send(authenticatedGet("/products/categories"));
    HttpResponse<String> overLimit = send(authenticatedGet("/products/categories"));

    assertThat(first.statusCode()).isEqualTo(200);
    assertThat(second.statusCode()).isEqualTo(200);
    assertThat(overLimit.statusCode()).isEqualTo(429);
    assertThat(overLimit.headers().firstValue(HttpHeaders.RETRY_AFTER)).isPresent();
  }

  private HttpRequest authenticatedGet(String path) {
    return baseRequest(API_PATH + path)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + AUTH_TOKEN)
        .GET()
        .build();
  }

  private HttpRequest.Builder baseRequest(String path) {
    return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
        .header("X-Request-ID", UUID.randomUUID().toString())
        .header("X-Flow-ID", UUID.randomUUID().toString())
        .header("Accept-Language", "en-US")
        .header("User-Agent", "FilterChainOrderingIT");
  }

  private HttpResponse<String> send(HttpRequest request) throws Exception {
    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
