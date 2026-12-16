package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import com.myvanitys.api.common.config.CorrelationIdFilter;
import com.myvanitys.api.model.v1.ProblemDetail;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class OAuthExceptionHandlerTest {

  private static final URI INVALID_TRANSACTION_TYPE =
      URI.create("https://api.myvanitys.com/problems/invalid-oauth-transaction");

  private static final String EXPECTED_DETAIL =
      "The OAuth state is missing, mismatched, expired, or replayed, the transaction cookie is "
          + "missing, or the callback operation does not match the transaction mode";

  private OAuthBrowserBindingCookie browserBindingCookie;
  private OAuthExceptionHandler handler;

  @BeforeEach
  void setUp() {
    browserBindingCookie = new OAuthBrowserBindingCookie(new OAuthTransactionProperties());
    handler = new OAuthExceptionHandler(browserBindingCookie);
  }

  @AfterEach
  void clearMdc() {
    MDC.remove(CorrelationIdFilter.CORRELATION_ID_MDC_KEY);
  }

  @Test
  void handleReturnsOpaque400WithClearedCookie() {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/google");
    OAuthTransactionException exception =
        new OAuthTransactionException("state=secret-value verifier=secret-verifier");

    ResponseEntity<ProblemDetail> response = handler.handleOAuthTransactionException(exception, request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getHeaders().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE))
        .isEqualTo(browserBindingCookie.clear().toString());

    ProblemDetail body = response.getBody();
    assertThat(body).isNotNull();
    assertThat(body.getType()).isEqualTo(INVALID_TRANSACTION_TYPE);
    assertThat(body.getTitle()).isEqualTo("Invalid OAuth Transaction");
    assertThat(body.getStatus()).isEqualTo(400);
    assertThat(body.getDetail()).isEqualTo(EXPECTED_DETAIL);
    assertThat(body.getInstance()).isEqualTo(URI.create(request.getRequestURI()));
    assertThat(body.getDetail()).doesNotContain("secret-value", "secret-verifier");
  }

  @Test
  void handleReturnsIdenticalBodyForEveryCause() {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/register");
    ProblemDetail missingCookie = handler.handleOAuthTransactionException(
        new OAuthTransactionException("OAuth browser binding is unavailable"), request).getBody();
    ProblemDetail unknownState = handler.handleOAuthTransactionException(
        new OAuthTransactionException("Invalid or expired OAuth state"), request).getBody();
    ProblemDetail replay = handler.handleOAuthTransactionException(
        new OAuthTransactionException("OAuth transaction already consumed"), request).getBody();
    ProblemDetail expired = handler.handleOAuthTransactionException(
        new OAuthTransactionException("OAuth transaction expired"), request).getBody();
    ProblemDetail bindingMismatch = handler.handleOAuthTransactionException(
        new OAuthTransactionException("OAuth transaction browser binding mismatch"), request).getBody();
    ProblemDetail modeMismatch = handler.handleOAuthTransactionException(
        new OAuthTransactionException("Callback operation does not match transaction mode"), request).getBody();

    assertThat(List.of(
        missingCookie, unknownState, replay, expired, bindingMismatch, modeMismatch))
        .allSatisfy(body -> {
          assertThat(body).isNotNull();
          assertThat(body.getType()).isEqualTo(INVALID_TRANSACTION_TYPE);
          assertThat(body.getTitle()).isEqualTo("Invalid OAuth Transaction");
          assertThat(body.getStatus()).isEqualTo(400);
          assertThat(body.getDetail()).isEqualTo(EXPECTED_DETAIL);
          assertThat(body.getInstance()).isEqualTo(URI.create(request.getRequestURI()));
        });
  }

  @Test
  void handleUsesDifferentInstancesForDifferentRequestPaths() {
    OAuthTransactionException exception = new OAuthTransactionException("Invalid OAuth transaction");
    ProblemDetail login = handler.handleOAuthTransactionException(exception,
        new MockHttpServletRequest("POST", "/api/v1/auth/google")).getBody();
    ProblemDetail register = handler.handleOAuthTransactionException(exception,
        new MockHttpServletRequest("POST", "/api/v1/auth/register")).getBody();

    assertThat(login.getInstance()).isEqualTo(URI.create("/api/v1/auth/google"));
    assertThat(register.getInstance()).isEqualTo(URI.create("/api/v1/auth/register"));
    assertThat(login.getInstance()).isNotEqualTo(register.getInstance());
  }

  @Test
  void handleLogsWarnWithExceptionClassAndRequestIdOnly(CapturedOutput output) {
    UUID requestId = UUID.fromString("01965972-7033-7950-9cb1-56fe1251e72e");
    String secret = "secret-state-value";
    MDC.put(CorrelationIdFilter.CORRELATION_ID_MDC_KEY, requestId.toString());
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/google");

    handler.handleOAuthTransactionException(new OAuthTransactionException(secret), request);

    assertThat(output.getOut()).contains("WARN");
    assertThat(output.getOut()).contains(OAuthTransactionException.class.getName());
    assertThat(output.getOut()).contains(requestId.toString());
    assertThat(output.getOut()).doesNotContain(secret);
  }
}
