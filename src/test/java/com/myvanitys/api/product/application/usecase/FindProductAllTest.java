package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindProductAllTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private FindProductAll target;

    @Nested
    class Query {
        @Test
        void when_repositoryReturnsProducts_then_returnsPageOfProducts() {
            // Arrange
            final Product product1 = Product.newProduct("Product 1", "Brand 1", "#FF0000");
            final Product product2 = Product.newProduct("Product 2", "Brand 2", "#00FF00");
            final Page<Product> expectedPage = new Page<>(List.of(product1, product2), 0, 20, 2, 1);

            when(productRepository.findAll(0, 20)).thenReturn(expectedPage);

            // Act
            final Page<Product> result = target.query(0, 20);

            // Assert
            assertThat(result).isEqualTo(expectedPage);
        }

        @Test
        void when_repositoryReturnsEmptyPage_then_returnsEmptyProductPage() {
            // Arrange
            final Page<Product> expectedPage = new Page<>(List.of(), 0, 20, 0, 0);

            when(productRepository.findAll(0, 20)).thenReturn(expectedPage);

            // Act
            final Page<Product> result = target.query(0, 20);

            // Assert
            assertThat(result.content()).isEmpty();
        }
    }
}