package com.myvanitys.api.common.config;

import org.springframework.core.Ordered;

/**
 * Ordered positions for the application's servlet filters.
 *
 * <p>Spring Boot registers its {@code OrderedRequestContextFilter} at order {@code -105}. That
 * filter is what activates the request scope backing
 * {@link com.myvanitys.api.auth.infrastructure.security.AuthenticatedUserContext}. Any filter that
 * reads or writes a request-scoped bean must therefore run after it, which in Spring's ordering
 * means an order greater than {@link #REQUEST_CONTEXT_FILTER_ORDER}. Filters that only need to run
 * ahead of the security filters (correlation id, CORS and request-body limits) keep their existing
 * earliest-precedence values.</p>
 */
public final class FilterOrder {

  /**
   * Order of Spring Boot's request-scope activator, {@code OrderedRequestContextFilter}. Values
   * greater than this run later, once the request scope is active.
   */
  public static final int REQUEST_CONTEXT_FILTER_ORDER = -105;

  public static final int CORRELATION_ID = Ordered.HIGHEST_PRECEDENCE;

  public static final int CORS = Ordered.HIGHEST_PRECEDENCE + 1;

  public static final int AUTH_RATE_LIMIT = Ordered.HIGHEST_PRECEDENCE + 2;

  public static final int JSON_BODY_SIZE_LIMIT = Ordered.HIGHEST_PRECEDENCE + 3;

  // Runs after RequestContextFilter (-105) so the request-scoped AuthenticatedUserContext is
  // available, and before the rate limiter so it can see the resolved user.
  public static final int JWT_AUTHENTICATION = REQUEST_CONTEXT_FILTER_ORDER + 5;

  public static final int PER_USER_RATE_LIMIT = REQUEST_CONTEXT_FILTER_ORDER + 6;

  private FilterOrder() {
  }
}
