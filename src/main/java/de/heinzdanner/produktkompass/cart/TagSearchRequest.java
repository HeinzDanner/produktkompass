package de.heinzdanner.produktkompass.cart;

import org.springframework.http.HttpStatus;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

public record TagSearchRequest(List<String> preferred, List<String> excluded, List<String> neutral) {
    public static boolean explicit(MultiValueMap<String, String> parameters) {
        return parameters.containsKey("tagsExplicit") || parameters.containsKey("preferred")
                || parameters.containsKey("excluded") || usesSelects(parameters);
    }

    public static TagSearchRequest from(List<String> preferred, List<String> excluded,
                                        MultiValueMap<String, String> parameters) {
        if (!usesSelects(parameters)) return new TagSearchRequest(preferred, excluded, List.of());
        if (parameters.containsKey("preferred") || parameters.containsKey("excluded")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tag-Zustände nicht gleichzeitig in beiden Formaten angeben.");
        }
        var plus = new ArrayList<String>();
        var minus = new ArrayList<String>();
        var neutral = new ArrayList<String>();
        parameters.forEach((name, values) -> {
            if (!name.startsWith("tag.")) return;
            for (String value : values) {
                TagState state;
                try {
                    state = TagState.fromValue(value);
                } catch (IllegalArgumentException exception) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ungültiger Tag-Zustand.", exception);
                }
                String key = name.substring("tag.".length());
                switch (state) {
                    case PREFERRED -> plus.add(key);
                    case EXCLUDED -> minus.add(key);
                    case NEUTRAL -> neutral.add(key);
                }
            }
        });
        return new TagSearchRequest(plus, minus, neutral);
    }

    private static boolean usesSelects(MultiValueMap<String, String> parameters) {
        return parameters.keySet().stream().anyMatch(key -> key.startsWith("tag."));
    }
}
