package com.myvanitys.api.product.application.query;

import java.util.Objects;

import com.myvanitys.api.common.valueobject.EntityId;

public record FindUserReviewsQuery(EntityId userId, int page, int size) {

  public FindUserReviewsQuery {
    Objects.requireNonNull(userId, "UserId must not be null");
    if (page < 0) {
      throw new IllegalArgumentException("page must not be negative");
    }
    if (size < 1) {
      throw new IllegalArgumentException("size must be at least 1");
    }
  }
}
