package com.myvanitys.api.product.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ReviewRepositoryAdapterIT extends AbstractProductPersistenceAdapterIT {

  @Test
  @DisplayName("Given a real product-user relation when a review is saved then the row references that relation and reloads")
  void givenRealRelation_whenReviewSaved_thenPersistsAndReloads() {
    // Given
    ProductUserRelation relation = persistRelationForNewProduct("Review Save Product");
    EntityId reviewId = EntityId.newId();
    Review review = Review.createWithExistingId(reviewId, relation.getId(), ReviewDetails.create(5, "Adapter review"));

    // When
    Review saved = reviewRepositoryAdapter.save(review);
    flushAndClear();

    // Then
    assertThat(saved.getId().getValue()).isEqualTo(reviewId.getValue());
    assertThat(saved.getProductUserId().getValue()).isEqualTo(relation.getId().getValue());
    assertThat(saved.getRating()).isEqualTo(5);
    assertThat(saved.getComment()).isEqualTo("Adapter review");
    assertThat(saved.getCreatedAt()).isNotNull();
    assertThat(saved.getUpdatedAt()).isNotNull();
    assertThat(saved.getDeletedAt()).isNull();

    assertThat(reviewRepositoryAdapter.findById(reviewId))
        .hasValueSatisfying(reloaded -> {
          assertThat(reloaded.getId().getValue()).isEqualTo(reviewId.getValue());
          assertThat(reloaded.getProductUserId().getValue()).isEqualTo(relation.getId().getValue());
          assertThat(reloaded.getRating()).isEqualTo(5);
          assertThat(reloaded.getComment()).isEqualTo("Adapter review");
          assertThat(reloaded.getCreatedAt()).isNotNull();
          assertThat(reloaded.getUpdatedAt()).isNotNull();
        });

    // Independent raw-row probe of the FK value.
    assertThat(jpaReviewRepository.findById(reviewId.getValue()))
        .hasValueSatisfying(entity -> {
          assertThat(entity.getProductUserId()).isEqualTo(relation.getId().getValue());
          assertThat(entity.getRating()).isEqualTo(5);
          assertThat(entity.getComment()).isEqualTo("Adapter review");
        });
  }

  @Test
  @DisplayName("Given a review whose product-user relation does not exist when saved then it fails and inserts nothing")
  void givenMissingRelation_whenReviewSaved_thenFailsWithoutInsert() {
    // Given
    EntityId reviewId = EntityId.newId();
    Review review = Review.createWithExistingId(
        reviewId, EntityId.newId(), ReviewDetails.create(3, "Orphan review"));

    // When / Then
    assertThatThrownBy(() -> reviewRepositoryAdapter.save(review))
        .isInstanceOf(EntityNotFoundException.class)
        .hasMessageContaining("ProductUser relation not found");

    flushAndClear();
    assertThat(jpaReviewRepository.findById(reviewId.getValue())).isEmpty();
  }

  @Test
  @DisplayName("Given reviews on known relations when looked up by relation, product, and user then only matching reviews return")
  void givenReviewsOnKnownRelations_whenLookedUp_thenOnlyMatchingReviewsReturned() {
    // Given
    Category category = seededCategory();
    Product productA = persistProduct(category, uniqueName("Lookup Product A"), "AdapterBrand", "#A1B2C3");
    Product productB = persistProduct(category, uniqueName("Lookup Product B"), "AdapterBrand", "#C3B2A1");

    UUID userOne = UUID.randomUUID();
    UUID userTwo = UUID.randomUUID();
    UUID userThree = UUID.randomUUID();

    ProductUserRelation relationA1 = persistRelation(productA.getId(), new EntityId(userOne));
    ProductUserRelation relationA2 = persistRelation(productA.getId(), new EntityId(userTwo));
    ProductUserRelation relationB3 = persistRelation(productB.getId(), new EntityId(userThree));

    Review reviewA1 = persistReview(relationA1.getId(), 5, "Review A1");
    Review reviewA2 = persistReview(relationA2.getId(), 4, "Review A2");
    Review reviewB3 = persistReview(relationB3.getId(), 3, "Review B3");
    flushAndClear();

    // When / Then: findById
    assertThat(reviewRepositoryAdapter.findById(reviewA1.getId()))
        .hasValueSatisfying(reloaded -> {
          assertThat(reloaded.getProductUserId().getValue()).isEqualTo(relationA1.getId().getValue());
          assertThat(reloaded.getRating()).isEqualTo(5);
          assertThat(reloaded.getComment()).isEqualTo("Review A1");
        });

    // When / Then: findByProductUserId
    assertThat(reviewRepositoryAdapter.findByProductUserId(relationA1.getId()))
        .extracting(found -> found.getId().getValue())
        .containsExactly(reviewA1.getId().getValue());

    // When / Then: findByProductId
    List<Review> reviewsForProductA = reviewRepositoryAdapter.findByProductId(productA.getId());
    assertThat(reviewsForProductA)
        .extracting(found -> found.getId().getValue())
        .contains(reviewA1.getId().getValue(), reviewA2.getId().getValue())
        .doesNotContain(reviewB3.getId().getValue());
    assertThat(reviewsForProductA)
        .allSatisfy(found -> assertThat(found.getProductUserId().getValue())
            .isIn(relationA1.getId().getValue(), relationA2.getId().getValue()));

    // When / Then: findByUserId only returns reviews of that user's relations
    List<Review> reviewsForUserOne = reviewRepositoryAdapter.findByUserId(new EntityId(userOne));
    assertThat(reviewsForUserOne)
        .extracting(found -> found.getId().getValue())
        .containsExactly(reviewA1.getId().getValue());
    assertThat(reviewsForUserOne)
        .noneMatch(found -> found.getId().getValue().equals(reviewA2.getId().getValue())
            || found.getId().getValue().equals(reviewB3.getId().getValue()));
  }

  @Test
  @DisplayName("Given a review when checking ownership then only the owning user and existing review combination is true")
  void givenReview_whenExistsByReviewIdAndUserId_thenOnlyOwnerMatches() {
    // Given
    UUID ownerId = UUID.randomUUID();
    UUID otherUserId = UUID.randomUUID();
    ProductUserRelation relation = persistRelation(persistProductForRelation("Existence Product").getId(), new EntityId(ownerId));
    Review review = persistReview(relation.getId(), 4, "Owner review");
    flushAndClear();

    // When / Then
    assertThat(reviewRepositoryAdapter.existsByReviewIdAndUserId(review.getId(), new EntityId(ownerId))).isTrue();
    assertThat(reviewRepositoryAdapter.existsByReviewIdAndUserId(review.getId(), new EntityId(otherUserId))).isFalse();
    assertThat(reviewRepositoryAdapter.existsByReviewIdAndUserId(EntityId.newId(), new EntityId(ownerId))).isFalse();
  }

  @Test
  @DisplayName("Given a soft-deleted review when paged by product then the deleted review is excluded from content and totals")
  void givenSoftDeletedReview_whenFindPageByProductId_thenExcluded() {
    // Given
    Product product = persistProduct(seededCategory(), uniqueName("Soft Delete Page Product"), "AdapterBrand", "#AABBCC");
    ProductUserRelation relation = persistRelation(product.getId(), new EntityId(UUID.randomUUID()));

    Review active = persistReview(relation.getId(), 5, "active review");
    Review softDeleted = persistReview(relation.getId(), 2, "deleted review");

    // Soft-delete the second review at the entity level: the adapter has no soft-delete write path,
    // so the flag is set the same way a soft-delete would persist it.
    ReviewEntity softDeletedEntity = jpaReviewRepository.findById(softDeleted.getId().getValue()).orElseThrow();
    softDeletedEntity.setDeletedAt(Instant.now());
    jpaReviewRepository.saveAndFlush(softDeletedEntity);
    flushAndClear();

    // When
    Page<Review> page = reviewRepositoryAdapter.findPageByProductId(product.getId(), 0, 20);

    // Then
    assertThat(page.content())
        .extracting(found -> found.getId().getValue())
        .containsExactly(active.getId().getValue());
    assertThat(page.totalElements()).isEqualTo(1L);
  }

  @Test
  @DisplayName("Given a persisted review when deleted through the adapter then the review row is gone")
  void givenPersistedReview_whenDeleteById_thenRowIsRemoved() {
    // Given
    ProductUserRelation relation = persistRelationForNewProduct("Review Delete Product");
    Review review = persistReview(relation.getId(), 2, "Delete me");
    UUID reviewId = review.getId().getValue();
    entityManager.flush();
    assertThat(jpaReviewRepository.findById(reviewId)).isPresent();

    // When
    reviewRepositoryAdapter.deleteById(new EntityId(reviewId));
    flushAndClear();

    // Then
    assertThat(reviewRepositoryAdapter.findById(new EntityId(reviewId))).isEmpty();
    assertThat(jpaReviewRepository.findById(reviewId)).isEmpty();
  }

  @Test
  @DisplayName("Given reviews with tied creation times when paged then ordered by createdAt desc and reviewId asc")
  void givenReviewsWithTiedCreationTimes_whenFindPageByProductId_thenOrderedByCreatedAtDescThenReviewIdAsc() {
    // Given
    Product product = persistProduct(seededCategory(), uniqueName("Ordering Product"), "AdapterBrand", "#AABBCC");
    ProductUserRelation relation = persistRelation(product.getId(), new EntityId(UUID.randomUUID()));

    Instant t1 = Instant.parse("2024-01-01T00:00:00Z");
    Instant t2 = Instant.parse("2024-01-02T00:00:00Z");
    Instant t3 = Instant.parse("2024-01-03T00:00:00Z");
    Instant t4 = Instant.parse("2024-01-04T00:00:00Z");

    Review oldest = persistReviewWithCreatedAt(relation.getId(), "oldest", t1);
    Review tiedA = persistReviewWithCreatedAt(relation.getId(), "tiedA", t2);
    Review tiedB = persistReviewWithCreatedAt(relation.getId(), "tiedB", t2);
    Review middle = persistReviewWithCreatedAt(relation.getId(), "middle", t3);
    Review newest = persistReviewWithCreatedAt(relation.getId(), "newest", t4);
    flushAndClear();

    // PostgreSQL orders the uuid type by unsigned byte order, which equals the lexicographic order of the
    // canonical UUID.toString() representation.
    List<UUID> tiedAsc = Stream.of(tiedA.getId().getValue(), tiedB.getId().getValue())
        .sorted(Comparator.comparing(UUID::toString))
        .toList();

    // When
    Page<Review> page = reviewRepositoryAdapter.findPageByProductId(product.getId(), 0, 20);

    // Then: newest (t4), middle (t3), the t2 tie ordered by reviewId asc, oldest (t1).
    List<UUID> expected = Stream.of(
            Stream.of(newest.getId().getValue(), middle.getId().getValue()),
            tiedAsc.stream(),
            Stream.of(oldest.getId().getValue()))
        .flatMap(stream -> stream)
        .toList();

    assertThat(page.content())
        .extracting(review -> review.getId().getValue())
        .containsExactlyElementsOf(expected);
  }

  @Test
  @DisplayName("Given five reviews when paged with size two then pages partition and totals stay stable")
  void givenFiveReviews_whenPagedWithSizeTwo_thenPagesPartitionAndTotalsStable() {
    // Given
    Product product = persistProduct(seededCategory(), uniqueName("Multi Page Product"), "AdapterBrand", "#AABBCC");
    ProductUserRelation relation = persistRelation(product.getId(), new EntityId(UUID.randomUUID()));

    List<Review> reviews = IntStream.range(0, 5)
        .mapToObj(i -> persistReview(relation.getId(), 5, "review " + i))
        .toList();
    flushAndClear();

    // When
    Page<Review> page0 = reviewRepositoryAdapter.findPageByProductId(product.getId(), 0, 2);
    Page<Review> page1 = reviewRepositoryAdapter.findPageByProductId(product.getId(), 1, 2);
    Page<Review> page2 = reviewRepositoryAdapter.findPageByProductId(product.getId(), 2, 2);
    Page<Review> page3 = reviewRepositoryAdapter.findPageByProductId(product.getId(), 3, 2);

    // Then
    assertThat(page0.content()).hasSize(2);
    assertThat(page1.content()).hasSize(2);
    assertThat(page2.content()).hasSize(1);
    assertThat(page3.content()).isEmpty();

    for (Page<Review> p : List.of(page0, page1, page2, page3)) {
      assertThat(p.totalElements()).isEqualTo(5L);
      assertThat(p.totalPages()).isEqualTo(3);
    }

    List<UUID> allIds = Stream.of(page0.content(), page1.content(), page2.content())
        .flatMap(List::stream)
        .map(review -> review.getId().getValue())
        .toList();

    assertThat(allIds).hasSize(5);
    assertThat(new HashSet<>(allIds)).hasSize(5);
    assertThat(allIds).containsExactlyInAnyOrderElementsOf(
        reviews.stream().map(review -> review.getId().getValue()).toList());
  }

  @Test
  @DisplayName("Given reviews on several products when paged by one then only that product's reviews and totals return")
  void givenReviewsOnSeveralProducts_whenPagedByOneProduct_thenOnlyThatProductsReviewsAndTotals() {
    // Given
    Product productA = persistProduct(seededCategory(), uniqueName("Isolation A"), "AdapterBrand", "#AABBCC");
    Product productB = persistProduct(seededCategory(), uniqueName("Isolation B"), "AdapterBrand", "#AABBCC");
    ProductUserRelation relationA = persistRelation(productA.getId(), new EntityId(UUID.randomUUID()));
    ProductUserRelation relationB = persistRelation(productB.getId(), new EntityId(UUID.randomUUID()));

    Review reviewA1 = persistReview(relationA.getId(), 5, "A1");
    Review reviewA2 = persistReview(relationA.getId(), 4, "A2");
    persistReview(relationB.getId(), 3, "B1");
    flushAndClear();

    // When
    Page<Review> page = reviewRepositoryAdapter.findPageByProductId(productA.getId(), 0, 20);

    // Then
    assertThat(page.totalElements()).isEqualTo(2L);
    assertThat(page.content())
        .extracting(review -> review.getId().getValue())
        .containsExactlyInAnyOrder(reviewA1.getId().getValue(), reviewA2.getId().getValue());
  }

  @Test
  @DisplayName("Given active and deleted reviews for two users when paged by one user then only their active reviews with product data return newest first")
  void givenReviewsForTwoUsers_whenFindPageByUserId_thenOnlyThatUsersActiveReviewsWithProductData() {
    // Given
    Category category = seededCategory();
    Product productAOld = persistProduct(category, uniqueName("User Reviews A Old"), "Brand A", "#AABBCC");
    Product productANew = persistProduct(category, uniqueName("User Reviews A New"), "Brand B", "#BBCCDD");
    Product productB = persistProduct(category, uniqueName("User Reviews B"), "Brand C", "#CCDDEE");

    UUID userA = UUID.randomUUID();
    UUID userB = UUID.randomUUID();

    ProductUserRelation relationAOld = persistRelation(productAOld.getId(), new EntityId(userA));
    ProductUserRelation relationANew = persistRelation(productANew.getId(), new EntityId(userA));
    ProductUserRelation relationB = persistRelation(productB.getId(), new EntityId(userB));

    Review oldReview = persistReviewWithCreatedAt(
        relationAOld.getId(), "A old", Instant.parse("2025-01-01T00:00:00Z"));
    Review newReview = persistReviewWithCreatedAt(
        relationANew.getId(), "A new", Instant.parse("2025-01-03T00:00:00Z"));
    Review deletedReview = persistReviewWithCreatedAt(
        relationANew.getId(), "A deleted", Instant.parse("2025-01-04T00:00:00Z"));
    persistReviewWithCreatedAt(relationB.getId(), "B review", Instant.parse("2025-01-02T00:00:00Z"));

    ReviewEntity deletedEntity = jpaReviewRepository.findById(deletedReview.getId().getValue()).orElseThrow();
    deletedEntity.setDeletedAt(Instant.now());
    jpaReviewRepository.saveAndFlush(deletedEntity);
    flushAndClear();

    // When
    Page<ReviewWithProduct> page = reviewRepositoryAdapter.findPageByUserId(new EntityId(userA), 0, 20);

    // Then
    assertThat(page.totalElements()).isEqualTo(2L);
    assertThat(page.content())
        .extracting(ReviewWithProduct::id)
        .containsExactly(newReview.getId(), oldReview.getId());
    assertThat(page.content())
        .noneMatch(review -> review.id().equals(deletedReview.getId()));

    ReviewWithProduct newest = page.content().get(0);
    assertThat(newest.comment()).isEqualTo("A new");
    assertThat(newest.productId().getValue()).isEqualTo(productANew.getId().getValue());
    assertThat(newest.productName()).isEqualTo(productANew.getName());
    assertThat(newest.productBrand()).isEqualTo(productANew.getBrand());
    assertThat(newest.productImageUrl()).isNull();
  }

  @Test
  @DisplayName("Given no reviews when paged by user then an empty page with zero totals returns")
  void givenNoReviews_whenFindPageByUserId_thenEmptyPageWithZeroTotals() {
    // When
    Page<ReviewWithProduct> page = reviewRepositoryAdapter.findPageByUserId(new EntityId(UUID.randomUUID()), 0, 20);

    // Then
    assertThat(page.content()).isEmpty();
    assertThat(page.totalElements()).isZero();
    assertThat(page.totalPages()).isZero();
  }

  @Test
  @DisplayName("Given tied creation times for one user when paged then review id ascending breaks the tie")
  void givenTiedUserReviews_whenFindPageByUserId_thenOrderedByCreatedAtDescThenReviewIdAsc() {
    // Given
    Category category = seededCategory();
    EntityId userId = new EntityId(UUID.randomUUID());
    Instant t1 = Instant.parse("2025-02-01T00:00:00Z");
    Instant t2 = Instant.parse("2025-02-02T00:00:00Z");
    Instant t3 = Instant.parse("2025-02-03T00:00:00Z");

    Product oldestProduct = persistProduct(category, uniqueName("User Tie Oldest"), "Brand", "#AABBCC");
    Product tiedAProduct = persistProduct(category, uniqueName("User Tie A"), "Brand", "#AABBCC");
    Product tiedBProduct = persistProduct(category, uniqueName("User Tie B"), "Brand", "#AABBCC");
    Product newestProduct = persistProduct(category, uniqueName("User Tie Newest"), "Brand", "#AABBCC");

    Review oldest = persistReviewWithCreatedAt(
        persistRelation(oldestProduct.getId(), userId).getId(), "oldest", t1);
    Review tiedA = persistReviewWithCreatedAt(
        persistRelation(tiedAProduct.getId(), userId).getId(), "tiedA", t2);
    Review tiedB = persistReviewWithCreatedAt(
        persistRelation(tiedBProduct.getId(), userId).getId(), "tiedB", t2);
    Review newest = persistReviewWithCreatedAt(
        persistRelation(newestProduct.getId(), userId).getId(), "newest", t3);
    flushAndClear();

    List<UUID> tiedAsc = Stream.of(tiedA.getId().getValue(), tiedB.getId().getValue())
        .sorted(Comparator.comparing(UUID::toString))
        .toList();

    // When
    Page<ReviewWithProduct> page = reviewRepositoryAdapter.findPageByUserId(userId, 0, 20);

    // Then
    List<UUID> expected = Stream.of(
            Stream.of(newest.getId().getValue()),
            tiedAsc.stream(),
            Stream.of(oldest.getId().getValue()))
        .flatMap(stream -> stream)
        .toList();

    assertThat(page.content())
        .extracting(review -> review.id().getValue())
        .containsExactlyElementsOf(expected);
  }

  private Review persistReviewWithCreatedAt(EntityId productUserId, String comment, Instant createdAt) {
    Review review = persistReview(productUserId, 5, comment);
    ReviewEntity entity = jpaReviewRepository.findById(review.getId().getValue()).orElseThrow();
    entity.setCreatedAt(createdAt);
    jpaReviewRepository.saveAndFlush(entity);
    return review;
  }

  private Product persistProductForRelation(String prefix) {
    return persistProduct(seededCategory(), uniqueName(prefix), "AdapterBrand", "#123456");
  }

  private ProductUserRelation persistRelationForNewProduct(String prefix) {
    Product product = persistProductForRelation(prefix);
    return persistRelation(product.getId(), new EntityId(UUID.randomUUID()));
  }

  private String uniqueName(String prefix) {
    return prefix + " " + UUID.randomUUID();
  }
}
