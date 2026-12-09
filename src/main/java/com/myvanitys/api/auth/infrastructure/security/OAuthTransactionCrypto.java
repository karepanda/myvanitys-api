package com.myvanitys.api.auth.infrastructure.security;

import com.myvanitys.api.auth.domain.port.secondary.PkceVerifierEncryptor;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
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

  private final SecretKey key;
  private final SecureRandom secureRandom = new SecureRandom();

  public OAuthTransactionCrypto(String base64Key) {
    Objects.requireNonNull(base64Key, "OAuth transaction encryption key cannot be null");
    byte[] decoded = Base64.getDecoder().decode(base64Key);
    if (decoded.length != KEY_BITS / 8) {
      throw new IllegalArgumentException("OAuth transaction encryption key must be " + KEY_BITS + " bits");
    }
    this.key = new javax.crypto.spec.SecretKeySpec(decoded, "AES");
  }

  public OAuthTransactionCrypto(SecretKey key) {
    this.key = Objects.requireNonNull(key, "OAuth transaction encryption key cannot be null");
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

  public static OAuthTransactionCrypto generateNew() {
    try {
      KeyGenerator keyGenerator = KeyGenerator.getInstance("AES");
      keyGenerator.init(KEY_BITS);
      return new OAuthTransactionCrypto(keyGenerator.generateKey());
    } catch (Exception e) {
      throw new OAuthTransactionCryptoException("Failed to generate encryption key", e);
    }
  }
}
