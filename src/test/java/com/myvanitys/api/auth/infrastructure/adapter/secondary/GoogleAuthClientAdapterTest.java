package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import com.myvanitys.api.auth.domain.exception.GoogleAuthException;
import com.myvanitys.api.auth.infrastructure.config.GoogleClientProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleAuthClientAdapterTest {

  private static final String CLIENT_ID = "client-id";
  private static final String REDIRECT_URI = "https://localhost/callback";
  private static final String SCOPE =
      "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/userinfo.email";

  private GoogleAuthClientAdapter target;

  @BeforeEach
  void setUp() {
    GoogleClientProperties properties = new GoogleClientProperties();
    properties.setClientId(CLIENT_ID);
    properties.setRedirectUri(REDIRECT_URI);
    target = new GoogleAuthClientAdapter(WebClient.builder().build(), properties);
  }

  @Test
  void buildAuthorizationUriContainsEncodedAuthorizationParameters() {
    URI uri = target.buildAuthorizationUri("state-value", "challenge-value");

    assertThat(uri.getScheme()).isEqualTo("https");
    assertThat(uri.getHost()).isEqualTo("accounts.google.com");
    assertThat(uri.getPath()).isEqualTo("/o/oauth2/v2/auth");
    assertThat(queryParam(uri, "client_id")).isEqualTo(CLIENT_ID);
    assertThat(queryParam(uri, "redirect_uri")).isEqualTo(REDIRECT_URI);
    assertThat(queryParam(uri, "response_type")).isEqualTo("code");
    assertThat(queryParam(uri, "scope")).isEqualTo(SCOPE);
    assertThat(queryParam(uri, "prompt")).isEqualTo("select_account");
    assertThat(queryParam(uri, "state")).isEqualTo("state-value");
    assertThat(queryParam(uri, "code_challenge")).isEqualTo("challenge-value");
    assertThat(queryParam(uri, "code_challenge_method")).isEqualTo("S256");
  }

  @Test
  void buildAuthorizationUriEncodesReservedCharactersInEveryParameter() {
    URI uri = target.buildAuthorizationUri("a b&c=d", "e f&g=h");

    assertThat(uri.getRawQuery())
        .contains("state=a%20b%26c%3Dd")
        .contains("code_challenge=e%20f%26g%3Dh");
    assertThat(queryParam(uri, "state")).isEqualTo("a b&c=d");
    assertThat(queryParam(uri, "code_challenge")).isEqualTo("e f&g=h");
  }

  @Test
  void exchangeCodeForUserInfo_whenVerifierIsNull_thenErrorsWithoutCallingTokenEndpoint() {
    assertThatThrownBy(() -> target.exchangeCodeForUserInfo("auth-code", null).block())
        .isInstanceOf(GoogleAuthException.class)
        .hasMessage("PKCE code verifier is required");
  }

  @Test
  void exchangeCodeForUserInfo_whenVerifierIsBlank_thenErrorsWithoutCallingTokenEndpoint() {
    assertThatThrownBy(() -> target.exchangeCodeForUserInfo("auth-code", "   ").block())
        .isInstanceOf(GoogleAuthException.class)
        .hasMessage("PKCE code verifier is required");
  }

  @Test
  void exchangeCodeForUserInfo_whenVerifierIsEmpty_thenErrorsWithoutCallingTokenEndpoint() {
    assertThatThrownBy(() -> target.exchangeCodeForUserInfo("auth-code", "").block())
        .isInstanceOf(GoogleAuthException.class)
        .hasMessage("PKCE code verifier is required");
  }

  private static String queryParam(URI uri, String name) {
    for (String pair : uri.getRawQuery().split("&")) {
      String[] parts = pair.split("=", 2);
      if (parts[0].equals(name)) {
        return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
      }
    }
    return null;
  }
}
