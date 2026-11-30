package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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
@ConfigurationProperties(prefix = "rate-limit")
public class RateLimitProperties {

  @Positive
  private long readsPerMinute = 120;

  @Positive
  private long writesPerMinute = 30;

  @Positive
  private long maximumUsers = 10_000;

  @NotNull
  private Duration idleExpiration = Duration.ofMinutes(2);
}
