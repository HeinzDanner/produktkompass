package de.heinzdanner.produktkompass.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "off_brands")
public class OpenFoodFactsBrand {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "canonical_tag", nullable = false, unique = true, columnDefinition = "TEXT")
    private String canonicalTag;

    @Column(name = "display_name", nullable = false, columnDefinition = "TEXT")
    private String displayName;

    protected OpenFoodFactsBrand() {}

    public OpenFoodFactsBrand(String canonicalTag, String displayName) {
        this.canonicalTag = canonicalTag;
        this.displayName = displayName;
    }

    public Long getId() {
        return id;
    }

    public String getCanonicalTag() {
        return canonicalTag;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }
}
