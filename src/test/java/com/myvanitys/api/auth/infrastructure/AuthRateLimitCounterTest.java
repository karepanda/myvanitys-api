package com.myvanitys.api.auth.infrastructure;

import com.myvanitys.api.auth.infrastructure.config.AuthRateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthRateLimitCounterTest {

  private AuthRateLimitCounter counter;

  @BeforeEach
  void setUp() {
    var properties = new AuthRateLimitProperties();
    properties.setHmacSecret("fake-unit-test-auth-rate-limit-secret");
    counter = new AuthRateLimitCounter(new JdbcTemplate(), properties);
  }

  @Test
  void sameIpv6PrefixProducesSameSubjectKey() {
    assertThat(counter.computeSubjectHash("2001:db8:abcd:12::1"))
        .isEqualTo(counter.computeSubjectHash("2001:db8:abcd:12:ffff::99"));
  }

  @Test
  void differentIpv6PrefixesProduceDifferentSubjectKeys() {
    assertThat(counter.computeSubjectHash("2001:db8:abcd:12::1"))
        .isNotEqualTo(counter.computeSubjectHash("2001:db8:abcd:13::1"));
  }

  @Test
  void hostnameIsRejected() {
    assertThatThrownBy(() -> counter.computeSubjectHash("localhost"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Client IP must be an IPv4 or IPv6 literal");
  }
}
