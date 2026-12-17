package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore.Issued;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RefreshCookie {
  public static final String NAME = "__Host-myvanitys_refresh";
  private final Clock clock;

  public String read(HttpServletRequest request) {
    String value = null;
    if (request.getCookies() != null) {
      for (Cookie cookie : request.getCookies()) {
        if (NAME.equals(cookie.getName())) {
          if (value != null) return null;
          value = cookie.getValue();
        }
      }
    }
    return value;
  }

  public ResponseCookie issue(Issued issued) {
    return cookie(issued.token()).maxAge(Duration.ofSeconds(
        Math.max(0, Duration.between(clock.instant(), issued.expiresAt()).getSeconds()))).build();
  }

  public ResponseCookie clear() {
    return cookie("").maxAge(Duration.ZERO).build();
  }

  private ResponseCookie.ResponseCookieBuilder cookie(String value) {
    return ResponseCookie.from(NAME, value).secure(true).httpOnly(true).sameSite("Strict").path("/");
  }
}
