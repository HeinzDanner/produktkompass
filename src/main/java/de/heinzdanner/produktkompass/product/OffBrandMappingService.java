package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Lets editors map OFF brands to editorial brands. A manual decision (including "not mapped") is stored as
 * MANUAL and is never overwritten by the automatic mapping.
 */
@Service
@Transactional(readOnly = true)
public class OffBrandMappingService {
    static final int PAGE_SIZE = 20;

    public enum Filter {
        ALL("Alle"), UNMAPPED("Nicht zugeordnet"), MAPPED("Zugeordnet"), AUTO("Automatisch zugeordnet");

        private final String displayName;

        Filter(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    public enum Order {
        PRODUCTS("Anzahl Produkte"), NAME("Name");

        private final String displayName;

        Order(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    public record Criteria(String query, Filter filter, Order order, Long brandId, Integer minProducts) {}

    public record Row(Long id, String tag, String displayName, long products, Long brandId, String brandName,
                      OffBrandMappingSource source) {
        public String sourceText() {
            return brandId == null || source == null ? "–" : source.displayName();
        }
    }

    /** One submitted table row: the brand shown when the page was loaded and the newly chosen brand. */
    public record Change(Long id, Long original, Long brandId) {}

    private final OpenFoodFactsBrandRepository offBrands;
    private final BrandRepository brands;
    private final AuditLogService audit;
    private final int minProducts;

    public OffBrandMappingService(OpenFoodFactsBrandRepository offBrands, BrandRepository brands,
                                  AuditLogService audit,
                                  @Value("${produktkompass.off-labels.min-products:3}") int minProducts) {
        this.offBrands = offBrands;
        this.brands = brands;
        this.audit = audit;
        this.minProducts = Math.max(0, minProducts);
    }

    /** Same threshold as the tag search uses for offering unmapped OFF brands. */
    public int getMinProducts() {
        return minProducts;
    }

    public List<Brand> brandOptions() {
        return brands.findAll(Sort.by("name"));
    }

    /** Filtering happens in memory; the OFF brand table holds a few thousand rows at most. */
    public Page<Row> page(Criteria criteria, int page) {
        String needle = criteria.query() == null ? "" : criteria.query().trim().toLowerCase(Locale.ROOT);
        Predicate<Row> matchesFilter = switch (criteria.filter() == null ? Filter.ALL : criteria.filter()) {
            case ALL -> row -> true;
            case UNMAPPED -> row -> row.brandId() == null;
            case MAPPED -> row -> row.brandId() != null;
            case AUTO -> row -> row.brandId() != null && row.source() == OffBrandMappingSource.AUTO;
        };
        Comparator<Row> byName = Comparator.comparing(Row::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Row::tag);
        Comparator<Row> order = criteria.order() == Order.NAME ? byName
                : Comparator.comparingLong(Row::products).reversed().thenComparing(byName);
        List<Row> matching = rows().stream().filter(matchesFilter)
                .filter(row -> criteria.brandId() == null || criteria.brandId().equals(row.brandId()))
                .filter(row -> criteria.minProducts() == null || row.products() >= criteria.minProducts())
                .filter(row -> needle.isEmpty() || row.tag().contains(needle)
                        || row.displayName().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(order).toList();
        return MasterDataPaging.slice(matching, page, PAGE_SIZE);
    }

    public long unmappedCount() {
        return rows().stream().filter(row -> row.brandId() == null && row.products() >= minProducts).count();
    }

    /**
     * Saves rows whose chosen brand differs from the brand shown on the page. A row is skipped as a conflict
     * when the stored brand no longer equals the shown brand.
     */
    @Transactional
    public BatchResult assignAll(List<Change> changes) {
        int saved = 0;
        int conflicts = 0;
        for (Change change : changes) {
            if (change == null || change.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unvollständige Zeile.");
            }
            if (Objects.equals(change.original(), change.brandId())) continue;
            var offBrand = offBrands.findById(change.id()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "OFF-Marke nicht gefunden."));
            Long current = offBrand.getBrand() == null ? null : offBrand.getBrand().getId();
            if (!Objects.equals(current, change.original())) {
                conflicts++;
                continue;
            }
            Brand brand = change.brandId() == null ? null : brands.findById(change.brandId()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marke nicht gefunden."));
            offBrand.assignBrand(brand, OffBrandMappingSource.MANUAL);
            audit.logAction("OffBrand", offBrand.getId(), "UPDATE", "OFF: " + offBrand.getCanonicalTag()
                    + "; Marke: " + (current == null ? "-" : current) + " -> "
                    + (brand == null ? "-" : brand.getId() + " " + brand.getName()) + "; manuell");
            saved++;
        }
        return new BatchResult(saved, conflicts);
    }

    private List<Row> rows() {
        Map<Long, Long> counts = offBrands.usage().stream().collect(Collectors.toMap(
                OpenFoodFactsBrandRepository.Usage::getBrandId, OpenFoodFactsBrandRepository.Usage::getProducts));
        return offBrands.findAllWithBrand().stream().map(offBrand -> new Row(offBrand.getId(),
                offBrand.getCanonicalTag(), offBrand.getDisplayName(), counts.getOrDefault(offBrand.getId(), 0L),
                offBrand.getBrand() == null ? null : offBrand.getBrand().getId(),
                offBrand.getBrand() == null ? null : offBrand.getBrand().getName(),
                offBrand.getMappingSource())).toList();
    }
}
