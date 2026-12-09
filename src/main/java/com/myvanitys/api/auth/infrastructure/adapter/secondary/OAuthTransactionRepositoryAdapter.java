package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import com.myvanitys.api.auth.domain.port.secondary.OAuthTransactionRepository;
import com.myvanitys.api.auth.infrastructure.persistence.entity.OAuthTransactionEntity;
import com.myvanitys.api.auth.infrastructure.persistence.repository.JpaOAuthTransactionRepository;
import com.myvanitys.api.common.LogSanitizer;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
@AllArgsConstructor
@Slf4j
public class OAuthTransactionRepositoryAdapter implements OAuthTransactionRepository {

  private final JpaOAuthTransactionRepository jpaRepository;

  @Override
  public Mono<OAuthTransaction> save(OAuthTransaction transaction) {
    log.debug("Saving OAuth transaction. transactionId={}, mode={}",
        LogSanitizer.maskId(), transaction.getMode());

    OAuthTransactionEntity entity = mapToEntity(transaction);

    return Mono.fromCallable(() -> jpaRepository.save(entity))
        .map(this::mapToDomain)
        .doOnNext(saved -> log.debug("OAuth transaction saved. transactionId={}, mode={}",
            LogSanitizer.maskId(), saved.getMode()))
        .onErrorResume(e -> {
          log.error("Error saving OAuth transaction. type={}", e.getClass().getName());
          return Mono.error(e);
        })
        .subscribeOn(Schedulers.boundedElastic());
  }

  @Override
  public Mono<Optional<OAuthTransaction>> findByStateHash(byte[] stateHash) {
    log.debug("Finding OAuth transaction by state hash");

    return Mono.fromCallable(() -> jpaRepository.findByStateHash(stateHash))
        .map(optional -> optional.map(this::mapToDomain))
        .subscribeOn(Schedulers.boundedElastic());
  }

  @Override
  public Mono<Boolean> consume(UUID transactionId, Instant now) {
    log.debug("Consuming OAuth transaction. transactionId={}", LogSanitizer.maskId());

    return Mono.fromCallable(() -> jpaRepository.consumeByTransactionId(transactionId, now))
        .map(rows -> rows > 0)
        .doOnNext(consumed -> log.debug("OAuth transaction consume result. transactionId={}, consumed={}",
            LogSanitizer.maskId(), consumed))
        .onErrorResume(e -> {
          log.error("Error consuming OAuth transaction. type={}", e.getClass().getName());
          return Mono.error(e);
        })
        .subscribeOn(Schedulers.boundedElastic());
  }

  private OAuthTransactionEntity mapToEntity(OAuthTransaction transaction) {
    return OAuthTransactionEntity.builder()
        .transactionId(transaction.getTransactionId())
        .stateHash(transaction.getStateHash())
        .browserBindingHash(transaction.getBrowserBindingHash())
        .pkceVerifierEncrypted(transaction.getPkceVerifierEncrypted())
        .mode(transaction.getMode())
        .createdAt(transaction.getCreatedAt())
        .expiresAt(transaction.getExpiresAt())
        .consumedAt(transaction.getConsumedAt())
        .build();
  }

  private OAuthTransaction mapToDomain(OAuthTransactionEntity entity) {
    if (entity == null) {
      return null;
    }
    return new OAuthTransaction(
        entity.getTransactionId(),
        entity.getStateHash(),
        entity.getBrowserBindingHash(),
        entity.getPkceVerifierEncrypted(),
        entity.getMode(),
        entity.getCreatedAt(),
        entity.getExpiresAt(),
        entity.getConsumedAt()
    );
  }
}
