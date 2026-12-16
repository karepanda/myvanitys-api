package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.application.port.primary.GoogleAuthenticationUseCase;
import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitCounter;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitScope;
import com.myvanitys.api.auth.infrastructure.adapter.primary.OAuthBrowserBindingCookie;
import com.myvanitys.api.auth.infrastructure.adapter.primary.mapper.AuthenticationMapper;
import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.common.UnauthorizedException;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.model.v1.AuthResponse;
import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Mono;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthRateLimitFilterIT extends AbstractIntegrationTest {

  private static final UUID REQUEST_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72e");
  private static final UUID FLOW_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72f");
  private static final UUID USER_ID =
      UUID.fromString("01965972-7033-7950-9cb1-56fe1251e730");
  private static final String VALID_AUTHORIZATION = "Bearer valid-token";
  private static final String STATE = "test-state-0123456789abcdef";

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private AuthRateLimitCounter counter;

  @MockitoBean
  private TokenService tokenService;

  @MockitoBean
  private GoogleAuthenticationUseCase googleAuthenticationUseCase;

  @MockitoBean
  private AuthenticationMapper authenticationMapper;

  @BeforeEach
  void setUpControllerResponse() {
    var command = GoogleAuthCommand.of("valid-code", STATE, new BrowserBindingHash(new byte[32]));
    var userId = UUID.fromString("01965972-7033-7950-9cb1-56fe1251e730");
    var user = new User(new EntityId(userId), "google-user", "user@example.com", "User");
    var session = new UserSession("token", user);
    var response = new AuthResponse()
        .token("token")
        .expiresIn(3600)
        .userId(userId)
        .email("user@example.com")
        .name("User");
    when(authenticationMapper.toCommand(any(), any())).thenReturn(command);
    when(googleAuthenticationUseCase.authenticateWithGoogle(
        eq(command), eq(REQUEST_ID), eq(FLOW_ID))).thenReturn(Mono.just(session));
    when(authenticationMapper.toResponse(eq(session), any(Integer.class))).thenReturn(response);
  }

  @Test
  void matrixParameterPathWithoutTokenIsCountedThenRejectedWith401() throws Exception {
    assertUnauthenticatedPathIsCountedThenRejectedWith401("/api/v1/auth/google;route=test");
  }

  @Test
  void encodedCharacterPathWithoutTokenIsCountedThenRejectedWith401() throws Exception {
    assertUnauthenticatedPathIsCountedThenRejectedWith401("/api/v1/auth/%67oogle");
  }

  @Test
  void matrixParameterPathWithValidTokenIsRejectedWith429WhenCounterRejects() throws Exception {
    assertAuthenticatedPathIsRejectedWith429WhenCounterRejects("/api/v1/auth/google;route=test");
  }

  @Test
  void encodedCharacterPathWithValidTokenIsRejectedWith429WhenCounterRejects() throws Exception {
    assertAuthenticatedPathIsRejectedWith429WhenCounterRejects("/api/v1/auth/%67oogle");
  }

  @Test
  void limitExceededReturns429WithRetryAfterAndCorsHeaders() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));

    mockMvc.perform(authRequest(URI.create("/api/v1/auth/google"))
            .header(HttpHeaders.ORIGIN, "http://localhost:5173"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "29"))
        .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN,
            "http://localhost:5173"))
        .andExpect(jsonPath("$.type")
            .value("https://api.myvanitys.com/problems/too-many-requests"));

    verify(googleAuthenticationUseCase, never())
        .authenticateWithGoogle(any(), any(), any());
  }

  @Test
  void oauthStartGetIsRejectedWith429WhenCounterRejects() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.OAUTH_START), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));

    mockMvc.perform(get("/api/v1/auth/oauth/start").param("mode", "login"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string(HttpHeaders.RETRY_AFTER, "29"))
        .andExpect(jsonPath("$.type")
            .value("https://api.myvanitys.com/problems/too-many-requests"));

    verify(counter).check(eq(AuthRateLimitScope.OAUTH_START), anyString());
  }

  @Test
  void existingPostScopesStillResolveLoginAndRegister() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));
    when(counter.check(eq(AuthRateLimitScope.REGISTER), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));

    mockMvc.perform(authRequest(URI.create("/api/v1/auth/google")))
        .andExpect(status().isTooManyRequests());

    mockMvc.perform(post("/api/v1/auth/register")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Request-ID", REQUEST_ID.toString())
            .header("X-Flow-ID", FLOW_ID.toString())
            .content("{\"authProvider\":\"GOOGLE\",\"authCode\":\"valid-code\",\"state\":\""
                + STATE + "\"}"))
        .andExpect(status().isTooManyRequests());

    verify(counter).check(eq(AuthRateLimitScope.LOGIN), anyString());
    verify(counter).check(eq(AuthRateLimitScope.REGISTER), anyString());
    verify(counter, never()).check(eq(AuthRateLimitScope.OAUTH_START), anyString());
  }

  @Test
  void counterFailureReturns503WithoutInvokingUseCase() throws Exception {
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenThrow(new IllegalStateException("counter unavailable"));

    mockMvc.perform(authRequest(URI.create("/api/v1/auth/google")))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.type")
            .value("https://api.myvanitys.com/problems/service-unavailable"))
        .andExpect(jsonPath("$.detail")
            .value("Authentication rate limiting is temporarily unavailable"));

    verify(googleAuthenticationUseCase, never())
        .authenticateWithGoogle(any(), any(), any());
  }

  private void assertUnauthenticatedPathIsCountedThenRejectedWith401(String path)
      throws Exception {
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(true, 1, 60));
    when(tokenService.extractUserId(null))
        .thenThrow(new UnauthorizedException("No bearer token found"));

    mockMvc.perform(authRequest(URI.create(path)))
        .andExpect(status().isUnauthorized());

    verify(counter).check(eq(AuthRateLimitScope.LOGIN), anyString());
    verify(googleAuthenticationUseCase, never())
        .authenticateWithGoogle(any(), any(), any());
  }

  private void assertAuthenticatedPathIsRejectedWith429WhenCounterRejects(String path)
      throws Exception {
    when(tokenService.extractUserId(VALID_AUTHORIZATION)).thenReturn(USER_ID);
    when(counter.check(eq(AuthRateLimitScope.LOGIN), anyString()))
        .thenReturn(new AuthRateLimitCounter.RateLimitResult(false, 21, 29));

    mockMvc.perform(authRequest(URI.create(path))
            .header(HttpHeaders.AUTHORIZATION, VALID_AUTHORIZATION))
        .andExpect(status().isTooManyRequests());

    verify(googleAuthenticationUseCase, never())
        .authenticateWithGoogle(any(), any(), any());
  }

  private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
      authRequest(URI uri) {
    return post(uri)
        .contentType(MediaType.APPLICATION_JSON)
        .header("X-Request-ID", REQUEST_ID.toString())
        .header("X-Flow-ID", FLOW_ID.toString())
        .header(HttpHeaders.COOKIE, OAuthBrowserBindingCookie.COOKIE_NAME + "=cookie-value")
        .content("{\"code\":\"valid-code\",\"state\":\"" + STATE + "\"}");
  }
}
