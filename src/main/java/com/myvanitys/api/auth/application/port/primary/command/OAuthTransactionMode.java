package com.myvanitys.api.auth.application.port.primary.command;

public final class OAuthTransactionMode {

  public static final String LOGIN = "LOGIN";
  public static final String REGISTER = "REGISTER";

  private OAuthTransactionMode() {
  }

  public static boolean isValid(String mode) {
    return LOGIN.equals(mode) || REGISTER.equals(mode);
  }
}
