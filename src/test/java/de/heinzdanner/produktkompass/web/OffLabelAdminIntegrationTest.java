package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.audit.AuditLogRepository;
import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.TagSearchView;
import de.heinzdanner.produktkompass.product.OffLabelService;
import de.heinzdanner.produktkompass.product.OffLabelVisibility;
import de.heinzdanner.produktkompass.product.OpenFoodFactsData;
import de.heinzdanner.produktkompass.product.OpenFoodFactsLabel;
import de.heinzdanner.produktkompass.product.OpenFoodFactsLabelRepository;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class OffLabelAdminIntegrationTest {
    private static final String COMMON = "zz:offvis-common";
    private static final String RARE = "zz:offvis-rare";
    private static final String TECHNICAL = "zz:01-pet";
    private static final String HIDDEN = "zz:offvis-hidden";
    private static final String SHOWN = "zz:offvis-shown";

    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private OpenFoodFactsLabelRepository labels;
    @Autowired private OffLabelService service;
    @Autowired private CartSearchPreferences preferences;
    @Autowired private AuditLogRepository audit;
    private MockMvc mvc;
    private final Map<String, OpenFoodFactsLabel> created = new LinkedHashMap<>();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (String tag : List.of(COMMON, RARE, TECHNICAL, HIDDEN, SHOWN)) {
            created.put(tag, labels.save(new OpenFoodFactsLabel(tag)));
        }
        created.get(HIDDEN).setVisibility(OffLabelVisibility.HIDE);
        created.get(SHOWN).setVisibility(OffLabelVisibility.SHOW);
        for (int index = 0; index < 3; index++) {
            Set<OpenFoodFactsLabel> assigned = index == 0
                    ? Set.of(created.get(COMMON), created.get(TECHNICAL), created.get(HIDDEN), created.get(RARE))
                    : Set.of(created.get(COMMON), created.get(TECHNICAL), created.get(HIDDEN));
            var product = new Product("Offvis product " + index, null);
            var data = new OpenFoodFactsData(product, "8934100000" + index, product.getName(),
                    LocalDateTime.of(2025, 1, 1, 0, 0));
            data.replaceCatalogLabels(assigned);
            product.setOpenFoodFactsData(data);
            products.save(product);
        }
        labels.flush();
        products.flush();
    }

    @Test
    void ruleAppliesThresholdTechnicalListAndManualOverrides() {
        assertThat(service.getMinProducts()).isEqualTo(3);
        var visible = service.visibleLabels().stream().map(OpenFoodFactsLabel::getCanonicalTag).toList();
        assertThat(visible).contains(COMMON, SHOWN).doesNotContain(RARE, TECHNICAL, HIDDEN);
        var statuses = service.statuses().stream()
                .filter(status -> created.containsKey(status.tag()))
                .collect(java.util.stream.Collectors.toMap(OffLabelService.LabelStatus::tag, status -> status));
        assertThat(statuses.get(COMMON).products()).isEqualTo(3);
        assertThat(statuses.get(RARE).products()).isEqualTo(1);
        assertThat(statuses.get(TECHNICAL).technical()).isTrue();
        assertThat(statuses.get(HIDDEN).visible()).isFalse();
        assertThat(statuses.get(SHOWN).products()).isZero();
        assertThat(statuses.get(SHOWN).visible()).isTrue();
    }

    @Test
    void tagSelectionIncludesRareSearchCandidatesButNotHiddenOrTechnicalLabels() throws Exception {
        String guest = mvc.perform(get("/products")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String cart = mvc.perform(get("/cart").with(user("max"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (String html : List.of(guest, cart)) {
            assertThat(html).contains(key(COMMON), key(SHOWN))
                    .contains(key(RARE))
                    .doesNotContain(key(TECHNICAL), key(HIDDEN));
        }
    }

    @Test
    void searchFindsRareLabelsWithoutBypassingEditorialOrTechnicalVisibility() throws Exception {
        for (String path : List.of("/products", "/cart")) {
            var request = get(path).param("tagView", "labels");
            if (path.equals("/cart")) request.with(user("max"));
            var initial = mvc.perform(request).andExpect(status().isOk()).andReturn();
            var initialUi = (TagSearchView) initial.getModelAndView().getModel().get("tagUi");
            assertThat(initialUi.visibleNeutral()).doesNotContain("off:" + RARE);
            var found = mvc.perform(request.param("tagQuery", "offvis rare"))
                    .andExpect(status().isOk()).andReturn();
            var searched = (TagSearchView) found.getModelAndView().getModel().get("tagUi");
            assertThat(searched.visibleNeutral()).containsExactly("off:" + RARE);
            assertThat(found.getResponse().getContentAsString()).doesNotContain(key(HIDDEN), key(TECHNICAL));
            var select = get(path).param("tag.off:" + RARE, "excluded");
            if (path.equals("/cart")) select.with(user("max"));
            mvc.perform(select).andExpect(status().isOk()).andExpect(model().attribute("excluded", List.of("off:" + RARE)));
        }
    }

    @Test
    void hiddenLabelsStayResolvableWhenSelectedInUrlOrSaved() throws Exception {
        String guest = mvc.perform(get("/products").param("preferred", "off:" + HIDDEN))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(guest).contains(key(HIDDEN) + " data-tag-state=\"preferred\"");

        preferences.save("max", List.of("off:" + COMMON), List.of("off:" + RARE));
        created.get(COMMON).setVisibility(OffLabelVisibility.HIDE);
        labels.flush();
        assertThat(preferences.load("max").preferred()).containsExactly("off:" + COMMON);
        String cart = mvc.perform(get("/cart").with(user("max"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(cart).contains(key(COMMON) + " data-tag-state=\"preferred\"",
                key(RARE) + " data-tag-state=\"excluded\"").doesNotContain(key(HIDDEN));
    }

    @Test
    void adminPageListsLabelsWithCountsStatusAndFilters() throws Exception {
        MvcResult result = mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR"))
                        .param("query", "zz:"))
                .andExpect(status().isOk()).andReturn();
        String html = result.getResponse().getContentAsString();
        assertThat(html).contains("aria-current=\"page\">OFF-Labels</a>", "<code>" + TECHNICAL + "</code>",
                "technisch", "Automatisch – derzeit sichtbar", "Automatisch – derzeit ausgeblendet",
                "selected=\"selected\">Immer ausblenden</option>",
                "Änderungen speichern", "_csrf", "<label class=\"sr-only\" for=\"label-0\"");
        assertThat(tags(result)).containsExactly(TECHNICAL, COMMON, HIDDEN, RARE, SHOWN);

        assertThat(tags(mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR"))
                .param("query", "zz:").param("filter", "VISIBLE")).andReturn())).containsExactly(COMMON, SHOWN);
        assertThat(tags(mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR"))
                .param("query", "zz:").param("filter", "HIDDEN")).andReturn())).containsExactly(TECHNICAL, HIDDEN, RARE);
        assertThat(tags(mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR"))
                .param("query", "zz:").param("filter", "TECHNICAL")).andReturn())).containsExactly(TECHNICAL);
        mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR")).param("filter", "BOGUS"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin/off-labels").with(user("editor").roles("EDITOR")).param("page", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void batchSavesOnlyChangedRowsSkipsConflictsAndAudits() throws Exception {
        long auditBefore = audit.count();
        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id(COMMON)).param("rows[0].original", "AUTO").param("rows[0].visibility", "AUTO")
                        .param("rows[1].id", id(RARE)).param("rows[1].original", "AUTO").param("rows[1].visibility", "SHOW")
                        .param("rows[2].id", id(HIDDEN)).param("rows[2].original", "AUTO").param("rows[2].visibility", "SHOW")
                        .param("query", "zz:").param("filter", "HIDDEN").param("page", "0"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/off-labels?query=zz%3A&filter=HIDDEN&page=0"))
                .andExpect(flash().attribute("adminSuccess", "1 Änderung gespeichert."))
                .andExpect(flash().attribute("adminError",
                        "1 Zeile wurde inzwischen von jemand anderem geändert und nicht gespeichert."));
        labels.flush();
        assertThat(labels.findById(created.get(COMMON).getId()).orElseThrow().getVisibility()).isEqualTo(OffLabelVisibility.AUTO);
        assertThat(labels.findById(created.get(RARE).getId()).orElseThrow().getVisibility()).isEqualTo(OffLabelVisibility.SHOW);
        assertThat(labels.findById(created.get(HIDDEN).getId()).orElseThrow().getVisibility()).isEqualTo(OffLabelVisibility.HIDE);
        var logs = audit.findAll().stream().filter(log -> log.getEntityName().equals("OffLabel")).toList();
        assertThat(audit.count()).isEqualTo(auditBefore + 1);
        assertThat(logs).singleElement().satisfies(log -> {
            assertThat(log.getActor()).isEqualTo("editor");
            assertThat(log.getDetails()).isEqualTo("OFF: " + RARE + "; Sichtbarkeit: AUTO -> SHOW");
        });

        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id(COMMON)).param("rows[0].original", "AUTO").param("rows[0].visibility", "AUTO"))
                .andExpect(redirectedUrl("/admin/off-labels?page=0"))
                .andExpect(flash().attribute("adminSuccess", "Keine Änderungen."));
    }

    @Test
    void administrationRejectsUnauthorizedCsrfAndInvalidRows() throws Exception {
        mvc.perform(get("/admin/off-labels")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/off-labels").with(user("max").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin/off-labels").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR"))
                        .param("rows[0].id", id(RARE)).param("rows[0].original", "AUTO").param("rows[0].visibility", "HIDE"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/off-labels").with(user("max").roles("USER")).with(csrf())
                        .param("rows[0].id", id(RARE)).param("rows[0].original", "AUTO").param("rows[0].visibility", "HIDE"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id(RARE)).param("rows[0].original", "AUTO").param("rows[0].visibility", "BOGUS"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", Long.toString(Long.MAX_VALUE)).param("rows[0].original", "AUTO")
                        .param("rows[0].visibility", "HIDE"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/admin/off-labels").with(user("editor").roles("EDITOR")).with(csrf())
                        .param("rows[0].id", id(RARE)).param("rows[0].visibility", "HIDE"))
                .andExpect(status().isBadRequest());
        assertThat(labels.findById(created.get(RARE).getId()).orElseThrow().getVisibility()).isEqualTo(OffLabelVisibility.AUTO);
    }

    private String id(String tag) {
        return created.get(tag).getId().toString();
    }

    private static String key(String tag) {
        return "data-tag-key=\"off:" + tag + "\"";
    }

    @SuppressWarnings("unchecked")
    private static List<String> tags(MvcResult result) {
        var page = (org.springframework.data.domain.Page<OffLabelService.LabelStatus>)
                result.getModelAndView().getModel().get("labelPage");
        return page.getContent().stream().map(OffLabelService.LabelStatus::tag).toList();
    }
}
