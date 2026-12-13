package de.heinzdanner.produktkompass.openfoodfacts;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * OFF labels that describe packaging, recycling, control bodies or quality management rather than
 * product properties a shopper filters by. Derived from the OFF labels present in the local import;
 * extend the sets below when new technical labels appear. Plain string checks only (no regular expressions).
 */
public final class TechnicalOffLabels {
    /** Recycling and disposal marks such as Grüner Punkt or Triman, plus purely technical markers. */
    static final Set<String> EXACT = Set.of(
            "green-dot", "point-vert", "triman", "gelber-sack", "trennen-für-die-umwelt",
            "glass-widely-recycled", "metal-recycles-forever", "recyclable", "recycle",
            "nutriscore", "haccp", "eac", "ce");

    /** Families of technical labels: regional Grüner Punkt variants, ISO norms, Nutri-Score grades. */
    static final List<String> PREFIXES = List.of("green-dot-", "iso-", "nutriscore-grade-");

    /** FSC licence numbers such as {@code fsc-c020428}; the general FSC labels stay visible. */
    private static final String FSC_LICENCE = "fsc-c";

    /** Material abbreviations used in recycling codes such as {@code 01-pet} or {@code 05 PP}. */
    static final Set<String> RECYCLING_MATERIALS = Set.of(
            "pet", "pete", "hdpe", "pe-hd", "pvc", "ldpe", "pe-ld", "pp", "ps", "other", "o", "pap", "alu", "gl", "c-pap");

    /** Middle part of organic control body codes such as {@code de-oko-001} or {@code es-eco-003-an}. */
    static final Set<String> CONTROL_BODY_MARKERS = Set.of("bio", "oko", "öko", "eco", "eko");

    private TechnicalOffLabels() {
    }

    public static boolean isTechnical(String canonicalTag) {
        String tag = normalize(canonicalTag);
        if (tag.isEmpty()) return false;
        if (EXACT.contains(tag) || RECYCLING_MATERIALS.contains(tag)) return true;
        for (String prefix : PREFIXES) {
            if (tag.startsWith(prefix)) return true;
        }
        return isFscLicence(tag) || isRecyclingCode(tag) || isControlBodyCode(tag);
    }

    private static boolean isFscLicence(String tag) {
        return tag.startsWith(FSC_LICENCE) && tag.length() > FSC_LICENCE.length()
                && Character.isDigit(tag.charAt(FSC_LICENCE.length()));
    }

    /** Lower case, language prefix removed, spaces and underscores as hyphens. */
    static String normalize(String canonicalTag) {
        if (canonicalTag == null) return "";
        String tag = canonicalTag.trim().toLowerCase(Locale.ROOT);
        int colon = tag.indexOf(':');
        if (colon >= 0) tag = tag.substring(colon + 1);
        return tag.replace(' ', '-').replace('_', '-').trim();
    }

    private static boolean isRecyclingCode(String tag) {
        int hyphen = tag.indexOf('-');
        if (hyphen < 1 || hyphen > 3 || !digitsOnly(tag.substring(0, hyphen))) return false;
        return RECYCLING_MATERIALS.contains(tag.substring(hyphen + 1));
    }

    private static boolean isControlBodyCode(String tag) {
        String[] parts = tag.split("-");
        return parts.length >= 3 && parts[0].length() == 2 && lettersOnly(parts[0])
                && CONTROL_BODY_MARKERS.contains(parts[1])
                && !parts[2].isEmpty() && Character.isDigit(parts[2].charAt(0));
    }

    private static boolean digitsOnly(String value) {
        return !value.isEmpty() && value.chars().allMatch(Character::isDigit);
    }

    private static boolean lettersOnly(String value) {
        return value.chars().allMatch(Character::isLetter);
    }
}
