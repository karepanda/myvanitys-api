package com.myvanitys.api.auth.domain.port.secondary;

import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface OAuthTransactionRepository {

  /**
   * Persists a new OAuth transaction.
   *
   * @param transaction the transaction to persist
   * @return the persisted transaction
   */
  Mono<OAuthTransaction> save(OAuthTransaction transaction);

  /**
   * Finds a transaction by its state hash.
   *
   * @param stateHash the SHA-256 hash of the OAuth state parameter
   * @return the transaction if present, empty otherwise (expiry is checked by the caller)
   */
  Mono<Optional<OAuthTransaction>> findByStateHash(byte[] stateHash);

  /**
   * Atomically marks a transaction as consumed at the supplied instant.
   *
   * <p>The operation succeeds only if the transaction exists, has not been consumed yet, and
   * has not expired as of {@code now}. The {@code now} used here must be the same instant the
   * caller used for its own expiry check, so the Java-side check and the atomic update agree.
   * The expiry predicate is evaluated in the same statement, so an expired transaction yields
   * {@code false} instead of violating the {@code consumed_at} constraint.</p>
   *
   * @param transactionId the id of the transaction to consume
   * @param now the single instant used for both the expiry check and the consume timestamp
   * @return {@code true} if the transaction was consumed, {@code false} if it was already
   *         consumed, has expired, or does not exist
   */
  Mono<Boolean> consume(UUID transactionId, Instant now);
}
