package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.infrastructure.AuthRateLimitCounter;
import com.myvanitys.api.auth.infrastructure.AuthRateLimitScope;
import com.myvanitys.api.auth.infrastructure.config.AuthRateLimitProperties;
import com.myvanitys.api.common.config.FilterOrder;
import com.myvanitys.api.model.v1.ProblemDetail;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriUtils;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(FilterOrder.AUTH_RATE_LIMIT)
@Slf4j
public class AuthRateLimitFilter extends OncePerRequestFilter {

  private static final String LOGIN_PATH = "/api/v1/auth/google";
  private static final String REGISTER_PATH = "/api/v1/auth/register";
  private static final String START_PATH = "/api/v1/auth/oauth/start";

  private static final String LOGIN_KEY = "POST " + LOGIN_PATH;
  private static final String REGISTER_KEY = "POST " + REGISTER_PATH;
  private static final String START_KEY = "GET " + START_PATH;

  private static final URI TOO_MANY_REQUESTS_TYPE =
      URI.create("https://api.myvanitys.com/problems/too-many-requests");
  private static final URI SERVICE_UNAVAILABLE_TYPE =
      URI.create("https://api.myvanitys.com/problems/service-unavailable");

  private final AuthRateLimitCounter counter;
  private final AuthRateLimitProperties properties;
  private final ObjectMapper objectMapper;

  public AuthRateLimitFilter(AuthRateLimitCounter counter,
                             AuthRateLimitProperties properties,
                             ObjectMapper objectMapper) {
    this.counter = counter;
    this.properties = properties;
    this.objectMapper = objectMapper;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return scopeFor(request) == null;
  }

  @Override
  protected void doFilterInternal(@NonNull HttpServletRequest request,
                                  @NonNull HttpServletResponse response,
                                  @NonNull FilterChain filterChain)
      throws ServletException, IOException {
    AuthRateLimitScope scope = scopeFor(request);
    if (scope == null) {
      filterChain.doFilter(request, response);
      return;
    }

    final AuthRateLimitCounter.RateLimitResult result;
    try {
      result = counter.check(scope, resolveClientIp(request));
    } catch (RuntimeException exception) {
      log.error("Authentication rate limit counter failed", exception);
      writeProblem(request, response, HttpStatus.SERVICE_UNAVAILABLE,
          SERVICE_UNAVAILABLE_TYPE, "Service Unavailable",
          "Authentication rate limiting is temporarily unavailable");
      return;
    }

    if (!result.isAllowed()) {
      response.setHeader(HttpHeaders.RETRY_AFTER,
          Integer.toString(result.getRetryAfterSeconds()));
      writeProblem(request, response, HttpStatus.TOO_MANY_REQUESTS,
          TOO_MANY_REQUESTS_TYPE, "Too Many Requests",
          "Too many authentication requests; retry later");
      return;
    }

    filterChain.doFilter(request, response);
  }

  private AuthRateLimitScope scopeFor(HttpServletRequest request) {
    String requestKey = request.getMethod() + " " + normalizedContextRelativePath(request);

    return switch (requestKey) {
      case "POST /api/v1/auth/refresh" -> AuthRateLimitScope.REFRESH;
      case "POST /api/v1/auth/logout" -> AuthRateLimitScope.LOGOUT;
      case LOGIN_KEY -> AuthRateLimitScope.LOGIN;
      case REGISTER_KEY -> AuthRateLimitScope.REGISTER;
      case START_KEY -> AuthRateLimitScope.OAUTH_START;
      default -> null;
    };
  }

  private String resolveClientIp(HttpServletRequest request) {
    String headerName = properties.getClientIpHeader();
    if (headerName == null || headerName.isBlank()) {
      return request.getRemoteAddr();
    }

    Enumeration<String> headerValues = request.getHeaders(headerName);
    if (headerValues == null) {
      return request.getRemoteAddr();
    }

    List<String> values = new ArrayList<>(2);
    while (headerValues.hasMoreElements() && values.size() < 2) {
      values.add(headerValues.nextElement());
    }
    if (values.size() != 1 || !isIpLiteral(values.getFirst())) {
      return request.getRemoteAddr();
    }
    return values.getFirst();
  }

  private static boolean isIpLiteral(String value) {
    if (value == null || value.isBlank() || value.indexOf('%') >= 0) {
      return false;
    }
    try {
      InetAddress.ofLiteral(value);
      return true;
    } catch (IllegalArgumentException exception) {
      return false;
    }
  }

  private String normalizedContextRelativePath(HttpServletRequest request) {
    String path = request.getRequestURI();
    String contextPath = request.getContextPath();
    if (contextPath != null && !contextPath.isBlank() && path.startsWith(contextPath)) {
      path = path.substring(contextPath.length());
    }

    String decoded = UriUtils.decode(path, StandardCharsets.UTF_8);
    String[] segments = decoded.split("/", -1);
    for (int index = 0; index < segments.length; index++) {
      int parameterStart = segments[index].indexOf(';');
      if (parameterStart >= 0) {
        segments[index] = segments[index].substring(0, parameterStart);
      }
    }
    return String.join("/", segments);
  }

  private void writeProblem(HttpServletRequest request,
                            HttpServletResponse response,
                            HttpStatus status,
                            URI type,
                            String title,
                            String detail) throws IOException {
    response.setStatus(status.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);

    ProblemDetail problem = new ProblemDetail()
        .type(type)
        .title(title)
        .status(status.value())
        .detail(detail)
        .instance(URI.create(request.getRequestURI()));
    objectMapper.writeValue(response.getWriter(), problem);
  }
}
