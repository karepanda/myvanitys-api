package com.myvanitys.api.auth.application.port.primary.result;

import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;

import java.util.UUID;

public record OAuthTransactionResult(
    UUID transactionId,
    String state,
    String codeChallenge,
    OAuthTransactionMode mode
) {
}
