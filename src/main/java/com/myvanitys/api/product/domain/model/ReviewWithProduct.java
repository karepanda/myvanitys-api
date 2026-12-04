package com.myvanitys.api.product.domain.model;

import java.time.Instant;

import com.myvanitys.api.common.valueobject.EntityId;

/**
 * Read model for a review shown together with the reviewed product.
 *
 * <p>It carries the product data needed by the authenticated user's review list without exposing
 * the owning user or the internal product-user relation.</p>
 *
 * @param id the review ID
 * @param rating the rating given by the user
 * @param comment the review comment
 * @param createdAt the moment the review was created
 * @param productId the reviewed product ID
 * @param productName the reviewed product name
 * @param productBrand the reviewed product brand
 * @param productImageUrl the product image URL, or {@code null} when no image is available
 */
public record ReviewWithProduct(EntityId id, int rating, String comment, Instant createdAt,
    EntityId productId, String productName, String productBrand, String productImageUrl) {
}
