package com.myvanitys.api.product.domain.port.secondary;

import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.common.valueobject.EntityId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;


public interface ProductRepository {

  /**
   * Save a product
   *
   * @param product the product to save
   * @return the saved product
   */
  Product save(Product product);

  /**
   * Find a product by its ID
   *
   * @param productId the product ID
   * @return the product if found
   */
  Optional<Product> findById(EntityId productId);

  /**
   * Check whether a product exists by its ID
   *
   * @param productId the product ID
   * @return true if the product exists
   */
  boolean existsById(EntityId productId);

  /**
   * Find a product by its name
   *
   * @param productName the product name
   * @return the product if found
   */
  Optional<Product> findByName(String productName, EntityId entityId);

  /**
   * Delete a product by its ID
   *
   * @param productId the product ID to delete
   */
  void deleteById(EntityId productId);

  /**
   * Find all products associated with a user
   *
   * @param userId the user ID
   * @return list of products belonging to the user
   */
  List<Product> findByUserId(UUID userId);

  /**
   * Find a page of all products in a stable order.
   *
   * @param page zero-based page index
   * @param size maximum number of products per page
   * @return a page of all products
   */
  Page<Product> findAll(int page, int size);

  /**
   * Find a page of all products for a user, reconstructed with their average rating and no reviews or user relations.
   *
   * @param userId the user ID
   * @param page zero-based page index
   * @param size maximum number of products per page
   * @return a page of products belonging to the user
   */
  Page<Product> findAllProductDetailsByUserId(UUID userId, int page, int size);

  /**
   * Find a page of products whose name or brand contains the term, reconstructed with their average rating and no
   * reviews or user relations.
   *
   * @param term the search term
   * @param page zero-based page index
   * @param size maximum number of products per page
   * @return a page of matching products
   */
  Page<Product> searchProductDetailsByNameOrBrand(String term, int page, int size);
}