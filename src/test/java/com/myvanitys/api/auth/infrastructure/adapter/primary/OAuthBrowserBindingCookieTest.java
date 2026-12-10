package com.myvanitys.api.auth.infrastructure.adapter.primary;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import com.myvanitys.api.auth.infrastructure.config.OAuthTransactionProperties;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OAuthBrowserBindingCookieTest {

  private static final Duration TTL = Duration.ofMinutes(7);
  private static final String UNAVAILABLE_MESSAGE = "OAuth browser binding is unavailable";

  private OAuthTransactionProperties properties;
  private OAuthBrowserBindingCookie target;

  @BeforeEach
  void setUp() {
    properties = new OAuthTransactionProperties();
    properties.setTtl(TTL);
    target = new OAuthBrowserBindingCookie(properties);
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.resetRequestAttributes();
  }

  @Test
  void issueBuildsHardenedCookieAndMatchingHash() throws Exception {
    OAuthBrowserBindingCookie.IssuedCookie issued = target.issue();
    ResponseCookie cookie = issued.cookie();

    assertThat(cookie.getName()).isEqualTo("__Host-myvanitys_oauth_tx");
    assertThat(cookie.getValue()).matches("[A-Za-z0-9_-]{43}");
    assertThat(Base64.getUrlDecoder().decode(cookie.getValue())).hasSize(32);
    assertThat(cookie.isSecure()).isTrue();
    assertThat(cookie.isHttpOnly()).isTrue();
    assertThat(cookie.getSameSite()).isEqualTo("Lax");
    assertThat(cookie.getPath()).isEqualTo("/");
    assertThat(cookie.getDomain()).isNull();
    assertThat(cookie.getMaxAge()).isEqualTo(TTL);
    assertThat(issued.browserBindingHash()).hasSize(32);
    assertThat(issued.browserBindingHash()).isEqualTo(sha256(cookie.getValue()));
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
  void readReturnsHashOfCurrentRequestCookie() throws Exception {
    String value = "browser-binding-value";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(
        new Cookie("unrelated", "ignored"),
        new Cookie(OAuthBrowserBindingCookie.COOKIE_NAME, value));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    assertThat(target.readBrowserBindingHash()).isEqualTo(sha256(value));
  }

  @Test
  void readWhenRequestHasNoCookies_thenThrowsGenericException() {
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

    assertThatThrownBy(target::readBrowserBindingHash)
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  @Test
  void readWhenCookieIsMissing_thenThrowsGenericException() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie("unrelated", "ignored"));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    assertThatThrownBy(target::readBrowserBindingHash)
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  @Test
  void readWhenCookieIsBlank_thenThrowsGenericException() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie(OAuthBrowserBindingCookie.COOKIE_NAME, " "));
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

    assertThatThrownBy(target::readBrowserBindingHash)
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  @Test
  void readWhenNoRequestIsBound_thenThrowsGenericException() {
    RequestContextHolder.resetRequestAttributes();

    assertThatThrownBy(target::readBrowserBindingHash)
        .isInstanceOf(OAuthTransactionException.class)
        .hasMessage(UNAVAILABLE_MESSAGE);
  }

  private static byte[] sha256(String value) throws NoSuchAlgorithmException {
    return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
  }
}
