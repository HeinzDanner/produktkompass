package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsTags;
import de.heinzdanner.produktkompass.openfoodfacts.TechnicalOffLabels;
import de.heinzdanner.produktkompass.product.dto.OffLabelProductCount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Decides which OFF labels the tag search offers and lets editors override the automatic rule.
 * The product counts come from one grouped COUNT per call; a cache would only pay off for much larger catalogs.
 */
@Service
@Transactional(readOnly = true)
public class OffLabelService {
    static final int PAGE_SIZE = 20;

    public enum Filter {
        ALL("Alle"), VISIBLE("Sichtbar"), HIDDEN("Ausgeblendet"), TECHNICAL("Technisch");

        private final String displayName;

        Filter(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    public record LabelStatus(Long id, String tag, String displayName, long products, boolean technical,
                              OffLabelVisibility visibility, boolean autoVisible) {
        public boolean visible() {
            return visibility == OffLabelVisibility.AUTO ? autoVisible : visibility == OffLabelVisibility.SHOW;
        }

        public String statusText() {
            return optionText(visibility);
        }

        /** Option label; AUTO names the current automatic outcome, e.g. "Automatisch – derzeit ausgeblendet". */
        public String optionText(OffLabelVisibility option) {
            if (option != OffLabelVisibility.AUTO) return option.getDisplayName();
            return option.getDisplayName() + " – derzeit " + (autoVisible ? "sichtbar" : "ausgeblendet");
        }
    }

    /** One submitted table row: the value shown when the page was loaded and the newly chosen value. */
    public record Change(Long id, OffLabelVisibility original, OffLabelVisibility visibility) {}

    private final OpenFoodFactsLabelRepository labels;
    private final AuditLogService audit;
    private final int minProducts;

    public OffLabelService(OpenFoodFactsLabelRepository labels, AuditLogService audit,
                           @Value("${produktkompass.off-labels.min-products:3}") int minProducts) {
        this.labels = labels;
        this.audit = audit;
        this.minProducts = Math.max(0, minProducts);
    }

    public int getMinProducts() {
        return minProducts;
    }

    /** OFF labels the tag search offers as separate options (labels offered under an app tag are not filtered here). */
    public List<OpenFoodFactsLabel> visibleLabels() {
        return visibleLabelUsage().stream().map(VisibleLabel::label).toList();
    }

    public record VisibleLabel(OpenFoodFactsLabel label, long products) {}

    public List<VisibleLabel> visibleLabelUsage() {
        return labelUsage(false);
    }

    public List<VisibleLabel> searchableLabelUsage() {
        return labelUsage(true);
    }

    private List<VisibleLabel> labelUsage(boolean searching) {
        Map<Long, Long> counts = counts();
        return labels.findAll().stream()
                .map(label -> new VisibleLabel(label, counts.getOrDefault(label.getId(), 0L)))
                .filter(option -> option.label().getVisibility().visible(option.products(),
                        TechnicalOffLabels.isTechnical(option.label().getCanonicalTag()),
                        searching ? Math.min(1, minProducts) : minProducts))
                .toList();
    }

    /** All OFF labels that appear as their own tag, i.e. without the app tag aliases. */
    public List<LabelStatus> statuses() {
        Map<Long, Long> counts = counts();
        return labels.findAll().stream()
                .filter(label -> !OpenFoodFactsTags.isCatalogAlias(label.getCanonicalTag()))
                .map(label -> status(label, counts.getOrDefault(label.getId(), 0L)))
                .sorted(Comparator.comparingLong(LabelStatus::products).reversed()
                        .thenComparing(LabelStatus::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(LabelStatus::tag))
                .toList();
    }

    /** Filtering happens in memory because "technical" is a code rule; the label table is small. */
    public Page<LabelStatus> page(String query, Filter filter, int page) {
        MasterDataPaging.request(page, PAGE_SIZE, "canonicalTag");
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Predicate<LabelStatus> matchesFilter = switch (filter == null ? Filter.ALL : filter) {
            case ALL -> status -> true;
            case VISIBLE -> LabelStatus::visible;
            case HIDDEN -> status -> !status.visible();
            case TECHNICAL -> LabelStatus::technical;
        };
        List<LabelStatus> matching = statuses().stream().filter(matchesFilter)
                .filter(status -> needle.isEmpty() || status.tag().toLowerCase(Locale.ROOT).contains(needle)
                        || status.displayName().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        int lastPage = Math.max(0, (matching.size() - 1) / PAGE_SIZE);
        int number = Math.min(page, lastPage);
        int from = Math.min(matching.size(), number * PAGE_SIZE);
        int to = Math.min(matching.size(), from + PAGE_SIZE);
        return new PageImpl<>(matching.subList(from, to), PageRequest.of(number, PAGE_SIZE), matching.size());
    }

    /**
     * Saves rows whose chosen value differs from the value shown on the page. A row is skipped as a conflict
     * when the stored value no longer equals the shown value, i.e. someone else changed it in the meantime.
     */
    @Transactional
    public BatchResult update(List<Change> changes) {
        int saved = 0;
        int conflicts = 0;
        for (Change change : changes) {
            if (change == null || change.id() == null || change.original() == null || change.visibility() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unvollständige Zeile.");
            }
            if (change.original() == change.visibility()) continue;
            var label = labels.findById(change.id()).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "OFF-Label nicht gefunden."));
            if (label.getVisibility() != change.original()) {
                conflicts++;
                continue;
            }
            label.setVisibility(change.visibility());
            audit.logAction("OffLabel", label.getId(), "UPDATE", "OFF: " + label.getCanonicalTag()
                    + "; Sichtbarkeit: " + change.original().name() + " -> " + change.visibility().name());
            saved++;
        }
        return new BatchResult(saved, conflicts);
    }

    private LabelStatus status(OpenFoodFactsLabel label, long products) {
        boolean technical = TechnicalOffLabels.isTechnical(label.getCanonicalTag());
        return new LabelStatus(label.getId(), label.getCanonicalTag(),
                OpenFoodFactsTags.labels(label.getCanonicalTag()).getFirst().display(), products, technical,
                label.getVisibility(), OffLabelVisibility.AUTO.visible(products, technical, minProducts));
    }

    private Map<Long, Long> counts() {
        return labels.countProductsPerLabel().stream()
                .collect(Collectors.toMap(OffLabelProductCount::labelId, OffLabelProductCount::products));
    }
}
