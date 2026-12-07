package com.myvanitys.api.auth.infrastructure;

public enum AuthRateLimitScope {
  LOGIN("auth_login"),
  REGISTER("auth_register"),
  REFRESH("auth_refresh");

  private final String databaseValue;

  AuthRateLimitScope(String databaseValue) {
    this.databaseValue = databaseValue;
  }

  String databaseValue() {
    return databaseValue;
  }
}
