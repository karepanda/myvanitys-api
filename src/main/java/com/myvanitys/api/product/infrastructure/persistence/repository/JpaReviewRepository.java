package com.myvanitys.api.product.infrastructure.persistence.repository;

import java.util.List;
import java.util.UUID;

import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;


@Repository
public interface JpaReviewRepository extends JpaRepository<ReviewEntity, UUID> {

  /**
   * Finds reviews by product ID through the product user relationship
   */
  List<ReviewEntity> findByProductUserId(UUID productUserId);

  /**
   * Finds a page of active (non-deleted) reviews for a product through the product user relationship.
   */
  @Query(
      "SELECT r FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.productId = :productId AND r.deletedAt IS NULL")
  Page<ReviewEntity> findPageByProductId(@Param("productId") UUID productId, Pageable pageable);

  /**
   * Counts the active (non-deleted) reviews for a product through the product user relationship.
   */
  @Query(
      "SELECT COUNT(r) FROM ReviewEntity r JOIN ProductUserEntity pu ON r.productUserId = pu.productUserId "
          + "WHERE pu.productId = :productId AND r.deletedAt IS NULL")
  long countByProductId(@Param("productId") UUID productId);
}