package com.myvanitys.api.auth.domain.model;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

public class OAuthTransaction {

  public static final String MODE_LOGIN = "LOGIN";
  public static final String MODE_REGISTER = "REGISTER";

  private final UUID transactionId;
  private final byte[] stateHash;
  private final byte[] browserBindingHash;
  private final byte[] pkceVerifierEncrypted;
  private final String mode;
  private final Instant createdAt;
  private final Instant expiresAt;
  private final Instant consumedAt;

  public OAuthTransaction(
      UUID transactionId,
      byte[] stateHash,
      byte[] browserBindingHash,
      byte[] pkceVerifierEncrypted,
      String mode,
      Instant createdAt,
      Instant expiresAt,
      Instant consumedAt
  ) {
    this.transactionId = Objects.requireNonNull(transactionId, "transactionId cannot be null");
    this.stateHash = validateHashLength(stateHash, "stateHash");
    this.browserBindingHash = validateHashLength(browserBindingHash, "browserBindingHash");
    this.pkceVerifierEncrypted = Objects.requireNonNull(pkceVerifierEncrypted, "pkceVerifierEncrypted cannot be null");
    if (this.pkceVerifierEncrypted.length == 0) {
      throw new IllegalArgumentException("pkceVerifierEncrypted must not be empty");
    }
    this.mode = validateMode(mode);
    this.createdAt = Objects.requireNonNull(createdAt, "createdAt cannot be null");
    this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt cannot be null");
    this.consumedAt = consumedAt;
    validateExpiry();
    validateConsumedAt();
  }

  public UUID getTransactionId() {
    return transactionId;
  }

  public byte[] getStateHash() {
    return stateHash.clone();
  }

  public byte[] getBrowserBindingHash() {
    return browserBindingHash.clone();
  }

  public byte[] getPkceVerifierEncrypted() {
    return pkceVerifierEncrypted.clone();
  }

  public String getMode() {
    return mode;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public Instant getConsumedAt() {
    return consumedAt;
  }

  public boolean isConsumed() {
    return consumedAt != null;
  }

  public boolean isExpired(Instant now) {
    return now.isAfter(expiresAt);
  }

  @Override
  public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null || getClass() != obj.getClass()) {
      return false;
    }
    OAuthTransaction that = (OAuthTransaction) obj;
    return Objects.equals(transactionId, that.transactionId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(transactionId);
  }

  @Override
  public String toString() {
    return "OAuthTransaction{" +
        "transactionId=" + transactionId +
        ", mode='" + mode + '\'' +
        ", consumed=" + isConsumed() +
        '}';
  }

  private static byte[] validateHashLength(byte[] hash, String name) {
    Objects.requireNonNull(hash, name + " cannot be null");
    if (hash.length != 32) {
      throw new IllegalArgumentException(name + " must be exactly 32 bytes");
    }
    return hash.clone();
  }

  private static String validateMode(String mode) {
    if (mode == null || (!MODE_LOGIN.equals(mode) && !MODE_REGISTER.equals(mode))) {
      throw new IllegalArgumentException("mode must be 'LOGIN' or 'REGISTER'");
    }
    return mode;
  }

  private void validateExpiry() {
    if (!expiresAt.isAfter(createdAt)) {
      throw new IllegalArgumentException("expiresAt must be after createdAt");
    }
  }

  private void validateConsumedAt() {
    if (consumedAt != null) {
      if (consumedAt.isBefore(createdAt) || consumedAt.isAfter(expiresAt)) {
        throw new IllegalArgumentException("consumedAt must be between createdAt and expiresAt");
      }
    }
  }
}