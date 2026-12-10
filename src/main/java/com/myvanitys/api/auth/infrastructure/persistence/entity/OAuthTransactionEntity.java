package com.myvanitys.api.auth.infrastructure.persistence.entity;

import java.time.Instant;
import java.util.UUID;

import com.myvanitys.api.auth.domain.model.OAuthTransactionMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "oauth_transaction")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OAuthTransactionEntity {

  @Id
  @Column(name = "transaction_id", nullable = false, unique = true)
  private UUID transactionId;

  @Column(name = "state_hash", nullable = false, length = 32, columnDefinition = "BYTEA")
  private byte[] stateHash;

  @Column(name = "browser_binding_hash", nullable = false, length = 32, columnDefinition = "BYTEA")
  private byte[] browserBindingHash;

  @Column(name = "pkce_verifier_encrypted", nullable = false, columnDefinition = "BYTEA")
  private byte[] pkceVerifierEncrypted;

  // Stored as the enum name (VARCHAR, CHECK IN ('LOGIN','REGISTER')). Never ORDINAL, which
  // would write an int and break the V12 column type and constraint.
  @Enumerated(EnumType.STRING)
  @Column(name = "mode", nullable = false, length = 16)
  private OAuthTransactionMode mode;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "expires_at", nullable = false)
  private Instant expiresAt;

  @Column(name = "consumed_at")
  private Instant consumedAt;
}
