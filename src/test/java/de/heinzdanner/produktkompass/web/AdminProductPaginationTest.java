package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.BrandRepository;
import de.heinzdanner.produktkompass.product.Category;
import de.heinzdanner.produktkompass.product.CategoryRepository;
import de.heinzdanner.produktkompass.product.Company;
import de.heinzdanner.produktkompass.product.CompanyRepository;
import de.heinzdanner.produktkompass.product.OpenFoodFactsData;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductRepository;
import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.product.Source;
import de.heinzdanner.produktkompass.product.SourceRepository;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.query.fail_on_pagination_over_collection_fetch=true")
@Transactional
class AdminProductPaginationTest {

    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private SourceRepository sources;
    @Autowired private BrandRepository brands;
    @Autowired private CompanyRepository companies;
    @Autowired private CategoryRepository categories;
    @MockitoSpyBean private ProductService service;

    private MockMvc mvc;
    private List<Product> fixtures;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        fixtures = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            fixtures.add(products.save(new Product("000 admin page %02d".formatted(i), "Test")));
        }
        products.flush();
        clearInvocations(service);
    }

    @Test
    void productListIsAvailableToAdminsAndEditorsWithoutDeleteButtons() throws Exception {
        for (String role : List.of("ADMIN", "EDITOR")) {
            var result = mvc.perform(get("/admin/products").param("query", "000 admin page")
                            .param("size", "2").with(user("staff").roles(role)))
                    .andExpect(status().isOk()).andReturn();
            assertThat(result.getModelAndView().getViewName()).isEqualTo("admin-products");
            assertThat(result.getResponse().getContentAsString())
                    .contains("href=\"/admin/products/" + fixtures.getFirst().getId() + "/edit?query=000%20admin%20page\"",
                            "href=\"/admin/products/new?query=000%20admin%20page", "action=\"/admin/products\"",
                            "aria-current=\"page\">Produkte</a>", "page=1\">Weiter</a>")
                    .doesNotContain("#product-editor", "/delete\"", "Datenqualitätswarnungen");
            mvc.perform(get("/admin/products/" + fixtures.getFirst().getId() + "/edit")
                            .with(user("staff").roles(role)))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/admin/products").with(user("max").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    void productListPaginatesWithoutLoadingAllProducts() throws Exception {
        var result = mvc.perform(get("/admin/products").param("query", "000 admin page")
                        .param("page", "1").param("size", "2")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn();
        var model = result.getModelAndView().getModel();
        assertThat(model.get("productPage")).isInstanceOfSatisfying(Page.class, page -> {
            assertThat(page.getTotalElements()).isEqualTo(25);
            assertThat(page.getNumber()).isEqualTo(1);
            assertThat(page.getContent()).hasSize(2);
        });
        assertThat(result.getResponse().getContentAsString())
                .contains("000 admin page 02", "000 admin page 03", "page=2", "query=000", "size=2",
                        "ohne Marke", "ohne Unternehmen", "ohne Kategorie", "ohne Quelle");
        assertThat(model).doesNotContainKeys("allProducts", "dataQualityWarnings");
        verify(service, never()).getAllProducts();
    }

    @Test
    void gapFiltersCountEditorialAssignmentsOnlyAndCombineWithTextSearch() throws Exception {
        var reviewed = sources.save(new Source("Reviewed quality source", "https://example.org/reviewed",
                "Test", LocalDateTime.now().minusDays(1)));
        var pending = sources.save(new Source("Pending quality source", "https://example.org/pending", "Test", null));
        var anotherPending = sources.save(new Source("Second pending source", "https://example.org/pending-two", "Test", null));
        Product complete = new Product("000 admin page complete", null);
        complete.setBrand(brands.save(new Brand("Gap test brand", null)));
        complete.setCompany(companies.save(new Company("Gap test company", null, null, null)));
        complete.setCategories(new HashSet<>(Set.of(categories.save(new Category("Gap test category", null)))));
        complete.setSources(new HashSet<>(Set.of(reviewed)));
        products.save(complete);
        Product undated = new Product("000 admin page undated", null);
        undated.setSources(new HashSet<>(Set.of(pending)));
        products.save(undated);
        Product mixed = new Product("000 admin page mixed", null);
        mixed.setSources(new HashSet<>(Set.of(reviewed, pending, anotherPending)));
        products.save(mixed);
        Product imported = fixtures.getFirst();
        imported.setOpenFoodFactsData(new OpenFoodFactsData(imported, "9898989800012",
                imported.getName(), LocalDateTime.now()));
        products.flush();

        assertQualityCount("ALL", 28);
        assertQualityCount("MISSING_BRAND", 27);
        assertQualityCount("MISSING_COMPANY", 27);
        assertQualityCount("MISSING_CATEGORY", 27);
        assertQualityCount("MISSING_SOURCES", 25);
        assertQualityCount("MISSING_REVIEW_DATE", 2);
        // ANY_GAP means "any editorial gap": only the fully assigned product is excluded, OFF data closes no gap.
        assertQualityCount("ANY_GAP", 27);

        var first = mvc.perform(get("/admin/products").with(user("editor").roles("EDITOR"))
                        .param("query", "000 admin page").param("quality", "MISSING_REVIEW_DATE").param("size", "1"))
                .andExpect(status().isOk()).andReturn();
        var firstPage = (Page<?>) first.getModelAndView().getModel().get("productPage");
        assertThat(firstPage.getTotalElements()).isEqualTo(2);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
        assertThat(first.getResponse().getContentAsString().replaceAll("\\s+", " "))
                .contains("000 admin page mixed", "quality=MISSING_REVIEW_DATE", "page=1",
                        "value=\"MISSING_REVIEW_DATE\" selected=\"selected\"", "Quelle ohne Prüfdatum",
                        "Mindestens eine Lücke");
        var second = mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN"))
                        .param("query", "000 admin page").param("quality", "MISSING_REVIEW_DATE")
                        .param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andReturn();
        assertThat(((Page<?>) second.getModelAndView().getModel().get("productPage")).getContent())
                .extracting("id").containsExactly(undated.getId());
        var empty = mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN"))
                        .param("query", "NoQualityProductMatch").param("quality", "ANY_GAP"))
                .andExpect(status().isOk()).andReturn();
        assertThat(((Page<?>) empty.getModelAndView().getModel().get("productPage")).getTotalElements()).isZero();
        pending.setVerifiedAt(LocalDateTime.now().minusHours(1));
        anotherPending.setVerifiedAt(LocalDateTime.now().minusHours(1));
        sources.flush();
        assertQualityCount("MISSING_REVIEW_DATE", 0);
        assertThat(service.countAdminProducts(de.heinzdanner.produktkompass.product.ProductQualityFilter.MISSING_SOURCES))
                .isEqualTo(products.findAll().stream().filter(product -> product.getSources().isEmpty()).count());
    }

    private void assertQualityCount(String filter, long expected) throws Exception {
        var result = mvc.perform(get("/admin/products").with(user("admin").roles("ADMIN"))
                        .param("query", "000 admin page").param("quality", filter).param("size", "2"))
                .andExpect(status().isOk()).andReturn();
        assertThat(((Page<?>) result.getModelAndView().getModel().get("productPage")).getTotalElements())
                .as(filter).isEqualTo(expected);
    }

    @Test
    void newProductPageRendersPlainSelectsEnhancedOnlyByLookupScript() throws Exception {
        var brand = brands.save(new Brand("000 Server rendered brand", null));
        var category = categories.save(new Category("000 Server rendered category", null));
        var html = mvc.perform(get("/admin/products/new").with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html.replaceAll("\\s+", " "))
                .contains("action=\"/admin/products\"", "name=\"_csrf\"",
                        "<select id=\"brandId\" data-lookup-url=\"/api/v1/brands\"",
                        "data-lookup-url=\"/api/v1/companies\"", "data-lookup-url=\"/api/v1/categories\"",
                        "data-lookup-url=\"/api/v1/sources\"",
                        "<option value=\"" + brand.getId() + "\">000 Server rendered brand</option>",
                        "<option value=\"" + category.getId() + "\">000 Server rendered category</option>",
                        "/js/lookup-picker.js",
                        ">Unbekannt</option>", ">Getränkekarton</option>", ">Nicht enthalten</option>",
                        "<label for=\"containsLactose\">Laktose</label>", "<label for=\"containsCaffeine\">Koffein</label>")
                .doesNotContain(">TETRA_PAK<", ">DOES_NOT_CONTAIN<", ">UNKNOWN<");
    }

    @Test
    void creationRendersNewPageOnErrorsAndRedirectsToListOnSuccess() throws Exception {
        var result = mvc.perform(post("/admin/products").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", ""))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getModelAndView().getViewName()).isEqualTo("admin-product-new");
        assertThat(result.getResponse().getContentAsString()).contains("field-error", "lookup-picker.js");

        mvc.perform(post("/admin/products").with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "000 admin created product")
                        .param("nutritionGrade", "UNKNOWN")
                        .param("containsLactose", "UNKNOWN").param("containsGluten", "UNKNOWN")
                        .param("containsAlcohol", "UNKNOWN").param("containsCaffeine", "UNKNOWN"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attribute("adminSuccess", "Produkt wurde angelegt."));
    }

    @Test
    void updateAndMissingProductRedirectToProductList() throws Exception {
        Product product = fixtures.getFirst();
        mvc.perform(post("/admin/products/" + product.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "000 admin renamed")
                        .param("nutritionGrade", "B")
                        .param("containsLactose", "UNKNOWN").param("containsGluten", "UNKNOWN")
                        .param("containsAlcohol", "UNKNOWN").param("containsCaffeine", "UNKNOWN"))
                .andExpect(redirectedUrl("/admin/products"));
        mvc.perform(get("/admin/products/999999/edit").with(user("admin").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attribute("adminError", "Produkt wurde nicht gefunden."));
    }

    @Test
    void deletionRequiresConfirmationOnEditPage() throws Exception {
        Product product = fixtures.getFirst();
        var edit = mvc.perform(get("/admin/products/" + product.getId() + "/edit").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(edit).contains("action=\"/admin/products/" + product.getId() + "/delete\"",
                "name=\"confirm\" value=\"true\" required", "Ja, endgültig löschen");

        mvc.perform(post("/admin/products/" + product.getId() + "/delete").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(redirectedUrl("/admin/products/" + product.getId() + "/edit"))
                .andExpect(flash().attributeExists("adminError"));
        assertThat(products.existsById(product.getId())).isTrue();

        mvc.perform(post("/admin/products/" + product.getId() + "/delete").param("confirm", "true")
                        .with(user("editor").roles("EDITOR")).with(csrf()))
                .andExpect(redirectedUrl("/admin/products"))
                .andExpect(flash().attribute("adminSuccess", "Produkt wurde gelöscht."));
        assertThat(products.existsById(product.getId())).isFalse();
    }

    @Test
    void editLoadsOnlyInitialPageAndSelectedAlternativesOutsideThatPage() throws Exception {
        Product product = fixtures.getFirst();
        Product selected = fixtures.getLast();
        product.setAlternativeProducts(new HashSet<>(Set.of(selected)));
        products.saveAndFlush(product);
        var result = mvc.perform(get("/admin/products/" + product.getId() + "/edit")
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andReturn();
        var options = (java.util.Collection<?>) result.getModelAndView().getModel().get("allProducts");
        assertThat(options).hasSizeLessThanOrEqualTo(21);
        assertThat(options).extracting("id").contains(selected.getId()).doesNotContain(product.getId());
        assertThat(result.getResponse().getContentAsString()).contains("alternative-picker.js", selected.getName());
        verify(service, never()).getAllProducts();
    }

    @Test
    void validationErrorsKeepSubmittedAlternativeSelections() throws Exception {
        Product selected = fixtures.getLast();
        var result = mvc.perform(post("/admin/products/" + fixtures.getFirst().getId())
                        .with(user("admin").roles("ADMIN")).with(csrf())
                        .param("name", "").param("alternativeProductIds", selected.getId().toString()))
                .andExpect(status().isOk()).andReturn();
        assertThat(result.getModelAndView().getViewName()).isEqualTo("admin-product-edit");
        assertThat(result.getResponse().getContentAsString())
                .contains("value=\"" + selected.getId() + "\" selected=\"selected\"");
        verify(service, never()).getAllProducts();
    }

    @Test
    void invalidProductListParametersAreRejected() throws Exception {
        mvc.perform(get("/admin/products").param("size", "51").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/products").param("page", "-1").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/products").param("quality", "UNKNOWN").with(user("admin").roles("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/products").param("quality", "ANY_GAP").with(user("max").roles("USER")))
                .andExpect(status().isForbidden());
    }
}