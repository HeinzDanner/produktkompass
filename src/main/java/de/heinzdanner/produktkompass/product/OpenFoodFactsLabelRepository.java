package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.product.dto.OffLabelProductCount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface OpenFoodFactsLabelRepository extends JpaRepository<OpenFoodFactsLabel, Long> {
    /** Number of OFF products per label as a single grouped COUNT (labels without products are absent). */
    @Query("""
            SELECT new de.heinzdanner.produktkompass.product.dto.OffLabelProductCount(label.id, COUNT(data))
            FROM OpenFoodFactsData data JOIN data.catalogLabels label GROUP BY label.id
            """)
    List<OffLabelProductCount> countProductsPerLabel();

    List<OpenFoodFactsLabel> findAllByCanonicalTagIn(Collection<String> tags);

    @Query("SELECT label FROM OpenFoodFactsLabel label WHERE LOWER(label.canonicalTag) IN :tags")
    List<OpenFoodFactsLabel> findAllByNormalizedTagIn(@Param("tags") Collection<String> tags);
}
