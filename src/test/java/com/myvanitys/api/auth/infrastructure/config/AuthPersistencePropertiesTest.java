package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AuthPersistencePropertiesTest {

  @Test
  void cleanupIntervalMustBePositive() {
    try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
      var properties = new AuthPersistenceProperties();

      properties.setCleanupInterval(Duration.ZERO);
      assertThat(validatorFactory.getValidator().validate(properties))
          .extracting(violation -> violation.getPropertyPath().toString())
          .contains("cleanupIntervalPositive");

      properties.setCleanupInterval(Duration.ofSeconds(-1));
      assertThat(validatorFactory.getValidator().validate(properties))
          .extracting(violation -> violation.getPropertyPath().toString())
          .contains("cleanupIntervalPositive");

      properties.setCleanupInterval(Duration.ofMillis(1));
      assertThat(validatorFactory.getValidator().validate(properties)).isEmpty();
    }
  }
}
