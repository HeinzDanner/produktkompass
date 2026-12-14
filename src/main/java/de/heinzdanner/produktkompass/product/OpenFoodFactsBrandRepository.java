package de.heinzdanner.produktkompass.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface OpenFoodFactsBrandRepository extends JpaRepository<OpenFoodFactsBrand, Long> {
    interface Usage {
        Long getBrandId();
        String getTag();
        String getName();
        long getProducts();
    }

    List<OpenFoodFactsBrand> findAllByCanonicalTagIn(Collection<String> tags);

    String GROUPED_USAGE = """
            SELECT brand.id AS brandId, brand.canonicalTag AS tag, brand.displayName AS name, COUNT(data) AS products
            FROM OpenFoodFactsData data JOIN data.catalogBrands brand
            """;
    String GROUP_BY_BRAND = " GROUP BY brand.id, brand.canonicalTag, brand.displayName";

    @Query(GROUPED_USAGE + GROUP_BY_BRAND)
    List<Usage> usage();

    @Query(GROUPED_USAGE + " WHERE brand.canonicalTag IN :tags" + GROUP_BY_BRAND)
    List<Usage> usageForTags(Collection<String> tags);
}
