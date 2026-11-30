package com.myvanitys.api.product.infrastructure.adapter.secondary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.CategoryCode;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import com.myvanitys.api.product.infrastructure.exception.RepositoryResourceNotFoundException;
import com.myvanitys.api.product.infrastructure.persistence.entity.ProductUserEntity;
import com.myvanitys.api.product.infrastructure.persistence.entity.ReviewEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ProductRepositoryAdapterIT extends AbstractProductPersistenceAdapterIT {

  @Test
  @DisplayName("Given a persisted category when a basic product is saved then it reloads with its category and raw timestamps")
  void givenPersistedCategory_whenBasicProductSaved_thenReloadsWithCategoryAndTimestamps() {
    // Given
    Category category = seededCategory();
    UUID productId = UUID.randomUUID();
    String productName = unique("Basic Product");
    Product product = Product.reconstruct(
        new EntityId(productId), productName, "AdapterBrand", category, "#FF00AA", List.of(), Set.of());

    // When
    Product saved = productRepositoryAdapter.save(product);
    flushAndClear();

    // Then
    assertThat(saved.getId().getValue()).isEqualTo(productId);

    Optional<Product> reloaded = productRepositoryAdapter.findById(new EntityId(productId));
    assertThat(reloaded).isPresent();
    reloaded.ifPresent(found -> {
      assertThat(found.getId().getValue()).isEqualTo(productId);
      assertThat(found.getName()).isEqualTo(productName);
      assertThat(found.getBrand()).isEqualTo("AdapterBrand");
      assertThat(found.getColorHex()).isEqualTo("#FF00AA");
      assertThat(found.getCategory().categoryId().getValue()).isEqualTo(category.categoryId().getValue());
      assertThat(found.getCategory().name()).isEqualTo(category.name());
      assertThat(found.getReviews()).isEmpty();
      assertThat(found.getUserRelations()).isEmpty();
    });

    assertThat(jpaProductRepository.findById(productId))
        .hasValueSatisfying(entity -> {
          assertThat(entity.getCategoryId()).isEqualTo(category.categoryId().getValue());
          assertThat(entity.getCreatedAt()).isNotNull();
          assertThat(entity.getUpdatedAt()).isNotNull();
        });
  }

  @Test
  @DisplayName("Given a product with a non-persisted category when saved then it is rejected and no product row is inserted")
  void givenMissingCategory_whenProductSaved_thenRejectedWithoutInsert() {
    // Given
    UUID missingCategoryId = UUID.randomUUID();
    Category missingCategory = new Category(new EntityId(missingCategoryId), "Missing Category " + missingCategoryId, CategoryCode.FACE);
    Product product = Product.reconstruct(
        EntityId.newId(), unique("Missing Category Product"), "AdapterBrand", missingCategory, "#000000",
        List.of(), Set.of());

    // When / Then
    assertThatThrownBy(() -> productRepositoryAdapter.save(product))
        .isInstanceOf(RepositoryResourceNotFoundException.class)
        .hasMessageContaining(missingCategoryId.toString());

    assertThat(jpaProductRepository.findById(product.getId().getValue())).isEmpty();
  }

  @Test
  @DisplayName("Given persisted category and relation when the aggregate is saved then relation and review are orchestrated without duplicates")
  void givenPersistedCategoryAndRelation_whenAggregateSaved_thenOrchestratesRelationAndReview() {
    // Given
    Category category = seededCategory();
    Product baseProduct = persistProduct(category, unique("Orchestration Product"), "AdapterBrand", "#00AAFF");
    UUID productId = baseProduct.getId().getValue();
    UUID userId = UUID.randomUUID();
    ProductUserRelation relation = persistRelation(baseProduct.getId(), new EntityId(userId));
    Review review = Review.createWithExistingId(
        EntityId.newId(), relation.getId(), ReviewDetails.create(5, "Orchestrated review"));

    Product aggregate = Product.reconstruct(
        new EntityId(productId),
        baseProduct.getName(),
        baseProduct.getBrand(),
        category,
        baseProduct.getColorHex(),
        List.of(review),
        Set.of(relation));

    // When
    productRepositoryAdapter.save(aggregate);
    flushAndClear();

    // Then
    Optional<Product> reloaded = productRepositoryAdapter.findById(new EntityId(productId));
    assertThat(reloaded).isPresent();
    reloaded.ifPresent(found -> {
      assertThat(found.getId().getValue()).isEqualTo(productId);
      assertThat(found.getCategory().categoryId().getValue()).isEqualTo(category.categoryId().getValue());

      assertThat(found.getUserRelations())
          .singleElement()
          .satisfies(foundRelation -> {
            assertThat(foundRelation.getProductId().getValue()).isEqualTo(productId);
            assertThat(foundRelation.getUserId().getValue()).isEqualTo(userId);
          });

      assertThat(found.getReviews())
          .singleElement()
          .satisfies(foundReview -> {
            assertThat(foundReview.getId().getValue()).isEqualTo(review.getId().getValue());
            assertThat(foundReview.getProductUserId().getValue()).isEqualTo(relation.getId().getValue());
            assertThat(foundReview.getRating()).isEqualTo(5);
            assertThat(foundReview.getComment()).isEqualTo("Orchestrated review");
          });
    });

    // Raw rows, including FK values and duplicate detection for the relation.
    assertThat(jpaProductRepository.findById(productId)).isPresent();
    List<ProductUserEntity> relationRows = jpaProductUserRepository.findByProductId(productId);
    assertThat(relationRows).singleElement().satisfies(row -> {
      assertThat(row.getUserId()).isEqualTo(userId);
      assertThat(row.getProductId()).isEqualTo(productId);
    });
    assertThat(jpaReviewRepository.findById(review.getId().getValue()))
        .hasValueSatisfying(row -> {
          assertThat(row.getProductUserId()).isEqualTo(relation.getId().getValue());
          assertThat(row.getRating()).isEqualTo(5);
          assertThat(row.getComment()).isEqualTo("Orchestrated review");
        });
  }

  @Test
  @DisplayName("Given adapter-created data when looked up by user and search then only the matching product returns with its average rating")
  void givenAdapterCreatedData_whenUserAndSearchLookups_thenOnlyMatchingDataReturned() {
    // Given
    Category category = seededCategory();
    String token = "adapterit" + UUID.randomUUID().toString().replace("-", "");
    Product target = persistProduct(category, "Lookup " + token, "Brand " + token, "#0F0F0F");
    UUID targetId = target.getId().getValue();
    UUID targetUser = UUID.randomUUID();
    ProductUserRelation relation = persistRelation(target.getId(), new EntityId(targetUser));
    persistReview(relation.getId(), 5, "Search review " + token);

    Product unrelated = persistProduct(category, unique("Unrelated Product"), "AdapterBrand", "#F0F0F0");
    UUID unrelatedId = unrelated.getId().getValue();
    persistRelation(unrelated.getId(), new EntityId(UUID.randomUUID()));
    flushAndClear();

    // When / Then: findByUserId
    List<Product> productsForUser = productRepositoryAdapter.findByUserId(targetUser);
    assertThat(productsForUser)
        .extracting(found -> found.getId().getValue())
        .contains(targetId)
        .doesNotContain(unrelatedId);
    assertThat(productsForUser)
        .filteredOn(found -> found.getId().getValue().equals(targetId))
        .singleElement()
        .satisfies(found -> assertThat(found.getReviews())
            .extracting(foundReview -> foundReview.getProductUserId().getValue())
            .containsOnly(relation.getId().getValue()));

    // When / Then: search by a unique term avoids any Flyway seed match
    Page<Product> searchResults = productRepositoryAdapter.searchProductDetailsByNameOrBrand(token, 0, 20);
    assertThat(searchResults.content()).hasSize(1);
    Product searchHit = searchResults.content().get(0);
    assertThat(searchHit.getId().getValue()).isEqualTo(targetId);
    assertThat(searchHit.getCategory().categoryId().getValue()).isEqualTo(category.categoryId().getValue());
    assertThat(searchHit.getCategory().name()).isEqualTo(category.name());
    assertThat(searchHit.getAverageRating()).isEqualTo(5);
    assertThat(searchHit.getReviews()).isEmpty();
    assertThat(searchResults.content()).noneMatch(hit -> hit.getId().getValue().equals(unrelatedId));
  }

  @Test
  @DisplayName("Given a product without dependent relations when deleted through the adapter then the product row is gone")
  void givenProductWithoutRelations_whenDeleteById_thenRowIsRemoved() {
    // Given
    Product product = persistProduct(seededCategory(), unique("Delete Product"), "AdapterBrand", "#ABCDEF");
    UUID productId = product.getId().getValue();
    assertThat(jpaProductRepository.findById(productId)).isPresent();

    // When
    productRepositoryAdapter.deleteById(new EntityId(productId));
    flushAndClear();

    // Then
    assertThat(productRepositoryAdapter.findById(new EntityId(productId))).isEmpty();
    assertThat(jpaProductRepository.findById(productId)).isEmpty();
  }

  @Test
  @DisplayName("Given multiple products when findAll is paged then ids ascend with no duplicates and totals match")
  void givenMultipleProducts_whenFindAllPaged_thenIdsAscendNoDuplicatesAndTotalsMatch() {
    // Given
    String prefix = unique("FindAll Paging");
    List<UUID> ourIds = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      ourIds.add(persistProduct(seededCategory(), prefix + " " + i, "AdapterBrand", "#AABBCC").getId().getValue());
    }
    flushAndClear();

    long expectedTotal = jpaProductRepository.count();

    // When: walk all pages of size 2
    List<UUID> seen = new ArrayList<>();
    int page = 0;
    while (true) {
      Page<Product> current = productRepositoryAdapter.findAll(page, 2);
      if (current.content().isEmpty()) {
        break;
      }
      current.content().forEach(product -> seen.add(product.getId().getValue()));
      assertThat(current.totalElements()).isEqualTo(expectedTotal);
      page++;
    }

    // Then: no duplicates, ascending productId (PostgreSQL uuid order == lexicographic UUID.toString() order),
    // and all our products are present.
    assertThat(new HashSet<>(seen)).hasSize(seen.size());
    assertThat(seen).containsExactlyElementsOf(seen.stream().sorted(Comparator.comparing(UUID::toString)).toList());
    assertThat(seen).containsAll(ourIds);
  }

  @Test
  @DisplayName("Given a user with three products when paged by size two then totals are three and the other user's exclusive product is absent")
  void givenUserWithThreeProducts_whenFindAllProductDetailsByUserIdPaged_thenTotalsAndIsolation() {
    // Given
    Product shared = persistProduct(seededCategory(), unique("Shared Product"), "AdapterBrand", "#AABBCC");
    Product aOnly1 = persistProduct(seededCategory(), unique("A Only 1"), "AdapterBrand", "#AABBCC");
    Product aOnly2 = persistProduct(seededCategory(), unique("A Only 2"), "AdapterBrand", "#AABBCC");
    Product bOnly = persistProduct(seededCategory(), unique("B Only"), "AdapterBrand", "#AABBCC");

    UUID userA = UUID.randomUUID();
    UUID userB = UUID.randomUUID();

    persistRelation(shared.getId(), new EntityId(userA));
    persistRelation(aOnly1.getId(), new EntityId(userA));
    persistRelation(aOnly2.getId(), new EntityId(userA));
    persistRelation(shared.getId(), new EntityId(userB));
    persistRelation(bOnly.getId(), new EntityId(userB));
    flushAndClear();

    // When
    Page<Product> page0 = productRepositoryAdapter.findAllProductDetailsByUserId(userA, 0, 2);
    Page<Product> page1 = productRepositoryAdapter.findAllProductDetailsByUserId(userA, 1, 2);

    // Then
    assertThat(page0.totalElements()).isEqualTo(3L);
    assertThat(page0.totalPages()).isEqualTo(2);
    assertThat(page1.totalElements()).isEqualTo(3L);
    assertThat(page1.totalPages()).isEqualTo(2);
    assertThat(page0.content()).hasSize(2);
    assertThat(page1.content()).hasSize(1);

    List<UUID> allIds = Stream.concat(page0.content().stream(), page1.content().stream())
        .map(product -> product.getId().getValue())
        .toList();

    assertThat(allIds)
        .contains(shared.getId().getValue(), aOnly1.getId().getValue(), aOnly2.getId().getValue())
        .doesNotContain(bOnly.getId().getValue());
  }

  @Test
  @DisplayName("Given active and soft-deleted reviews when read as a page then average rating excludes the soft-deleted review")
  void givenActiveAndSoftDeletedReviews_whenPagedRead_thenAverageRatingExcludesDeleted() {
    // Given
    String ratedToken = "avgrating" + UUID.randomUUID().toString().replace("-", "");
    Product ratedProduct = persistProduct(seededCategory(), "Avg " + ratedToken, "Brand " + ratedToken, "#AABBCC");
    ProductUserRelation ratedRelation = persistRelation(ratedProduct.getId(), new EntityId(UUID.randomUUID()));
    persistReview(ratedRelation.getId(), 5, "five");
    persistReview(ratedRelation.getId(), 4, "four");
    Review deleted = persistReview(ratedRelation.getId(), 1, "deleted");

    ReviewEntity deletedEntity = jpaReviewRepository.findById(deleted.getId().getValue()).orElseThrow();
    deletedEntity.setDeletedAt(Instant.now());
    jpaReviewRepository.saveAndFlush(deletedEntity);

    String noReviewsToken = "noreviews" + UUID.randomUUID().toString().replace("-", "");
    Product noReviews = persistProduct(seededCategory(), "NoRev " + noReviewsToken, "Brand " + noReviewsToken, "#AABBCC");
    persistRelation(noReviews.getId(), new EntityId(UUID.randomUUID()));
    flushAndClear();

    // When
    Page<Product> ratedPage = productRepositoryAdapter.searchProductDetailsByNameOrBrand(ratedToken, 0, 20);
    Page<Product> noReviewsPage = productRepositoryAdapter.searchProductDetailsByNameOrBrand(noReviewsToken, 0, 20);

    // Then: (5 + 4) / 2 = 4.5 rounds to 5, proving the soft-deleted rating 1 is excluded from the SQL AVG.
    assertThat(ratedPage.content()).singleElement()
        .satisfies(product -> assertThat(product.getAverageRating()).isEqualTo(5));
    assertThat(noReviewsPage.content()).singleElement()
        .satisfies(product -> assertThat(product.getAverageRating()).isZero());
  }

  @Test
  @DisplayName("Given three products sharing a token when searched with size two then totals are three across two pages")
  void givenThreeProductsWithToken_whenSearchPaged_thenTotalsAndOnlyMatches() {
    // Given
    String token = "searchpage" + UUID.randomUUID().toString().replace("-", "");
    List<UUID> matchingIds = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      matchingIds.add(persistProduct(seededCategory(), "Search " + token + " " + i, "AdapterBrand", "#AABBCC").getId().getValue());
    }
    persistProduct(seededCategory(), unique("Search Unrelated"), "AdapterBrand", "#AABBCC");
    flushAndClear();

    // When
    Page<Product> page0 = productRepositoryAdapter.searchProductDetailsByNameOrBrand(token, 0, 2);
    Page<Product> page1 = productRepositoryAdapter.searchProductDetailsByNameOrBrand(token, 1, 2);

    // Then
    assertThat(page0.totalElements()).isEqualTo(3L);
    assertThat(page0.totalPages()).isEqualTo(2);
    assertThat(page0.content()).hasSize(2);
    assertThat(page1.content()).hasSize(1);

    List<UUID> allIds = Stream.concat(page0.content().stream(), page1.content().stream())
        .map(product -> product.getId().getValue())
        .toList();

    assertThat(allIds).containsExactlyInAnyOrderElementsOf(matchingIds);
  }

  @Test
  @DisplayName("Given products whose names contain literal wildcard characters when searched by those characters then they are matched literally")
  void givenLiteralWildcardProducts_whenSearchedByWildcardChar_thenOnlyLiteralMatchesReturn() {
    // Given
    Category category = seededCategory();
    String token = "wildcard" + UUID.randomUUID().toString().replace("-", "");
    Product percentProduct = persistProduct(category, "Discount 100% " + token, "AdapterBrand", "#AABBCC");
    Product underscoreProduct = persistProduct(category, "A_B " + token, "AdapterBrand", "#AABBCC");
    Product backslashProduct = persistProduct(category, "Path\\to " + token, "AdapterBrand", "#AABBCC");
    Product plainProduct = persistProduct(category, "Plain " + token, "AdapterBrand", "#AABBCC");
    flushAndClear();

    // When / Then: '%' must be matched literally instead of matching every product
    assertThat(productRepositoryAdapter.searchProductDetailsByNameOrBrand("%", 0, 20).content())
        .extracting(product -> product.getId().getValue())
        .contains(percentProduct.getId().getValue())
        .doesNotContain(underscoreProduct.getId().getValue(), backslashProduct.getId().getValue(),
            plainProduct.getId().getValue());

    // '_' must be matched literally instead of matching any single character
    assertThat(productRepositoryAdapter.searchProductDetailsByNameOrBrand("_", 0, 20).content())
        .extracting(product -> product.getId().getValue())
        .contains(underscoreProduct.getId().getValue())
        .doesNotContain(percentProduct.getId().getValue(), backslashProduct.getId().getValue(),
            plainProduct.getId().getValue());

    // '\' (the escape character) must be matched literally
    assertThat(productRepositoryAdapter.searchProductDetailsByNameOrBrand("\\", 0, 20).content())
        .extracting(product -> product.getId().getValue())
        .contains(backslashProduct.getId().getValue())
        .doesNotContain(percentProduct.getId().getValue(), underscoreProduct.getId().getValue(),
            plainProduct.getId().getValue());
  }

  private String unique(String prefix) {
    return prefix + " " + UUID.randomUUID();
  }
}
