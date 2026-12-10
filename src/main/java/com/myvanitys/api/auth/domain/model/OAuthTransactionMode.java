package com.myvanitys.api.auth.domain.model;

/**
 * The intent of an OAuth transaction. The names are persisted verbatim as the database
 * {@code mode} column values (VARCHAR, CHECK IN ('LOGIN','REGISTER')).
 */
public enum OAuthTransactionMode {
  LOGIN,
  REGISTER
}
