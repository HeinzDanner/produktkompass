package de.heinzdanner.produktkompass.product;

import java.util.List;
import java.util.stream.Stream;

/**
 * Editorial gap filter for the admin product list. Only editorial assignments count;
 * imported Open Food Facts data does not close a gap.
 */
public enum ProductQualityFilter {
    ALL("Alle Produkte", ""),
    MISSING_BRAND("Ohne Marke", "ohne Marke"),
    MISSING_COMPANY("Ohne Unternehmen", "ohne Unternehmen"),
    MISSING_CATEGORY("Ohne Kategorie", "ohne Kategorie"),
    MISSING_SOURCES("Ohne Quellen", "ohne Quelle"),
    MISSING_REVIEW_DATE("Quelle ohne Prüfdatum", "Quelle ohne Prüfdatum"),
    ANY_GAP("Mindestens eine Lücke", "");

    private final String displayName;
    private final String badge;

    ProductQualityFilter(String displayName, String badge) {
        this.displayName = displayName;
        this.badge = badge;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getBadge() {
        return badge;
    }

    /** The individual gaps of a product, in display order. Requires loaded categories and sources. */
    public static List<ProductQualityFilter> gapsOf(Product product) {
        return Stream.of(MISSING_BRAND, MISSING_COMPANY, MISSING_CATEGORY, MISSING_SOURCES, MISSING_REVIEW_DATE)
                .filter(gap -> gap.matches(product))
                .toList();
    }

    private boolean matches(Product product) {
        return switch (this) {
            case MISSING_BRAND -> product.getBrand() == null;
            case MISSING_COMPANY -> product.getCompany() == null;
            case MISSING_CATEGORY -> product.getCategories().isEmpty();
            case MISSING_SOURCES -> product.getSources().isEmpty();
            case MISSING_REVIEW_DATE -> product.getSources().stream().anyMatch(source -> source.getVerifiedAt() == null);
            case ALL, ANY_GAP -> false;
        };
    }
}