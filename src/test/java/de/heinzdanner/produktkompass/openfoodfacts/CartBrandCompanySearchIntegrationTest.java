package de.heinzdanner.produktkompass.openfoodfacts;

import de.heinzdanner.produktkompass.audit.AuditLogRepository;
import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.CartSearchPreferencesRepository;
import de.heinzdanner.produktkompass.cart.CartSearchService;
import de.heinzdanner.produktkompass.cart.CartTagCatalog;
import de.heinzdanner.produktkompass.cart.TagSearchView;
import de.heinzdanner.produktkompass.cart.TagState;
import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.BrandRepository;
import de.heinzdanner.produktkompass.product.Company;
import de.heinzdanner.produktkompass.product.CompanyRepository;
import de.heinzdanner.produktkompass.product.OffBrandMappingSource;
import de.heinzdanner.produktkompass.product.OpenFoodFactsBrandRepository;
import de.heinzdanner.produktkompass.product.OpenFoodFactsDataRepository;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class CartBrandCompanySearchIntegrationTest {
    @Autowired CartSearchService search;
    @Autowired CartTagCatalog catalog;
    @Autowired CartSearchPreferences preferences;
    @Autowired CartSearchPreferencesRepository stored;
    @Autowired BrandRepository brands;
    @Autowired CompanyRepository companies;
    @Autowired ProductRepository products;
    @Autowired OpenFoodFactsDataRepository offData;
    @Autowired OpenFoodFactsImportBatchService importer;
    @Autowired OpenFoodFactsBrandRepository offBrands;
    @Autowired AuditLogRepository auditLogs;
    @Autowired WebApplicationContext context;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void brandsMatchKnownMembershipOnceAndOnlyOfferStandaloneOffBrandsAtThreshold() {
        var merged = brands.save(new Brand("Fíction  Blanc", null));
        var editorial = brands.save(new Brand("Fiction Editorial", null));
        String mergedKey = "brand:" + merged.getId();
        String editorialKey = "brand:" + editorial.getId();
        String offKey = "offbrand:fiction-solo";
        String rareKey = "offbrand:fiction-rare";
        products.save(new Product("Brandfixture A unknown", null));
        products.save(new Product("Brandfixture B editorial", null, merged));
        products.save(new Product("Brandfixture C separate", null, editorial));
        importRow("998877101", "Brandfixture D off", "Fiction Blanc, Fiction Solo, Fiction Rare",
                "FR:fiction-blanc,xx:fiction-solo,de:fiction-rare");
        importRow("998877102", "Brandfixture E both", "Fiction Blanc", "xx:fiction-blanc");
        offData.findAllByBarcodeIn(List.of("998877102")).getFirst().getProduct().setBrand(merged);
        importRow("998877103", "Brandfixture F off", "Fiction Solo", "xx:fiction-solo");

        var initial = catalog.resolve(null, List.of(), List.of(), true);
        assertThat(TagSearchView.of("brands", "", "/products", List.of(), initial.options()).visibleNeutral())
                .doesNotContain(offKey, rareKey);
        assertThat(initial.available()).doesNotContainKey("offbrand:fiction-blanc");
        importRow("998877104", "Brandfixture G off", "Fiction Solo", "xx:fiction-solo");

        var options = catalog.resolve(null, List.of(), List.of(), true).available();
        assertThat(options.get(mergedKey).source()).isEqualTo("Redaktion / OFF");
        assertThat(options.get(mergedKey).products()).isEqualTo(3);
        assertThat(options.get(editorialKey).source()).isEqualTo("Redaktion");
        assertThat(options.get(offKey).source()).isEqualTo("OFF");
        assertThat(options.get(offKey).name()).isEqualTo("Fiction Solo");
        assertThat(options.get(offKey).products()).isEqualTo(3);
        assertThat(options).doesNotContainKey("offbrand:fiction-blanc");
        assertThat(catalog.resolve(null, List.of(rareKey), List.of(), true).available().get(rareKey).offered()).isFalse();
        assertThat(names(List.of(mergedKey), List.of())).startsWith(
                "Brandfixture B editorial", "Brandfixture D off", "Brandfixture E both");
        assertThat(names(List.of(), List.of(mergedKey))).containsExactly(
                "Brandfixture A unknown", "Brandfixture C separate", "Brandfixture F off", "Brandfixture G off");
        assertThat(names(List.of(), List.of(offKey))).containsExactly(
                "Brandfixture A unknown", "Brandfixture B editorial", "Brandfixture C separate", "Brandfixture E both");
        assertThat(names(List.of(editorialKey), List.of())).startsWith("Brandfixture C separate");
    }

    @Test
    void companyChainCoversProductBrandAndMappedOffBrandWithoutDoubleCounting() {
        var parent = company("Chainfix parent", null);
        var child = company("Chainfix child", parent);
        var other = company("Chainfix other", null);
        var brand = new Brand("Chainfix Brand", null);
        brand.setCompany(child);
        brands.save(brand);
        saveCompanyProduct("Chainfix A product company", child);
        products.save(new Product("Chainfix B brand", null, brand));
        importRow("998877141", "Chainfix C off", "Chainfix Off", "xx:chainfix-off");
        importRow("998877142", "Chainfix D both", "Chainfix Off", "xx:chainfix-off");
        offData.findAllByBarcodeIn(List.of("998877142")).getFirst().getProduct().setBrand(brand);
        products.save(new Product("Chainfix E unknown", null));
        saveCompanyProduct("Chainfix F other", other);
        var offBrand = offBrands.findAllByCanonicalTagIn(List.of("chainfix-off")).getFirst();
        assertThat(offBrand.getBrand()).isNull();
        offBrand.assignBrand(brand, OffBrandMappingSource.MANUAL);
        offBrands.flush();

        String brandKey = "brand:" + brand.getId();
        String companyKey = "company:" + parent.getId();
        var available = catalog.resolve(null, List.of(), List.of(), true).available();
        assertThat(available.get(brandKey).source()).isEqualTo("Redaktion / OFF");
        assertThat(available.get(brandKey).products()).isEqualTo(3);
        assertThat(available).doesNotContainKey("offbrand:chainfix-off");
        assertThat(available.get(companyKey).products()).isEqualTo(4);
        assertThat(available.get(companyKey).companyHint()).isEqualTo("inkl. 1 Tochterunternehmen und 1 Marke");
        assertThat(available.get("company:" + child.getId()).companyHint()).isEqualTo("inkl. 1 Marke");
        assertThat(available.get("company:" + other.getId()).companyHint()).isNull();

        assertThat(names("Chainfix", List.of(), List.of(companyKey)))
                .containsExactly("Chainfix E unknown", "Chainfix F other");
        assertThat(names("Chainfix", List.of(), List.of(brandKey)))
                .containsExactly("Chainfix A product company", "Chainfix E unknown", "Chainfix F other");
        assertThat(names("Chainfix", List.of(companyKey), List.of()).subList(0, 4)).containsExactlyInAnyOrder(
                "Chainfix A product company", "Chainfix B brand", "Chainfix C off", "Chainfix D both");
    }

    @Test
    void mappedOffBrandKeysAreRewrittenToTheBrandInStoredPreferencesAndUrls() throws Exception {
        var brand = brands.save(new Brand("Aliasfix Brand", null));
        importRow("998877151", "Aliasfix product", "Aliasfix Off", "xx:aliasfix-off");
        String offKey = "offbrand:aliasfix-off";
        String brandKey = "brand:" + brand.getId();
        preferences.save("max", List.of(offKey), List.of());
        offBrands.findAllByCanonicalTagIn(List.of("aliasfix-off")).getFirst()
                .assignBrand(brand, OffBrandMappingSource.MANUAL);
        offBrands.flush();

        assertThat(preferences.load("max").preferred()).containsExactly(brandKey);
        mvc.perform(get("/products").param("preferred", offKey))
                .andExpect(status().isOk()).andExpect(model().attribute("preferred", List.of(brandKey)));
        mvc.perform(get("/cart").with(user("max")).param("tag." + offKey, "excluded"))
                .andExpect(status().isOk()).andExpect(model().attribute("excluded", List.of(brandKey)));
        mvc.perform(get("/products").param("preferred", offKey).param("excluded", brandKey))
                .andExpect(status().isBadRequest());
    }

    @Test
    void importAutoMapsOnlyNewSameNamedOffBrandsAndKeepsExistingDecisions() {
        var alpha = brands.save(new Brand("Mapfix Alpha", null));
        long auditBefore = auditLogs.count();
        importRow("998877161", "Mapfix product", "Mapfix Alpha, Mapfix Beta", "xx:mapfix-alpha,xx:mapfix-beta");
        var alphaOff = offBrands.findAllByCanonicalTagIn(List.of("mapfix-alpha")).getFirst();
        var betaOff = offBrands.findAllByCanonicalTagIn(List.of("mapfix-beta")).getFirst();
        assertThat(alphaOff.getBrand()).isEqualTo(alpha);
        assertThat(alphaOff.getMappingSource()).isEqualTo(OffBrandMappingSource.AUTO);
        assertThat(betaOff.getBrand()).isNull();
        assertThat(auditLogs.findAll()).filteredOn(log -> "AUTO_MAP".equals(log.getAction()))
                .anySatisfy(log -> assertThat(log.getEntityId()).isEqualTo(alphaOff.getId()));
        assertThat(auditLogs.count()).isGreaterThan(auditBefore);

        alphaOff.assignBrand(null, OffBrandMappingSource.MANUAL);
        brands.save(new Brand("Mapfix Beta", null));
        importRow("998877162", "Mapfix second", "Mapfix Alpha, Mapfix Beta", "xx:mapfix-alpha,xx:mapfix-beta");
        assertThat(alphaOff.getBrand()).isNull();
        assertThat(alphaOff.getMappingSource()).isEqualTo(OffBrandMappingSource.MANUAL);
        assertThat(betaOff.getBrand()).isNull();
        assertThat(betaOff.getMappingSource()).isNull();
    }

    @Test
    void companiesIncludeAllDescendantsEvenWithCyclesAndNeverUseOffOwner() {
        var parent = company("Groupfixture parent", null);
        var child = company("Groupfixture child", parent);
        var grandchild = company("Groupfixture grandchild", child);
        var leaf = company("Groupfixture leaf", grandchild);
        parent.setParentCompany(grandchild); // A loop with a separate descendant.
        var unrelated = company("Groupfixture unrelated", null);
        saveCompanyProduct("Brandfixture A unrelated", unrelated);
        saveCompanyProduct("Brandfixture B grandchild", grandchild);
        saveCompanyProduct("Brandfixture C parent", parent);
        saveCompanyProduct("Brandfixture D leaf", leaf);
        importer.importPage(List.of(OpenFoodFactsRecord.from(Map.of("code", "998877111",
                "product_name", "Brandfixture E unknown", "brand_owner", parent.getName()))));

        String key = "company:" + parent.getId();
        var tag = catalog.resolve(null, List.of(key), List.of(), true).available().get(key);
        assertThat(tag.companyIds()).containsExactlyInAnyOrder(parent.getId(), child.getId(), grandchild.getId(), leaf.getId());
        assertThat(tag.companyHint()).isEqualTo("inkl. 3 Tochterunternehmen");
        assertThat(names(List.of(key), List.of())).startsWith(
                "Brandfixture B grandchild", "Brandfixture C parent", "Brandfixture D leaf");
        assertThat(names(List.of(), List.of(key))).containsExactly("Brandfixture A unrelated", "Brandfixture E unknown");
    }

    @Test
    void getViewsPreserveFiltersAndBothChosenZonesAndLeaveSignedInCatalogUnchanged() throws Exception {
        String brand = "brand:" + brands.save(new Brand("Brandfixture neutral", null)).getId();
        String company = "company:" + company("Groupfixture parent", null).getId();
        String selectedBrand = "brand:" + brands.save(new Brand("Brandfixture selected", null)).getId();
        for (String view : List.of("labels", "brands", "companies")) {
            var guestResult = mvc.perform(get("/products").param("tagView", view).param("query", "Fixture & more")
                            .param("size", "10").param("label", "BIO").param("page", "0")
                            .param("preferred", selectedBrand).param("excluded", company))
                    .andExpect(status().isOk())
                    .andExpect(model().attribute("preferred", List.of(selectedBrand)))
                    .andExpect(model().attribute("excluded", List.of(company)))
                    .andReturn();
            var ui = (TagSearchView) guestResult.getModelAndView().getModel().get("tagUi");
            assertThat(ui.active()).isEqualTo(view);
            assertThat(ui.parameters()).contains(new TagSearchView.Parameter("query", "Fixture & more"),
                    new TagSearchView.Parameter("size", "10"), new TagSearchView.Parameter("label", "BIO"),
                    new TagSearchView.Parameter("page", "0"), new TagSearchView.Parameter("preferred", selectedBrand),
                    new TagSearchView.Parameter("excluded", company));
            assertThat(ui.visibleNeutral().contains(brand)).isEqualTo(view.equals("brands"));
            mvc.perform(get("/cart").with(user("max")).param("tagView", view)
                            .param("preferred", selectedBrand).param("excluded", company).param("tagQuery", "neutral"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("data-tag-view-navigation")))
                    .andExpect(content().string(containsString("data-tag-key=\"" + selectedBrand + "\" data-tag-state=\"preferred\"")))
                    .andExpect(content().string(containsString("data-tag-key=\"" + company + "\" data-tag-state=\"excluded\"")))
                    .andExpect(content().string(not(containsString("inkl. 0 Tochterunternehmen"))));
        }
        mvc.perform(get("/products").with(user("max")).param("tagView", "brands"))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("data-tag-view-navigation"))));
        mvc.perform(get("/products").param("tagView", "unknown")).andExpect(status().isBadRequest());
        mvc.perform(get("/cart").with(user("max")).param("tagView", "unknown")).andExpect(status().isBadRequest());
        mvc.perform(get("/products").param("tag." + brand, "preferred", "excluded")).andExpect(status().isBadRequest());
    }

    @Test
    void rareOffBrandIsHiddenByDefaultButSearchableAndSelectableInBothExistingSearches() throws Exception {
        importRow("998877131", "Rarefixture product", "Rarefixture Amber", "xx:rarefixture-amber");
        String key = "offbrand:rarefixture-amber";
        for (String path : List.of("/products", "/cart")) {
            var request = get(path).param("tagView", "brands");
            if (path.equals("/cart")) request.with(user("max"));
            var initial = mvc.perform(request).andExpect(status().isOk()).andReturn();
            var ui = (TagSearchView) initial.getModelAndView().getModel().get("tagUi");
            assertThat(ui.visibleNeutral()).doesNotContain(key);
            assertThat(initial.getResponse().getContentAsString()).contains("name=\"tag." + key + "\"");
            assertThat(chipAndSelectAttributes(initial.getResponse().getContentAsString(), key))
                    .contains(" hidden", " disabled");

            var found = mvc.perform(request.param("tagQuery", "Rarefixture Amber"))
                    .andExpect(status().isOk()).andReturn();
            var searched = (TagSearchView) found.getModelAndView().getModel().get("tagUi");
            assertThat(searched.visibleNeutral()).containsExactly(key);
            assertThat(found.getResponse().getContentAsString())
                    .contains("data-tag-products=\"1\" data-tag-offered=\"false\" data-tag-searchable=\"true\"");
            assertThat(chipAndSelectAttributes(found.getResponse().getContentAsString(), key))
                    .doesNotContain(" hidden", " disabled");

            var select = get(path).param("tagView", "brands").param("tag." + key, "preferred");
            if (path.equals("/cart")) select.with(user("max"));
            mvc.perform(select).andExpect(status().isOk()).andExpect(model().attribute("preferred", List.of(key)));
        }
    }

    @Test
    void discardedPreferencesStayOutOfProfileAndAreRemovedOnNextSaveButUrlsRemainStrict() throws Exception {
        var brand = brands.save(new Brand("Discardfixture brand", null));
        var company = company("Discardfixture company", null);
        String brandKey = "brand:" + brand.getId();
        String companyKey = "company:" + company.getId();
        String offKey = "offbrand:discardfixture";
        importRow("998877121", "Discardfixture product", "Discardfixture", "xx:discardfixture");
        preferences.save("max", List.of(brandKey, offKey, "label:BIO"), List.of(companyKey));
        brands.delete(brand);
        companies.delete(company);
        importRow("998877121", "Discardfixture product", "", "");

        assertThat(preferences.load("max").preferred()).containsExactly("label:BIO");
        assertThat(preferences.load("max").excluded()).isEmpty();
        assertThat(stored.findByOwner("max")).hasSize(4);
        mvc.perform(get("/account").with(user("max")))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Discardfixture"))))
                .andExpect(content().string(not(containsString(offKey))));
        for (String stale : List.of(brandKey, companyKey, offKey)) {
            mvc.perform(get("/products").param("preferred", stale)).andExpect(status().isBadRequest());
            mvc.perform(get("/cart/results").with(user("max")).param("excluded", stale)).andExpect(status().isBadRequest());
            mvc.perform(get("/products").param("tag." + stale, "neutral")).andExpect(status().isBadRequest());
        }
        preferences.save("max", preferences.load("max").preferred(), List.of());
        assertThat(stored.findByOwner("max")).containsExactly(
                new CartSearchPreferencesRepository.Entry("label:BIO", TagState.PREFERRED));
    }

    @Test
    void largeViewKeepsTheMostUsedChipsAndSearchCanRevealAnUnlistedOne() {
        var fixtures = IntStream.range(0, 152).mapToObj(index -> new Brand("Capfixture %03d".formatted(index), null))
                .toList();
        brands.saveAll(fixtures);
        var first = fixtures.getFirst();
        var last = fixtures.getLast();
        products.save(new Product("Capfixture product", null, last));
        var options = catalog.resolve(null, List.of(), List.of(), true).options();
        long fixtureCount = options.stream().filter(option -> option.tag().name().startsWith("Capfixture ")).count();
        assertThat(fixtureCount).isEqualTo(152);
        var limited = TagSearchView.of("brands", "", "/products", List.of(), options);
        assertThat(limited.limited()).isTrue();
        assertThat(limited.visibleNeutral()).hasSize(150).contains("brand:" + last.getId());
        var filtered = TagSearchView.of("brands", first.getName(), "/products", List.of(), options);
        assertThat(filtered.visibleNeutral()).containsExactly("brand:" + first.getId());
        String hiddenFixture = fixtures.stream().filter(brand -> !limited.visibleNeutral().contains("brand:" + brand.getId()))
                .map(Brand::getName).findFirst().orElseThrow();
        assertThat(TagSearchView.of("brands", hiddenFixture, "/products", List.of(), options).visibleNeutral()).hasSize(1);
        assertThat(TagSearchView.of("companies", hiddenFixture, "/products", List.of(), options).visibleNeutral()).isEmpty();
    }

    private static String chipAndSelectAttributes(String html, String key) {
        int keyPosition = html.indexOf("data-tag-key=\"" + key + "\"");
        assertThat(keyPosition).isNotNegative();
        int selectPosition = html.indexOf("<select", keyPosition);
        return html.substring(html.lastIndexOf("<div", keyPosition), html.indexOf('>', keyPosition))
                + html.substring(selectPosition, html.indexOf('>', selectPosition));
    }

    private List<String> names(List<String> preferred, List<String> excluded) {
        return names("Brandfixture", preferred, excluded);
    }

    private List<String> names(String text, List<String> preferred, List<String> excluded) {
        return search.search(null, text, preferred, excluded, 0).page().getContent().stream()
                .map(product -> product.name()).toList();
    }

    private Company company(String name, Company parent) {
        var value = new Company(name, null, null, null);
        value.setParentCompany(parent);
        return companies.save(value);
    }

    private void saveCompanyProduct(String name, Company company) {
        var product = new Product(name, null);
        product.setCompany(company);
        products.save(product);
    }

    private void importRow(String barcode, String name, String brands, String tags) {
        importer.importPage(List.of(OpenFoodFactsRecord.from(Map.of(
                "code", barcode, "product_name", name, "brands", brands, "brands_tags", tags))));
    }
}
