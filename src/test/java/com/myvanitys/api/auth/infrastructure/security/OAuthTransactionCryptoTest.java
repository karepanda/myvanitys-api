package com.myvanitys.api.auth.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class OAuthTransactionCryptoTest {

  private static final String KEY_ERROR_MESSAGE =
      "OAuth transaction encryption key must be a base64-encoded 32-byte key";
  private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);

  @Test
  void when_keyIsNull_then_throwsCryptoException() {
    assertThatThrownBy(() -> new OAuthTransactionCrypto(null))
        .isInstanceOf(OAuthTransactionCryptoException.class)
        .hasMessage(KEY_ERROR_MESSAGE);
  }

  @Test
  void when_keyIsNotValidBase64_then_throwsCryptoException() {
    assertThatThrownBy(() -> new OAuthTransactionCrypto("not base64!!!"))
        .isInstanceOf(OAuthTransactionCryptoException.class)
        .hasMessage(KEY_ERROR_MESSAGE);
  }

  @Test
  void when_keyIs16Bytes_then_throwsCryptoException() {
    String key = Base64.getEncoder().encodeToString(new byte[16]);

    assertThatThrownBy(() -> new OAuthTransactionCrypto(key))
        .isInstanceOf(OAuthTransactionCryptoException.class)
        .hasMessage(KEY_ERROR_MESSAGE);
  }

  @Test
  void when_keyIs33Bytes_then_throwsCryptoException() {
    String key = Base64.getEncoder().encodeToString(new byte[33]);

    assertThatThrownBy(() -> new OAuthTransactionCrypto(key))
        .isInstanceOf(OAuthTransactionCryptoException.class)
        .hasMessage(KEY_ERROR_MESSAGE);
  }

  @Test
  void when_encryptSameVerifierTwice_then_ciphertextsDiffer() {
    OAuthTransactionCrypto crypto = new OAuthTransactionCrypto(VALID_KEY);

    byte[] first = crypto.encrypt("verifier");
    byte[] second = crypto.encrypt("verifier");

    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void when_ciphertextTampered_then_decryptThrowsCryptoException() {
    OAuthTransactionCrypto crypto = new OAuthTransactionCrypto(VALID_KEY);
    byte[] ciphertext = crypto.encrypt("verifier");
    ciphertext[ciphertext.length - 1] ^= 0x01;

    assertThatThrownBy(() -> crypto.decrypt(ciphertext))
        .isInstanceOf(OAuthTransactionCryptoException.class);
  }
}
