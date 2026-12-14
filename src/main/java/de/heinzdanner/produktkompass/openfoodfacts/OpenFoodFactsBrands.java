package de.heinzdanner.produktkompass.openfoodfacts;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class OpenFoodFactsBrands {
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");

    private OpenFoodFactsBrands() {}

    public record Entry(String tag, String displayName, boolean fromBrands) {}

    public static String canonicalTag(String value) {
        String text = OpenFoodFactsTags.stripLanguagePrefix(value.toLowerCase(Locale.ROOT));
        String unaccented = ACCENTS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("");
        return SEPARATORS.matcher(unaccented).replaceAll("-").replaceAll("(^-|-$)", "");
    }

    public static List<Entry> entries(String brands, String brandTags) {
        Map<String, Entry> names = new LinkedHashMap<>();
        for (String name : OpenFoodFactsTags.split(brands)) {
            String tag = canonicalTag(name);
            if (!tag.isEmpty()) names.putIfAbsent(tag, new Entry(tag, name, true));
        }
        var tags = OpenFoodFactsTags.split(brandTags).stream()
                .map(OpenFoodFactsBrands::canonicalTag).filter(tag -> !tag.isEmpty()).distinct().toList();
        return tags.isEmpty() ? List.copyOf(names.values()) : tags.stream()
                .map(tag -> names.getOrDefault(tag, new Entry(tag, fallbackName(tag), false))).toList();
    }

    private static String fallbackName(String tag) {
        return tag.replace('-', ' ');
    }
}
