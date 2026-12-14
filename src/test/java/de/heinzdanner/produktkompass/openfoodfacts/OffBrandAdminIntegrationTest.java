package de.heinzdanner.produktkompass.openfoodfacts;

import de.heinzdanner.produktkompass.audit.AuditLogRepository;
import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.BrandRepository;
import de.heinzdanner.produktkompass.product.Company;
import de.heinzdanner.produktkompass.product.CompanyRepository;
import de.heinzdanner.produktkompass.product.OffBrandMappingService;
import de.heinzdanner.produktkompass.product.OffBrandMappingSource;
import de.heinzdanner.produktkompass.product.OpenFoodFactsBrand;
import de.heinzdanner.produktkompass.product.OpenFoodFactsBrandRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;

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
class OffBrandAdminIntegrationTest {
    private static final String PATH = "/admin/off-brands";

    @Autowired WebApplicationContext context;
    @Autowired OpenFoodFactsImportBatchService importer;
    @Autowired OpenFoodFactsBrandRepository offBrands;
    @Autowired BrandRepository brands;
    @Autowired CompanyRepository companies;
    @Autowired AuditLogRepository audit;
    MockMvc mvc;
    Brand alpha;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        alpha = brands.save(new Brand("Adminfix Alpha", null));
        for (int index = 0; index < 3; index++) importRow("99887720" + index, "xx:adminfix-alpha");
        importRow("998877210", "xx:adminfix-zeta");
        importRow("998877211", "xx:adminfix-zeta");
        importRow("998877212", "xx:adminfix-eta");
        offBrands.flush();
    }

    @Test
    void pageFiltersSortsAndLinksToBrandCreation() throws Exception {
        assertThat(tags(page())).containsExactly("adminfix-alpha", "adminfix-zeta", "adminfix-eta");
        assertThat(tags(page("sort", "NAME"))).containsExactly("adminfix-alpha", "adminfix-eta", "adminfix-zeta");
        assertThat(tags(page("filter", "UNMAPPED"))).containsExactly("adminfix-zeta", "adminfix-eta");
        assertThat(tags(page("filter", "MAPPED"))).containsExactly("adminfix-alpha");
        assertThat(tags(page("filter", "AUTO"))).containsExactly("adminfix-alpha");
        assertThat(tags(page("brandId", alpha.getId().toString()))).containsExactly("adminfix-alpha");
        assertThat(tags(page("filter", "UNMAPPED", "minProducts", "2"))).containsExactly("adminfix-zeta");

        String html = mvc.perform(get(PATH).with(user("editor").roles("EDITOR")).param("query", "adminfix"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains("aria-current=\"page\">OFF-Marken</a>", "href=\"/admin/brands?create=true\"",
                "Neue Marke anlegen", "<code>adminfix-zeta</code>", ">automatisch</td>", ">Nicht zugeordnet</option>",
                "<label class=\"sr-only\" for=\"off-brand-0\"", "selected=\"selected\">Adminfix Alpha</option>",
                "Änderungen speichern", "_csrf");
        mvc.perform(get(PATH).with(user("editor").roles("EDITOR")).param("filter", "BOGUS"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).with(user("editor").roles("EDITOR")).param("page", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void batchSavesChangedRowsAsManualSkipsConflictsAndAudits() throws Exception {
        long auditBefore = audit.count();
        mvc.perform(post(PATH).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id("adminfix-zeta")).param("rows[0].original", "")
                        .param("rows[0].brandId", alpha.getId().toString())
                        .param("rows[1].id", id("adminfix-eta")).param("rows[1].original", alpha.getId().toString())
                        .param("rows[1].brandId", "")
                        .param("rows[2].id", id("adminfix-alpha")).param("rows[2].original", alpha.getId().toString())
                        .param("rows[2].brandId", alpha.getId().toString())
                        .param("query", "adminfix").param("filter", "UNMAPPED").param("sort", "NAME").param("page", "0"))
                .andExpect(redirectedUrl(PATH + "?query=adminfix&filter=UNMAPPED&sort=NAME&page=0"))
                .andExpect(flash().attribute("adminSuccess", "1 Änderung gespeichert."))
                .andExpect(flash().attribute("adminError",
                        "1 Zeile wurde inzwischen von jemand anderem geändert und nicht gespeichert."));
        offBrands.flush();
        assertThat(offBrand("adminfix-zeta").getBrand()).isEqualTo(alpha);
        assertThat(offBrand("adminfix-zeta").getMappingSource()).isEqualTo(OffBrandMappingSource.MANUAL);
        assertThat(offBrand("adminfix-eta").getBrand()).isNull();
        assertThat(offBrand("adminfix-alpha").getMappingSource()).isEqualTo(OffBrandMappingSource.AUTO);
        assertThat(audit.count()).isEqualTo(auditBefore + 1);
        assertThat(audit.findAll()).filteredOn(log -> "OffBrand".equals(log.getEntityName())
                        && "UPDATE".equals(log.getAction()))
                .singleElement().satisfies(log -> {
                    assertThat(log.getActor()).isEqualTo("editor");
                    assertThat(log.getEntityId()).isEqualTo(offBrand("adminfix-zeta").getId());
                });

        mvc.perform(post(PATH).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id("adminfix-alpha")).param("rows[0].original", alpha.getId().toString())
                        .param("rows[0].brandId", ""))
                .andExpect(redirectedUrl(PATH + "?page=0"));
        assertThat(offBrand("adminfix-alpha").getBrand()).isNull();
        assertThat(offBrand("adminfix-alpha").getMappingSource()).isEqualTo(OffBrandMappingSource.MANUAL);
    }

    @Test
    void administrationRejectsUnauthorizedCsrfAndInvalidRows() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().is3xxRedirection());
        mvc.perform(get(PATH).with(user("max").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get(PATH).with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(post(PATH).with(user("editor").roles("EDITOR"))
                        .param("rows[0].id", id("adminfix-zeta")).param("rows[0].brandId", alpha.getId().toString()))
                .andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(user("max").roles("USER")).with(csrf())
                        .param("rows[0].id", id("adminfix-zeta")).param("rows[0].brandId", alpha.getId().toString()))
                .andExpect(status().isForbidden());
        mvc.perform(post(PATH).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id("adminfix-zeta")).param("rows[0].brandId", Long.toString(Long.MAX_VALUE)))
                .andExpect(status().isBadRequest());
        mvc.perform(post(PATH).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].brandId", alpha.getId().toString()))
                .andExpect(status().isBadRequest());
        assertThat(offBrand("adminfix-zeta").getBrand()).isNull();
    }

    @Test
    void creatingBrandMapsExistingUnmappedOffBrandsButRenamingDoesNot() throws Exception {
        importRow("998877220", "xx:adminfix-gamma");
        importRow("998877221", "xx:adminfix-delta");
        mvc.perform(post("/admin/brands").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "Adminfix Gamma").param("description", ""))
                .andExpect(redirectedUrl("/admin/brands"))
                .andExpect(flash().attribute("adminSuccess", "Marke wurde angelegt. 1 OFF-Marke automatisch zugeordnet."))
                .andExpect(flash().attribute("adminSuccessLink", "Zuordnungen anzeigen"));
        var gamma = brand("Adminfix Gamma");
        assertThat(offBrand("adminfix-gamma").getBrand()).isEqualTo(gamma);
        assertThat(offBrand("adminfix-gamma").getMappingSource()).isEqualTo(OffBrandMappingSource.AUTO);
        assertThat(audit.findAll()).anySatisfy(log -> {
            assertThat(log.getAction()).isEqualTo("AUTO_MAP");
            assertThat(log.getEntityId()).isEqualTo(offBrand("adminfix-gamma").getId());
        });
        mvc.perform(post("/admin/brands").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "Adminfix Unrelated").param("description", ""))
                .andExpect(flash().attribute("adminSuccess", "Marke wurde angelegt."));
        var unrelated = brand("Adminfix Unrelated");
        mvc.perform(post("/admin/brands/" + unrelated.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "Adminfix Delta").param("description", ""))
                .andExpect(flash().attribute("adminSuccess", "Marke wurde aktualisiert."));
        assertThat(offBrand("adminfix-delta").getBrand()).isNull();
        assertThat(offBrand("adminfix-delta").getMappingSource()).isNull();
    }

    @Test
    void creationFlashLinksToTheMappingsOfTheNewBrand() throws Exception {
        importRow("998877230", "xx:adminfix-omega");
        var result = mvc.perform(post("/admin/brands").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "Adminfix Omega").param("description", ""))
                .andReturn();
        assertThat(result.getFlashMap().get("adminSuccessUrl"))
                .isEqualTo(PATH + "?brandId=" + brand("Adminfix Omega").getId());
    }

    @Test
    void deleteProtectionCoversMappedOffBrandsAndBrandsOfACompany() throws Exception {
        mvc.perform(post("/admin/brands/" + alpha.getId() + "/delete").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/brands/" + alpha.getId() + "/edit"))
                .andExpect(flash().attribute("adminError", "Marke wird noch in 1 OFF-Marken verwendet."))
                .andExpect(flash().attribute("adminErrorUrl", PATH + "?brandId=" + alpha.getId()))
                .andExpect(flash().attribute("adminErrorLink", "Zugeordnete OFF-Marken anzeigen"));
        assertThat(brands.findById(alpha.getId())).isPresent();

        var company = companies.save(new Company("Adminfix Company", null, null, null));
        var owned = new Brand("Adminfix Owned", null);
        owned.setCompany(company);
        brands.save(owned);
        mvc.perform(post("/admin/companies/" + company.getId() + "/delete").with(user("admin").roles("ADMIN"))
                        .with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/companies/" + company.getId() + "/edit"))
                .andExpect(flash().attribute("adminError", "Unternehmen wird noch in 1 Marken verwendet."))
                .andExpect(flash().attribute("adminErrorUrl", "/admin/brands"))
                .andExpect(flash().attribute("adminErrorLink", "Markenliste anzeigen"));
        assertThat(companies.findById(company.getId())).isPresent();
    }

    private List<String> tags(Page<OffBrandMappingService.Row> page) {
        return page.getContent().stream().map(OffBrandMappingService.Row::tag).toList();
    }

    @SuppressWarnings("unchecked")
    private Page<OffBrandMappingService.Row> page(String... parameters) throws Exception {
        MockHttpServletRequestBuilder request = get(PATH).with(user("editor").roles("EDITOR")).param("query", "adminfix");
        for (int index = 0; index < parameters.length; index += 2) request.param(parameters[index], parameters[index + 1]);
        return (Page<OffBrandMappingService.Row>) mvc.perform(request).andExpect(status().isOk()).andReturn()
                .getModelAndView().getModel().get("brandPage");
    }

    private OpenFoodFactsBrand offBrand(String tag) {
        return offBrands.findAllByCanonicalTagIn(List.of(tag)).getFirst();
    }

    private String id(String tag) {
        return offBrand(tag).getId().toString();
    }

    private Brand brand(String name) {
        return brands.findAll().stream().filter(brand -> brand.getName().equals(name)).findFirst().orElseThrow();
    }

    private void importRow(String barcode, String tags) {
        importer.importPage(List.of(OpenFoodFactsRecord.from(Map.of(
                "code", barcode, "product_name", "Adminfix product " + barcode, "brands_tags", tags))));
    }
}
