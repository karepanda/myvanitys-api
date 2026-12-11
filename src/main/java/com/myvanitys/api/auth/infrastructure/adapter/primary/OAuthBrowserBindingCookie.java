package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.domain.model.BrowserBindingHash;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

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
    return new IssuedCookie(cookie, BrowserBindingHash.fromCookieValue(value));
  }

  public ResponseCookie clear() {
    return baseCookie("")
        .maxAge(Duration.ZERO)
        .build();
  }

  public BrowserBindingHash readBrowserBindingHash(HttpServletRequest request) {
    String value = readCookieValue(request);
    if (value == null || value.isBlank()) {
      throw new OAuthTransactionException(UNAVAILABLE_MESSAGE);
    }
    return BrowserBindingHash.fromCookieValue(value);
  }

  private ResponseCookie.ResponseCookieBuilder baseCookie(String value) {
    return ResponseCookie.from(COOKIE_NAME, value)
        .secure(true)
        .httpOnly(true)
        .sameSite(SAME_SITE)
        .path(COOKIE_PATH);
  }

  private String readCookieValue(HttpServletRequest request) {
    Cookie[] cookies = request.getCookies();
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
    byte[] bytes = new byte[32];
    secureRandom.nextBytes(bytes);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
  }

  public record IssuedCookie(ResponseCookie cookie, BrowserBindingHash browserBindingHash) {
  }
}
