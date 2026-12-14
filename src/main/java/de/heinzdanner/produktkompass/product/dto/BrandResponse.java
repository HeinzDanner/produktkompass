package de.heinzdanner.produktkompass.product.dto;

import de.heinzdanner.produktkompass.product.Brand;

public record BrandResponse(
        Long id,
        String name,
        String description,
        Long companyId,
        String companyName
) {
    public static BrandResponse fromEntity(Brand brand) {
        return new BrandResponse(
                brand.getId(),
                brand.getName(),
                brand.getDescription(),
                brand.getCompany() == null ? null : brand.getCompany().getId(),
                brand.getCompany() == null ? null : brand.getCompany().getName()
        );
    }
}
