package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.domain.port.secondary.PkceVerifierEncryptor;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;

public final class OAuthTransactionCrypto implements PkceVerifierEncryptor {

  private static final int GCM_TAG_BITS = 128;
  private static final int IV_BYTES = 12;
  private static final int KEY_BITS = 256;
  private static final String KEY_ERROR_MESSAGE =
      "OAuth transaction encryption key must be a base64-encoded 32-byte key";

  private final SecretKey key;
  private final SecureRandom secureRandom = new SecureRandom();

  public OAuthTransactionCrypto(String base64Key) {
    if (base64Key == null) {
      throw new OAuthTransactionCryptoException(KEY_ERROR_MESSAGE);
    }
    byte[] decoded;
    try {
      decoded = Base64.getDecoder().decode(base64Key);
    } catch (IllegalArgumentException e) {
      throw new OAuthTransactionCryptoException(KEY_ERROR_MESSAGE, e);
    }
    if (decoded.length != KEY_BITS / 8) {
      throw new OAuthTransactionCryptoException(KEY_ERROR_MESSAGE);
    }
    this.key = new javax.crypto.spec.SecretKeySpec(decoded, "AES");
  }

  /**
   * Encrypts a PKCE verifier using AES-GCM.
   *
   * @param verifier the plaintext PKCE verifier
   * @return the ciphertext prefixed with the 12-byte IV, Base64-encoded
   */
  @Override
  public String encrypt(String verifier) {
    Objects.requireNonNull(verifier, "PKCE verifier cannot be null");
    try {
      byte[] iv = new byte[IV_BYTES];
      secureRandom.nextBytes(iv);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
      byte[] ciphertext = cipher.doFinal(verifier.getBytes(StandardCharsets.UTF_8));
      byte[] combined = new byte[IV_BYTES + ciphertext.length];
      System.arraycopy(iv, 0, combined, 0, IV_BYTES);
      System.arraycopy(ciphertext, 0, combined, IV_BYTES, ciphertext.length);
      return Base64.getEncoder().encodeToString(combined);
    } catch (Exception e) {
      throw new OAuthTransactionCryptoException("Failed to encrypt PKCE verifier", e);
    }
  }

  /**
   * Decrypts a PKCE verifier produced by {@link #encrypt(String)}.
   *
   * @param ciphertext the Base64-encoded ciphertext (IV-prefixed)
   * @return the plaintext PKCE verifier
   */
  @Override
  public String decrypt(String ciphertext) {
    Objects.requireNonNull(ciphertext, "Ciphertext cannot be null");
    try {
      byte[] combined = Base64.getDecoder().decode(ciphertext);
      if (combined.length <= IV_BYTES) {
        throw new OAuthTransactionCryptoException("Ciphertext too short");
      }
      byte[] iv = new byte[IV_BYTES];
      byte[] encrypted = new byte[combined.length - IV_BYTES];
      System.arraycopy(combined, 0, iv, 0, IV_BYTES);
      System.arraycopy(combined, IV_BYTES, encrypted, 0, encrypted.length);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
      byte[] plaintext = cipher.doFinal(encrypted);
      return new String(plaintext, StandardCharsets.UTF_8);
    } catch (OAuthTransactionCryptoException e) {
      throw e;
    } catch (Exception e) {
      throw new OAuthTransactionCryptoException("Failed to decrypt PKCE verifier", e);
    }
  }
}
