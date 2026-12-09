package com.myvanitys.api.auth.application.port.primary.result;

import java.util.UUID;

public record OAuthTransactionResult(
    UUID transactionId,
    String state,
    String codeChallenge,
    String mode
) {
}
