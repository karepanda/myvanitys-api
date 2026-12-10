package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import com.myvanitys.api.auth.infrastructure.persistence.repository.JpaOAuthTransactionRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class OAuthTransactionRepositoryAdapterTest {

  @Mock
  private JpaOAuthTransactionRepository jpaRepository;

  @InjectMocks
  private OAuthTransactionRepositoryAdapter target;

  @Nested
  class Consume {

    @Test
    void when_rowConsumed_then_returnsTrue() {
      // Given
      UUID transactionId = UUID.randomUUID();
      Instant now = Instant.now();
      when(jpaRepository.consumeByTransactionId(transactionId, now)).thenReturn(1);

      // When / Then
      StepVerifier.create(target.consume(transactionId, now))
          .expectNext(true)
          .verifyComplete();
    }

    @Test
    void when_noRowUpdated_then_returnsFalseWithoutError() {
      // Given
      UUID transactionId = UUID.randomUUID();
      Instant now = Instant.now();
      when(jpaRepository.consumeByTransactionId(transactionId, now)).thenReturn(0);

      // When / Then
      StepVerifier.create(target.consume(transactionId, now))
          .expectNext(false)
          .verifyComplete();
    }

    @Test
    void when_consuming_then_forwardsTheExactSameInstantToRepository() {
      // Given
      UUID transactionId = UUID.randomUUID();
      Instant now = Instant.parse("2026-12-09T12:00:00Z");
      when(jpaRepository.consumeByTransactionId(eq(transactionId), any(Instant.class))).thenReturn(1);

      // When
      target.consume(transactionId, now).block();

      // Then - the same instant the caller used is the one handed to the guarded UPDATE
      ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
      verify(jpaRepository).consumeByTransactionId(eq(transactionId), captor.capture());
      assertThat(captor.getValue()).isEqualTo(now);
    }
  }
}
