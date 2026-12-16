package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.common.config.CorrelationIdFilter;
import com.myvanitys.api.model.v1.ProblemDetail;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice
public class OAuthExceptionHandler {

  private static final URI INVALID_TRANSACTION_TYPE =
      URI.create("https://api.myvanitys.com/problems/invalid-oauth-transaction");

  private static final String TITLE = "Invalid OAuth Transaction";

  private static final String DETAIL =
      "The OAuth state is missing, mismatched, expired, or replayed, the transaction cookie is "
          + "missing, or the callback operation does not match the transaction mode";

  private final OAuthBrowserBindingCookie browserBindingCookie;

  public OAuthExceptionHandler(OAuthBrowserBindingCookie browserBindingCookie) {
    this.browserBindingCookie = browserBindingCookie;
  }

  @ExceptionHandler(OAuthTransactionException.class)
  public ResponseEntity<ProblemDetail> handleOAuthTransactionException(
      OAuthTransactionException exception, HttpServletRequest request) {
    log.warn("OAuth transaction rejected. type={}, requestId={}",
        exception.getClass().getName(), MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY));

    ProblemDetail problem = new ProblemDetail()
        .type(INVALID_TRANSACTION_TYPE)
        .title(TITLE)
        .status(HttpStatus.BAD_REQUEST.value())
        .detail(DETAIL)
        .instance(URI.create("/myvanitys/api/v1/auth/oauth"));

    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .header(HttpHeaders.SET_COOKIE, browserBindingCookie.clear().toString())
        .body(problem);
  }
}
