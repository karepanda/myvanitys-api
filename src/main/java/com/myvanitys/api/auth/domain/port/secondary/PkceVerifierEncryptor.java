package com.myvanitys.api.auth.domain.port.secondary;

/**
 * Encrypts and decrypts the PKCE code verifier so it can be stored at rest.
 *
 * <p>The verifier is generated server-side, is never sent to the browser, and must be
 * recovered to complete the authorization code exchange with the identity provider.</p>
 */
public interface PkceVerifierEncryptor {

  /**
   * Encrypts a plaintext PKCE verifier.
   *
   * @param verifier the plaintext verifier
   * @return an opaque ciphertext representation
   */
  String encrypt(String verifier);

  /**
   * Decrypts a ciphertext produced by {@link #encrypt(String)}.
   *
   * @param ciphertext the opaque ciphertext
   * @return the plaintext verifier
   */
  String decrypt(String ciphertext);
}
