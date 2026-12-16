package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Getter
@Setter
@Validated
@Component
@ConfigurationProperties(prefix = "auth.oauth.transaction")
public class OAuthTransactionProperties {

  @NotNull
  private Duration ttl = Duration.ofMinutes(10);

  @AssertTrue(message = "OAuth transaction TTL must be greater than zero")
  public boolean isTtlPositive() {
    return ttl != null && !ttl.isZero() && !ttl.isNegative();
  }
}
