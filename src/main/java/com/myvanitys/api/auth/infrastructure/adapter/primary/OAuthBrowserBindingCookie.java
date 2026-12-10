package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import jakarta.servlet.http.Cookie;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

@Component
@RequiredArgsConstructor
public class OAuthBrowserBindingCookie {

  public static final String COOKIE_NAME = "__Host-myvanitys_oauth_tx";

  private static final int VALUE_BYTES = 32;
  private static final String COOKIE_PATH = "/";
  private static final String SAME_SITE = "Lax";
  private static final String UNAVAILABLE_MESSAGE = "OAuth browser binding is unavailable";

  private final OAuthTransactionProperties properties;
  private final SecureRandom secureRandom = new SecureRandom();

  public IssuedCookie issue() {
    String value = randomValue();
    ResponseCookie cookie = baseCookie(value)
        .maxAge(properties.getTtl())
        .build();
    return new IssuedCookie(cookie, sha256(value));
  }

  public ResponseCookie clear() {
    return baseCookie("")
        .maxAge(Duration.ZERO)
        .build();
  }

  public byte[] readBrowserBindingHash() {
    String value = readCookieValue();
    if (value == null || value.isBlank()) {
      throw new OAuthTransactionException(UNAVAILABLE_MESSAGE);
    }
    return sha256(value);
  }

  private ResponseCookie.ResponseCookieBuilder baseCookie(String value) {
    return ResponseCookie.from(COOKIE_NAME, value)
        .secure(true)
        .httpOnly(true)
        .sameSite(SAME_SITE)
        .path(COOKIE_PATH);
  }

  private String readCookieValue() {
    RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
    if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
      throw new OAuthTransactionException(UNAVAILABLE_MESSAGE);
    }
    Cookie[] cookies = servletAttributes.getRequest().getCookies();
    if (cookies == null) {
      return null;
    }
    for (Cookie cookie : cookies) {
      if (COOKIE_NAME.equals(cookie.getName())) {
        return cookie.getValue();
      }
    }
    return null;
  }

  private String randomValue() {
    byte[] bytes = new byte[VALUE_BYTES];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  private static byte[] sha256(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new OAuthTransactionException("Failed to compute OAuth browser binding hash", e);
    }
  }

  public record IssuedCookie(ResponseCookie cookie, byte[] browserBindingHash) {
  }
}
