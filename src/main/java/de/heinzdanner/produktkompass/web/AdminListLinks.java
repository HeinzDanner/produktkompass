package de.heinzdanner.produktkompass.web;

import org.springframework.web.util.UriComponentsBuilder;
import de.heinzdanner.produktkompass.product.AdminProductFilter;
import de.heinzdanner.produktkompass.product.ProductQualityFilter;

import java.util.LinkedHashMap;
import java.util.Map;

/** Builds pagination links for admin list pages from a fixed path and the current filter state. */
final class AdminListLinks {

    private AdminListLinks() {
    }

    static String pageUrl(String path, Map<String, String> filters, int page) {
        return url(path, withPage(filters, page));
    }

    /** Filters plus page, e.g. as hidden fields of a POST form that redirects back to the same list page. */
    static Map<String, String> withPage(Map<String, String> filters, int page) {
        Map<String, String> parameters = new LinkedHashMap<>(filters);
        parameters.put("page", String.valueOf(Math.max(0, page)));
        return parameters;
    }

    static Map<String, String> productFilters(AdminProductFilter filter) {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("query", filter.query());
        parameters.put("quality", filter.quality() == ProductQualityFilter.ALL ? "" : filter.quality().name());
        parameters.put("filterBrandId", text(filter.brandId()));
        parameters.put("filterCompanyId", text(filter.companyId()));
        parameters.put("filterCategoryId", text(filter.categoryId()));
        parameters.put("filterSourceId", text(filter.sourceId()));
        return parameters;
    }

    private static String text(Long id) {
        return id == null ? "" : id.toString();
    }

    static String url(String path, Map<String, String> filters) {
        var builder = UriComponentsBuilder.fromPath(path);
        filters.forEach((key, value) -> {
            if (value != null && !value.isBlank()) {
                builder.queryParam(key, "{" + key + "}");
            }
        });
        return builder.encode().buildAndExpand(filters).toUriString();
    }
}