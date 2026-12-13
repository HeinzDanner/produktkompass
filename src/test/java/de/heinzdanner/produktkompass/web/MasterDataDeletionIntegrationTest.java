package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class MasterDataDeletionIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private BrandRepository brands;
    @Autowired private CompanyRepository companies;
    @Autowired private CategoryRepository categories;
    @Autowired private SourceRepository sources;
    @Autowired private JdbcTemplate jdbc;
    private MockMvc mvc;
    private Brand brand;
    private Company company;
    private Category category;
    private Source source;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        brand = brands.saveAndFlush(new Brand("000 deletion brand", null));
        company = companies.saveAndFlush(new Company("000 deletion company", null, null, null));
        category = categories.saveAndFlush(new Category("000 deletion category", null));
        source = sources.saveAndFlush(new Source("000 deletion source", "https://example.org/source", null, null));
    }

    @ParameterizedTest
    @EnumSource(MasterDataUsageService.Type.class)
    void unusedEntriesRequireConfirmationAndDeleteFromEditPage(MasterDataUsageService.Type type) throws Exception {
        String path = path(type);
        String edit = mvc.perform(get(path + "/edit").with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(edit).contains("action=\"" + path + "/delete\"", "name=\"confirm\" value=\"true\" required",
                "Ja, endgültig löschen", "name=\"_csrf\"");
        String list = mvc.perform(get("/admin/" + key(type)).with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain("/delete\"", ">Löschen</button>");
        for (String confirm : new String[]{"", "false"}) {
            mvc.perform(post(path + "/delete").with(user("editor").roles("EDITOR")).with(csrf()).param("confirm", confirm))
                    .andExpect(redirectedUrl(path + "/edit"))
                    .andExpect(flash().attributeExists("adminError"));
        }
        mvc.perform(post(path + "/delete").with(user("editor").roles("EDITOR")).with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/" + key(type)))
                .andExpect(flash().attributeExists("adminSuccess"));
        products.flush();
        assertThat(count(type)).isZero();
    }

    @ParameterizedTest
    @EnumSource(MasterDataUsageService.Type.class)
    void assignedEntriesKeepProductsAndGiveExactLinkAlsoProtectedInApi(MasterDataUsageService.Type type) throws Exception {
        for (int i = 0; i < 12; i++) {
            Product product = new Product("000 deletion assigned " + i, null);
            product.setBrand(brand);
            product.setCompany(company);
            product.setCategories(Set.of(category));
            product.setSources(Set.of(source));
            products.save(product);
        }
        products.flush();
        String filter = "filter" + switch (type) {
            case BRAND -> "Brand";
            case COMPANY -> "Company";
            case CATEGORY -> "Category";
            case SOURCE -> "Source";
        } + "Id";
        String link = "/admin/products?" + filter + "=" + id(type);
        var result = mvc.perform(post(path(type) + "/delete").with(user("editor").roles("EDITOR"))
                        .with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl(path(type) + "/edit"))
                .andExpect(flash().attribute("adminErrorUrl", link))
                .andExpect(flash().attribute("adminError", label(type) + " ist noch 12 Produkten zugeordnet."))
                .andReturn();
        String html = mvc.perform(get(path(type) + "/edit").with(user("editor").roles("EDITOR"))
                        .flashAttrs(result.getFlashMap()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("href=\"" + link + "\"", "Zugeordnete Produkte anzeigen");
        var list = mvc.perform(get(link).with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn();
        assertThat(((org.springframework.data.domain.Page<?>) list.getModelAndView().getModel().get("productPage"))
                .getTotalElements()).isEqualTo(12);
        mvc.perform(delete("/api/v1/" + key(type) + "/" + id(type)).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict());
        assertThat(count(type)).isOne();
    }

    @Test
    void tagsHierarchyAndAssessmentReferencesAlsoPreventDeletion() throws Exception {
        long owner = jdbc.queryForObject("SELECT id FROM app_users WHERE username = 'max'", Long.class);
        jdbc.update("INSERT INTO user_tags (name, user_id) VALUES ('000 master deletion tag', ?)", owner);
        long tag = jdbc.queryForObject("SELECT id FROM user_tags WHERE name = '000 master deletion tag'", Long.class);
        jdbc.update("INSERT INTO user_tag_brands (user_tag_id, brand_id) VALUES (?, ?)", tag, brand.getId());
        jdbc.update("INSERT INTO companies (name, parent_company_id) VALUES ('000 child company', ?)", company.getId());
        jdbc.update("INSERT INTO categories (name, parent_category_id) VALUES ('000 child category', ?)", category.getId());
        Product product = products.saveAndFlush(new Product("000 assessment product", null));
        jdbc.update("INSERT INTO editorial_assessments (product_id, source_id, assessment_type, label) "
                + "VALUES (?, ?, 'ENVIRONMENTAL', 'Synthetic')", product.getId(), source.getId());
        for (var entry : Map.of(MasterDataUsageService.Type.BRAND, "Nutzer-Tags",
                MasterDataUsageService.Type.COMPANY, "Tochterunternehmen",
                MasterDataUsageService.Type.CATEGORY, "Unterkategorien",
                MasterDataUsageService.Type.SOURCE, "redaktionellen Bewertungen").entrySet()) {
            mvc.perform(post(path(entry.getKey()) + "/delete").with(user("editor").roles("EDITOR"))
                            .with(csrf()).param("confirm", "true"))
                    .andExpect(redirectedUrl(path(entry.getKey()) + "/edit"))
                    .andExpect(flash().attribute("adminError", org.hamcrest.Matchers.containsString(entry.getValue())));
            assertThat(count(entry.getKey())).isOne();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_tag_brands WHERE brand_id = ?", Long.class, brand.getId())).isOne();
    }

    @Test
    void offMappingsAreKeptWithoutChangingDatabaseCascade() throws Exception {
        jdbc.update("INSERT INTO off_category_mappings (off_value, category_id) VALUES ('en:synthetic-delete', ?)", category.getId());
        mvc.perform(post(path(MasterDataUsageService.Type.CATEGORY) + "/delete").with(user("editor").roles("EDITOR"))
                        .with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl(path(MasterDataUsageService.Type.CATEGORY) + "/edit"))
                .andExpect(flash().attribute("adminErrorUrl", "/admin/category-mappings"))
                .andExpect(flash().attribute("adminError", org.hamcrest.Matchers.containsString("OFF-Zuordnungen")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM off_category_mappings WHERE category_id = ?",
                Long.class, category.getId())).isOne();
        mvc.perform(delete("/api/v1/categories/" + category.getId()).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict());
        assertThat(categories.existsById(category.getId())).isTrue();
    }

    @Test
    void rightsAndCsrfRemainRequired() throws Exception {
        String path = path(MasterDataUsageService.Type.BRAND) + "/delete";
        mvc.perform(post(path).with(user("member").roles("USER")).with(csrf()).param("confirm", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).with(user("editor").roles("EDITOR")).param("confirm", "true"))
                .andExpect(status().isForbidden());
        assertThat(brands.existsById(brand.getId())).isTrue();
    }

    private long count(MasterDataUsageService.Type type) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + key(type) + " WHERE id = ?", Long.class, id(type));
    }

    private String path(MasterDataUsageService.Type type) {
        return "/admin/" + key(type) + "/" + id(type);
    }

    private long id(MasterDataUsageService.Type type) {
        return switch (type) {
            case BRAND -> brand.getId();
            case COMPANY -> company.getId();
            case CATEGORY -> category.getId();
            case SOURCE -> source.getId();
        };
    }

    private static String key(MasterDataUsageService.Type type) {
        return switch (type) {
            case BRAND -> "brands";
            case COMPANY -> "companies";
            case CATEGORY -> "categories";
            case SOURCE -> "sources";
        };
    }

    private static String label(MasterDataUsageService.Type type) {
        return switch (type) {
            case BRAND -> "Marke";
            case COMPANY -> "Unternehmen";
            case CATEGORY -> "Kategorie";
            case SOURCE -> "Quelle";
        };
    }
}
