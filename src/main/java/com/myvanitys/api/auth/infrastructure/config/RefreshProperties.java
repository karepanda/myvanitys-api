package com.myvanitys.api.auth.infrastructure.config;

import jakarta.annotation.PostConstruct;
import java.time.Duration;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "auth.refresh")
public class RefreshProperties {
  private final JwtProperties jwtProperties;
  private boolean enabled;
  private Duration lifetime = Duration.ofDays(30);
  private Set<String> allowedOrigins = Set.of("https://myvanitys.com", "https://www.myvanitys.com");

  @Autowired
  public RefreshProperties(JwtProperties jwtProperties) {
    this.jwtProperties = jwtProperties;
  }

  @PostConstruct
  public void validate() {
    if (lifetime == null || lifetime.isNegative() || lifetime.isZero()) {
      throw new IllegalStateException("Refresh lifetime must be positive");
    }
    if (enabled && (jwtProperties.getExpiration() < 1 || jwtProperties.getExpiration() > 300)) {
      throw new IllegalStateException("Refresh requires jwt.expiration between 1 and 300 seconds");
    }
    if (allowedOrigins == null || allowedOrigins.isEmpty() || allowedOrigins.stream().anyMatch(origin -> {
      try {
        var uri = java.net.URI.create(origin);
        return uri.getHost() == null || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
            || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
            || !uri.getRawPath().isEmpty();
      } catch (IllegalArgumentException ex) {
        return true;
      }
    })) {
      throw new IllegalStateException("Refresh origins must be exact HTTP origins without paths");
    }
  }
}
