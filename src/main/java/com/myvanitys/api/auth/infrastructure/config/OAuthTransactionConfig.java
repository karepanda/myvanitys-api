package com.myvanitys.api.auth.infrastructure.config;

import com.myvanitys.api.auth.application.service.OAuthTransactionService;
import com.myvanitys.api.auth.domain.port.secondary.OAuthTransactionRepository;
import com.myvanitys.api.auth.domain.port.secondary.PkceVerifierEncryptor;
import com.myvanitys.api.auth.infrastructure.security.OAuthTransactionCrypto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OAuthTransactionConfig {

  /**
   * Builds the PKCE verifier encryptor from the configured key.
   *
   * <p>The {@link OAuthTransactionCrypto} constructor validates that the key is base64 and
   * exactly 32 bytes, so an invalid or missing key fails the application at startup rather
   * than silently weakening storage.</p>
   */
  @Bean
  public PkceVerifierEncryptor pkceVerifierEncryptor(
      @Value("${auth.oauth.transaction.encryption-key}") String base64Key) {
    return new OAuthTransactionCrypto(base64Key);
  }

  @Bean
  public OAuthTransactionService oauthTransactionService(
      OAuthTransactionRepository repository, PkceVerifierEncryptor encryptor) {
    return new OAuthTransactionService(repository, encryptor);
  }
}
