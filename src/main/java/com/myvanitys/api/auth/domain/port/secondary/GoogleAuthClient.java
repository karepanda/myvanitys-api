package com.myvanitys.api.auth.domain.port.secondary;

import com.myvanitys.api.auth.domain.model.GoogleUserInfo;
import reactor.core.publisher.Mono;

import java.net.URI;


public interface GoogleAuthClient {

  /**
   * Builds the Google authorization endpoint URI for the authorization code flow with PKCE.
   *
   * @param state the opaque value echoed back by Google on callback
   * @param codeChallenge the S256 PKCE code challenge derived from the server-side verifier
   * @return the fully encoded authorization URI, including scopes and client configuration
   */
  URI buildAuthorizationUri(String state, String codeChallenge);

  /**
   * Exchanges a Google authorization code for user information.
   *
   * @param authorizationCode The authorization code returned by Google after a successful login. This code must be the exact code
   *     returned by Google and must be used only once.
   * @param redirectUri The redirect URI that was used during the initial authorization request. It must match exactly one of the URIs
   *     configured in the Google Cloud Console.
   * @return User information obtained from Google wrapped in a Mono (reactive).
   * @throws com.myvanitys.api.auth.domain.exception.GoogleAuthException if authentication fails.
   */
  Mono<GoogleUserInfo> exchangeCodeForUserInfo(String authorizationCode, String redirectUri);
}