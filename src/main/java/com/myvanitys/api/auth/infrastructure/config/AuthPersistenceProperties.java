package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.AssertTrue;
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
@ConfigurationProperties(prefix = "auth.persistence")
public class AuthPersistenceProperties {

  @Min(1)
  @Max(10_000)
  private int cleanupBatchSize = 500;

  @Min(1)
  @Max(1_000)
  private int cleanupMaxBatches = 10;

  @NotNull
  private Duration cleanupInterval = Duration.ofMinutes(5);

  @AssertTrue(message = "cleanup interval must be greater than zero")
  public boolean isCleanupIntervalPositive() {
    return cleanupInterval != null && !cleanupInterval.isZero() && !cleanupInterval.isNegative();
  }
}
