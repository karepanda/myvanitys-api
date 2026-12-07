package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class AuthRateLimitPropertiesTest {

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withUserConfiguration(TestConfiguration.class);

  @Test
  void missingSecretFailsValidation() {
    assertSecretIsInvalid(null, "hmacSecret");
  }

  @Test
  void tooShortSecretFailsValidation() {
    assertSecretIsInvalid("too-short", "hmacSecretLongEnough");
  }

  @Test
  void unresolvedPlaceholderFailsValidationIndependentlyOfLength() {
    assertSecretIsInvalid(
        "${AUTH_RATE_LIMIT_HMAC_SECRET_THAT_IS_LONGER_THAN_THIRTY_TWO_CHARACTERS}",
        "hmacSecretResolved");
  }

  @Test
  void startupFailsWhenSecretIsMissing() {
    contextRunner.run(context -> assertThat(context).hasFailed());
  }

  @Test
  void startupFailsWhenSecretIsTooShort() {
    contextRunner
        .withPropertyValues("auth.rate-limit.hmac-secret=too-short")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  void startupFailsWhenSecretIsAnUnresolvedLongPlaceholder() {
    contextRunner
        .withPropertyValues("auth.rate-limit.hmac-secret="
            + "${AUTH_RATE_LIMIT_HMAC_SECRET_THAT_IS_LONGER_THAN_THIRTY_TWO_CHARACTERS}")
        .run(context -> assertThat(context).hasFailed());
  }

  private void assertSecretIsInvalid(String secret, String property) {
    try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
      var properties = new AuthRateLimitProperties();
      properties.setHmacSecret(secret);

      assertThat(validatorFactory.getValidator().validate(properties))
          .extracting(violation -> violation.getPropertyPath().toString())
          .contains(property);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(AuthRateLimitProperties.class)
  static class TestConfiguration {
  }
}
