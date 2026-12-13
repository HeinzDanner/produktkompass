package de.heinzdanner.produktkompass.product;

public enum NutritionGrade {
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    E("E"),
    UNKNOWN("Unbekannt");

    private final String displayName;

    NutritionGrade(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}