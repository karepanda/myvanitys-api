package com.myvanitys.api.auth.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.stream.Stream;
import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(OutputCaptureExtension.class)
class JwtSigningKeyIT {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(PropertiesConfig.class, SecurityConfig.class);

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(JwtProperties.class)
  static class PropertiesConfig {}

  static Stream<String> invalidSecrets() {
    @SuppressWarnings("unchecked")
    var known = (java.util.Set<String>) ReflectionTestUtils.getField(SecurityConfig.class, "KNOWN_KEY_PREFIXES");
    return Stream.concat(Stream.of("", " ", "${JWT_SECRET}", "short", "prefix-${JWT_SECRET}-suffix"),
        known.stream().map(prefix -> prefix + "x".repeat(64)));
  }

  @ParameterizedTest
  @MethodSource("invalidSecrets")
  void startup_whenSecretInvalid_thenFailsWithoutLeakingSecret(String secret, CapturedOutput output) {
    runner.withPropertyValues("jwt.secret=" + secret).run(context -> {
      assertThat(context).hasFailed();
      StringWriter trace = new StringWriter();
      context.getStartupFailure().printStackTrace(new PrintWriter(trace));
      assertThat(trace.toString()).contains("JWT_SECRET must be");
      if (!secret.isBlank()) {
        assertThat(trace.toString()).doesNotContain(secret);
        assertThat(output.getAll()).doesNotContain(secret);
      }
    });
  }

  @Test
  void startup_whenNoProfileOrSecret_thenFails() {
    runner.run(context -> assertThat(context).hasFailed());
  }

  @Test
  void startup_whenValidSecret_thenProvidesSigningKey() {
    String secret = java.util.UUID.randomUUID().toString();
    runner.withPropertyValues("jwt.secret=" + secret).run(context -> {
      assertThat(context).hasNotFailed();
      assertThat(context).hasSingleBean(SecretKey.class);
    });
  }

  @Test
  void startup_whenMultibyteSecretHas32Bytes_thenSucceeds() {
    runner.withPropertyValues("jwt.secret=" + "é".repeat(16))
        .run(context -> assertThat(context).hasNotFailed());
  }

  @ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"local", "docker"})
  void startup_whenDevelopmentProfileAndValidEnvironmentKey_thenSucceeds(String profile) {
    runner.withInitializer(new org.springframework.boot.test.context.ConfigDataApplicationContextInitializer())
        .withPropertyValues("spring.profiles.active=" + profile,
            "JWT_SECRET=" + java.util.UUID.randomUUID())
        .run(context -> assertThat(context).hasNotFailed());
  }

  @Test
  void startup_whenBaseConfigAndNoProfileOrEnvironmentKey_thenFails() {
    runner.withInitializer(new org.springframework.boot.test.context.ConfigDataApplicationContextInitializer())
        .withInitializer(context -> assertThat(context.getEnvironment().getActiveProfiles()).isEmpty())
        .run(context -> {
          assertThat(context).hasFailed();
        });
  }
}
