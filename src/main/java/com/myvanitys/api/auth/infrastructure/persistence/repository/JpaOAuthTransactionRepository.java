package com.myvanitys.api.auth.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.myvanitys.api.auth.infrastructure.persistence.entity.OAuthTransactionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface JpaOAuthTransactionRepository extends JpaRepository<OAuthTransactionEntity, UUID> {

  Optional<OAuthTransactionEntity> findByStateHash(byte[] stateHash);

  @Modifying
  @Transactional
  @Query("UPDATE OAuthTransactionEntity e SET e.consumedAt = :now " +
      "WHERE e.transactionId = :transactionId AND e.consumedAt IS NULL AND e.expiresAt >= :now")
  Integer consumeByTransactionId(@Param("transactionId") UUID transactionId, @Param("now") Instant now);
}
