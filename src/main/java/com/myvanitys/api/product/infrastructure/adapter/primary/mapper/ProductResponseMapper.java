package com.myvanitys.api.product.infrastructure.adapter.primary.mapper;

import com.myvanitys.api.model.v1.CategoryResponse;
import com.myvanitys.api.model.v1.ProductPageResponse;
import com.myvanitys.api.model.v1.ProductResponse;
import com.myvanitys.api.model.v1.ReviewPageResponse;
import com.myvanitys.api.model.v1.ReviewResponse;
import com.myvanitys.api.model.v1.UserReviewPageResponse;
import com.myvanitys.api.model.v1.UserReviewResponse;
import com.myvanitys.api.product.domain.model.Category;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.model.Review;
import com.myvanitys.api.product.domain.model.ReviewWithProduct;
import com.myvanitys.api.common.valueobject.EntityId;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;


@Mapper(componentModel = "spring")
public interface ProductResponseMapper {

  /**
   * Converts a domain Product object to ProductResponse for the API
   *
   * @param product domain object
   * @return API response object
   */
  @Mapping(source = "id.value", target = "id")
  @Mapping(source = "category", target = "category")
  @Mapping(target = "averageRating", expression = "java(product.getAverageRating() > 0 ? (float)product.getAverageRating() : null)")
  @Mapping(target = "createdAt", ignore = true)
  ProductResponse toResponse(Product product);

  /**
   * Converts a list of domain Products to a list of ProductResponse for the API
   *
   * @param products list of domain objects
   * @return list of API response objects
   */
  List<ProductResponse> toResponseList(List<Product> products);

  /**
   * Converts a domain Category object (record) to CategoryResponse for the API
   *
   * @param category domain object (record)
   * @return API response object
   */
  @Mapping(source = "categoryId.value", target = "id")
  @Mapping(source = "name", target = "name")
  @Mapping(source = "code", target = "code")
  CategoryResponse toCategoryResponse(Category category);

  /**
   * Converts a list of domain Categories to a list of CategoryResponse for the API
   *
   * @param categories list of domain objects
   * @return list of API response objects
   */
  List<CategoryResponse> toCategoryResponseList(List<Category> categories);

  /**
   * Converts a domain Review object to ReviewResponse for the API
   *
   * @param review domain Review object
   * @return API response object
   */
  @Mapping(source = "id.value", target = "id")
  @Mapping(source = "rating", target = "rating")
  @Mapping(source = "comment", target = "comment")
  @Mapping(target = "createdAt", expression = "java(toOffsetDateTime(review.getCreatedAt()))")
  ReviewResponse toReviewResponse(Review review);

  /**
   * Converts a list of domain Reviews to a list of ReviewResponse for the API
   *
   * @param reviews list of domain objects
   * @return list of API response objects
   */
  List<ReviewResponse> toReviewResponseList(List<Review> reviews);

  /**
   * Converts a page of domain Products to a ProductPageResponse for the API.
   *
   * @param page page of domain objects
   * @return API page response object
   */
  default ProductPageResponse toProductPageResponse(Page<Product> page) {
    return new ProductPageResponse()
        .content(toResponseList(page.content()))
        .page(page.page())
        .size(page.size())
        .totalElements(page.totalElements())
        .totalPages(page.totalPages());
  }

  /**
   * Converts a page of domain Reviews to a ReviewPageResponse for the API.
   *
   * @param page page of domain objects
   * @return API page response object
   */
  default ReviewPageResponse toReviewPageResponse(Page<Review> page) {
    return new ReviewPageResponse()
        .content(toReviewResponseList(page.content()))
        .page(page.page())
        .size(page.size())
        .totalElements(page.totalElements())
        .totalPages(page.totalPages());
  }

  /**
   * Converts a domain ReviewWithProduct object to UserReviewResponse for the API.
   *
   * @param review domain read model
   * @return API response object
   */
  @Mapping(source = "id.value", target = "id")
  @Mapping(source = "productId.value", target = "productId")
  @Mapping(source = "createdAt", target = "createdAt", qualifiedByName = "toOffsetDateTime")
  @Mapping(source = "productImageUrl", target = "productImageUrl", qualifiedByName = "toUri")
  UserReviewResponse toUserReviewResponse(ReviewWithProduct review);

  /**
   * Converts a list of domain ReviewWithProduct objects to UserReviewResponse for the API.
   *
   * @param reviews list of domain read models
   * @return list of API response objects
   */
  List<UserReviewResponse> toUserReviewResponseList(List<ReviewWithProduct> reviews);

  /**
   * Converts a page of domain ReviewWithProduct objects to a UserReviewPageResponse for the API.
   *
   * @param page page of domain read models
   * @return API page response object
   */
  default UserReviewPageResponse toUserReviewPageResponse(Page<ReviewWithProduct> page) {
    return new UserReviewPageResponse()
        .content(toUserReviewResponseList(page.content()))
        .page(page.page())
        .size(page.size())
        .totalElements(page.totalElements())
        .totalPages(page.totalPages());
  }

  /**
   * Method to handle conversions from EntityId to UUID
   */
  @Named("entityIdToUuid")
  default UUID entityIdToUuid(EntityId id) {
    return id != null ? id.getValue() : null;
  }

  /**
   * Method to handle conversions from int to Float with validation
   */
  @Named("intToValidatedFloat")
  default Float intToValidatedFloat(int value) {
    return value > 0 ? (float) value : null;
  }

  /**
   * Converts an Instant to an OffsetDateTime in UTC, or null for a null input.
   */
  @Named("toOffsetDateTime")
  default OffsetDateTime toOffsetDateTime(Instant instant) {
    return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
  }

  /**
   * Converts a product image URL to a URI, or null when no URL is available.
   */
  @Named("toUri")
  default URI toUri(String value) {
    return value == null || value.isBlank() ? null : URI.create(value);
  }
}
