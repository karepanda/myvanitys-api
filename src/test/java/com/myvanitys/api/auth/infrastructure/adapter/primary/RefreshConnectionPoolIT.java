package com.myvanitys.api.auth.infrastructure.adapter.primary;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.myvanitys.api.auth.application.port.primary.RefreshSessionUseCase;
import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore;
import com.myvanitys.api.auth.domain.model.User;
import com.myvanitys.api.auth.domain.port.secondary.UserRepository;
import com.myvanitys.api.common.AbstractIntegrationTest;
import com.myvanitys.api.common.valueobject.EntityId;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest(properties = {
    "auth.refresh.enabled=true", "jwt.expiration=300",
    "spring.datasource.hikari.maximum-pool-size=2",
    "spring.datasource.hikari.minimum-idle=2",
    "spring.datasource.hikari.connection-timeout=1000"})
@ActiveProfiles("test")
class RefreshConnectionPoolIT extends AbstractIntegrationTest {
  @Autowired RefreshSessionUseCase sessions;
  @Autowired RefreshTokenStore store;
  @Autowired JdbcTemplate jdbc;
  @MockitoSpyBean UserRepository users;

  @Test
  void refresh_whenConcurrencyExceedsPool_thenLookupReusesTransactionConnection() throws Exception {
    UUID userId = UUID.randomUUID();
    users.save(new User(new EntityId(userId), "pool-test-" + userId,
        "pool@example.test", "Pool Test", Instant.now())).block();
    try {
      var issued = new ArrayList<RefreshTokenStore.Issued>();
      for (int i = 0; i < 4; i++) issued.add(store.issue(userId));
      var firstLookups = new AtomicInteger();
      var poolOccupied = new CyclicBarrier(2);
      doAnswer(invocation -> {
        Thread transactionThread = Thread.currentThread();
        Integer transactionConnection = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        // Force both pool connections to hold different family locks before either lookup starts.
        if (firstLookups.incrementAndGet() <= 2) poolOccupied.await(10, TimeUnit.SECONDS);
        Optional<?> lookup = (Optional<?>) invocation.callRealMethod();
        assertThat(Thread.currentThread()).isSameAs(transactionThread);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        assertThat(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class)).isEqualTo(transactionConnection);
        return lookup;
      }).when(users).findById(userId);

      try (var pool = Executors.newFixedThreadPool(4)) {
        var futures = issued.stream().map(token -> pool.submit(() -> sessions.refresh(token.token()))).toList();
        for (var future : futures) {
          var result = future.get(15, TimeUnit.SECONDS).orElseThrow();
          assertThat(result.session().user().getId().getValue()).isEqualTo(userId);
        }
      }
      assertThat(firstLookups.get()).isEqualTo(4);
    } finally {
      jdbc.update("DELETE FROM \"user\" WHERE user_id = ?", userId);
    }
  }
}
