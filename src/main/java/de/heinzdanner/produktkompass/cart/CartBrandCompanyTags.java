package de.heinzdanner.produktkompass.cart;

import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsBrands;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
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

    void addBrands(Map<String, CartTagCatalog.Tag> tags, Map<String, String> aliases, Set<String> selected,
                   boolean includeOptions) {
        var selectedOff = selected.stream().filter(key -> key.startsWith("offbrand:"))
                .map(key -> key.substring("offbrand:".length()).toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        if (!includeOptions && selectedOff.isEmpty() && selected.stream().noneMatch(key -> key.startsWith("brand:"))) {
            return;
        }
        var editorial = brands.findAll().stream().sorted(Comparator.comparing(Brand::getId)).toList();
        var relevantOff = new LinkedHashSet<>(selectedOff);
        editorial.stream().filter(brand -> selected.contains("brand:" + brand.getId()))
                .map(brand -> OpenFoodFactsBrands.canonicalTag(brand.getName())).forEach(relevantOff::add);
        var usage = includeOptions ? offBrands.usage()
                : relevantOff.isEmpty() ? List.<OpenFoodFactsBrandRepository.Usage>of() : offBrands.usageForTags(relevantOff);
        var byTag = usage.stream().collect(Collectors.toMap(OpenFoodFactsBrandRepository.Usage::getTag, Function.identity()));
        var counts = includeOptions ? counts(products.brandUsage()) : Map.<Long, Long>of();
        record BrandPair(Long brand, Long offBrand) {}
        var overlaps = includeOptions && !usage.isEmpty() && !editorial.isEmpty()
                ? products.brandOverlap().stream().collect(Collectors.toMap(
                        row -> new BrandPair(row.getBrandId(), row.getOffBrandId()), ProductRepository.BrandOverlap::getProducts))
                : Map.<BrandPair, Long>of();
        for (var brand : editorial) {
            String key = "brand:" + brand.getId();
            var off = byTag.get(OpenFoodFactsBrands.canonicalTag(brand.getName()));
            if (off != null) aliases.putIfAbsent("offbrand:" + off.getTag(), key);
            if (!includeOptions && !selected.contains(key) && (off == null || !selectedOff.contains(off.getTag()))) {
                continue;
            }
            long count = counts.getOrDefault(brand.getId(), 0L);
            if (off != null) count += off.getProducts() - overlaps.getOrDefault(new BrandPair(brand.getId(), off.getBrandId()), 0L);
            tags.put(key, new CartTagCatalog.Tag(key, brand.getName(), off == null ? "Redaktion" : "Redaktion / OFF",
                    null, off == null ? null : off.getTag(), null,
                    new CartTagCatalog.BrandMatch(brand.getId(), off == null ? null : off.getBrandId()), Set.of(), count, true, true));
        }
        for (var off : usage) {
            String key = "offbrand:" + off.getTag();
            boolean offered = off.getProducts() >= offLabels.getMinProducts();
            if (aliases.containsKey(key) || !selectedOff.contains(off.getTag()) && !includeOptions) continue;
            tags.put(key, new CartTagCatalog.Tag(key, off.getName(), "OFF", null, off.getTag(), null,
                    new CartTagCatalog.BrandMatch(null, off.getBrandId()), Set.of(), off.getProducts(), offered, true));
        }
    }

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
        var counts = includeOptions && !rows.isEmpty() ? counts(products.companyUsage()) : Map.<Long, Long>of();
        for (var company : rows) {
            String key = "company:" + company.getId();
            if (!includeOptions && !selected.contains(key)) continue;
            Set<Long> descendants = descendants(company.getId(), children);
            long count = descendants.stream().mapToLong(id -> counts.getOrDefault(id, 0L)).sum();
            tags.put(key, new CartTagCatalog.Tag(key, company.getName(), "Redaktion", null, null, null,
                    null, descendants, count, true, true));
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
