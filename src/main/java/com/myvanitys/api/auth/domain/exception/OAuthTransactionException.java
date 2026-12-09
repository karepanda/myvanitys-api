package com.myvanitys.api.auth.domain.exception;

import com.myvanitys.api.common.DomainException;

public class OAuthTransactionException extends DomainException {

  public OAuthTransactionException(String message) {
    super(message);
  }

  public OAuthTransactionException(String message, Throwable cause) {
    super(message, cause);
  }
}
