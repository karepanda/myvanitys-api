package com.myvanitys.api.auth.infrastructure;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.myvanitys.api.auth.infrastructure.config.AuthRateLimitProperties;
import com.myvanitys.api.auth.infrastructure.security.AuthRateLimitFilter;
import com.myvanitys.api.common.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "auth.rate-limit.login-per-minute=2",
    "auth.rate-limit.register-per-minute=2",
    "auth.rate-limit.refresh-per-minute=17"
})
class AuthRateLimitCounterIT extends AbstractIntegrationTest {

  private AuthRateLimitCounter counter;

  @Autowired
  private AuthRateLimitProperties properties;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @BeforeEach
  void clearCounters() {
    jdbcTemplate.update("TRUNCATE TABLE auth_rate_limit_counter");
    counter = counterUsing(jdbcTemplate);
  }

  @Test
  void firstRequestCreatesAllowedCounterWithRetryAfter() {
    var result = counter.check(AuthRateLimitScope.LOGIN, "192.0.2.10");

    assertThat(result.isAllowed()).isTrue();
    assertThat(result.getRequestCount()).isEqualTo(1);
    assertThat(result.getRetryAfterSeconds()).isBetween(1, 60);
    assertThat(counterRowCount()).isEqualTo(1);
  }

  @Test
  void requestAtLimitRemainsAllowed() {
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.11");

    var result = counter.check(AuthRateLimitScope.LOGIN, "192.0.2.11");

    assertThat(result.isAllowed()).isTrue();
    assertThat(result.getRequestCount()).isEqualTo(2);
  }

  @Test
  void requestAboveLimitIsRejected() {
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.12");
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.12");

    var result = counter.check(AuthRateLimitScope.LOGIN, "192.0.2.12");

    assertThat(result.isAllowed()).isFalse();
    assertThat(result.getRequestCount()).isEqualTo(3);
    assertThat(result.getRetryAfterSeconds()).isBetween(1, 60);
  }

  @Test
  void scopesHaveIndependentCounters() {
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.13");
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.13");

    var result = counter.check(AuthRateLimitScope.REGISTER, "192.0.2.13");

    assertThat(result.getRequestCount()).isEqualTo(1);
    assertThat(result.isAllowed()).isTrue();
    assertThat(counterRowCount()).isEqualTo(2);
  }

  @Test
  void subjectsHaveIndependentCounters() {
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.14");
    counter.check(AuthRateLimitScope.LOGIN, "192.0.2.14");

    var result = counter.check(AuthRateLimitScope.LOGIN, "192.0.2.15");

    assertThat(result.getRequestCount()).isEqualTo(1);
    assertThat(result.isAllowed()).isTrue();
    assertThat(counterRowCount()).isEqualTo(2);
  }

  @Test
  void concurrentRequestsAcrossInstancesIncrementAtomically() throws Exception {
    int requestTotal = 64;
    int limit = properties.getRefreshPerMinute();

    try (var firstPool = newPool();
         var secondPool = newPool();
         var executor = Executors.newFixedThreadPool(requestTotal)) {
      var firstInstance = counterUsing(new JdbcTemplate(firstPool));
      var secondInstance = counterUsing(new JdbcTemplate(secondPool));
      var start = new CountDownLatch(1);
      List<Callable<AuthRateLimitCounter.RateLimitResult>> calls = new ArrayList<>();
      for (int index = 0; index < requestTotal; index++) {
        AuthRateLimitCounter instance = index % 2 == 0 ? firstInstance : secondInstance;
        calls.add(() -> {
          start.await();
          return instance.check(AuthRateLimitScope.REFRESH, "198.51.100.20");
        });
      }

      var futures = calls.stream().map(executor::submit).toList();
      start.countDown();

      var results = new ArrayList<AuthRateLimitCounter.RateLimitResult>();
      for (var future : futures) {
        results.add(future.get());
      }

      assertThat(results).filteredOn(AuthRateLimitCounter.RateLimitResult::isAllowed)
          .hasSize(limit);
      assertThat(new JdbcTemplate(firstPool).queryForObject(
          "SELECT request_count FROM auth_rate_limit_counter", Integer.class))
          .isEqualTo(requestTotal);
      assertThat(counterRowCount()).isEqualTo(1);
    }
  }

  @Test
  void separateApplicationContextsEnforceOneSharedLimit() throws Exception {
    try (var firstPool = newPool();
         var secondPool = newPool();
         var firstContext = contextUsing(firstPool);
         var secondContext = contextUsing(secondPool)) {
      var firstFilter = firstContext.getBean(AuthRateLimitFilter.class);
      var secondFilter = secondContext.getBean(AuthRateLimitFilter.class);

      assertThat(filterStatus(firstFilter)).isEqualTo(200);
      assertThat(filterStatus(secondFilter)).isEqualTo(200);
      assertThat(filterStatus(firstFilter)).isEqualTo(429);
      assertThat(new JdbcTemplate(secondPool).queryForObject(
          "SELECT request_count FROM auth_rate_limit_counter", Integer.class))
          .isEqualTo(3);
    }
  }

  private int counterRowCount() {
    return jdbcTemplate.queryForObject(
        "SELECT count(*) FROM auth_rate_limit_counter", Integer.class);
  }

  private AuthRateLimitCounter counterUsing(JdbcTemplate template) {
    return new AuthRateLimitCounter(
        template,
        properties,
        AuthRateLimitCounter.sqlAtDatabaseTime("TIMESTAMPTZ '2030-01-01 00:00:30+00'"));
  }

  private HikariDataSource newPool() {
    var source = (HikariDataSource) jdbcTemplate.getDataSource();
    var config = new HikariConfig();
    config.setJdbcUrl(source.getJdbcUrl());
    config.setUsername(source.getUsername());
    config.setPassword(source.getPassword());
    config.setMaximumPoolSize(32);
    config.setMinimumIdle(0);
    return new HikariDataSource(config);
  }

  private GenericApplicationContext contextUsing(HikariDataSource pool) {
    var context = new GenericApplicationContext();
    context.registerBean(AuthRateLimitProperties.class, () -> {
      var contextProperties = new AuthRateLimitProperties();
      contextProperties.setLoginPerMinute(2);
      contextProperties.setHmacSecret("fake-context-auth-rate-limit-secret");
      return contextProperties;
    });
    context.registerBean(JdbcTemplate.class, () -> new JdbcTemplate(pool));
    context.registerBean(AuthRateLimitCounter.class, () -> new AuthRateLimitCounter(
        context.getBean(JdbcTemplate.class),
        context.getBean(AuthRateLimitProperties.class),
        AuthRateLimitCounter.sqlAtDatabaseTime("TIMESTAMPTZ '2030-01-01 00:00:30+00'")));
    context.registerBean(ObjectMapper.class, () -> new ObjectMapper());
    context.registerBean(AuthRateLimitFilter.class);
    context.refresh();
    return context;
  }

  private int filterStatus(AuthRateLimitFilter filter) throws Exception {
    var request = new MockHttpServletRequest("POST", "/api/v1/auth/google");
    request.setRemoteAddr("192.0.2.30");
    var response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    return response.getStatus();
  }
}
