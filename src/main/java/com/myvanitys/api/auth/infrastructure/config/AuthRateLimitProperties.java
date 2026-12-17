package com.myvanitys.api.auth.infrastructure.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.AssertTrue;
import java.nio.charset.StandardCharsets;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@Component
@ConfigurationProperties(prefix = "auth.rate-limit")
public class AuthRateLimitProperties {

  @Min(1)
  private int loginPerMinute = 20;

  @Min(1)
  private int registerPerMinute = 10;

  @Min(1)
  private int refreshPerMinute = 60;

  @Min(1)
  private int logoutPerMinute = 60;

  @Min(1)
  private int oauthStartPerMinute = 20;

  @NotNull
  private String hmacSecret;

  private String clientIpHeader = "";

  @AssertTrue(message = "hmac-secret must be resolved")
  public boolean isHmacSecretResolved() {
    return hmacSecret == null
        || !(hmacSecret.startsWith("${") && hmacSecret.endsWith("}"));
  }

  @AssertTrue(message = "hmac-secret must be at least 32 bytes")
  public boolean isHmacSecretLongEnough() {
    return hmacSecret == null
        || hmacSecret.getBytes(StandardCharsets.UTF_8).length >= 32;
  }
}
