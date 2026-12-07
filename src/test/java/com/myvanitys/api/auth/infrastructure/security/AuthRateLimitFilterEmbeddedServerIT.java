package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.application.port.primary.GoogleAuthenticationUseCase;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitCounter;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitScope;
import com.myvanitys.api.common.AbstractIntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Exercises the production filter chain on a real embedded Tomcat instance.
 *
 * <p>Unlike MockMvc, this runs the request through the container's URI normalization before the
 * application filters, so path variants that Tomcat resolves to the login endpoint cannot bypass
 * the shared authentication rate limit.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class AuthRateLimitFilterEmbeddedServerIT extends AbstractIntegrationTest {

  private static final String LOGIN_PATH = "/myvanitys/api/v1/auth";

  private static final UUID USER_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72e");

  private static final String VALID_AUTHORIZATION = "Bearer valid-token";

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @LocalServerPort
  private int port;

  @MockitoBean
  private AuthRateLimitCounter counter;

  @MockitoBean
  private GoogleAuthenticationUseCase googleAuthenticationUseCase;

  @MockitoBean
  private TokenService tokenService;

  @Test
  void pathVariantsNeverReachUseCaseWhenCounterRejects() throws Exception {
    when(tokenService.extractUserId(anyString())).thenReturn(USER_ID);
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));

    for (String variant : List.of("//google", "/./google", "/x/../google")) {
      HttpResponse<String> response = postLogin(LOGIN_PATH + variant);

      assertThat(response.statusCode())
          .as("status for login path variant %s", variant)
          .isNotEqualTo(200);
    }

    verify(googleAuthenticationUseCase, never())
        .authenticateWithGoogle(any(), any(), any());
  }

  private HttpResponse<String> postLogin(String path) throws Exception {
    HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
        .header(HttpHeaders.AUTHORIZATION, VALID_AUTHORIZATION)
        .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
        .header("X-Request-ID", UUID.randomUUID().toString())
        .header("X-Flow-ID", UUID.randomUUID().toString())
        .POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"valid-code\"}"))
        .build();

    return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
