package com.myvanitys.api.auth.infrastructure.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.myvanitys.api.auth.infrastructure.config.RateLimitProperties;
import com.myvanitys.api.common.config.FilterOrder;
import com.myvanitys.api.model.v1.ProblemDetail;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Applies independent read and write token buckets to each authenticated user on this replica.
 * Bucket entries are size-bounded and expire after inactivity so abandoned user identifiers do
 * not accumulate indefinitely.
 */
@Component
@Order(FilterOrder.PER_USER_RATE_LIMIT)
public class PerUserRateLimitFilter extends OncePerRequestFilter {

  private static final String ACTUATOR_HEALTH_PREFIX = "/actuator/health";

  private static final Duration REFILL_PERIOD = Duration.ofMinutes(1);

  private static final URI TOO_MANY_REQUESTS_TYPE =
      URI.create("https://api.myvanitys.com/problems/too-many-requests");

  private final AuthenticatedUserContext authenticatedUserContext;

  private final ObjectMapper objectMapper;

  private final Cache<UUID, UserBuckets> bucketsByUser;

  private final Bandwidth readLimit;

  private final Bandwidth writeLimit;

  public PerUserRateLimitFilter(AuthenticatedUserContext authenticatedUserContext,
                                RateLimitProperties properties,
                                ObjectMapper objectMapper) {
    this.authenticatedUserContext = authenticatedUserContext;
    this.objectMapper = objectMapper;
    this.bucketsByUser = Caffeine.newBuilder()
        .maximumSize(properties.getMaximumUsers())
        .expireAfterAccess(properties.getIdleExpiration())
        .build();
    this.readLimit = perMinuteLimit(properties.getReadsPerMinute());
    this.writeLimit = perMinuteLimit(properties.getWritesPerMinute());
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    // CORS preflight and health probes are unauthenticated and must not be rate limited.
    if (HttpMethod.OPTIONS.matches(request.getMethod())) {
      return true;
    }

    String path = contextRelativePath(request);
    return path.equals(ACTUATOR_HEALTH_PREFIX) || path.startsWith(ACTUATOR_HEALTH_PREFIX + "/");
  }

  @Override
  protected void doFilterInternal(@NonNull HttpServletRequest request,
                                  @NonNull HttpServletResponse response,
                                  @NonNull FilterChain filterChain)
      throws ServletException, IOException {
    UUID userId = authenticatedUserContext.getUserId();
    if (userId == null) {
      filterChain.doFilter(request, response);
      return;
    }

    UserBuckets userBuckets = bucketsByUser.get(userId, ignored -> createUserBuckets());
    boolean readRequest = isReadRequest(request);
    Bucket bucket = readRequest ? userBuckets.reads() : userBuckets.writes();
    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);

    if (probe.isConsumed()) {
      filterChain.doFilter(request, response);
      return;
    }

    writeTooManyRequests(request, response, probe.getNanosToWaitForRefill(), readRequest);
  }

  private UserBuckets createUserBuckets() {
    return new UserBuckets(
        Bucket.builder().addLimit(readLimit).build(),
        Bucket.builder().addLimit(writeLimit).build()
    );
  }

  private static Bandwidth perMinuteLimit(long capacity) {
    return Bandwidth.builder()
        .capacity(capacity)
        .refillIntervally(capacity, REFILL_PERIOD)
        .build();
  }

  private static boolean isReadRequest(HttpServletRequest request) {
    return HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod());
  }

  private void writeTooManyRequests(HttpServletRequest request,
                                    HttpServletResponse response,
                                    long nanosToWaitForRefill,
                                    boolean readRequest) throws IOException {
    long retryAfterSeconds = Math.max(1L,
        (nanosToWaitForRefill + TimeUnit.SECONDS.toNanos(1) - 1) / TimeUnit.SECONDS.toNanos(1));

    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));

    String requestKind = readRequest ? "read" : "write";
    ProblemDetail problem = new ProblemDetail()
        .type(TOO_MANY_REQUESTS_TYPE)
        .title("Too Many Requests")
        .status(HttpStatus.TOO_MANY_REQUESTS.value())
        .detail("Too many " + requestKind + " requests for this user; retry later")
        .instance(URI.create(request.getRequestURI()));

    objectMapper.writeValue(response.getWriter(), problem);
  }

  private String contextRelativePath(HttpServletRequest request) {
    String contextPath = request.getContextPath();
    String uri = request.getRequestURI();
    if (contextPath != null && !contextPath.isBlank() && uri.startsWith(contextPath)) {
      return uri.substring(contextPath.length());
    }
    return uri;
  }

  private record UserBuckets(Bucket reads, Bucket writes) {
  }
}
