package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.product.dto.OffCategoryOption;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class OffCategoryMappingService {
    private final OffCategoryMappingRepository mappings;
    private final OpenFoodFactsDataRepository data;
    private final CategoryRepository categories;
    private final AuditLogService audit;

    public OffCategoryMappingService(OffCategoryMappingRepository mappings, OpenFoodFactsDataRepository data,
                                     CategoryRepository categories, AuditLogService audit) {
        this.mappings = mappings;
        this.data = data;
        this.categories = categories;
        this.audit = audit;
    }

    /** Sort order of the mapping table; PRODUCTS lists frequent OFF terms first. */
    public enum Order {
        NAME("Name"), PRODUCTS("Anzahl Produkte");

        private final String displayName;

        Order(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    /** One submitted table row: the category shown when the page was loaded and the newly chosen category. */
    public record MappingChange(String value, Long original, Long categoryId) {}

    public Page<OffCategoryOption> page(String query, boolean unmappedOnly, Order order, int page) {
        MasterDataPaging.request(page, 20, "name");
        String pattern = MasterDataPaging.pattern(query);
        var result = query(pattern, unmappedOnly, order, page);
        int lastPage = Math.max(0, result.getTotalPages() - 1);
        return page > lastPage ? query(pattern, unmappedOnly, order, lastPage) : result;
    }

    private Page<OffCategoryOption> query(String pattern, boolean unmappedOnly, Order order, int page) {
        return order == Order.PRODUCTS
                ? data.categoryMappingPageByProducts(pattern, unmappedOnly, PageRequest.of(page, 20))
                : data.categoryMappingPage(pattern, unmappedOnly, PageRequest.of(page, 20));
    }

    /**
     * Saves rows whose chosen category differs from the category shown on the page. A row is skipped as a
     * conflict when the stored mapping no longer equals the shown one, i.e. someone else changed it meanwhile.
     */
    @Transactional
    public BatchResult assignAll(List<MappingChange> changes) {
        int saved = 0;
        int conflicts = 0;
        for (MappingChange change : changes) {
            if (change == null || change.value() == null || change.value().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unvollständige Zeile.");
            }
            if (Objects.equals(change.original(), change.categoryId())) continue;
            Long current = mappings.findById(change.value()).map(mapping -> mapping.getCategory().getId()).orElse(null);
            if (!Objects.equals(current, change.original())) {
                conflicts++;
                continue;
            }
            assign(change.value(), change.categoryId());
            saved++;
        }
        return new BatchResult(saved, conflicts);
    }

    public long countUnmapped() {
        return data.countUnmappedCategoryEntries();
    }

    @Transactional
    public void assign(String value, Long categoryId) {
        if (value == null || value.isBlank() || data.countCategoryEntry(value) == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "OFF-Kategorie nicht im Bestand gefunden.");
        }
        var previous = mappings.findById(value);
        Long previousId = previous.map(mapping -> mapping.getCategory().getId()).orElse(null);
        if (categoryId == null) {
            if (previous.isEmpty()) return;
            mappings.delete(previous.orElseThrow());
        } else {
            var category = categories.findById(categoryId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Katalogkategorie nicht gefunden."));
            if (categoryId.equals(previousId)) return;
            mappings.save(new OffCategoryMapping(value, category));
        }
        audit.logAction("OffCategoryMapping", categoryId, categoryId == null ? "DELETE" : previous.isPresent() ? "UPDATE" : "CREATE",
                "OFF: " + value + "; Kategorie: " + previousId + " -> " + categoryId);
    }
}
