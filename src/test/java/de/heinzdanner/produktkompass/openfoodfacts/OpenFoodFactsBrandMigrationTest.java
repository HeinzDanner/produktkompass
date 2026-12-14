package de.heinzdanner.produktkompass.openfoodfacts;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenFoodFactsBrandMigrationTest {
    @Test
    void backfillsNormalizedTagsNamesAndProductLinksAndCascadesOffProductDeletion() throws Exception {
        String url = "jdbc:h2:mem:off-brand-migration-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").target("35").load().migrate();
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO products(id, name) VALUES (501, 'First'), (502, 'Second'), (503, 'Third'), (504, 'Empty')
                    """);
            statement.executeUpdate("""
                    INSERT INTO product_open_food_facts(product_id, barcode, last_imported_at, brand_tags, brands, brand_owner)
                    VALUES (501, '501', CURRENT_TIMESTAMP, 'XX:fiction-blanc, de:Fíction Blanc, ,xx:fallback-name', NULL, NULL),
                           (502, '502', CURRENT_TIMESTAMP, 'fr:fiction-blanc', 'Fíction Blanc', NULL),
                           (503, '503', CURRENT_TIMESTAMP, NULL, 'Only Text', NULL),
                           (504, '504', CURRENT_TIMESTAMP, NULL, NULL, 'Not a Brand')
                    """);
            var flyway = Flyway.configure().dataSource(url, "sa", "").target("37").load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(2);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            try (var rows = statement.executeQuery("""
                    SELECT canonical_tag, display_name, product_id FROM off_brands
                    JOIN product_off_brands ON off_brands.id = product_off_brands.brand_id
                    ORDER BY product_id, canonical_tag
                    """)) {
                var links = new ArrayList<String>();
                while (rows.next()) links.add(rows.getLong(3) + "|" + rows.getString(1) + "|" + rows.getString(2));
                assertThat(links).containsExactly("501|fallback-name|fallback name", "501|fiction-blanc|Fíction Blanc",
                        "502|fiction-blanc|Fíction Blanc", "503|only-text|Only Text");
            }
            assertThatThrownBy(() -> statement.executeUpdate(
                    "INSERT INTO off_brands(canonical_tag, display_name) VALUES ('fiction-blanc', 'Duplicate')"))
                    .isInstanceOf(SQLException.class);
            statement.executeUpdate("DELETE FROM product_open_food_facts WHERE product_id = 501");
            try (var rows = statement.executeQuery("SELECT COUNT(*) FROM product_off_brands WHERE product_id = 501")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isZero();
            }
        }
    }
}
