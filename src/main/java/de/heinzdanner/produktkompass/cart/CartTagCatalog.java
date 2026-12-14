package de.heinzdanner.produktkompass.cart;

import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsTags;
import de.heinzdanner.produktkompass.product.NutritionGrade;
import de.heinzdanner.produktkompass.product.OffLabelService;
import de.heinzdanner.produktkompass.product.OpenFoodFactsLabel;
import de.heinzdanner.produktkompass.product.OpenFoodFactsLabelRepository;
import de.heinzdanner.produktkompass.product.ProductLabel;
import de.heinzdanner.produktkompass.usertag.UserTagService;
import de.heinzdanner.produktkompass.usertag.UserTag;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

@Service
@Transactional(readOnly = true)
public class CartTagCatalog {
    static final Set<String> MILK_LABELS = OpenFoodFactsTags.MILK_LABEL_TAGS;
    static final Set<String> MILK_ALLERGENS = Set.of("en:milk", "de:milch", "fr:lait",
            "milk", "milch", "lait");

    /** Either an editorial brand (incl. mapped OFF brands) or a standalone, unmapped OFF brand. */
    public record BrandMatch(Long editorialId, Long offId) {}

    public record Tag(String key, String name, String source, ProductLabel label, String offTag, Long personalId,
                      BrandMatch brand, Set<Long> companyIds, int companyBrands, long products, boolean offered,
                      boolean searchable) {
        public Tag(String key, String name, String source, ProductLabel label, String offTag, Long personalId) {
            this(key, name, source, label, offTag, personalId, null, Set.of(), 0, Long.MAX_VALUE, true, true);
        }

        public String view() {
            if (brand != null) return "brands";
            return companyIds.isEmpty() ? "labels" : "companies";
        }

        public String companyHint() {
            int children = companyIds.size() - 1;
            String subsidiaries = children <= 0 ? null : children + " Tochterunternehmen";
            String brands = companyBrands <= 0 ? null : companyBrands + (companyBrands == 1 ? " Marke" : " Marken");
            if (subsidiaries == null && brands == null) return null;
            if (subsidiaries == null || brands == null) return "inkl. " + (subsidiaries == null ? brands : subsidiaries);
            return "inkl. " + subsidiaries + " und " + brands;
        }

        public boolean fromOpenFoodFacts() {
            return source.endsWith("OFF");
        }

        public String localSource() {
            if (!fromOpenFoodFacts()) return source;
            int end = source.length() - "OFF".length();
            while (end > 0 && Character.isWhitespace(source.charAt(end - 1))) end--;
            if (end > 0 && source.charAt(end - 1) == '/') {
                end--;
                while (end > 0 && Character.isWhitespace(source.charAt(end - 1))) end--;
            }
            return source.substring(0, end);
        }

        public String searchText() {
            String aliases = label == null ? "" : label.name() + " "
                    + String.join(" ", OpenFoodFactsTags.equivalentLabelTags(label));
            String terms = name + " " + source + " " + aliases + " " + (offTag == null ? "" : offTag);
            if (key.equals("content:milk")) terms += " " + String.join(" ", MILK_LABELS) + " Spuren traces";
            return terms + " " + terms.replace('-', ' ').replace('_', ' ').replace(':', ' ');
        }
    }

    public record SelectedTag(Tag tag, TagState state) {}

    public record Resolved(Map<String, Tag> available, CartSearchPreferences.Selection selection,
                           List<SelectedTag> options) {}

    private final OpenFoodFactsLabelRepository offLabels;
    private final OffLabelService offLabelVisibility;
    private final UserTagService personalTags;
    private final CartBrandCompanyTags commerce;

    public CartTagCatalog(OpenFoodFactsLabelRepository offLabels, OffLabelService offLabelVisibility,
                          UserTagService personalTags, CartBrandCompanyTags commerce) {
        this.offLabels = offLabels;
        this.offLabelVisibility = offLabelVisibility;
        this.personalTags = personalTags;
        this.commerce = commerce;
    }

    public Resolved resolve(String username, List<String> preferred, List<String> excluded, boolean includeOptions) {
        return resolve(username, preferred, excluded, List.of(), includeOptions);
    }

    public Resolved resolve(String username, List<String> preferred, List<String> excluded, List<String> neutral,
                            boolean includeOptions) {
        return resolve(username, preferred, excluded, neutral, includeOptions, true);
    }

    Resolved resolveStored(String username, List<String> preferred, List<String> excluded) {
        return resolve(username, preferred, excluded, List.of(), false, false);
    }

