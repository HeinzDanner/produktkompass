package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsBrands;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Maps OFF brands to the editorial brand with exactly the same normalized name. Existing decisions are
 * never changed: an OFF brand is only mapped while it has no brand and no mapping source.
 */
@Component
public class OffBrandAutoMapper {
    private final BrandRepository brands;
    private final OpenFoodFactsBrandRepository offBrands;
    private final AuditLogService audit;

    public OffBrandAutoMapper(BrandRepository brands, OpenFoodFactsBrandRepository offBrands, AuditLogService audit) {
        this.brands = brands;
        this.offBrands = offBrands;
        this.audit = audit;
    }

    /** Maps newly imported OFF brands; ambiguous editorial names are skipped. */
    public void mapNew(Collection<OpenFoodFactsBrand> created) {
        if (created.isEmpty()) return;
        var unique = uniqueEditorialBrands();
        created.forEach(offBrand -> Optional.ofNullable(unique.get(offBrand.getCanonicalTag()))
                .ifPresent(brand -> map(offBrand, brand)));
    }

    /** Maps existing unmapped OFF brands to a newly created editorial brand and returns their number. */
    public int mapForNewBrand(Brand brand) {
        String tag = OpenFoodFactsBrands.canonicalTag(brand.getName());
        if (!brand.equals(uniqueEditorialBrands().get(tag))) return 0;
        int mapped = 0;
        for (var offBrand : offBrands.findAllByCanonicalTagIn(Set.of(tag))) {
            if (offBrand.getBrand() == null && offBrand.getMappingSource() == null) {
                map(offBrand, brand);
                mapped++;
            }
        }
        return mapped;
    }

    private Map<String, Brand> uniqueEditorialBrands() {
        Map<String, Brand> unique = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        for (var brand : brands.findAll()) {
            String tag = OpenFoodFactsBrands.canonicalTag(brand.getName());
            if (tag.isEmpty() || ambiguous.contains(tag)) continue;
            if (unique.putIfAbsent(tag, brand) != null) {
                unique.remove(tag);
                ambiguous.add(tag);
            }
        }
        return unique;
    }

    private void map(OpenFoodFactsBrand offBrand, Brand brand) {
        offBrand.assignBrand(brand, OffBrandMappingSource.AUTO);
        audit.logAction("OffBrand", offBrand.getId(), "AUTO_MAP",
                "Automatically mapped OFF brand " + offBrand.getCanonicalTag() + " to brand " + brand.getId());
    }
}
