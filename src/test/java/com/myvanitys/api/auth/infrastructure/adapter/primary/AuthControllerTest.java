package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.application.port.primary.GoogleAuthenticationUseCase;
import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.RegisterUserUseCase;
import com.myvanitys.api.auth.application.port.primary.StartOAuthUseCase;
import com.myvanitys.api.auth.application.port.primary.command.GoogleAuthCommand;
import com.myvanitys.api.auth.application.port.primary.command.RegisterUserCommand;
import com.myvanitys.api.auth.application.port.primary.command.StartOAuthCommand;
import com.myvanitys.api.auth.application.port.primary.result.UserRegistrationResult;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.exception.UserRegistrationFailedException;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.infrastructure.adapter.primary.mapper.AuthenticationMapper;
import com.myvanitys.api.auth.infrastructure.adapter.primary.mapper.CreateUserMapper;
import com.myvanitys.api.auth.infrastructure.config.JwtProperties;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.model.v1.AuthResponse;
import com.myvanitys.api.model.v1.CreateUserRequest;
import com.myvanitys.api.model.v1.GoogleAuthRequest;
import com.myvanitys.api.model.v1.UserCreatedResponse;
import com.myvanitys.api.rest.v1.AuthenticationApiDelegate;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthControllerTest {

  private static final UUID REQUEST_ID = UUID.fromString("11111111-0000-0000-0000-000000000001");
  private static final UUID FLOW_ID = UUID.fromString("11111111-0000-0000-0000-000000000002");
  private static final String AUTH_CODE = "4/0AbCd_ExAmPlE-CoD3";
  private static final Duration TTL = Duration.ofMinutes(7);
  private static final BrowserBindingHash BROWSER_BINDING_HASH = new BrowserBindingHash(new byte[32]);
  private static final URI AUTHORIZATION_URI = URI.create(
      "https://accounts.google.com/o/oauth2/v2/auth?state=state&code_challenge=challenge");

  private GoogleAuthenticationUseCase googleAuthenticationUseCase;
  private AuthenticationMapper authenticationMapper;
  private CreateUserMapper createUserMapper;
  private RegisterUserUseCase registerUserUseCase;
  private OAuthTransactionUseCase oAuthTransactionUseCase;
  private StartOAuthUseCase startOAuthUseCase;
  private OAuthBrowserBindingCookie browserBindingCookie;
  private OAuthTransactionProperties oAuthTransactionProperties;
  private JwtProperties jwtProperties;
  private ObjectProvider<HttpServletRequest> requestProvider;
  private AuthController controller;
  private com.myvanitys.api.auth.application.port.primary.RefreshSessionUseCase refreshSessions;
  private com.myvanitys.api.auth.infrastructure.config.RefreshProperties refreshProperties;
  private MockHttpServletRequest mockRequest;

  @BeforeEach
  void setUp() {
    googleAuthenticationUseCase = mock(GoogleAuthenticationUseCase.class);
    authenticationMapper = mock(AuthenticationMapper.class);
    createUserMapper = mock(CreateUserMapper.class);
    registerUserUseCase = mock(RegisterUserUseCase.class);
    oAuthTransactionUseCase = mock(OAuthTransactionUseCase.class);
    startOAuthUseCase = mock(StartOAuthUseCase.class);
    browserBindingCookie = mock(OAuthBrowserBindingCookie.class);
    oAuthTransactionProperties = new OAuthTransactionProperties();
    oAuthTransactionProperties.setTtl(TTL);
    jwtProperties = new JwtProperties();
    mockRequest = new MockHttpServletRequest();
    requestProvider = mock(ObjectProvider.class);
    when(requestProvider.getIfAvailable()).thenReturn(mockRequest);

    refreshSessions = mock(com.myvanitys.api.auth.application.port.primary.RefreshSessionUseCase.class);
    refreshProperties = new com.myvanitys.api.auth.infrastructure.config.RefreshProperties(jwtProperties);
    controller = new AuthController(
        googleAuthenticationUseCase,
        authenticationMapper,
        createUserMapper,
        registerUserUseCase,
        jwtProperties,
        oAuthTransactionUseCase,
        startOAuthUseCase,
        browserBindingCookie,
        oAuthTransactionProperties,
        requestProvider,
        refreshSessions,
        refreshProperties,
        new RefreshCookie(java.time.Clock.systemUTC()));
  }

  @Test
  void startOAuth_whenLogin_thenCreatesTransactionAndRedirectsWithCookie() {
    ResponseCookie cookie = givenIssuedCookie();
    com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult transaction =
        givenTransaction(OAuthTransactionMode.LOGIN);
    when(startOAuthUseCase.start(any(StartOAuthCommand.class)))
        .thenReturn(Mono.just(AUTHORIZATION_URI));

    ResponseEntity<Void> response = controller.startOAuth("login");

    assertEquals(HttpStatus.FOUND, response.getStatusCode());
    assertEquals(AUTHORIZATION_URI, response.getHeaders().getLocation());
    assertEquals(cookie.toString(), response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

    ArgumentCaptor<StartOAuthCommand> captor =
        ArgumentCaptor.forClass(StartOAuthCommand.class);
    verify(startOAuthUseCase).start(captor.capture());
    assertArrayEquals(BROWSER_BINDING_HASH.value(), captor.getValue().browserBindingHash().value());
    assertEquals(OAuthTransactionMode.LOGIN, captor.getValue().mode());
    assertEquals(TTL, captor.getValue().ttl());
  }

  @Test
  void startOAuth_whenRegister_thenUsesRegisterMode() {
    givenIssuedCookie();
    givenTransaction(OAuthTransactionMode.REGISTER);
    when(startOAuthUseCase.start(any(StartOAuthCommand.class)))
        .thenReturn(Mono.just(AUTHORIZATION_URI));

    ResponseEntity<Void> response = controller.startOAuth("register");

    assertEquals(HttpStatus.FOUND, response.getStatusCode());
    ArgumentCaptor<StartOAuthCommand> captor =
        ArgumentCaptor.forClass(StartOAuthCommand.class);
    verify(startOAuthUseCase).start(captor.capture());
    assertEquals(OAuthTransactionMode.REGISTER, captor.getValue().mode());
  }

  @Test
  void startOAuth_whenModeIsUnsupported_thenReturnsBadRequest() {
    ResponseEntity<Void> response = controller.startOAuth("unsupported");

    assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    verifyNoInteractions(browserBindingCookie, startOAuthUseCase);
  }

  @Test
  void startOAuth_whenUseCaseReturnsNull_thenThrowsOAuthTransactionException() {
    givenIssuedCookie();
    when(startOAuthUseCase.start(any(StartOAuthCommand.class))).thenReturn(Mono.empty());

    assertThrows(OAuthTransactionException.class, () -> controller.startOAuth("login"));
  }

  @ParameterizedTest
  @CsvSource({", 3600", "1800, 1800"})
  void authenticateWithGoogle_whenSuccess_thenReturnsExpirationInSecondsAndClearsCookie(
      Long configuredExpiration, int expectedSeconds) {
    // Given
    if (configuredExpiration != null) {
      jwtProperties.setExpiration(configuredExpiration);
    }
    GoogleAuthRequest request = new GoogleAuthRequest()
        .code(AUTH_CODE)
        .state("test-state-0123456789abcdef");
    GoogleAuthCommand command = new GoogleAuthCommand(
        AUTH_CODE, request.getState(), BROWSER_BINDING_HASH);
    User user = new User(EntityId.newId(), "google-user-id", "user@example.com", "Test User");
    UserSession session = new UserSession("jwt-token", user);
    AuthResponse body = new AuthResponse()
        .token("jwt-token")
        .expiresIn(expectedSeconds)
        .userId(user.getId().getValue())
        .email("user@example.com")
        .name("Test User");
    ResponseCookie clearCookie = givenClearCookie();

    when(browserBindingCookie.readBrowserBindingHash(any(HttpServletRequest.class)))
        .thenReturn(BROWSER_BINDING_HASH);
    when(authenticationMapper.toCommand(request, BROWSER_BINDING_HASH)).thenReturn(command);
    when(googleAuthenticationUseCase.authenticateWithGoogle(command, REQUEST_ID, FLOW_ID))
        .thenReturn(Mono.just(session));
    when(authenticationMapper.toResponse(session, expectedSeconds)).thenReturn(body);

    // When
    ResponseEntity<AuthResponse> response = controller.authenticateWithGoogle(
        REQUEST_ID, FLOW_ID, request, null, null);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(body, response.getBody());
    assertEquals(clearCookie.toString(), response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
  }

  @Test
  void authenticateWithGoogle_whenRefreshEnabled_thenIssuesCookieOnlyOnLogin() {
    jwtProperties.setExpiration(300);
    refreshProperties.setEnabled(true);
    mockRequest.addHeader("Origin", "https://myvanitys.com");
    mockRequest.addHeader("X-Requested-With", "XMLHttpRequest");
    var request = new GoogleAuthRequest().code(AUTH_CODE).state("test-state-0123456789abcdef");
    var user = new User(EntityId.newId(), "google-user-id", "user@example.com", "Test User");
    var session = new UserSession("jwt-token", user);
    when(browserBindingCookie.readBrowserBindingHash(mockRequest)).thenReturn(BROWSER_BINDING_HASH);
    var command = new GoogleAuthCommand(AUTH_CODE, request.getState(), BROWSER_BINDING_HASH);
    when(authenticationMapper.toCommand(request, BROWSER_BINDING_HASH)).thenReturn(command);
    when(googleAuthenticationUseCase.authenticateWithGoogle(command, REQUEST_ID, FLOW_ID)).thenReturn(Mono.just(session));
    when(authenticationMapper.toResponse(session, 300)).thenReturn(new AuthResponse().token("jwt-token"));
    givenClearCookie();
    when(refreshSessions.issue(user.getId().getValue())).thenReturn(
        new com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore.Issued(
            "refresh-secret", user.getId().getValue(), java.time.Instant.now().plusSeconds(3600)));

    var response = controller.authenticateWithGoogle(REQUEST_ID, FLOW_ID, request, null, null);

    org.assertj.core.api.Assertions.assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE))
        .hasSize(2).anySatisfy(cookie -> org.assertj.core.api.Assertions.assertThat(cookie)
            .startsWith("__Host-myvanitys_refresh=refresh-secret;")
            .contains("Secure", "HttpOnly", "SameSite=Strict", "Path=/").doesNotContain("Domain="));
    assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
  }

  @Test
  void refreshAndLogout_whenDisabled_thenReturn404WithoutSessionAccess() {
    assertEquals(HttpStatus.NOT_FOUND, controller.refreshAccessToken(REQUEST_ID, FLOW_ID, null, null).getStatusCode());
    assertEquals(HttpStatus.NOT_FOUND, controller.logout(REQUEST_ID, FLOW_ID, null, null).getStatusCode());
    org.mockito.Mockito.verifyNoInteractions(refreshSessions);
  }

  @Test
  void createUser_whenSuccess_thenClearsBrowserBindingCookie() {
    // Given
    CreateUserRequest request = new CreateUserRequest()
        .authProvider(CreateUserRequest.AuthProviderEnum.GOOGLE)
        .authCode(AUTH_CODE)
        .state("test-state-0123456789abcdef");
    RegisterUserCommand command = RegisterUserCommand.of(
        "GOOGLE", AUTH_CODE, request.getState(), BROWSER_BINDING_HASH);
    User user = new User(EntityId.newId(), "google-user-id", "user@example.com", "Test User");
    UserSession session = new UserSession("jwt-token", user);
    UserRegistrationResult result = new UserRegistrationResult(session);
    UserCreatedResponse body = new UserCreatedResponse().userId(user.getId().getValue());
    ResponseCookie clearCookie = givenClearCookie();

    when(browserBindingCookie.readBrowserBindingHash(any(HttpServletRequest.class)))
        .thenReturn(BROWSER_BINDING_HASH);
    when(createUserMapper.toCommand(request, BROWSER_BINDING_HASH)).thenReturn(command);
    when(registerUserUseCase.execute(command, REQUEST_ID, FLOW_ID)).thenReturn(Mono.just(result));
    when(createUserMapper.toResponse(user)).thenReturn(body);

    // When
    ResponseEntity<UserCreatedResponse> response = controller.createUser(
        REQUEST_ID, FLOW_ID, request, null, null);

    // Then
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(body, response.getBody());
    assertEquals(clearCookie.toString(), response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
  }

  @Test
  void createUser_whenRegistrationResultIsNull_thenThrowsUserRegistrationFailedException() {
    // Given
    CreateUserRequest request = new CreateUserRequest()
        .authProvider(CreateUserRequest.AuthProviderEnum.GOOGLE)
        .authCode(AUTH_CODE)
        .state("test-state");
    RegisterUserCommand command = RegisterUserCommand.of(
        "GOOGLE", AUTH_CODE, request.getState(), BROWSER_BINDING_HASH);

    when(browserBindingCookie.readBrowserBindingHash(any(HttpServletRequest.class)))
        .thenReturn(BROWSER_BINDING_HASH);
    when(createUserMapper.toCommand(request, BROWSER_BINDING_HASH)).thenReturn(command);
    // Mono.empty().block() returns null, which reaches the intended null-result branch
    when(registerUserUseCase.execute(command, REQUEST_ID, FLOW_ID)).thenReturn(Mono.empty());

    // When / Then
    UserRegistrationFailedException exception = assertThrows(
        UserRegistrationFailedException.class,
        () -> controller.createUser(REQUEST_ID, FLOW_ID, request, null, null));

    assertEquals("User registration failed", exception.getMessage());

    // And - the exact request is mapped to the exact command
    ArgumentCaptor<CreateUserRequest> requestCaptor = ArgumentCaptor.forClass(CreateUserRequest.class);
    verify(createUserMapper).toCommand(requestCaptor.capture(), eq(BROWSER_BINDING_HASH));
    assertSame(request, requestCaptor.getValue());

    // And - the use case receives the exact mapped command, request UUID and flow UUID
    ArgumentCaptor<RegisterUserCommand> commandCaptor =
        ArgumentCaptor.forClass(RegisterUserCommand.class);
    verify(registerUserUseCase).execute(commandCaptor.capture(), eq(REQUEST_ID), eq(FLOW_ID));
    assertSame(command, commandCaptor.getValue());

    // And - the success path is not taken and Google authentication is untouched
    verify(createUserMapper, never()).toResponse(any());
    verifyNoInteractions(googleAuthenticationUseCase, authenticationMapper);
  }

  private ResponseCookie givenClearCookie() {
    ResponseCookie cookie = ResponseCookie.from(OAuthBrowserBindingCookie.COOKIE_NAME, "")
        .httpOnly(true)
        .secure(true)
        .path("/")
        .maxAge(Duration.ZERO)
        .build();
    when(browserBindingCookie.clear()).thenReturn(cookie);
    return cookie;
  }

  private ResponseCookie givenIssuedCookie() {
    ResponseCookie cookie = ResponseCookie.from(OAuthBrowserBindingCookie.COOKIE_NAME, "cookie-value")
        .httpOnly(true)
        .secure(true)
        .path("/")
        .maxAge(TTL)
        .build();
    when(browserBindingCookie.issue())
        .thenReturn(new OAuthBrowserBindingCookie.IssuedCookie(cookie, BROWSER_BINDING_HASH));
    return cookie;
  }

  private com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult givenTransaction(
      OAuthTransactionMode mode) {
    com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult transaction =
        new com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult(
            UUID.randomUUID(), "state", "challenge", mode);
    when(oAuthTransactionUseCase.createTransaction(any())).thenReturn(Mono.just(transaction));
    return transaction;
  }
}
