package de.heinzdanner.produktkompass.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface OpenFoodFactsBrandRepository extends JpaRepository<OpenFoodFactsBrand, Long> {
    interface Usage {
        /** ID of the OFF brand (not of the editorial brand). */
        Long getBrandId();
        String getTag();
        String getName();
        long getProducts();
        /** Editorial brand this OFF brand is mapped to, or null. */
        Long getMappedBrandId();
    }

    List<OpenFoodFactsBrand> findAllByCanonicalTagIn(Collection<String> tags);

    @Query("SELECT offBrand FROM OpenFoodFactsBrand offBrand LEFT JOIN FETCH offBrand.brand")
    List<OpenFoodFactsBrand> findAllWithBrand();

    /** Number of mapped OFF brands per editorial brand (tagId = editorial brand ID). */
    @Query("""
            SELECT offBrand.brand.id AS tagId, COUNT(offBrand) AS products FROM OpenFoodFactsBrand offBrand
            WHERE offBrand.brand IS NOT NULL GROUP BY offBrand.brand.id
            """)
    List<ProductRepository.TagUsage> mappedOffBrandsPerBrand();

    String GROUPED_USAGE = """
            SELECT brand.id AS brandId, brand.canonicalTag AS tag, brand.displayName AS name, COUNT(data) AS products,
                   mapped.id AS mappedBrandId
            FROM OpenFoodFactsData data JOIN data.catalogBrands brand LEFT JOIN brand.brand mapped
            """;
    String GROUP_BY_BRAND = " GROUP BY brand.id, brand.canonicalTag, brand.displayName, mapped.id";

    @Query(GROUPED_USAGE + GROUP_BY_BRAND)
    List<Usage> usage();

    @Query(GROUPED_USAGE + " WHERE brand.canonicalTag IN :tags" + GROUP_BY_BRAND)
    List<Usage> usageForTags(Collection<String> tags);
}
