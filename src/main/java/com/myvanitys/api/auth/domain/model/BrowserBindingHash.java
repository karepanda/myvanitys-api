package com.myvanitys.api.auth.domain.model;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import java.util.Arrays;
import java.util.Objects;

public record BrowserBindingHash(byte[] value) {

  private static final int EXPECTED_LENGTH = 32;

  public BrowserBindingHash {
    Objects.requireNonNull(value, "browser binding hash cannot be null");
    if (value.length != EXPECTED_LENGTH) {
      throw new IllegalArgumentException("browser binding hash must be exactly 32 bytes");
    }
    value = value.clone();
  }

  public static BrowserBindingHash fromCookieValue(String cookieValue) {
    Objects.requireNonNull(cookieValue, "cookie value cannot be null");
    if (cookieValue.isBlank()) {
      throw new IllegalArgumentException("cookie value cannot be blank");
    }
    return new BrowserBindingHash(Sha256.of(cookieValue));
  }

  @Override
  public byte[] value() {
    return value.clone();
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null || getClass() != obj.getClass()) {
      return false;
    }
    BrowserBindingHash that = (BrowserBindingHash) obj;
    return Arrays.equals(value, that.value);
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(value);
  }

  @Override
  public String toString() {
    return "BrowserBindingHash[length=" + value.length + "]";
  }
}
