package de.heinzdanner.produktkompass.cart;

import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.BrandRepository;
import de.heinzdanner.produktkompass.product.CompanyRepository;
import de.heinzdanner.produktkompass.product.OffLabelService;
import de.heinzdanner.produktkompass.product.OpenFoodFactsBrandRepository;
import de.heinzdanner.produktkompass.product.ProductRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
class CartBrandCompanyTags {
    private final BrandRepository brands;
    private final CompanyRepository companies;
    private final OpenFoodFactsBrandRepository offBrands;
    private final ProductRepository products;
    private final OffLabelService offLabels;

    CartBrandCompanyTags(BrandRepository brands, CompanyRepository companies, OpenFoodFactsBrandRepository offBrands,
                        ProductRepository products, OffLabelService offLabels) {
        this.brands = brands;
        this.companies = companies;
        this.offBrands = offBrands;
        this.products = products;
        this.offLabels = offLabels;
    }

    /**
     * Editorial brands match their own products and products of mapped OFF brands; mapped OFF brands only remain
     * as aliases. Unmapped OFF brands are separate chips, offered by default from the label threshold on.
     */
    void addBrands(Map<String, CartTagCatalog.Tag> tags, Map<String, String> aliases, Set<String> selected,
                   boolean includeOptions) {
        var selectedOff = selected.stream().filter(key -> key.startsWith("offbrand:"))
                .map(key -> key.substring("offbrand:".length()).toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        if (!includeOptions && selectedOff.isEmpty() && selected.stream().noneMatch(key -> key.startsWith("brand:"))) {
            return;
        }
        Map<String, Long> mapped = new HashMap<>();
        if (!selectedOff.isEmpty()) {
            offBrands.findAllByCanonicalTagIn(selectedOff).stream().filter(off -> off.getBrand() != null)
                    .forEach(off -> mapped.put(off.getCanonicalTag(), off.getBrand().getId()));
        }
        var usage = includeOptions ? offBrands.usage()
                : selectedOff.isEmpty() ? List.<OpenFoodFactsBrandRepository.Usage>of() : offBrands.usageForTags(selectedOff);
        usage.stream().filter(off -> off.getMappedBrandId() != null)
                .forEach(off -> mapped.put(off.getTag(), off.getMappedBrandId()));
        var wanted = new HashSet<String>(selected);
        mapped.forEach((tag, brandId) -> {
            aliases.putIfAbsent("offbrand:" + tag, "brand:" + brandId);
            if (selectedOff.contains(tag)) wanted.add("brand:" + brandId);
        });
        var counts = includeOptions ? counts(products.brandUsage()) : Map.<Long, Long>of();
        var withOff = counts(offBrands.mappedOffBrandsPerBrand());
        for (var brand : brands.findAll().stream().sorted(Comparator.comparing(Brand::getId)).toList()) {
            String key = "brand:" + brand.getId();
            if (!includeOptions && !wanted.contains(key)) continue;
            tags.put(key, new CartTagCatalog.Tag(key, brand.getName(),
                    withOff.containsKey(brand.getId()) ? "Redaktion / OFF" : "Redaktion", null, null, null,
                    new CartTagCatalog.BrandMatch(brand.getId(), null), Set.of(), 0,
                    counts.getOrDefault(brand.getId(), 0L), true, true));
        }
        for (var off : usage) {
            String key = "offbrand:" + off.getTag();
            if (off.getMappedBrandId() != null || !includeOptions && !selectedOff.contains(off.getTag())) continue;
            boolean offered = off.getProducts() >= offLabels.getMinProducts();
            tags.put(key, new CartTagCatalog.Tag(key, off.getName(), "OFF", null, off.getTag(), null,
                    new CartTagCatalog.BrandMatch(null, off.getBrandId()), Set.of(), 0, off.getProducts(), offered, true));
        }
    }

    /**
     * A company matches products whose own company, editorial brand company or mapped OFF brand company lies in
     * the company or below it. Products are counted once per chip.
     */
    void addCompanies(Map<String, CartTagCatalog.Tag> tags, Set<String> selected, boolean includeOptions) {
        if (!includeOptions && selected.stream().noneMatch(key -> key.startsWith("company:"))) return;
        var rows = companies.findAll();
        Map<Long, List<Long>> children = new HashMap<>();
        for (var company : rows) {
            if (company.getParentCompany() != null) {
                children.computeIfAbsent(company.getParentCompany().getId(), ignored -> new ArrayList<>())
                        .add(company.getId());
            }
        }
        Map<Long, Set<Long>> productsByCompany = new HashMap<>();
        if (includeOptions && !rows.isEmpty()) {
            products.companyMemberships().forEach(row -> productsByCompany
                    .computeIfAbsent(row.getCompanyId(), ignored -> new HashSet<>()).add(row.getProductId()));
        }
        Map<Long, Long> brandsByCompany = rows.isEmpty() ? Map.of() : brands.findAll().stream()
                .filter(brand -> brand.getCompany() != null)
                .collect(Collectors.groupingBy(brand -> brand.getCompany().getId(), Collectors.counting()));
        for (var company : rows) {
            String key = "company:" + company.getId();
            if (!includeOptions && !selected.contains(key)) continue;
            Set<Long> descendants = descendants(company.getId(), children);
            Set<Long> matching = new HashSet<>();
            descendants.forEach(id -> matching.addAll(productsByCompany.getOrDefault(id, Set.of())));
            int companyBrands = (int) descendants.stream().mapToLong(id -> brandsByCompany.getOrDefault(id, 0L)).sum();
            tags.put(key, new CartTagCatalog.Tag(key, company.getName(), "Redaktion", null, null, null,
                    null, descendants, companyBrands, matching.size(), true, true));
        }
    }

    private static Set<Long> descendants(Long parent, Map<Long, List<Long>> children) {
        Set<Long> visited = new LinkedHashSet<>();
        var pending = new ArrayDeque<Long>();
        pending.add(parent);
        while (!pending.isEmpty()) {
            Long id = pending.remove();
            if (visited.add(id)) pending.addAll(children.getOrDefault(id, List.of()));
        }
        return Set.copyOf(visited);
    }

    private static Map<Long, Long> counts(List<ProductRepository.TagUsage> usage) {
        return usage.stream().collect(Collectors.toMap(ProductRepository.TagUsage::getTagId,
                ProductRepository.TagUsage::getProducts));
    }
}
