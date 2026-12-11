package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OAuthBrowserBindingCookieTest {

  private static final Duration TTL = Duration.ofMinutes(7);
  private static final String UNAVAILABLE_MESSAGE = "OAuth browser binding is unavailable";

  private final OAuthTransactionProperties properties = new OAuthTransactionProperties();
  private final OAuthBrowserBindingCookie target = new OAuthBrowserBindingCookie(properties);

  @Test
  void issueBuildsHardenedCookieAndMatchingHash() {
    properties.setTtl(TTL);
    OAuthBrowserBindingCookie.IssuedCookie issued = target.issue();
    ResponseCookie cookie = issued.cookie();

    assertThat(cookie.getName()).isEqualTo("__Host-myvanitys_oauth_tx");
    assertThat(cookie.getValue()).matches("[A-Za-z0-9_-]{43}");
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/");
    assertThat(cookie.getDomain()).isNull();
    assertThat(cookie.getMaxAge()).isEqualTo(TTL);
    assertThat(issued.browserBindingHash().value()).hasSize(32);
  }

  @Test
  void issueGeneratesUniqueValues() {
    String first = target.issue().cookie().getValue();
    String second = target.issue().cookie().getValue();

    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void clearBuildsExpiredCookieWithSameHardening() {
    ResponseCookie cookie = target.clear();

    assertThat(cookie.getName()).isEqualTo("__Host-myvanitys_oauth_tx");
    assertThat(cookie.getValue()).isEmpty();
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/");
    assertThat(cookie.getDomain()).isNull();
    assertThat(cookie.getMaxAge()).isEqualTo(Duration.ZERO);
  }

  @Test
  void readReturnsHashOfCurrentRequestCookie() {
    String value = "browser-binding-value";
    HttpServletRequest request = new MockHttpServletRequest();
    ((MockHttpServletRequest) request).setCookies(
        new Cookie("unrelated", "ignored"),
        new Cookie(OAuthBrowserBindingCookie.COOKIE_NAME, value));

    assertThat(target.readBrowserBindingHash(request).value()).isEqualTo(sha256(value));
  }

  @Test
  void readWhenRequestHasNoCookies_thenThrowsGenericException() {
    HttpServletRequest request = new MockHttpServletRequest();

    assertThatThrownBy(() -> target.readBrowserBindingHash(request))
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  @Test
  void readWhenCookieIsMissing_thenThrowsGenericException() {
    HttpServletRequest request = new MockHttpServletRequest();
    ((MockHttpServletRequest) request).setCookies(new Cookie("unrelated", "ignored"));

    assertThatThrownBy(() -> target.readBrowserBindingHash(request))
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  @Test
  void readWhenCookieIsBlank_thenThrowsGenericException() {
    HttpServletRequest request = new MockHttpServletRequest();
    ((MockHttpServletRequest) request).setCookies(new Cookie(OAuthBrowserBindingCookie.COOKIE_NAME, " "));

    assertThatThrownBy(() -> target.readBrowserBindingHash(request))
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  private static byte[] sha256(String value) {
    try {
      return java.security.MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
