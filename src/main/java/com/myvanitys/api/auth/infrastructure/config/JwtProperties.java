package com.myvanitys.api.auth.infrastructure.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

  public static final long DEFAULT_EXPIRATION_SECONDS = 3600;

  private String secret;

  /** Access token lifetime in seconds. */
  private long expiration = DEFAULT_EXPIRATION_SECONDS;
}