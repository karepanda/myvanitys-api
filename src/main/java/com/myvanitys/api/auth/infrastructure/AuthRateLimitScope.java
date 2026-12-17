package com.myvanitys.api.auth.infrastructure;

public enum AuthRateLimitScope {
  LOGIN("auth_login"),
  REGISTER("auth_register"),
  REFRESH("auth_refresh"),
  LOGOUT("auth_logout"),
  OAUTH_START("auth_oauth_start");

  private final String databaseValue;

  AuthRateLimitScope(String databaseValue) {
    this.databaseValue = databaseValue;
  }

  String databaseValue() {
    return databaseValue;
  }
}
