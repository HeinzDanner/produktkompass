package de.heinzdanner.produktkompass.product;

public enum PackagingType {
    CARTON("Karton"),
    TETRA_PAK("Getränkekarton"),
    GLASS("Glas"),
    PLASTIC("Kunststoff"),
    CAN("Dose"),
    PAPER("Papier"),
    OTHER("Sonstige");

    private final String displayName;

    PackagingType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}