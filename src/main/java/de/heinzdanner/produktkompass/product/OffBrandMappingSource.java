package de.heinzdanner.produktkompass.product;

public enum OffBrandMappingSource {
    MANUAL("manuell"),
    AUTO("automatisch");

    private final String displayName;

    OffBrandMappingSource(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
