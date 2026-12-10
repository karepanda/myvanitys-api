package com.myvanitys.api.auth.application.port.primary;

import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.InitiateOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult;
import reactor.core.publisher.Mono;

public interface OAuthTransactionUseCase {

  /**
   * Creates a new OAuth transaction bound to a browser session.
   *
   * <p>Generates server-side state and PKCE, encrypts the PKCE verifier, and stores the
   * transaction so that a later callback can be validated and consumed atomically.</p>
   *
   * @param command the initiation command containing browser binding hash, mode and TTL
   * @return the generated state, PKCE code challenge and transaction identifier (never the verifier)
   */
  Mono<OAuthTransactionResult> createTransaction(InitiateOAuthTransactionCommand command);

  /**
   * Validates and consumes an OAuth transaction on callback.
   *
   * <p>Verifies that the state matches a stored transaction, that the transaction is bound to
   * the same browser, that the transaction has not been consumed or expired, and then consumes
   * it atomically so it can only be used once. Only after the consume succeeds is the PKCE
   * verifier decrypted and returned for the server-side authorization code exchange.</p>
   *
   * @param command the callback command containing state and browser binding hash
   * @return the consumed transaction and its decrypted PKCE verifier for server-side use only
   * @throws com.myvanitys.api.auth.domain.exception.OAuthTransactionException if validation fails
   */
  Mono<ConsumedOAuthTransaction> consumeTransaction(CallbackOAuthTransactionCommand command);
}