    private Resolved resolve(String username, List<String> preferred, List<String> excluded, List<String> neutral,
                             boolean includeOptions, boolean strict) {
        Set<String> requested = new LinkedHashSet<>(preferred);
        requested.addAll(excluded);
        requested.addAll(neutral);
        Map<String, Tag> available = new LinkedHashMap<>();
        for (ProductLabel label : ProductLabel.values()) {
            available.put("label:" + label.name(), new Tag("label:" + label.name(), label.getDisplayName(),
                    OpenFoodFactsTags.equivalentLabelTags(label).isEmpty() ? "Produkt" : "Produkt / OFF",
                    label, null, null));
        }
        Map<String, String> aliases = new LinkedHashMap<>();
        available.put("content:milk", new Tag("content:milk", "Milch (einschließlich Spuren)",
                "Produkt / OFF", null, "en:milk", null));
        for (String raw : MILK_LABELS) aliases.put("off:" + raw, "content:milk");
        for (NutritionGrade grade : NutritionGrade.values()) {
            if (grade == NutritionGrade.UNKNOWN) continue;
            String key = "nutrition:" + grade.name();
            String raw = "en:nutriscore-grade-" + grade.name().toLowerCase(Locale.ROOT);
            available.put(key, new Tag(key, "Nutri-Score " + grade.name(), "Produkt / OFF", null, raw, null));
            aliases.put("off:" + raw, key);
        }
        var selectedOffTags = requested.stream()
                .filter(key -> key.startsWith("off:")).map(key -> key.substring(4).toLowerCase(Locale.ROOT))
                .distinct().toList();
        List<OpenFoodFactsLabel> selectedOffLabels = selectedOffTags.isEmpty() ? List.of()
                : offLabels.findAllByNormalizedTagIn(selectedOffTags);
        // Rare labels remain searchable; editorial visibility rules still apply.
        var offeredOffLabels = includeOptions ? offLabelVisibility.searchableLabelUsage() : List.<OffLabelService.VisibleLabel>of();
        var labelCounts = new HashMap<Long, Long>();
        offeredOffLabels.forEach(option -> labelCounts.put(option.label().getId(), option.products()));
        var relevantOffLabels = Stream.concat(offeredOffLabels.stream().map(OffLabelService.VisibleLabel::label),
                selectedOffLabels.stream()).distinct().toList();
        for (var label : relevantOffLabels) {
            String raw = label.getCanonicalTag().toLowerCase(Locale.ROOT);
            if (aliases.containsKey("off:" + raw)) continue;
            ProductLabel equivalent = Arrays.stream(ProductLabel.values())
                    .filter(value -> OpenFoodFactsTags.equivalentLabelTags(value).contains(raw))
                    .findFirst().orElse(null);
            if (equivalent != null) {
                aliases.put("off:" + raw, "label:" + equivalent.name());
            } else {
                String key = "off:" + raw;
                available.put(key, new Tag(key, OpenFoodFactsTags.labels(raw).getFirst().display(),
                        "OFF", null, raw, null, null, Set.of(), 0, labelCounts.getOrDefault(label.getId(), 0L),
                        labelCounts.containsKey(label.getId()) && label.getVisibility().visible(
                                labelCounts.get(label.getId()), false, offLabelVisibility.getMinProducts()),
                        labelCounts.containsKey(label.getId())));
            }
        }
        for (var tag : username == null ? List.<UserTag>of()
                : personalTags.getTagOptionsForUser(username)) {
            String key = "personal:" + tag.getId();
            available.put(key, new Tag(key, tag.getName(), "Mein Tag", null, null, tag.getId()));
        }
        commerce.addBrands(available, aliases, requested, includeOptions);
        commerce.addCompanies(available, requested, includeOptions);
        List<String> preferredKeys = normalize(preferred, available, aliases, strict);
        List<String> excludedKeys = normalize(excluded, available, aliases, strict);
        Set<String> preferredSet = Set.copyOf(preferredKeys);
        Set<String> excludedSet = Set.copyOf(excludedKeys);
        var neutralKeys = normalize(neutral, available, aliases, strict);
        if (strict && (preferredKeys.stream().anyMatch(excludedSet::contains)
                || neutralKeys.stream().anyMatch(key -> preferredSet.contains(key) || excludedSet.contains(key)))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ein Tag darf nur einen Zustand haben.");
        }
        if (!strict) preferredKeys = preferredKeys.stream().filter(key -> !excludedSet.contains(key)).toList();
        var options = includeOptions ? available.values().stream()
                .filter(tag -> tag.searchable() || preferredSet.contains(tag.key()) || excludedSet.contains(tag.key()))
                .sorted(Comparator.comparing(Tag::name, String.CASE_INSENSITIVE_ORDER).thenComparing(Tag::key))
                .map(tag -> new SelectedTag(tag, preferredSet.contains(tag.key()) ? TagState.PREFERRED
                        : excludedSet.contains(tag.key()) ? TagState.EXCLUDED : TagState.NEUTRAL)).toList()
                : List.<SelectedTag>of();
        return new Resolved(Map.copyOf(available),
                new CartSearchPreferences.Selection(preferredKeys, excludedKeys), options);
    }

    private List<String> normalize(List<String> keys, Map<String, Tag> available, Map<String, String> aliases,
                                   boolean strict) {
        Set<String> normalized = new LinkedHashSet<>();
        for (String key : keys) {
            if (key.startsWith("off:") || key.startsWith("offbrand:")) key = key.toLowerCase(Locale.ROOT);
            String canonical = aliases.getOrDefault(key, key);
            if (!available.containsKey(canonical)) {
                if (strict) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unbekannter oder nicht eigener Tag.");
                continue;
            }
            normalized.add(canonical);
        }
        return List.copyOf(normalized);
    }
}
