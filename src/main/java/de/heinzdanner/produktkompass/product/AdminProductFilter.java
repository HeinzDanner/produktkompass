package de.heinzdanner.produktkompass.product;

/** Editorial list context; assignment IDs never match unassigned OFF claims. */
public record AdminProductFilter(String query, ProductQualityFilter quality, Long brandId,
                                 Long companyId, Long categoryId, Long sourceId) {
}
