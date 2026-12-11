package com.myvanitys.api.auth.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.myvanitys.api.auth.domain.exception.OAuthTransactionException;
import org.junit.jupiter.api.Test;

class Sha256Test {

  @Test
  void of_whenKnownInput_thenReturnsExpectedHash() {
    // SHA-256 of "hello world" (lowercase, no salt)
    // Expected: b94d27b9934d3e08a52e52d7da7dabfac484efe37a5380ee9088f7ace2efcde9
    String input = "hello world";
    byte[] expected = new byte[]{
        (byte) 0xb9, (byte) 0x4d, (byte) 0x27, (byte) 0xb9, (byte) 0x93, (byte) 0x4d, (byte) 0x3e, (byte) 0x08,
        (byte) 0xa5, (byte) 0x2e, (byte) 0x52, (byte) 0xd7, (byte) 0xda, (byte) 0x7d, (byte) 0xab, (byte) 0xfa,
        (byte) 0xc4, (byte) 0x84, (byte) 0xef, (byte) 0xe3, (byte) 0x7a, (byte) 0x53, (byte) 0x80, (byte) 0xee,
        (byte) 0x90, (byte) 0x88, (byte) 0xf7, (byte) 0xac, (byte) 0xe2, (byte) 0xef, (byte) 0xcd, (byte) 0xe9
    };

    byte[] actual = Sha256.of(input);

    assertThat(actual).isEqualTo(expected);
  }

  @Test
  void of_whenNullInput_thenThrowsNullPointerException() {
    assertThatThrownBy(() -> Sha256.of(null))
        .isInstanceOf(NullPointerException.class)
        .hasMessage("input cannot be null");
  }

  @Test
  void of_whenInputIsEmptyString_thenReturnsHashOfEmptyString() {
    // SHA-256 of "" (empty string)
    // Expected: e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
    byte[] expected = new byte[]{
        (byte) 0xe3, (byte) 0xb0, (byte) 0xc4, (byte) 0x42, (byte) 0x98, (byte) 0xfc, (byte) 0x1c, (byte) 0x14,
        (byte) 0x9a, (byte) 0xfb, (byte) 0xf4, (byte) 0xc8, (byte) 0x99, (byte) 0x6f, (byte) 0xb9, (byte) 0x24,
        (byte) 0x27, (byte) 0xae, (byte) 0x41, (byte) 0xe4, (byte) 0x64, (byte) 0x9b, (byte) 0x93, (byte) 0x4c,
        (byte) 0xa4, (byte) 0x95, (byte) 0x99, (byte) 0x1b, (byte) 0x78, (byte) 0x52, (byte) 0xb8, (byte) 0x55
    };

    byte[] actual = Sha256.of("");

    assertThat(actual).isEqualTo(expected);
  }
}
