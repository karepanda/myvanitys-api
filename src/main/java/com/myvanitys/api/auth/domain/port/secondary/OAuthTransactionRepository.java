package com.myvanitys.api.auth.domain.port.secondary;

import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import reactor.core.publisher.Mono;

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
   * @return the transaction if present and not expired, empty otherwise
   */
  Mono<Optional<OAuthTransaction>> findByStateHash(byte[] stateHash);

  /**
   * Atomically marks a transaction as consumed.
   *
   * <p>The operation succeeds only if the transaction exists and has not been consumed yet,
   * which makes it safe against concurrent replay attempts.</p>
   *
   * @param transactionId the id of the transaction to consume
   * @return {@code true} if the transaction was consumed, {@code false} if it was already
   *         consumed or does not exist
   */
  Mono<Boolean> consume(UUID transactionId);
}
