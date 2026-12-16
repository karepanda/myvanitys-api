package com.myvanitys.api.auth.domain.model;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class Sha256 {

  private Sha256() {
  }

  public static byte[] of(String input) {
    Objects.requireNonNull(input, "input cannot be null");
    try {
      return MessageDigest.getInstance("SHA-256")
          .digest(input.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new OAuthTransactionException("Failed to compute SHA-256", e);
    }
  }
}
