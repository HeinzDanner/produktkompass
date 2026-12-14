package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.OffCategoryMappingService;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductQualityFilter;
import de.heinzdanner.produktkompass.product.ProductRepository;
import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.report.ProductReportRequest;
import de.heinzdanner.produktkompass.report.ProductReportService;
import de.heinzdanner.produktkompass.report.ReportStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class AdminOverviewIntegrationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private ProductReportService reports;
    @Autowired private OffCategoryMappingService mappings;
    @Autowired private de.heinzdanner.produktkompass.product.OffBrandMappingService offBrandMappings;
    @MockitoSpyBean private ProductService productService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void overviewShowsCountsLinkingToFilteredListsWithoutLoadingProducts() throws Exception {
        Map<String, AdminController.AdminTile> before = tiles("ADMIN");
        Product product = products.saveAndFlush(new Product("000 overview gap product", null));
        var request = new ProductReportRequest();
        request.setDescription("Synthetic test report");
        reports.submit(product.getId(), request);

        Map<String, AdminController.AdminTile> after = tiles("EDITOR");
        for (String label : List.of("Produkte gesamt", "Ohne Marke", "Ohne Unternehmen", "Ohne Kategorie",
                "Ohne Quellen", "Offene Meldungen")) {
            assertThat(after.get(label).count()).as(label).isEqualTo(before.get(label).count() + 1);
        }
        assertThat(after.get("Quelle ohne Prüfdatum").count()).isEqualTo(before.get("Quelle ohne Prüfdatum").count());
        assertThat(after.get("Produkte gesamt").count()).isEqualTo(products.count());
        assertThat(after.get("Offene Meldungen").count()).isEqualTo(reports.countByStatus(ReportStatus.OPEN));
        assertThat(after.get("Nicht zugeordnete OFF-Kategorien").count()).isEqualTo(mappings.countUnmapped());

        assertThat(after.values()).extracting(AdminController.AdminTile::url).containsExactly(
                "/admin/products",
                "/admin/products?quality=MISSING_BRAND",
                "/admin/products?quality=MISSING_COMPANY",
                "/admin/products?quality=MISSING_CATEGORY",
                "/admin/products?quality=MISSING_SOURCES",
                "/admin/products?quality=MISSING_REVIEW_DATE",
                "/admin/reports?status=OPEN",
                "/admin/category-mappings?unmappedOnly=true",
                "/admin/off-brands?filter=UNMAPPED&minProducts=" + offBrandMappings.getMinProducts());
        assertThat(after.get("Nicht zugeordnete OFF-Marken (ab " + offBrandMappings.getMinProducts() + " Produkten)")
                .count()).isEqualTo(offBrandMappings.unmappedCount());
        verify(productService, never()).getAllProducts();
        verify(productService, never()).getAdminProductPage(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(ProductQualityFilter.class),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void overviewHasNoWarningBoxAndSubNavigationRespectsRoles() throws Exception {
        String admin = html("ADMIN");
        assertThat(admin).contains("href=\"/admin/products?quality=MISSING_SOURCES\"", "class=\"admin-tiles\"",
                        "aria-label=\"Admin-Bereich\"", "href=\"/admin\" aria-current=\"page\">Übersicht</a>",
                        "href=\"/admin/users\"", "href=\"/admin/brands\"", "href=\"/admin/companies\"",
                        "href=\"/admin/categories\"", "href=\"/admin/sources\"", "href=\"/admin/reports\"",
                        "href=\"/admin/category-mappings\"", "href=\"/admin/retailer-catalog\"",
                        "href=\"/admin/audit-log\"")
                .doesNotContain("Datenqualitätswarnungen", "#product-editor");

        String editor = html("EDITOR");
        assertThat(editor).contains("href=\"/admin/audit-log\"").doesNotContain("href=\"/admin/users\"");
        String editorPage = mvc.perform(get("/admin/audit-log").with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(editorPage).contains("aria-current=\"page\">Audit-Log</a>").doesNotContain("href=\"/admin/users\"");
        mvc.perform(get("/admin/users").with(user("editor").roles("EDITOR"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin").with(user("max").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin")).andExpect(status().is3xxRedirection());
    }

    @SuppressWarnings("unchecked")
    private Map<String, AdminController.AdminTile> tiles(String role) throws Exception {
        var model = mvc.perform(get("/admin").with(user("staff").roles(role)))
                .andExpect(status().isOk()).andReturn().getModelAndView().getModel();
        return ((List<AdminController.AdminTile>) model.get("tiles")).stream()
                .collect(Collectors.toMap(AdminController.AdminTile::label, tile -> tile,
                        (a, b) -> a, java.util.LinkedHashMap::new));
    }

    private String html(String role) throws Exception {
        return mvc.perform(get("/admin").with(user("staff").roles(role)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}