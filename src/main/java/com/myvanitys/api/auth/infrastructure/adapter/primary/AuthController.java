package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.application.port.primary.GoogleAuthenticationUseCase;
import com.myvanitys.api.auth.application.port.primary.RefreshSessionUseCase;
import com.myvanitys.api.auth.infrastructure.config.RefreshProperties;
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
import com.myvanitys.api.auth.domain.model.UserSession;
import com.myvanitys.api.auth.infrastructure.adapter.primary.mapper.AuthenticationMapper;
import com.myvanitys.api.auth.infrastructure.adapter.primary.mapper.CreateUserMapper;
import com.myvanitys.api.auth.infrastructure.config.JwtProperties;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import com.myvanitys.api.model.v1.AuthResponse;
import com.myvanitys.api.model.v1.CreateUserRequest;
import com.myvanitys.api.model.v1.GoogleAuthRequest;
import com.myvanitys.api.model.v1.UserCreatedResponse;
import com.myvanitys.api.rest.v1.AuthenticationApiDelegate;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Component
@AllArgsConstructor
@Slf4j
public class AuthController implements AuthenticationApiDelegate {

  private final GoogleAuthenticationUseCase googleAuthenticationUseCase;

  private final AuthenticationMapper authenticationMapper;

  private final CreateUserMapper createUserMapper;

  private final RegisterUserUseCase registerUserUseCase;

  private final JwtProperties jwtProperties;

  private final OAuthTransactionUseCase oAuthTransactionUseCase;

  private final StartOAuthUseCase startOAuthUseCase;

  private final OAuthBrowserBindingCookie browserBindingCookie;

  private final OAuthTransactionProperties oAuthTransactionProperties;

  private final ObjectProvider<HttpServletRequest> requestProvider;

  private final RefreshSessionUseCase refreshSessions;
  private final RefreshProperties refreshProperties;
  private final RefreshCookie refreshCookie;

  private boolean allowed(HttpServletRequest request) {
    return singleHeader(request, "Origin") != null
        && refreshProperties.getAllowedOrigins().contains(singleHeader(request, "Origin"))
        && "XMLHttpRequest".equals(singleHeader(request, "X-Requested-With"));
  }

  private static String singleHeader(HttpServletRequest request, String name) {
    var values = java.util.Collections.list(request.getHeaders(name));
    return values.size() == 1 ? values.getFirst() : null;
  }

  @Override
  public ResponseEntity<AuthResponse> refreshAccessToken(UUID requestId, UUID flowId, URI origin, String requestedWith) {
    if (!refreshProperties.isEnabled()) return ResponseEntity.notFound().build();
    HttpServletRequest request = currentRequest();
    if (!allowed(request)) return forbidden();
    var result = refreshSessions.refresh(refreshCookie.read(request));
    if (result.isEmpty()) {
      throw new RefreshRejectedException();
    }
    var session = result.get();
    return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
        .header(HttpHeaders.SET_COOKIE, refreshCookie.issue(session.refresh()).toString())
        .body(authenticationMapper.toResponse(session.session(), Math.toIntExact(jwtProperties.getExpiration())));
  }

  @Override
  public ResponseEntity<Void> logout(UUID requestId, UUID flowId, URI origin, String requestedWith) {
    if (!refreshProperties.isEnabled()) return ResponseEntity.notFound().build();
    HttpServletRequest request = currentRequest();
    if (!allowed(request)) return forbidden();
    refreshSessions.logout(refreshCookie.read(request));
    return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear().toString()).build();
  }

  private <T> ResponseEntity<T> forbidden() {
    throw new RefreshForbiddenException();
  }

  @Override
  public ResponseEntity<Void> startOAuth(String mode) {
    Optional<OAuthTransactionMode> transactionMode = resolveMode(mode);
    if (transactionMode.isEmpty()) {
      return ResponseEntity.badRequest().build();
    }

    OAuthBrowserBindingCookie.IssuedCookie issuedCookie = browserBindingCookie.issue();
    StartOAuthCommand command = new StartOAuthCommand(
        issuedCookie.browserBindingHash(),
        transactionMode.get(),
        oAuthTransactionProperties.getTtl());

    URI authorizationUri = startOAuthUseCase.start(command).block();
    if (authorizationUri == null) {
      throw new OAuthTransactionException("Failed to start OAuth transaction");
    }

    return ResponseEntity.status(HttpStatus.FOUND)
        .location(authorizationUri)
        .header(HttpHeaders.SET_COOKIE, issuedCookie.cookie().toString())
        .build();
  }

  @Override
  public ResponseEntity<AuthResponse> authenticateWithGoogle(
      UUID xRequestID,
      UUID xFlowID,
      @Valid GoogleAuthRequest googleAuthRequest,
      URI origin,
      String xRequestedWith) {

    HttpServletRequest request = currentRequest();
    if (refreshProperties.isEnabled() && !allowed(request)) {
      return forbidden();
    }
    BrowserBindingHash browserBindingHash = browserBindingCookie.readBrowserBindingHash(request);
    GoogleAuthCommand command = authenticationMapper.toCommand(googleAuthRequest, browserBindingHash);

    UserSession session = googleAuthenticationUseCase.authenticateWithGoogle(command, xRequestID, xFlowID).block();

    AuthResponse response = authenticationMapper.toResponse(
        session,
        Math.toIntExact(jwtProperties.getExpiration()));

    var builder = ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, browserBindingCookie.clear().toString());
    if (refreshProperties.isEnabled()) {
      builder.header(HttpHeaders.CACHE_CONTROL, "no-store")
          .header(HttpHeaders.SET_COOKIE, refreshCookie.issue(refreshSessions.issue(session.user().getId().getValue())).toString());
    }
    return builder.body(response);
  }

  @Override
  public ResponseEntity<UserCreatedResponse> createUser(
      UUID xRequestID,
      UUID xFlowID,
      @Valid CreateUserRequest createUserRequest,
      URI origin,
      String xRequestedWith) {

    HttpServletRequest request = currentRequest();
    if (refreshProperties.isEnabled() && !allowed(request)) {
      return forbidden();
    }
    BrowserBindingHash browserBindingHash = browserBindingCookie.readBrowserBindingHash(request);
    RegisterUserCommand command = createUserMapper.toCommand(createUserRequest, browserBindingHash);

    UserRegistrationResult result = registerUserUseCase.execute(command, xRequestID, xFlowID).block();
    if (result == null) {
      log.error("User registration result was null for request ID: {}, flow ID: {}", xRequestID, xFlowID);
      throw new UserRegistrationFailedException("User registration failed");
    }

    UserCreatedResponse response = createUserMapper.toResponse(result.session().user());
    return ResponseEntity.ok()
        .header(HttpHeaders.SET_COOKIE, browserBindingCookie.clear().toString())
        .body(response);
  }

  private HttpServletRequest currentRequest() {
    HttpServletRequest request = requestProvider.getIfAvailable();
    if (request == null) {
      throw new OAuthTransactionException("OAuth browser binding is unavailable");
    }
    return request;
  }

  private static Optional<OAuthTransactionMode> resolveMode(String mode) {
    if (mode == null) {
      return Optional.empty();
    }
    return switch (mode.toLowerCase(Locale.ROOT)) {
      case "login" -> Optional.of(OAuthTransactionMode.LOGIN);
      case "register" -> Optional.of(OAuthTransactionMode.REGISTER);
      default -> Optional.empty();
    };
  }

}
