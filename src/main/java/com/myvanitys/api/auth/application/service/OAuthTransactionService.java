package com.myvanitys.api.auth.application.service;

import com.myvanitys.api.auth.application.port.primary.OAuthTransactionUseCase;
import com.myvanitys.api.auth.application.port.primary.command.CallbackOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.command.InitiateOAuthTransactionCommand;
import com.myvanitys.api.auth.application.port.primary.result.ConsumedOAuthTransaction;
import com.myvanitys.api.auth.application.port.primary.result.OAuthTransactionResult;
import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.model.OAuthTransaction;
import com.myvanitys.api.auth.domain.port.secondary.OAuthTransactionRepository;
import com.myvanitys.api.auth.domain.port.secondary.PkceVerifierEncryptor;
import com.myvanitys.api.common.LogSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OAuthTransactionService implements OAuthTransactionUseCase {

  private static final int STATE_BYTES = 32;
  private static final int VERIFIER_BYTES = 32;

  private final OAuthTransactionRepository repository;
  private final PkceVerifierEncryptor crypto;
  private final SecureRandom secureRandom = new SecureRandom();

  @Override
  public Mono<OAuthTransactionResult> createTransaction(InitiateOAuthTransactionCommand command) {
    Objects.requireNonNull(command, "command cannot be null");

    String state = generateState();
    String codeVerifier = generateCodeVerifier();
    String codeChallenge = computeCodeChallenge(codeVerifier);
    byte[] pkceVerifierEncrypted = crypto.encrypt(codeVerifier);

    Instant now = Instant.now();
    Instant expiresAt = now.plus(command.ttl().getSeconds(), ChronoUnit.SECONDS);

    OAuthTransaction transaction = new OAuthTransaction(
        UUID.randomUUID(),
        sha256(state),
        command.browserBindingHash(),
        pkceVerifierEncrypted,
        command.mode(),
        now,
        expiresAt,
        null
    );

    log.info("Creating OAuth transaction. mode={}, expiresAt={}", command.mode(), expiresAt);

    return repository.save(transaction)
        .map(saved -> new OAuthTransactionResult(
            saved.getTransactionId(),
            state,
            codeChallenge,
            saved.getMode()
        ));
  }

  @Override
  public Mono<ConsumedOAuthTransaction> consumeTransaction(CallbackOAuthTransactionCommand command) {
    Objects.requireNonNull(command, "command cannot be null");
    Objects.requireNonNull(command.state(), "state cannot be null");

    Instant now = Instant.now();

    return repository.findByStateHash(sha256(command.state()))
        .map(optional -> requireValidTransaction(optional, command, now))
        .flatMap(transaction -> repository.consume(transaction.getTransactionId(), now)
            .map(consumed -> requireConsumed(consumed, transaction)))
        .map(this::buildConsumedTransaction);
  }

  private OAuthTransaction requireValidTransaction(
      Optional<OAuthTransaction> optional, CallbackOAuthTransactionCommand command, Instant now) {
    if (optional.isEmpty()) {
      log.warn("OAuth transaction not found for state");
      throw new OAuthTransactionException("Invalid or expired OAuth state");
    }
    OAuthTransaction transaction = optional.get();
    if (transaction.isConsumed()) {
      log.warn("OAuth transaction already consumed. transactionId={}", LogSanitizer.maskId());
      throw new OAuthTransactionException("OAuth transaction already consumed");
    }
    if (transaction.isExpired(now)) {
      log.warn("OAuth transaction expired. transactionId={}", LogSanitizer.maskId());
      throw new OAuthTransactionException("OAuth transaction expired");
    }
    if (!MessageDigest.isEqual(transaction.getBrowserBindingHash(), command.browserBindingHash())) {
      log.warn("OAuth transaction browser binding mismatch. transactionId={}", LogSanitizer.maskId());
      throw new OAuthTransactionException("OAuth transaction browser binding mismatch");
    }
    return transaction;
  }

  private OAuthTransaction requireConsumed(boolean consumed, OAuthTransaction transaction) {
    if (!consumed) {
      log.warn("OAuth transaction expired or already consumed. transactionId={}", LogSanitizer.maskId());
      throw new OAuthTransactionException("OAuth transaction expired or already consumed");
    }
    return transaction;
  }

  private ConsumedOAuthTransaction buildConsumedTransaction(OAuthTransaction transaction) {
    String codeVerifier;
    try {
      codeVerifier = crypto.decrypt(transaction.getPkceVerifierEncrypted());
    } catch (Exception e) {
      log.error("Error decrypting PKCE verifier. type={}", e.getClass().getName());
      throw new OAuthTransactionException("Invalid OAuth transaction verifier");
    }
    return new ConsumedOAuthTransaction(
        transaction.getTransactionId(),
        transaction.getMode(),
        codeVerifier
    );
  }

  private String generateState() {
    byte[] bytes = new byte[STATE_BYTES];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String generateCodeVerifier() {
    byte[] bytes = new byte[VERIFIER_BYTES];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private String computeCodeChallenge(String codeVerifier) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(codeVerifier.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    } catch (Exception e) {
      throw new OAuthTransactionException("Failed to compute PKCE code challenge", e);
    }
  }

  private static byte[] sha256(String input) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
    } catch (Exception e) {
      throw new OAuthTransactionException("Failed to compute SHA-256", e);
    }
  }
}
