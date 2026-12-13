package de.heinzdanner.produktkompass.product;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;

/** Checks every incoming reference without loading products or removing assignments. */
@Service
public class MasterDataUsageService {

    private record Reference(String countSql, String label, String url) {
    }

    public enum Type {
        BRAND("Marke", "SELECT id FROM brands WHERE id = ? FOR UPDATE",
                "SELECT COUNT(*) FROM products WHERE brand_id = ?", "filterBrandId",
                List.of(new Reference("SELECT COUNT(*) FROM user_tag_brands WHERE brand_id = ?", "Nutzer-Tags", null))),
        COMPANY("Unternehmen", "SELECT id FROM companies WHERE id = ? FOR UPDATE",
                "SELECT COUNT(*) FROM products WHERE company_id = ?", "filterCompanyId",
                List.of(new Reference("SELECT COUNT(*) FROM companies WHERE parent_company_id = ?", "Tochterunternehmen", null))),
        CATEGORY("Kategorie", "SELECT id FROM categories WHERE id = ? FOR UPDATE",
                "SELECT COUNT(*) FROM product_categories WHERE category_id = ?", "filterCategoryId",
                List.of(new Reference("SELECT COUNT(*) FROM categories WHERE parent_category_id = ?", "Unterkategorien", null),
                        new Reference("SELECT COUNT(*) FROM off_category_mappings WHERE category_id = ?", "OFF-Zuordnungen", "/admin/category-mappings"))),
        SOURCE("Quelle", "SELECT id FROM sources WHERE id = ? FOR UPDATE",
                "SELECT COUNT(*) FROM product_sources WHERE source_id = ?", "filterSourceId",
                List.of(new Reference("SELECT COUNT(*) FROM editorial_assessments WHERE source_id = ?", "redaktionellen Bewertungen", null)));

        private final String singular;
        private final String lockSql;
        private final String productCountSql;
        private final String filter;
        private final List<Reference> references;

        Type(String singular, String lockSql, String productCountSql,
             String filter, List<Reference> references) {
            this.singular = singular;
            this.lockSql = lockSql;
            this.productCountSql = productCountSql;
            this.filter = filter;
            this.references = references;
        }
    }

    private final JdbcTemplate jdbc;

    public MasterDataUsageService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Called inside the deleting service's transaction; the lock prevents new concurrent references. */
    public void requireUnused(Type type, Long id) {
        jdbc.queryForList(type.lockSql, Long.class, id);
        long products = count(type.productCountSql, id);
        if (products > 0) {
            String url = UriComponentsBuilder.fromPath("/admin/products")
                    .queryParam(type.filter, id).build().toUriString();
            throw new MasterDataInUseException(type.singular + " ist noch " + products + " Produkten zugeordnet.",
                    url, "Zugeordnete Produkte anzeigen");
        }
        for (Reference reference : type.references) {
            long uses = count(reference.countSql(), id);
            if (uses > 0) {
                throw new MasterDataInUseException(type.singular + " wird noch in " + uses + " "
                        + reference.label() + " verwendet.", reference.url(),
                        reference.url() == null ? null : "OFF-Zuordnungen anzeigen");
            }
        }
    }

    private long count(String sql, Long id) {
        return jdbc.queryForObject(sql, Long.class, id);
    }
}
