package com.myvanitys.api.auth.infrastructure.config;

import static org.assertj.core.api.Assertions.*;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class RefreshPropertiesBindingIT {
  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties
  @Import({JwtProperties.class, RefreshProperties.class})
  static class Config {}

  @Test
  void properties_whenConstructorUsesInjection_thenBindsRefreshSettings() {
    new ApplicationContextRunner().withUserConfiguration(Config.class)
        .withPropertyValues("jwt.expiration=300", "auth.refresh.enabled=true",
            "auth.refresh.lifetime=7d", "auth.refresh.allowed-origins[0]=https://refresh.example.test")
        .run(context -> {
          assertThat(context).hasNotFailed();
          var properties = context.getBean(RefreshProperties.class);
          assertThat(properties.getJwtProperties()).isSameAs(context.getBean(JwtProperties.class));
          assertThat(properties.isEnabled()).isTrue();
          assertThat(properties.getLifetime()).isEqualTo(Duration.ofDays(7));
          assertThat(properties.getAllowedOrigins()).containsExactly("https://refresh.example.test");
        });
  }
}
