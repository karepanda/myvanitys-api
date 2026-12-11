package com.myvanitys.api.auth.infrastructure.adapter.secondary;

import com.myvanitys.api.auth.domain.exception.GoogleAuthException;
import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
import com.myvanitys.api.auth.domain.port.secondary.GoogleAuthClient;
import com.myvanitys.api.auth.infrastructure.adapter.secondary.dto.GoogleTokenResponse;
import com.myvanitys.api.auth.infrastructure.adapter.secondary.dto.GoogleUserInfoResponse;
import com.myvanitys.api.auth.infrastructure.config.GoogleClientProperties;
import com.myvanitys.api.common.LogSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;

@Slf4j
@Component
@RequiredArgsConstructor
public class GoogleAuthClientAdapter implements GoogleAuthClient {

  private static final String AUTHORIZATION_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth";

  private static final String AUTHORIZATION_SCOPE =
      "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/userinfo.email";

  private static final String TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token";

  private static final String USER_INFO_ENDPOINT = "https://www.googleapis.com/oauth2/v3/userinfo";

  private final WebClient webClient;

  private final GoogleClientProperties googleClientProperties;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Override
  public URI buildAuthorizationUri(String state, String codeChallenge) {
    return UriComponentsBuilder.fromUriString(AUTHORIZATION_ENDPOINT)
        .queryParam("client_id", googleClientProperties.getClientId())
        .queryParam("redirect_uri", googleClientProperties.getRedirectUri())
        .queryParam("response_type", "code")
        .queryParam("scope", AUTHORIZATION_SCOPE)
        .queryParam("prompt", "select_account")
        .queryParam("state", state)
        .queryParam("code_challenge", codeChallenge)
        .queryParam("code_challenge_method", "S256")
        .build()
        .encode()
        .toUri();
  }

  @Override
  public Mono<GoogleUserInfo> exchangeCodeForUserInfo(String authorizationCode, String codeVerifier) {
    if (codeVerifier == null || codeVerifier.isBlank()) {
      return Mono.error(new GoogleAuthException("PKCE code verifier is required"));
    }
    log.debug("Starting Google authentication process with authorization code");
    String effectiveRedirectUri = googleClientProperties.getRedirectUri();

    log.debug("Google redirect configuration: configured={}",
        effectiveRedirectUri != null && !effectiveRedirectUri.isBlank());

    return exchangeCodeForToken(authorizationCode, effectiveRedirectUri, codeVerifier)
        .flatMap(tokenResponse -> fetchUserInfo(tokenResponse.getAccessToken()))
        .map(this::mapToDomainModel)
        .onErrorMap(WebClientResponseException.class, ex -> {
          log.error("Error during Google authentication: Status {}", ex.getStatusCode());
          return new GoogleAuthException("Failed to authenticate with Google", ex);
        })
        .doOnTerminate(() -> log.debug("Google authentication process completed"));
  }

  protected Mono<GoogleTokenResponse> exchangeCodeForToken(String code, String redirectUri, String codeVerifier) {
    log.debug("Exchanging authorization code for access token");

    MultiValueMap<String, String> requestBody = getTokenRequestBody(code, redirectUri, codeVerifier);

    log.debug("Token request parameters: client_id={}, redirect_uri_configured={}",
        LogSanitizer.maskId(),
        redirectUri != null && !redirectUri.isBlank());

    return webClient.post()
        .uri(TOKEN_ENDPOINT)
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .bodyValue(requestBody)
        .retrieve()
        .bodyToMono(GoogleTokenResponse.class)
        .onErrorResume(WebClientResponseException.class, ex -> {
          log.error("Error retrieving token from Google. Status: {}", ex.getStatusCode());

          try {
            JsonNode errorNode = objectMapper.readTree(ex.getResponseBodyAsString());
            String errorCode = textOrDefault(errorNode, "error", "unknown");
            String errorDescription = textOrDefault(errorNode, "error_description", "No description");

            log.error("Google OAuth error: {}", errorCode);

            String detailedMessage = switch (errorCode) {
              case "invalid_grant" -> "The authorization code is invalid or has expired. Try to start the authorization process again.";
              case "redirect_uri_mismatch" -> String.format(
                  "The redirect URI (%s) does not match the one configured in Google Cloud Console. " +
                      "Verify that they are exactly the same.", redirectUri);
              case "invalid_client" -> "The client credentials (ID or secret) are incorrect. Verify the configuration.";
              case "invalid_request" -> "The request is invalid. Parameters are missing or incorrectly formatted: " + errorDescription;
              default -> "Error exchanging code for token: " + errorDescription;
            };

            return Mono.error(new GoogleAuthException(detailedMessage, ex));

          } catch (Exception e) {
            log.error("Error parsing Google's error response. type={}", e.getClass().getName());
            return Mono.error(new GoogleAuthException("Error processing Google error response", ex));
          }
        });
  }

  private MultiValueMap<String, String> getTokenRequestBody(String code, String redirectUri, String codeVerifier) {
    MultiValueMap<String, String> tokenRequestParams = new LinkedMultiValueMap<>();
    tokenRequestParams.add("code", code);
    tokenRequestParams.add("client_id", googleClientProperties.getClientId());
    tokenRequestParams.add("client_secret", googleClientProperties.getClientSecret());
    tokenRequestParams.add("redirect_uri", redirectUri);
    tokenRequestParams.add("code_verifier", codeVerifier);
    tokenRequestParams.add("grant_type", "authorization_code");
    return tokenRequestParams;
  }

  private Mono<GoogleUserInfoResponse> fetchUserInfo(String accessToken) {
    log.debug("Fetching user information with access token");

    return webClient.get()
        .uri(USER_INFO_ENDPOINT)
        .headers(headers -> headers.setBearerAuth(accessToken))
        .retrieve()
        .bodyToMono(GoogleUserInfoResponse.class)
        .onErrorMap(WebClientResponseException.class, ex -> {
          log.error("Error fetching user info from Google. Status: {}", ex.getStatusCode());
          return new GoogleAuthException("Failed to fetch user info from Google", ex);
        });
  }

  private GoogleUserInfo mapToDomainModel(GoogleUserInfoResponse response) {
    if (response.getSub() == null || response.getEmail() == null || !isValidEmail(response.getEmail())) {
      log.warn("Google user info is missing required fields: id={}, email={}",
          LogSanitizer.maskId(), LogSanitizer.maskEmail(response.getEmail()));
      throw new GoogleAuthException("Google user information is incomplete or invalid");
    }

    return new GoogleUserInfo(
        response.getSub(),
        response.getEmail(),
        response.getName() != null ? response.getName() : "",
        response.getPicture()
    );
  }

  private boolean isValidEmail(String email) {
    return email != null && email.matches("^[A-Za-z0-9+_.-]+@(.+)$");
  }

  private String textOrDefault(JsonNode parent, String fieldName, String defaultValue) {
    return parent.path(fieldName).asString(defaultValue);
  }
}

