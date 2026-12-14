package de.heinzdanner.produktkompass.cart;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public record TagSearchView(String active, String query, String path, List<Parameter> parameters,
                            Set<String> visibleNeutral, boolean limited) {
    public static final int LIMIT = 150;
    public static final List<View> VIEWS = List.of(new View("labels", "Labels"),
            new View("brands", "Marken"), new View("companies", "Unternehmen"));

    public record View(String value, String name) {}
    public record Parameter(String name, String value) {}

    public static String validate(String value) {
        if (value == null) return "labels";
        if (VIEWS.stream().noneMatch(view -> view.value().equals(value))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ungültige Tag-Ansicht.");
        }
        return value;
    }

    public static TagSearchView of(String active, String query, String path, List<Parameter> parameters,
                                    List<CartTagCatalog.SelectedTag> options) {
        String filter = query == null ? "" : query;
        var terms = Arrays.stream(normalize(filter).split("\\s+")).filter(term -> !term.isEmpty()).toList();
        var inView = options.stream().filter(option -> option.state() == TagState.NEUTRAL)
                .map(CartTagCatalog.SelectedTag::tag).filter(tag -> tag.view().equals(active))
                .filter(tag -> terms.isEmpty() ? tag.offered() : tag.searchable()).toList();
        boolean limited = terms.isEmpty() && inView.size() > LIMIT;
        var matches = inView.stream().filter(tag -> {
            String text = normalize(tag.searchText());
            return terms.stream().allMatch(text::contains);
        });
        if (limited) {
            matches = matches.sorted(Comparator.comparingLong(CartTagCatalog.Tag::products).reversed()).limit(LIMIT);
        }
        return new TagSearchView(active, filter, path, parameters,
                matches.map(CartTagCatalog.Tag::key).collect(Collectors.toSet()), limited);
    }

    public List<View> viewOptions() {
        return VIEWS;
    }

    public int tagLimit() {
        return LIMIT;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.GERMAN).strip();
    }
}
