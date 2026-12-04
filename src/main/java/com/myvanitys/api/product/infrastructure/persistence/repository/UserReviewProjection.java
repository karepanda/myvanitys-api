package com.myvanitys.api.product.infrastructure.persistence.repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Projection for a review joined with its product, used to serve the authenticated user's reviews
 * without loading full aggregates or issuing per-row product queries.
 */
public interface UserReviewProjection {

  UUID getId();

  Integer getRating();

  String getComment();

  Instant getCreatedAt();

  UUID getProductId();

  String getProductName();

  String getProductBrand();
}
