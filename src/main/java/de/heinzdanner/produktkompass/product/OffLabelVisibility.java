package de.heinzdanner.produktkompass.product;

/** Editorial override for offering an OFF label in the tag search; AUTO applies the usage/technical rule. */
public enum OffLabelVisibility {
    AUTO("Automatisch"),
    SHOW("Immer zeigen"),
    HIDE("Immer ausblenden");

    private final String displayName;

    OffLabelVisibility(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** SHOW and HIDE override the automatic rule: at least {@code minProducts} products and not technical. */
    public boolean visible(long products, boolean technical, int minProducts) {
        return switch (this) {
            case SHOW -> true;
            case HIDE -> false;
            case AUTO -> !technical && products >= minProducts;
        };
    }
}
