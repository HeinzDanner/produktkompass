package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class AdminProductEditorIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private BrandRepository brands;
    @Autowired private CompanyRepository companies;
    @Autowired private CategoryRepository categories;
    @Autowired private SourceRepository sources;
    private MockMvc mvc;
    private Product first;
    private Product second;
    private Brand brand;
    private Company company;
    private Category category;
    private Source source;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        brand = brands.save(new Brand("000 Editor brand", null));
        company = companies.save(new Company("000 Editor company", null, null, null));
        category = categories.save(new Category("000 Editor category", null));
        source = sources.save(new Source("000 Editor source", "https://example.org/editor", null, null));
        first = products.save(new Product("000 editor 01", null));
        second = products.save(new Product("000 editor 02", null));
        products.flush();
    }

    @Test
    void sharedFieldsAreGroupedAndOnlyEditOffersAlternatives() throws Exception {
        for (String path : List.of("/admin/products/new", edit(first))) {
            String html = mvc.perform(get(path).with(user("editor").roles("EDITOR")))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(html).contains("<legend>Grunddaten</legend>", "<legend>Zuordnung</legend>",
                    "<legend>Eigenschaften</legend>", "<legend>Quellen</legend>", "name=\"_csrf\"",
                    ">Speichern und nächstes</button>", "/js/lookup-picker.js")
                    .doesNotContain("Angaben laut Open Food Facts");
            assertThat(group(html, "Grunddaten")).contains("id=\"name\"", "id=\"description\"",
                    "id=\"packageSize\"", "id=\"packagingType\"").doesNotContain("id=\"brandId\"");
            assertThat(group(html, "Zuordnung")).contains("id=\"brandId\"", "id=\"companyId\"", "id=\"categoryIds\"");
            assertThat(group(html, "Eigenschaften")).contains("id=\"nutritionGrade\"", "id=\"containsLactose\"",
                    "id=\"containsGluten\"", "id=\"containsAlcohol\"", "id=\"containsCaffeine\"",
                    "id=\"labels\"", "id=\"madeInGermany\"");
            assertThat(group(html, "Quellen")).contains("id=\"sourceIds\"");
            if (path.endsWith("/new")) {
                assertThat(html).doesNotContain("<legend>Alternativen</legend>");
            } else {
                assertThat(group(html, "Alternativen")).contains("id=\"alternativeProductIds\"");
            }
        }
    }

    @Test
    void offBoxIsReadOnlyAndAlsoSurvivesValidationErrors() throws Exception {
        OpenFoodFactsData data = new OpenFoodFactsData(first, "9898989870001", "Synthetic OFF name", LocalDateTime.now());
        data.setBrands("Synthetic OFF brand");
        data.setCategories("Synthetic OFF category");
        data.setQuantity("450 g");
        data.setNutritionGrade("b");
        data.setLabelTags("en:vegan");
        first.setOpenFoodFactsData(data);
        products.saveAndFlush(first);
        String html = mvc.perform(get(edit(first)).with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertOffBox(html);
        assertThat(html).contains("value=\"000 editor 01\"").doesNotContain("value=\"Synthetic OFF brand\"");
        String invalid = mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR"))
                        .with(csrf()).param("name", "").param("quality", "MISSING_BRAND").param("query", "000 editor"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertOffBox(invalid);
        assertThat(invalid).contains("name=\"quality\" value=\"MISSING_BRAND\"", "name=\"query\" value=\"000 editor\"");
        assertThat(data.getQuantity()).isEqualTo("450 g");
    }

    @Test
    void closingGapAndRenamingUsesOriginalCursorWithoutJavaScript() throws Exception {
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "zzz renamed product").param("brandId", brand.getId().toString())
                        .param("quality", "MISSING_BRAND").param("query", "000 editor").param("action", "NEXT"))
                .andExpect(redirectedUrl(edit(second) + "?query=000%20editor&quality=MISSING_BRAND"));
        assertThat(products.findById(first.getId()).orElseThrow().getBrand().getId()).isEqualTo(brand.getId());
    }

    @Test
    void nextUsesIdTieBreakAndListEndReturnsToFilteredList() throws Exception {
        first.setName("000 editor same");
        second.setName("000 editor same");
        products.flush();
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", first.getName()).param("query", "000 editor").param("action", "NEXT"))
                .andExpect(redirectedUrl(edit(second) + "?query=000%20editor"));
        mvc.perform(post("/admin/products/" + second.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", second.getName()).param("query", "000 editor").param("action", "NEXT"))
                .andExpect(redirectedUrl("/admin/products?query=000%20editor"))
                .andExpect(flash().attribute("adminSuccess", "Keine weiteren Produkte in dieser Auswahl."));
    }

    @Test
    void allAssignmentFiltersStayInPagesEditorAndSaveNext() throws Exception {
        assign(first);
        assign(second);
        products.flush();
        String filters = "&filterBrandId=" + brand.getId() + "&filterCompanyId=" + company.getId()
                + "&filterCategoryId=" + category.getId() + "&filterSourceId=" + source.getId();
        String contextQuery = "?query=000%20editor&quality=MISSING_REVIEW_DATE" + filters;
        var result = mvc.perform(get(URI.create("/admin/products" + contextQuery + "&size=1")).with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn();
        assertThat(((Page<?>) result.getModelAndView().getModel().get("productPage")).getTotalElements()).isEqualTo(2);
        assertThat(result.getModelAndView().getModel().get("nextUrl").toString()).contains(filters, "page=1");
        assertThat(result.getResponse().getContentAsString()).contains(
                ("href=\"" + edit(first) + contextQuery + "\"").replace("&", "&amp;"));
        String html = mvc.perform(get(URI.create(edit(first) + contextQuery)).with(user("editor").roles("EDITOR")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains(("href=\"/admin/products" + contextQuery + "\"").replace("&", "&amp;"),
                "name=\"filterBrandId\" value=\"" + brand.getId() + "\"",
                "name=\"filterCompanyId\" value=\"" + company.getId() + "\"",
                "name=\"filterCategoryId\" value=\"" + category.getId() + "\"",
                "name=\"filterSourceId\" value=\"" + source.getId() + "\"");
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", first.getName()).param("action", "NEXT").param("quality", "MISSING_REVIEW_DATE")
                        .param("query", "000 editor").param("filterBrandId", brand.getId().toString())
                        .param("filterCompanyId", company.getId().toString()).param("filterCategoryId", category.getId().toString())
                        .param("filterSourceId", source.getId().toString()))
                .andExpect(redirectedUrl(edit(second) + contextQuery));
    }

    @Test
    void assignmentFiltersDoNotMatchOffClaimsAndUnknownIdsReturnEmptyPages() throws Exception {
        var off = new OpenFoodFactsData(first, "9898989870002", first.getName(), LocalDateTime.now());
        off.setBrands(brand.getName());
        first.setOpenFoodFactsData(off);
        products.saveAndFlush(first);
        for (var entry : Map.of("filterBrandId", brand.getId(), "filterCompanyId", company.getId(),
                "filterCategoryId", category.getId(), "filterSourceId", source.getId()).entrySet()) {
            String key = entry.getKey();
            for (String id : List.of("99999999", entry.getValue().toString())) {
                var result = mvc.perform(get("/admin/products").with(user("editor").roles("EDITOR")).param(key, id))
                        .andExpect(status().isOk()).andReturn();
                assertThat(((Page<?>) result.getModelAndView().getModel().get("productPage")).getTotalElements()).isZero();
            }
            for (String invalid : List.of("-1", "0", "invalid")) {
                mvc.perform(get("/admin/products").with(user("editor").roles("EDITOR")).param(key, invalid))
                        .andExpect(status().isBadRequest());
            }
        }
    }

    @Test
    void invalidEnumsCannotSaveAndQueryIsEncodedWithoutBecomingAnotherParameter() throws Exception {
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "must not save").param("quality", "INVALID").param("action", "NEXT"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(edit(first)).with(user("editor").roles("EDITOR")).param("quality", "INVALID"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "must not save").param("action", "INVALID"))
                .andExpect(status().isBadRequest());
        assertThat(first.getName()).isEqualTo("000 editor 01");
        mvc.perform(post("/admin/products/" + first.getId()).with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", first.getName()).param("query", "A+B &quality=ALL#100%").param("quality", "MISSING_BRAND"))
                .andExpect(redirectedUrl("/admin/products?query=A%2BB%20%26quality%3DALL%23100%25&quality=MISSING_BRAND"));
    }

    @Test
    void newProductRetainsSelectionAndCanSaveAndAdvance() throws Exception {
        mvc.perform(post("/admin/products").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "000 editor 00").param("query", "000 editor").param("action", "NEXT"))
                .andExpect(redirectedUrl(edit(first) + "?query=000%20editor"));
        mvc.perform(post("/admin/products").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("name", "000 editor 99").param("query", "000 editor").param("action", "NEXT"))
                .andExpect(redirectedUrl("/admin/products?query=000%20editor"))
                .andExpect(flash().attribute("adminSuccess", "Keine weiteren Produkte in dieser Auswahl."));
    }

    private void assign(Product product) {
        product.setBrand(brand);
        product.setCompany(company);
        product.setCategories(Set.of(category));
        product.setSources(Set.of(source));
    }

    private static String edit(Product product) {
        return "/admin/products/" + product.getId() + "/edit";
    }

    private static String group(String html, String legend) {
        int start = html.indexOf("<legend>" + legend + "</legend>");
        return html.substring(start, html.indexOf("</fieldset>", start));
    }

    private static void assertOffBox(String html) {
        String box = html.substring(html.indexOf("<aside"), html.indexOf("</aside>"));
        assertThat(box).contains("Angaben laut Open Food Facts", "Synthetic OFF brand", "Synthetic OFF category",
                "450 g", "Vegan", ">B</dd>", ">OFF</small>").doesNotContain("<input", "<select", "<button");
    }
}
