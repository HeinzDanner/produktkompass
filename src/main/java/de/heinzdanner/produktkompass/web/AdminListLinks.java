package de.heinzdanner.produktkompass.web;

import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/** Builds pagination links for admin list pages from a fixed path and the current filter state. */
final class AdminListLinks {

    private AdminListLinks() {
    }

    static String pageUrl(String path, Map<String, String> filters, int page) {
        var builder = UriComponentsBuilder.fromPath(path);
        filters.forEach((key, value) -> {
            if (value != null && !value.isBlank()) {
                builder.queryParam(key, value);
            }
        });
        builder.queryParam("page", Math.max(0, page));
        return builder.build().encode().toUriString();
    }
}