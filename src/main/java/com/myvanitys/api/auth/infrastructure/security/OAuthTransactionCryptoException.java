package com.myvanitys.api.auth.infrastructure.security;

public class OAuthTransactionCryptoException extends RuntimeException {

  public OAuthTransactionCryptoException(String message) {
    super(message);
  }

  public OAuthTransactionCryptoException(String message, Throwable cause) {
    super(message, cause);
  }
}
