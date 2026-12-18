// infrastructure/config/SecurityConfig.java

package com.myvanitys.api.auth.infrastructure.config;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import javax.crypto.SecretKey;

import io.jsonwebtoken.security.Keys;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SecurityConfig {

  private static final Set<String> KNOWN_KEY_PREFIXES = Set.of(
      "defaultSecre",
      "local_develo",
      "docker_devel"
  );

  @Bean
  public SecretKey jwtSigningKey(JwtProperties jwtProperties) {
    String secret = jwtProperties.getSecret();
    if (secret == null || secret.isBlank() || secret.contains("${")
        || secret.getBytes(StandardCharsets.UTF_8).length < 32
        || KNOWN_KEY_PREFIXES.stream().anyMatch(secret.strip()::startsWith)) {
      throw new IllegalStateException(
          "JWT_SECRET must be resolved, nonblank, at least 32 UTF-8 bytes, and not a known development key");
    }
    return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
  }
}