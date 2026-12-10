package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class OAuthTransactionPropertiesTest {

  @Test
  void defaultTtlIsTenMinutes() {
    assertThat(new OAuthTransactionProperties().getTtl()).isEqualTo(Duration.ofMinutes(10));
  }

  @Test
  void ttlMustBePositive() {
    try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
      var properties = new OAuthTransactionProperties();

      properties.setTtl(Duration.ZERO);
      assertThat(validatorFactory.getValidator().validate(properties))
          .extracting(violation -> violation.getPropertyPath().toString())
          .contains("ttlPositive");

      properties.setTtl(Duration.ofSeconds(-1));
      assertThat(validatorFactory.getValidator().validate(properties))
          .extracting(violation -> violation.getPropertyPath().toString())
          .contains("ttlPositive");

      properties.setTtl(Duration.ofMillis(1));
      assertThat(validatorFactory.getValidator().validate(properties)).isEmpty();
    }
  }
}
