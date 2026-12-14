package de.heinzdanner.produktkompass.openfoodfacts;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class OpenFoodFactsBrands {
    private OpenFoodFactsBrands() {}

    public record Entry(String tag, String displayName, boolean fromBrands) {}

    public static String canonicalTag(String value) {
        String text = OpenFoodFactsTags.stripLanguagePrefix(value.toLowerCase(Locale.ROOT));
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKD);
        StringBuilder result = new StringBuilder();
        boolean separator = false;
        for (int offset = 0; offset < normalized.length();) {
            int codePoint = normalized.codePointAt(offset);
            offset += Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                    || type == Character.COMBINING_SPACING_MARK) continue;
            if (Character.isLetterOrDigit(codePoint) || type == Character.LETTER_NUMBER
                    || type == Character.OTHER_NUMBER) {
                if (separator && !result.isEmpty()) result.append('-');
                result.appendCodePoint(codePoint);
                separator = false;
            } else {
                separator = true;
            }
        }
        return result.toString();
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
