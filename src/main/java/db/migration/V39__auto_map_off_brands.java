package db.migration;

import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsBrands;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Stores the former implicit name match between editorial and OFF brands as an AUTO mapping. */
public class V39__auto_map_off_brands extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        var connection = context.getConnection();
        Map<String, Long> unique = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        try (var statement = connection.createStatement();
             var brands = statement.executeQuery("SELECT id, name FROM brands ORDER BY id")) {
            while (brands.next()) {
                String tag = OpenFoodFactsBrands.canonicalTag(brands.getString("name"));
                if (tag.isEmpty() || ambiguous.contains(tag)) continue;
                if (unique.putIfAbsent(tag, brands.getLong("id")) != null) {
                    unique.remove(tag);
                    ambiguous.add(tag);
                }
            }
        }
        try (var update = connection.prepareStatement("""
                UPDATE off_brands SET brand_id = ?, mapping_source = 'AUTO'
                WHERE canonical_tag = ? AND brand_id IS NULL
                """)) {
            for (var entry : unique.entrySet()) {
                update.setLong(1, entry.getValue());
                update.setString(2, entry.getKey());
                update.addBatch();
            }
            update.executeBatch();
        }
    }
}
