package com.myvanitys.api.product.application.usecase;

import com.myvanitys.api.product.application.port.primary.FindProductByTermUseCase;
import com.myvanitys.api.product.domain.model.Page;
import com.myvanitys.api.product.domain.model.Product;
import com.myvanitys.api.product.domain.port.secondary.ProductRepository;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@AllArgsConstructor
public class FindProductByTerm implements FindProductByTermUseCase {

    private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<Product> query(String term, int page, int size) {
        return productRepository.searchProductDetailsByNameOrBrand(term.trim(), page, size);
    }
}
