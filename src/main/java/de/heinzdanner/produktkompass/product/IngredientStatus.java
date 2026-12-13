package de.heinzdanner.produktkompass.product;

public enum IngredientStatus {
    CONTAINS("Enthalten"),
    DOES_NOT_CONTAIN("Nicht enthalten"),
    UNKNOWN("Unbekannt");

    private final String displayName;

    IngredientStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}