package com.myvanitys.api.product.infrastructure.adapter.primary.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import com.myvanitys.api.model.v1.CategoryResponse;
import com.myvanitys.api.model.v1.ProductPageResponse;
import com.myvanitys.api.model.v1.ProductResponse;
import com.myvanitys.api.model.v1.ReviewPageResponse;
import com.myvanitys.api.model.v1.ReviewResponse;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.CategoryCode;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.ProductUserRelation;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.common.valueobject.EntityId;
import com.myvanitys.api.product.domain.valueobject.ReviewDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ProductResponseMapperTest {

  private ProductResponseMapper mapper;

  @BeforeEach
  void setUp() {
    mapper = Mappers.getMapper(ProductResponseMapper.class);
  }

  @Nested
  class ProductToResponse {

    @Test
    void when_validProduct_then_convertToResponseCorrectly() {
      // Arrange
      Category category = new Category(EntityId.newId(), "Category Name", CategoryCode.FACE);

      Product product = Product.newProduct("Product Name", "Brand Name", "#FFFFFF");
      product.assignCategory(category);

      // Act
      ProductResponse response = mapper.toResponse(product);

      // Assert
      assertThat(response).isNotNull();
      assertThat(response.getId()).isEqualTo(product.getId().getValue());
      assertThat(response.getName()).isEqualTo(product.getName());
      assertThat(response.getBrand()).isEqualTo(product.getBrand());
      assertThat(response.getCategory()).isNotNull();
      assertThat(response.getColorHex()).isEqualTo(product.getColorHex());
    }
  }

  @Nested
  class ProductListToResponseList {

    @Test
    void when_validProductList_then_convertToResponseListCorrectly() {
      // Arrange
      Product product1 = Product.newProduct("Product 1", "Description 1", "#FF0000");
      Product product2 = Product.newProduct("Product 2", "Description 2", "#00FF00");
      List<Product> products = Arrays.asList(product1, product2);

      // Act
      List<ProductResponse> responses = mapper.toResponseList(products);

      // Assert
      assertThat(responses).hasSize(2);
      assertThat(responses.get(0).getName()).isEqualTo("Product 1");
      assertThat(responses.get(1).getName()).isEqualTo("Product 2");
    }
  }

  @Nested
  class ProductPageToResponse {

    @Test
    void when_validProductPage_then_convertToProductPageResponseCorrectly() {
      // Arrange
      Product product1 = Product.newProduct("Product 1", "Description 1", "#FF0000");
      Product product2 = Product.newProduct("Product 2", "Description 2", "#00FF00");
      Page<Product> page = new Page<>(List.of(product1, product2), 1, 10, 25, 3);

      // Act
      ProductPageResponse response = mapper.toProductPageResponse(page);

      // Assert
      assertThat(response).isNotNull();
      assertThat(response.getContent()).hasSize(2);
      assertThat(response.getPage()).isEqualTo(1);
      assertThat(response.getSize()).isEqualTo(10);
      assertThat(response.getTotalElements()).isEqualTo(25L);
      assertThat(response.getTotalPages()).isEqualTo(3);
    }
  }

  @Nested
  class CategoryToResponse {

    @Test
    void when_validCategory_then_convertToCategoryResponseCorrectly() {
      // Arrange
      EntityId categoryId = EntityId.newId();
      Category category = new Category(categoryId, "Test Category", CategoryCode.LIPS);

      // Act
      CategoryResponse response = mapper.toCategoryResponse(category);

      // Assert
      assertThat(response).isNotNull();
      assertThat(response.getId()).isEqualTo(categoryId.getValue());
      assertThat(response.getName()).isEqualTo("Test Category");
      assertThat(response.getCode()).isEqualTo(CategoryResponse.CodeEnum.LIPS);
    }

    @Test
    void when_validCategoryList_then_convertToCategoryResponseListCorrectly() {
      // Arrange
      Category face = new Category(EntityId.newId(), "Face", CategoryCode.FACE);
      Category eyes = new Category(EntityId.newId(), "Eyes", CategoryCode.EYES);

      // Act
      List<CategoryResponse> responses = mapper.toCategoryResponseList(List.of(face, eyes));

      // Assert
      assertThat(responses).hasSize(2);
      assertThat(responses.get(0).getCode()).isEqualTo(CategoryResponse.CodeEnum.FACE);
      assertThat(responses.get(1).getCode()).isEqualTo(CategoryResponse.CodeEnum.EYES);
    }

    @Test
    void when_nullCategoryList_then_returnNullList() {
      // Act
      List<CategoryResponse> responses = mapper.toCategoryResponseList(null);

      // Assert
      assertThat(responses).isNull();
    }
  }

  @Nested
  class ReviewToResponse {

    @Test
    void when_validReview_then_convertToReviewResponseCorrectly() {
      // Arrange
      EntityId productUserId = EntityId.newId();
      Instant now = Instant.now();
      ReviewDetails details = ReviewDetails.of(5, "Great product!", now, now, null);
      Review review = Review.createWithExistingId(EntityId.newId(), productUserId, details);

      // Act
      ReviewResponse response = mapper.toReviewResponse(review);

      // Assert
      assertThat(response).isNotNull();
      assertThat(response.getId()).isEqualTo(review.getId().getValue());
      assertThat(response.getRating()).isEqualTo(5);
      assertThat(response.getComment()).isEqualTo("Great product!");
      assertThat(response.getCreatedAt()).isEqualTo(OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    @Test
    void when_nullReview_then_returnNull() {
      // Act
      ReviewResponse response = mapper.toReviewResponse(null);

      // Assert
      assertThat(response).isNull();
    }
  }

  @Nested
  class ReviewListToResponseList {

    @Test
    void when_validReviewList_then_convertToResponseListCorrectly() {
      // Arrange
      EntityId productUserId1 = EntityId.newId();
      EntityId productUserId2 = EntityId.newId();
      Instant now = Instant.now();

      ReviewDetails details1 = ReviewDetails.of(5, "Excellent!", now, null, null);
      ReviewDetails details2 = ReviewDetails.of(4, "Very good", now, null, null);

      Review review1 = Review.createWithExistingId(EntityId.newId(), productUserId1, details1);
      Review review2 = Review.createWithExistingId(EntityId.newId(), productUserId2, details2);

      List<Review> reviews = Arrays.asList(review1, review2);

      // Act
      List<ReviewResponse> responses = mapper.toReviewResponseList(reviews);

      // Assert
      assertThat(responses).hasSize(2);
      assertThat(responses.get(0).getRating()).isEqualTo(5);
      assertThat(responses.get(0).getComment()).isEqualTo("Excellent!");
      assertThat(responses.get(1).getRating()).isEqualTo(4);
      assertThat(responses.get(1).getComment()).isEqualTo("Very good");
    }

    @Test
    void when_emptyReviewList_then_returnEmptyList() {
      // Arrange
      List<Review> reviews = List.of();

      // Act
      List<ReviewResponse> responses = mapper.toReviewResponseList(reviews);

      // Assert
      assertThat(responses).isEmpty();
    }

    @Test
    void when_nullReviewList_then_returnNull() {
      // Act
      List<ReviewResponse> responses = mapper.toReviewResponseList(null);

      // Assert
      assertThat(responses).isNull();
    }
  }

  @Nested
  class ReviewPageToResponse {

    @Test
    void when_validReviewPage_then_convertToReviewPageResponseCorrectly() {
      // Arrange
      Instant now = Instant.now();
      Review review = Review.createWithExistingId(
          EntityId.newId(), EntityId.newId(), ReviewDetails.of(4, "Good", now, now, null));
      Page<Review> page = new Page<>(List.of(review), 0, 20, 1, 1);

      // Act
      ReviewPageResponse response = mapper.toReviewPageResponse(page);

      // Assert
      assertThat(response).isNotNull();
      assertThat(response.getContent()).hasSize(1);
      assertThat(response.getPage()).isEqualTo(0);
      assertThat(response.getSize()).isEqualTo(20);
      assertThat(response.getTotalElements()).isEqualTo(1L);
      assertThat(response.getTotalPages()).isEqualTo(1);
    }
  }

  @Nested
  class HelperMethods {

    @Test
    void when_validEntityId_then_convertToUuidCorrectly() {
      // Arrange
      EntityId entityId = EntityId.newId();

      // Act
      var uuid = mapper.entityIdToUuid(entityId);

      // Assert
      assertThat(uuid).isEqualTo(entityId.getValue());
    }

    @Test
    void when_nullEntityId_then_returnNull() {
      // Act
      var uuid = mapper.entityIdToUuid(null);

      // Assert
      assertThat(uuid).isNull();
    }

    @Test
    void when_positiveInt_then_convertToFloat() {
      // Act
      Float result = mapper.intToValidatedFloat(5);

      // Assert
      assertThat(result).isEqualTo(5.0f);
    }

    @Test
    void when_zeroOrNegativeInt_then_returnNull() {
      // Act
      Float resultZero = mapper.intToValidatedFloat(0);
      Float resultNegative = mapper.intToValidatedFloat(-1);

      // Assert
      assertThat(resultZero).isNull();
      assertThat(resultNegative).isNull();
    }
  }

  @Nested
  class SerializationContract {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void when_productPageSerialized_then_contentHasNoReviewsKey() throws Exception {
      // Arrange
      Category category = new Category(EntityId.newId(), "Category", CategoryCode.FACE);
      EntityId productId = EntityId.newId();
      Review review = Review.createWithExistingId(
          EntityId.newId(), EntityId.newId(), ReviewDetails.of(5, "Great", Instant.now(), Instant.now(), null));
      ProductUserRelation relation = ProductUserRelation.create(productId, EntityId.newId());
      Product product = Product.reconstruct(productId, "Product", "Brand", category, "#FFFFFF",
          List.of(review), Set.of(relation));

      ProductPageResponse page = mapper.toProductPageResponse(new Page<>(List.of(product), 0, 20, 1, 1));

      // Act
      JsonNode root = jsonMapper.readTree(jsonMapper.writeValueAsString(page));

      // Assert
      JsonNode item = root.get("content").get(0);
      assertThat(item.has("reviews")).isFalse();
      assertThat(item.get("reviews")).isNull();
    }

    @Test
    void when_reviewPageSerialized_then_contentHasNoUserIdNorProductUserIdButHasReviewFields() throws Exception {
      // Arrange
      Review review = Review.createWithExistingId(
          EntityId.newId(), EntityId.newId(), ReviewDetails.of(4, "Good", Instant.now(), Instant.now(), null));
      ReviewPageResponse page = mapper.toReviewPageResponse(new Page<>(List.of(review), 0, 20, 1, 1));

      // Act
      JsonNode root = jsonMapper.readTree(jsonMapper.writeValueAsString(page));

      // Assert
      JsonNode item = root.get("content").get(0);
      assertThat(item.has("userId")).isFalse();
      assertThat(item.has("productUserId")).isFalse();
      assertThat(item.has("id")).isTrue();
      assertThat(item.has("rating")).isTrue();
      assertThat(item.has("comment")).isTrue();
      assertThat(item.has("createdAt")).isTrue();
    }
  }
}