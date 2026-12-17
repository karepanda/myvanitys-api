package com.myvanitys.api.auth.infrastructure.adapter.primary;

import static org.assertj.core.api.Assertions.*;
import com.myvanitys.api.auth.application.port.secondary.RefreshTokenStore.Issued;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RefreshCookieTest {
  private final Instant now = Instant.parse("2026-12-17T00:00:00Z");
  private final RefreshCookie cookie = new RefreshCookie(Clock.fixed(now, ZoneOffset.UTC));

  @Test
  void issue_whenSessionExists_thenUsesHostOnlySecureCookie() {
    var value = cookie.issue(new Issued("token", UUID.fromString("00000000-0000-0000-0000-000000000001"), now.plusSeconds(60)));
    assertThat(value.getName()).isEqualTo("__Host-myvanitys_refresh");
    assertThat(value.getDomain()).isNull();
    assertThat(value.getPath()).isEqualTo("/");
    assertThat(value.isSecure()).isTrue();
    assertThat(value.isHttpOnly()).isTrue();
    assertThat(value.getSameSite()).isEqualTo("Strict");
    assertThat(value.getMaxAge()).isEqualTo(Duration.ofSeconds(60));
    assertThat(cookie.clear().getMaxAge()).isEqualTo(Duration.ZERO);
  }

  @Test
  void read_whenDuplicateCookies_thenRejectsAmbiguousCredential() {
    var request = new MockHttpServletRequest();
    request.setCookies(new Cookie(RefreshCookie.NAME, "one"), new Cookie(RefreshCookie.NAME, "two"));
    assertThat(cookie.read(request)).isNull();
  }
}
