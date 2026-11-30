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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FinProductByTermTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private FindProductByTerm finProductByTerm;

    @Nested
    class Query {
        @Test
        void when_termProvided_then_returnsPageOfProducts() {
            // Arrange
            String searchTerm = "test";
            Product product1 = Product.newProduct("Product 1", "Brand 1", "#FF0000");
            Product product2 = Product.newProduct("Product 2", "Brand 2", "#00FF00");
            Page<Product> expectedPage = new Page<>(List.of(product1, product2), 0, 20, 2, 1);

            when(productRepository.searchProductDetailsByNameOrBrand(searchTerm, 0, 20)).thenReturn(expectedPage);

            // Act
            Page<Product> result = finProductByTerm.query(searchTerm, 0, 20);

            // Assert
            assertThat(result).isEqualTo(expectedPage);
            verify(productRepository).searchProductDetailsByNameOrBrand(searchTerm, 0, 20);
            verifyNoMoreInteractions(productRepository);
        }

        @Test
        void when_noProductsFound_then_returnsEmptyPage() {
            // Arrange
            String searchTerm = "nonexistent";
            Page<Product> emptyPage = new Page<>(List.of(), 0, 20, 0, 0);

            when(productRepository.searchProductDetailsByNameOrBrand(searchTerm, 0, 20)).thenReturn(emptyPage);

            // Act
            Page<Product> result = finProductByTerm.query(searchTerm, 0, 20);

            // Assert
            assertThat(result.content()).isEmpty();
            verify(productRepository).searchProductDetailsByNameOrBrand(searchTerm, 0, 20);
            verifyNoMoreInteractions(productRepository);
        }
    }
}
