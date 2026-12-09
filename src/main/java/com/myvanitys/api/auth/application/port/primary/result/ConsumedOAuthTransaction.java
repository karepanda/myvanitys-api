package com.myvanitys.api.auth.application.port.primary.result;

import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;

import java.util.UUID;

/**
 * Result of consuming an OAuth transaction.
 *
 * <p>Carries the decrypted PKCE verifier so the server can exchange the authorization
 * code with the identity provider. The verifier must never be sent to the browser.</p>
 */
public record ConsumedOAuthTransaction(
    UUID transactionId,
    OAuthTransactionMode mode,
    String codeVerifier
) {
}
