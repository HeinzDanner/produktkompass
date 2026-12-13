package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.*;
import de.heinzdanner.produktkompass.audit.AuditLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class OffCategoryMappingIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private CategoryRepository categories;
    @Autowired private AuditLogRepository audit;
    private MockMvc mvc;
    private Category chocolate;
    private Product imported;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        chocolate = categories.findAll().stream().filter(c -> c.getName().equals("Süßwaren und Schokolade"))
                .findFirst().orElseThrow();
        imported = new Product("Mapping imported test", null);
        var data = new OpenFoodFactsData(imported, "89340000001", imported.getName(),
                LocalDateTime.of(2025, 1, 1, 0, 0));
        data.setCategories("Chocolats noirs");
        data.setCategoryTags("nl:Chocolade,mapping:custom");
        imported.setOpenFoodFactsData(data);
        products.saveAndFlush(imported);
    }

    @Test
    void germanCategoryMatchesOffMappingsAndDirectAssignmentsWithoutDuplicates() throws Exception {
        mvc.perform(get("/api/v1/products/search").param("categoryId", chocolate.getId().toString())
                        .param("name", imported.getName()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        imported.addCategory(chocolate);
        products.saveAndFlush(imported);
        mvc.perform(get("/api/v1/products/search").param("categoryId", chocolate.getId().toString())
                        .param("name", imported.getName()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        String html = mvc.perform(get("/products").param("categoryId", chocolate.getId().toString())
                        .param("query", imported.getName()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains(imported.getName()).doesNotContain("value=\"off:", "<optgroup");
    }

    @Test
    void editorCanAssignReassignAndRemoveWithAuditAndImmediateSearchEffect() throws Exception {
        var custom = categories.saveAndFlush(new Category("Mapping test category", null));
        var other = categories.saveAndFlush(new Category("Mapping other category", null));
        Long previous = null;
        for (Long target : new Long[]{custom.getId(), other.getId(), null}) {
            mvc.perform(assign("mapping:custom", previous, target))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(flash().attribute("adminSuccess", "1 Änderung gespeichert."));
            previous = target;
            mvc.perform(get("/api/v1/products/search").param("categoryId", other.getId().toString())
                            .param("name", imported.getName()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(other.getId().equals(target) ? 1 : 0));
        }
        assertThat(audit.findAll().stream().filter(log -> log.getEntityName().equals("OffCategoryMapping")
                        && log.getDetails().startsWith("OFF: mapping:custom;"))
                .toList()).hasSize(3).allSatisfy(log -> assertThat(log.getActor()).isEqualTo("editor"));
        assertThat(imported.getCategories()).isEmpty();
        assertThat(imported.getOpenFoodFactsData().getCategoryTags()).contains("mapping:custom");
        String html = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mapping:custom"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(html).contains(">mapping:custom</td>", "Nicht zugeordnet", "_csrf", "Änderungen speichern",
                        "<th scope=\"col\" class=\"col-count\">Anzahl Produkte</th>", "Katalogkategorie für mapping:custom")
                .doesNotContain("(OFF)");
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder assign(
            String value, Long original, Long target) {
        var request = post("/admin/category-mappings").with(user("editor").roles("EDITOR")).with(csrf())
                .param("rows[0].value", value).param("rows[0].categoryId", target == null ? "" : target.toString());
        return original == null ? request : request.param("rows[0].original", original.toString());
    }

    @Test
    void batchSavesOnlyChangedRowsAndSkipsRowsChangedByOthers() throws Exception {
        imported.getOpenFoodFactsData().setCategories(null);
        imported.getOpenFoodFactsData().setCategoryTags("batch:a,batch:b,batch:c");
        products.saveAndFlush(imported);
        var other = categories.saveAndFlush(new Category("Mapping batch category", null));
        mvc.perform(assign("batch:c", null, other.getId())).andExpect(status().is3xxRedirection());
        long auditBefore = audit.count();

        mvc.perform(post("/admin/category-mappings").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].value", "batch:a").param("rows[0].categoryId", "")
                        .param("rows[1].value", "batch:b").param("rows[1].categoryId", chocolate.getId().toString())
                        .param("rows[2].value", "batch:c").param("rows[2].categoryId", chocolate.getId().toString())
                        .param("query", "batch:").param("sort", "PRODUCTS").param("page", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/category-mappings?query=batch%3A&sort=PRODUCTS&page=0"))
                .andExpect(flash().attribute("adminSuccess", "1 Änderung gespeichert."))
                .andExpect(flash().attribute("adminError",
                        "1 Zeile wurde inzwischen von jemand anderem geändert und nicht gespeichert."));

        assertThat(audit.count()).isEqualTo(auditBefore + 1);
        var page = mappingPage(mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                .param("query", "batch:")).andExpect(status().isOk()).andReturn());
        assertThat(page.getContent()).extracting(entry -> entry.value() + "=" + entry.categoryId())
                .containsExactly("batch:a=null", "batch:b=" + chocolate.getId(), "batch:c=" + other.getId());
    }

    @Test
    void productsSortListsFrequentTermsFirstWithCounts() throws Exception {
        imported.getOpenFoodFactsData().setCategories(null);
        imported.getOpenFoodFactsData().setCategoryTags("sortcount:a,sortcount:b");
        products.saveAndFlush(imported);
        var second = new Product("Mapping second test", null);
        var data = new OpenFoodFactsData(second, "89340000002", second.getName(), LocalDateTime.of(2025, 1, 1, 0, 0));
        data.setCategoryTags("sortcount:b");
        second.setOpenFoodFactsData(data);
        products.saveAndFlush(second);

        var byName = mappingPage(mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                .param("query", "sortcount:")).andExpect(status().isOk()).andReturn());
        assertThat(byName.getContent()).extracting(entry -> entry.value() + "=" + entry.products())
                .containsExactly("sortcount:a=1", "sortcount:b=2");
        var result = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "sortcount:").param("sort", "PRODUCTS"))
                .andExpect(status().isOk()).andReturn();
        assertThat(mappingPage(result).getContent()).extracting(entry -> entry.value())
                .containsExactly("sortcount:b", "sortcount:a");
        assertThat(result.getResponse().getContentAsString())
                .contains("name=\"sort\" value=\"PRODUCTS\"", "selected=\"selected\">Anzahl Produkte</option>");
        mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR")).param("sort", "BOGUS"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unmappedFilterCombinesSearchPaginationAndAssignment() throws Exception {
        imported.getOpenFoodFactsData().setCategories(null);
        imported.getOpenFoodFactsData().setCategoryTags(java.util.stream.IntStream.range(0, 22)
                .mapToObj(index -> "mappingfilter:" + String.format(java.util.Locale.ROOT, "%02d", index))
                .collect(java.util.stream.Collectors.joining(",")));
        products.saveAndFlush(imported);
        mvc.perform(assign("mappingfilter:00", null, chocolate.getId()))
                .andExpect(status().is3xxRedirection());

        var all = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mappingfilter:"))
                .andExpect(status().isOk()).andReturn();
        assertThat(mappingPage(all).getTotalElements()).isEqualTo(22);

        var filtered = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mappingfilter:").param("unmappedOnly", "true"))
                .andExpect(status().isOk()).andExpect(model().attribute("unmappedOnly", true))
                .andReturn();
        assertThat(mappingPage(filtered).getTotalElements()).isEqualTo(21);
        assertThat(mappingPage(filtered).getContent()).hasSize(20)
                .allSatisfy(entry -> assertThat(entry.categoryId()).isNull())
                .extracting(entry -> entry.value()).doesNotContain("mappingfilter:00");
        assertThat(filtered.getResponse().getContentAsString())
                .contains("unmappedOnly=true", "Nur nicht zugeordnet",
                        "for=\"mapping-0\"", "<select id=\"mapping-0\"",
                        "for=\"mapping-1\"", "<select id=\"mapping-1\"");

        var second = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mappingfilter:").param("unmappedOnly", "true").param("page", "1"))
                .andExpect(status().isOk()).andReturn();
        assertThat(mappingPage(second).getContent()).hasSize(1);
        mvc.perform(post("/admin/category-mappings").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].value", mappingPage(second).getContent().getFirst().value())
                        .param("rows[0].categoryId", chocolate.getId().toString()).param("query", "mappingfilter:")
                        .param("unmappedOnly", "true").param("page", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/category-mappings?query=mappingfilter%3A&unmappedOnly=true&page=1"));
        var after = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mappingfilter:").param("unmappedOnly", "true").param("page", "1"))
                .andExpect(status().isOk()).andReturn();
        assertThat(mappingPage(after).getNumber()).isZero();
        assertThat(mappingPage(after).getTotalElements()).isEqualTo(20);

        var empty = mvc.perform(get("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("query", "mappingfilter:00").param("unmappedOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Keine OFF-Kategorien")))
                .andReturn();
        assertThat(mappingPage(empty).getTotalElements()).isZero();
    }

    @SuppressWarnings("unchecked")
    private org.springframework.data.domain.Page<de.heinzdanner.produktkompass.product.dto.OffCategoryOption> mappingPage(
            org.springframework.test.web.servlet.MvcResult result) {
        return (org.springframework.data.domain.Page<de.heinzdanner.produktkompass.product.dto.OffCategoryOption>)
                result.getModelAndView().getModel().get("mappingPage");
    }

    @Test
    void mappingAdministrationRejectsUnauthorizedCsrfAndInvalidEntries() throws Exception {
        mvc.perform(get("/admin/category-mappings")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/category-mappings").with(user("max").roles("USER")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/category-mappings").with(user("editor").roles("EDITOR"))
                        .param("rows[0].value", "mapping:custom").param("rows[0].categoryId", chocolate.getId().toString()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/category-mappings").with(user("max").roles("USER")).with(csrf())
                        .param("rows[0].value", "mapping:custom").param("rows[0].categoryId", chocolate.getId().toString()))
                .andExpect(status().isForbidden());
        mvc.perform(assign("not present", null, chocolate.getId()))
                .andExpect(status().isBadRequest());
        mvc.perform(assign("mapping:custom", null, Long.MAX_VALUE))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/category-mappings").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].value", "mapping:custom").param("rows[0].categoryId", "abc"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/category-mappings").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].categoryId", chocolate.getId().toString()))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Chocolats noirs extra fin|Süßwaren und Schokolade",
            "de:Tomatensoßen|Saucen und Würzmittel",
            "en:rolled-oats|Reis und Getreideprodukte",
            "en:plain-oat-based-drinks|Milchprodukte und Milchalternativen",
            "Cafés solubles|Kaffee und Tee",
            "en:canned-tomatoes|Konserven und Fertiggerichte",
            "en:frozen-aromatic-plants|Tiefkühlprodukte",
            "en:brioches|Brot und Backwaren",
            "en:dry-durum-wheat-pasta|Nudeln und Teigwaren",
            "en:walnuts|Snacks und Knabberartikel",
            "Sanddornsäfte|Getränke",
            "en:fresh-vegetables|Obst und Gemüse",
            "en:bacon|Fleisch und Wurstwaren",
            "Tonijn|Fisch und Meeresfrüchte",
            "en:vegetable-oils|Öle und Fette",
            "Beurres de cacahuètes|Aufstriche und Konfitüren"
    })
    void researchedExactTermsMatchGermanCategoryWithoutChangingProduct(String value, String categoryName) throws Exception {
        var target = categories.findAll().stream().filter(c -> c.getName().equals(categoryName))
                .findFirst().orElseThrow();
        imported.getOpenFoodFactsData().setCategories(value);
        imported.getOpenFoodFactsData().setCategoryTags(null);
        products.saveAndFlush(imported);
        mvc.perform(get("/api/v1/products/search").param("categoryId", target.getId().toString())
                        .param("name", imported.getName()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        assertThat(imported.getCategories()).isEmpty();
        assertThat(imported.getOpenFoodFactsData().getCategories()).isEqualTo(value);
    }
}
