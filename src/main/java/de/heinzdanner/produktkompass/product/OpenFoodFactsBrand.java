package de.heinzdanner.produktkompass.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    @Enumerated(EnumType.STRING)
    @Column(name = "mapping_source", length = 10)
    private OffBrandMappingSource mappingSource;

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

    public Brand getBrand() {
        return brand;
    }

    public OffBrandMappingSource getMappingSource() {
        return mappingSource;
    }

    public void assignBrand(Brand brand, OffBrandMappingSource source) {
        this.brand = brand;
        // MANUAL without a brand records a deliberate "not mapped" decision that auto-mapping keeps.
        this.mappingSource = source;
    }
}
