package com.myvanitys.api.auth.infrastructure.adapter.primary;

import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import com.myvanitys.api.model.v1.ProblemDetail;

@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = com.myvanitys.api.rest.v1.AuthenticationApiController.class)
@RequiredArgsConstructor
public class RefreshExceptionHandler {
  private final RefreshCookie cookie;

  @ExceptionHandler(RefreshForbiddenException.class)
  public ResponseEntity<ProblemDetail> forbidden() {
    return ResponseEntity.status(403).contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
        .body(new ProblemDetail().status(403).title("Forbidden").detail("Origin or required header is not allowed")
            .type(URI.create("https://api.myvanitys.com/problems/forbidden")));
  }

  @ExceptionHandler(RefreshRejectedException.class)
  public ResponseEntity<ProblemDetail> rejected() {
    return ResponseEntity.status(401).header(HttpHeaders.SET_COOKIE, cookie.clear().toString())
        .header(HttpHeaders.CACHE_CONTROL, "no-store").contentType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON)
        .body(new ProblemDetail().status(401).title("Unauthorized").detail("Refresh session is invalid")
            .type(URI.create("https://api.myvanitys.com/problems/unauthorized")));
  }
}
