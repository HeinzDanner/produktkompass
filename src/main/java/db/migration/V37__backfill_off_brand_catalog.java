package db.migration;

import de.heinzdanner.produktkompass.openfoodfacts.OpenFoodFactsBrands;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class V37__backfill_off_brand_catalog extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        var connection = context.getConnection();
        Map<String, Long> ids = new HashMap<>();
        Set<String> named = new HashSet<>();
        try (var rows = connection.createStatement();
             var products = rows.executeQuery("""
                     SELECT product_id, brands, brand_tags FROM product_open_food_facts ORDER BY product_id
                     """);
             var insertBrand = connection.prepareStatement(
                     "INSERT INTO off_brands(canonical_tag, display_name) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS);
             var updateName = connection.prepareStatement("UPDATE off_brands SET display_name = ? WHERE id = ?");
             var insertLink = connection.prepareStatement(
                     "INSERT INTO product_off_brands(product_id, brand_id) VALUES (?, ?)")) {
            int pending = 0;
            while (products.next()) {
                for (var entry : OpenFoodFactsBrands.entries(products.getString("brands"),
                        products.getString("brand_tags"))) {
                    Long id = ids.get(entry.tag());
                    boolean firstName = entry.fromBrands() && named.add(entry.tag());
                    if (id == null) {
                        insertBrand.setString(1, entry.tag());
                        insertBrand.setString(2, entry.displayName());
                        insertBrand.executeUpdate();
                        try (var keys = insertBrand.getGeneratedKeys()) {
                            if (!keys.next()) throw new IllegalStateException("Missing OFF brand catalog ID");
                            id = keys.getLong(1);
                        }
                        ids.put(entry.tag(), id);
                    } else if (firstName) {
                        updateName.setString(1, entry.displayName());
                        updateName.setLong(2, id);
                        updateName.executeUpdate();
                    }
                    insertLink.setLong(1, products.getLong("product_id"));
                    insertLink.setLong(2, id);
                    insertLink.addBatch();
                    if (++pending == 100) {
                        insertLink.executeBatch();
                        pending = 0;
                    }
                }
            }
            if (pending > 0) insertLink.executeBatch();
        }
    }
}
