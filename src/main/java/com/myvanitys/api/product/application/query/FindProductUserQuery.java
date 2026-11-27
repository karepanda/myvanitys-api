package com.myvanitys.api.product.application.query;

import com.myvanitys.api.common.valueobject.EntityId;

import java.util.Objects;

public record FindProductUserQuery(EntityId userId, int page, int size) {

  public FindProductUserQuery {
    Objects.requireNonNull(userId, "UserId must not be null");
    if (page < 0) {
      throw new IllegalArgumentException("page must not be negative");
    }
    if (size < 1) {
      throw new IllegalArgumentException("size must be at least 1");
    }
  }
}