package de.heinzdanner.produktkompass.product;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class ProductDeletionIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private CategoryRepository categories;
    @Autowired private SourceRepository sources;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    void productReferencedByUsersTagsAlternativesAndAssessmentsCanBeDeleted() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        Product target = new Product("000 deletable product", "Synthetic");
        target.setCategories(Set.of(categories.save(new Category("000 deletion category", null))));
        target.setSources(Set.of(sources.save(new Source("000 deletion source", "https://example.org/delete",
                null, null))));
        target = products.save(target);
        Product other = products.save(new Product("000 product with alternative", "Synthetic"));
        Product ownAlternative = products.save(new Product("000 alternative of deleted product", "Synthetic"));
        products.flush();
        long targetId = target.getId();
        long userId = jdbc.queryForObject("SELECT id FROM app_users WHERE username = 'max'", Long.class);

        jdbc.update("INSERT INTO app_user_favorites (user_id, product_id) VALUES (?, ?)", userId, targetId);
        jdbc.update("INSERT INTO user_tags (name, user_id) VALUES ('000 deletion tag', ?)", userId);
        long tagId = jdbc.queryForObject("SELECT id FROM user_tags WHERE name = '000 deletion tag'", Long.class);
        jdbc.update("INSERT INTO user_tag_products (user_tag_id, product_id) VALUES (?, ?)", tagId, targetId);
        jdbc.update("INSERT INTO product_alternatives (product_id, alternative_product_id) VALUES (?, ?)",
                other.getId(), targetId);
        jdbc.update("INSERT INTO product_alternatives (product_id, alternative_product_id) VALUES (?, ?)",
                targetId, ownAlternative.getId());
        jdbc.update("INSERT INTO editorial_assessments (product_id, assessment_type, label) "
                + "VALUES (?, 'ENVIRONMENTAL', 'Synthetic assessment')", targetId);
        jdbc.update("INSERT INTO cart_items (user_id, product_id, quantity) VALUES (?, ?, 2)", userId, targetId);
        jdbc.update("INSERT INTO product_labels (product_id, label) VALUES (?, 'VEGAN')", targetId);
        entityManager.flush();
        entityManager.clear();

        String edit = mvc.perform(get("/admin/products/" + targetId + "/edit").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(edit).contains("Es wird auch aus Favoriten, Tags, Einkaufslisten und");

        mvc.perform(post("/admin/products/" + targetId + "/delete").with(user("admin").roles("ADMIN"))
                        .with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attribute("adminSuccess", "Produkt wurde gelöscht."));
        entityManager.flush();

        assertThat(products.existsById(targetId)).isFalse();
        for (String sql : List.of(
                "SELECT COUNT(*) FROM app_user_favorites WHERE product_id = ?",
                "SELECT COUNT(*) FROM user_tag_products WHERE product_id = ?",
                "SELECT COUNT(*) FROM product_alternatives WHERE product_id = ? OR alternative_product_id = ?",
                "SELECT COUNT(*) FROM editorial_assessments WHERE product_id = ?",
                "SELECT COUNT(*) FROM cart_items WHERE product_id = ?",
                "SELECT COUNT(*) FROM product_labels WHERE product_id = ?",
                "SELECT COUNT(*) FROM product_categories WHERE product_id = ?",
                "SELECT COUNT(*) FROM product_sources WHERE product_id = ?")) {
            Object[] args = sql.contains(" OR ") ? new Object[]{targetId, targetId} : new Object[]{targetId};
            assertThat(jdbc.queryForObject(sql, Long.class, args)).as(sql).isZero();
        }
        assertThat(products.existsById(other.getId())).isTrue();
        assertThat(products.existsById(ownAlternative.getId())).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_tags WHERE id = ?", Long.class, tagId)).isOne();
    }
}
