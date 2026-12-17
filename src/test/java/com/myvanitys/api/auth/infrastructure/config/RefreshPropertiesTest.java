package com.myvanitys.api.auth.infrastructure.config;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RefreshPropertiesTest {
  @Test
  void validate_whenDisabled_thenKeepsLegacyLifetime() {
    var jwt = new JwtProperties();
    new RefreshProperties(jwt).validate();
    assertThat(jwt.getExpiration()).isEqualTo(3600);
  }

  @ParameterizedTest
  @ValueSource(longs = {0, 301, 1800, 3600})
  void validate_whenEnabledWithInvalidLifetime_thenRejectsStartup(long seconds) {
    var jwt = new JwtProperties();
    jwt.setExpiration(seconds);
    var properties = new RefreshProperties(jwt);
    properties.setEnabled(true);
    assertThatIllegalStateException().isThrownBy(properties::validate);
  }

  @Test
  void validate_whenEnabledAtFiveMinutes_thenAccepts() {
    var jwt = new JwtProperties();
    jwt.setExpiration(300);
    var properties = new RefreshProperties(jwt);
    properties.setEnabled(true);
    assertThatCode(properties::validate).doesNotThrowAnyException();
  }
}
