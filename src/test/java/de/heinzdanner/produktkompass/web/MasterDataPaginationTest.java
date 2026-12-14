package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.*;
import de.heinzdanner.produktkompass.product.dto.LookupOption;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.query.fail_on_pagination_over_collection_fetch=true")
@Transactional
class MasterDataPaginationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private BrandRepository brands;
    @Autowired private CategoryRepository categories;
    @Autowired private CompanyRepository companies;
    @Autowired private SourceRepository sources;
    @Autowired private ProductRepository products;
    @MockitoSpyBean private BrandService brandService;
    @MockitoSpyBean private CategoryService categoryService;
    @MockitoSpyBean private CompanyService companyService;
    @MockitoSpyBean private SourceService sourceService;

    private MockMvc mvc;
    private final List<Brand> brandFixtures = new ArrayList<>();
    private final List<Category> categoryFixtures = new ArrayList<>();
    private final List<Company> companyFixtures = new ArrayList<>();
    private final List<Source> sourceFixtures = new ArrayList<>();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (int i = 0; i < 25; i++) {
            String name = "000 lookup %02d".formatted(i);
            brandFixtures.add(brands.save(new Brand(name, "")));
            categoryFixtures.add(categories.save(new Category(name, "")));
            companyFixtures.add(companies.save(new Company(name, "", "", "")));
            sourceFixtures.add(sources.save(new Source(name, "https://example.org/" + i, "", null)));
        }
        brands.flush();
    }

    @Test
    void allMasterApisReturnStableBoundedSearchPages() throws Exception {
        for (String endpoint : List.of("brands", "categories", "companies", "sources")) {
            mvc.perform(get("/api/v1/" + endpoint).param("query", "000 LOOKUP").param("page", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(5))
                    .andExpect(jsonPath("$.page").value(1))
                    .andExpect(jsonPath("$.size").value(20))
                    .andExpect(jsonPath("$.totalElements").value(25))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.hasPrevious").value(true))
                    .andExpect(jsonPath("$.hasNext").value(false));
            mvc.perform(get("/api/v1/" + endpoint).param("query", "000 lookup").param("page", "-1").param("size", "500"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/api/v1/" + endpoint).param("query", "000 lookup").param("page", "99"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(0));
            mvc.perform(get("/api/v1/" + endpoint).param("query", "000 lookup").param("size", "0"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void searchTreatsSqlWildcardsLiterallyAndUsesIdTieBreak() {
        Source first = sources.save(new Source("literal %_!", "https://example.org/first", "", null));
        Source second = sources.save(new Source("literal %_!", "https://example.org/second", "", null));
        sources.flush();
        assertThat(sourceService.getSourcePage("%_!", 0, 1).getContent()).extracting(Source::getId)
                .containsExactly(first.getId());
        assertThat(sourceService.getSourcePage("%_!", 1, 1).getContent()).extracting(Source::getId)
                .containsExactly(second.getId());
        assertThat(brandService.getBrandPage("does not exist", 0, 20)).isEmpty();
    }

    @Test
    void publicSearchKeepsOffPageCategorySelectionWithoutFullLoads() throws Exception {
        var selectedBrand = brandFixtures.getLast().getId();
        var selectedCategory = categoryFixtures.getLast().getId();
        var result = mvc.perform(get("/products").param("brandId", selectedBrand.toString())
                        .param("categoryId", selectedCategory.toString()))
                .andExpect(status().isOk()).andReturn();
        assertOptions(result.getModelAndView().getModel().get("brands"), selectedBrand);
        assertOptions(result.getModelAndView().getModel().get("categories"), selectedCategory);
        assertThat(result.getResponse().getContentAsString().replaceAll("\\s+", " "))
                .contains("data-guest-search",
                        "value=\"" + selectedCategory + "\" selected=\"selected\"")
                .doesNotContain("<select id=\"brandId\"", "lookup-picker.js");
        verifyNoFullLoads();
    }

    @Test
    void masterDataPagesSearchAndPaginateIndependently() throws Exception {
        for (String key : List.of("brands", "categories", "companies", "sources")) {
            var result = mvc.perform(get("/admin/" + key).with(user("editor").roles("EDITOR"))
                            .param("query", "000 lookup").param("page", "1"))
                    .andExpect(status().isOk()).andReturn();
            var model = result.getModelAndView().getModel();
            assertThat(result.getModelAndView().getViewName()).isEqualTo("admin-master-data");
            Page<?> page = (Page<?>) model.get("items");
            assertThat(page.getContent()).hasSize(5);
            assertThat(page.getTotalElements()).isEqualTo(25);
            assertThat(model.get("previousUrl")).isEqualTo("/admin/" + key + "?query=000%20lookup&page=0");
            String html = result.getResponse().getContentAsString().replaceAll("\\s+", " ");
            assertThat(html).contains("<details class=\"admin-create\">", "<summary>",
                    "action=\"/admin/" + key + "\" method=\"post\"", "method=\"get\" action=\"/admin/" + key + "\"",
                    "<label for=\"masterQuery\"", "aria-current=\"page\"", "000 lookup 24",
                    "href=\"/admin/" + key + "?query=000%20lookup&amp;page=0\">Zurück</a>",
                    "Seite 2 von 2")
                    .doesNotContain("<details class=\"admin-create\" open", "<strong>000 lookup 00<");
            mvc.perform(get("/admin/" + key).with(user("admin").roles("ADMIN")).param("page", "-1"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/admin/" + key).with(user("admin").roles("ADMIN")).param("page", "wrong"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/admin/" + key).with(user("max").roles("USER")))
                    .andExpect(status().isForbidden());
        }
        verifyNoFullLoads();
    }

    @Test
    void masterDataCreationRedirectsToListOrOpensFormOnErrors() throws Exception {
        var invalid = mvc.perform(post("/admin/brands").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", ""))
                .andExpect(status().isOk()).andReturn();
        assertThat(invalid.getModelAndView().getViewName()).isEqualTo("admin-master-data");
        assertThat(invalid.getResponse().getContentAsString())
                .contains("<details class=\"admin-create\" open=\"open\">", "field-error");

        mvc.perform(post("/admin/brands").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "000 new brand"))
                .andExpect(redirectedUrl("/admin/brands"));
        mvc.perform(post("/admin/categories").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "000 new category"))
                .andExpect(redirectedUrl("/admin/categories"));
        mvc.perform(post("/admin/companies").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "000 new company"))
                .andExpect(redirectedUrl("/admin/companies"));
        mvc.perform(post("/admin/sources").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("title", "000 new source").param("url", "https://example.org/new"))
                .andExpect(redirectedUrl("/admin/sources"));
    }

    @Test
    void masterDataUpdateAndDeleteRedirectToTheirListPages() throws Exception {
        var brand = brandFixtures.getFirst();
        var company = companyFixtures.getFirst();
        mvc.perform(post("/admin/brands/" + brand.getId()).with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "000 renamed brand"))
                .andExpect(redirectedUrl("/admin/brands"))
                .andExpect(flash().attribute("adminSuccess", "Marke wurde aktualisiert."));
        mvc.perform(post("/admin/companies/" + company.getId()).with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", ""))
                .andExpect(status().isOk())
                .andExpect(view().name("admin-company-edit"));
        mvc.perform(get("/admin/categories/999999/edit").with(user("admin").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/categories"))
                .andExpect(flash().attribute("adminError", "Kategorie wurde nicht gefunden."));
        String edit = mvc.perform(get("/admin/sources/" + sourceFixtures.getFirst().getId() + "/edit")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(edit).contains("id=\"sourceTitle\"", "href=\"/admin/sources\"",
                "action=\"/admin/sources/" + sourceFixtures.getFirst().getId() + "\"");
        mvc.perform(post("/admin/sources/" + sourceFixtures.getFirst().getId() + "/delete")
                        .with(user("editor").roles("EDITOR")).with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/sources"))
                .andExpect(flash().attribute("adminSuccess", "Quelle wurde gelöscht."));
        mvc.perform(post("/admin/sources/999999/delete").with(user("admin").roles("ADMIN")).with(csrf()).param("confirm", "true"))
                .andExpect(redirectedUrl("/admin/sources"))
                .andExpect(flash().attribute("adminError", "Quelle wurde nicht gefunden."));
    }

    @Test
    void invalidCreationPreservesOffPageSelections() throws Exception {
        var result = mvc.perform(post("/admin/products").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "")
                        .param("brandId", brandFixtures.getLast().getId().toString())
                        .param("companyId", companyFixtures.getLast().getId().toString())
                        .param("categoryIds", categoryFixtures.getLast().getId().toString())
                        .param("sourceIds", sourceFixtures.getLast().getId().toString()))
                .andExpect(status().isOk()).andReturn();
        var model = result.getModelAndView().getModel();
        assertOptions(model.get("brandOptions"), brandFixtures.getLast().getId());
        assertOptions(model.get("companyOptions"), companyFixtures.getLast().getId());
        assertOptions(model.get("categoryOptions"), categoryFixtures.getLast().getId());
        assertOptions(model.get("sourceOptions"), sourceFixtures.getLast().getId());
        assertThat(result.getResponse().getContentAsString())
                .contains("value=\"" + brandFixtures.getLast().getId() + "\" selected=\"selected\"",
                        "value=\"" + sourceFixtures.getLast().getId() + "\" selected=\"selected\"", "lookup-picker.js");
        verifyNoFullLoads();
    }

    @Test
    void selectedOptionsAreNeverTruncatedAndUnavailableIdsAreRetained() {
        List<Long> selected = brandFixtures.stream().map(Brand::getId).toList();
        assertThat(brandService.getBrandOptions(selected)).extracting(LookupOption::id).containsAll(selected);
        assertThat(brandService.getBrandOptions(List.of(Long.MAX_VALUE))).hasSize(21)
                .anySatisfy(option -> {
                    assertThat(option.id()).isEqualTo(Long.MAX_VALUE);
                    assertThat(option.name()).contains("Nicht verfügbar");
                });
    }

    @Test
    void editAndInvalidUpdateKeepAllSelectedMasterDataOutsideInitialPages() throws Exception {
        Product product = new Product("Lookup edit fixture", "");
        product.setBrand(brandFixtures.getLast());
        product.setCompany(companyFixtures.getLast());
        product.setCategories(new java.util.HashSet<>(java.util.Set.of(categoryFixtures.getLast())));
        product.setSources(new java.util.HashSet<>(java.util.Set.of(sourceFixtures.getLast())));
        products.saveAndFlush(product);
        var edit = mvc.perform(get("/admin/products/" + product.getId() + "/edit")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn();
        var model = edit.getModelAndView().getModel();
        assertOptions(model.get("brandOptions"), brandFixtures.getLast().getId());
        assertOptions(model.get("companyOptions"), companyFixtures.getLast().getId());
        assertOptions(model.get("categoryOptions"), categoryFixtures.getLast().getId());
        assertOptions(model.get("sourceOptions"), sourceFixtures.getLast().getId());
        var invalid = mvc.perform(post("/admin/products/" + product.getId())
                        .with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "")
                        .param("brandId", brandFixtures.getLast().getId().toString())
                        .param("companyId", companyFixtures.getLast().getId().toString())
                        .param("categoryIds", categoryFixtures.getLast().getId().toString())
                        .param("sourceIds", sourceFixtures.getLast().getId().toString()))
                .andExpect(status().isOk()).andReturn();
        assertThat(invalid.getModelAndView().getViewName()).isEqualTo("admin-product-edit");
        assertOptions(invalid.getModelAndView().getModel().get("sourceOptions"), sourceFixtures.getLast().getId());
        assertThat(invalid.getResponse().getContentAsString())
                .contains("value=\"" + sourceFixtures.getLast().getId() + "\" selected=\"selected\"");
        verifyNoFullLoads();
    }

    @SuppressWarnings("unchecked")
    private void assertOptions(Object options, Long selectedId) {
        assertThat((List<LookupOption>) options).hasSizeLessThanOrEqualTo(21)
                .extracting(LookupOption::id).contains(selectedId);
    }

    private void verifyNoFullLoads() {
        verify(brandService, never()).getAllBrands();
        verify(categoryService, never()).getAllCategories();
        verify(companyService, never()).getAllCompanies();
        verify(sourceService, never()).getAllSources();
    }
}
