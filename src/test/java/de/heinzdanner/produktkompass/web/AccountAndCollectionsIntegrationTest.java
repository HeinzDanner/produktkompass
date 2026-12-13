package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.BrandRepository;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductRepository;
import de.heinzdanner.produktkompass.retailer.RetailerCatalogRepository;
import de.heinzdanner.produktkompass.user.AppUserService;
import de.heinzdanner.produktkompass.usertag.UserTagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class AccountAndCollectionsIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private BrandRepository brands;
    @Autowired private AppUserService users;
    @Autowired private UserTagService tags;
    @Autowired private CartSearchPreferences preferences;
    @Autowired private RetailerCatalogRepository catalogs;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (var tag : tags.getTagOptionsForUser("max")) tags.deleteTag("max", tag.getId());
    }

    @Test
    void anonymousUsersAreSentToLogin() throws Exception {
        for (String path : new String[]{"/account", "/collections", "/collections/tags", "/favorites", "/tags"}) {
            mvc.perform(get(path)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        }
    }

    @Test
    void accountShowsOwnerScopedProfileListsAndPreferences() throws Exception {
        preferences.save("max", List.of("label:BIO"), List.of("label:VEGAN"));
        long own = catalogs.createList("max", "DEMO", "Synthetische Wochenliste", LocalDateTime.now());
        catalogs.createList("admin", "DEMO", "Fremde Admin-Liste", LocalDateTime.now());

        String html = mvc.perform(get("/account").with(user("max")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Mein Konto", "Meine Händlerlisten", "Benutzername", "max", "Rolle", "Mitglied seit",
                        "E-Mail &amp; Sicherheit", "action=\"/account/security/email\"", "name=\"_csrf\"",
                        "Synthetische Wochenliste", "href=\"/cart/retailer-lists/" + own + "\"",
                        "href=\"/cart/retailer-lists/" + own + "/export.csv\"",
                        "Bevorzugt", "Bio", "Ausgeschlossen", "Vegan",
                        "action=\"/account/search-preferences/reset\"")
                .doesNotContain("Fremde Admin-Liste");
    }

    @Test
    void navigationLinksProfileAndCollectionsOnly() throws Exception {
        String html = mvc.perform(get("/products").with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String nav = html.substring(html.indexOf("<nav class=\"topbar\""), html.indexOf("</nav>"));
        assertThat(nav).contains("class=\"nav-username\" href=\"/account\"", "href=\"/collections\"",
                        "Meine Sammlungen", "href=\"/cart\">Einkaufsliste</a>", "aria-label=\"Mein Konto\">Mein Konto</a>")
                .doesNotContain("Kontosicherheit", "/account/security", "href=\"/favorites\"",
                        "href=\"/tags\"", "Meine Tags", "Mein Profil", ">max</a>", "Warenkorb");
    }

    @Test
    void preferenceResetRequiresCsrfAndRedirectsToFixedAccountRoute() throws Exception {
        preferences.save("max", List.of("label:BIO"), List.of());

        mvc.perform(post("/account/search-preferences/reset").with(user("max")))
                .andExpect(status().isForbidden());
        assertThat(preferences.load("max").preferred()).containsExactly("label:BIO");

        mvc.perform(post("/account/search-preferences/reset").param("redirect", "https://example.invalid")
                        .with(user("max")).with(csrf()))
                .andExpect(redirectedUrl("/account?preferencesReset"));
        assertThat(preferences.load("max").preferred()).isEmpty();
        assertThat(preferences.load("max").excluded()).isEmpty();
    }

    @Test
    void oldRoutesRedirectToFixedTargets() throws Exception {
        mvc.perform(get("/account/security").with(user("max"))).andExpect(redirectedUrl("/account"));
        mvc.perform(get("/cart/retailer-lists").with(user("max")))
                .andExpect(redirectedUrl("/account#einkaufslisten"));
        mvc.perform(get("/favorites").param("returnTo", "https://example.invalid").with(user("max")))
                .andExpect(redirectedUrl("/collections"));
        mvc.perform(get("/tags").with(user("max"))).andExpect(redirectedUrl("/collections/tags"));
    }

    @Test
    void favoritesAreTheFirstFixedChipAndTheDefaultView() throws Exception {
        Product favorite = products.saveAndFlush(new Product("Synthetisches Lieblingsprodukt", null));
        users.addFavoriteProduct("max", favorite.getId());
        var tag = tags.createTag("max", "Vorrat");

        String html = mvc.perform(get("/collections").with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("data-favorites-list", "Synthetisches Lieblingsprodukt",
                "action=\"/favorites/remove/" + favorite.getId() + "\"", "favorites.js",
                "href=\"/collections?tag=" + tag.getId() + "\"", "href=\"/collections/tags#new-tag\"");
        int favoritesChip = html.indexOf("♥ Favoriten");
        assertThat(favoritesChip).isPositive().isLessThan(html.indexOf(">Vorrat<"));
        assertThat(html.substring(html.lastIndexOf("<a", favoritesChip), favoritesChip))
                .contains("aria-current=\"page\"");
        assertThat(html).doesNotContain("/tags/" + tag.getId() + "/delete");
    }

    @Test
    void tagViewShowsDirectProductsAndBrandChipsWithoutExpandingBrands() throws Exception {
        Brand brand = brands.saveAndFlush(new Brand("Synthetikmarke", null));
        products.saveAndFlush(new Product("Nur-Marken-Produkt", null, brand));
        Product tagged = products.saveAndFlush(new Product("Direkt getaggtes Produkt", null));
        var tag = tags.createTag("max", "Grillen");
        tags.syncProductTags("max", tagged.getId(), Set.of(tag.getId()));
        tags.syncBrandTags("max", brand.getId(), Set.of(tag.getId()));

        String html = mvc.perform(get("/collections").param("tag", tag.getId().toString()).with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(html).contains("Grillen", "Direkt getaggtes Produkt", "href=\"/brands/" + brand.getId() + "\"",
                        "Synthetikmarke")
                .doesNotContain("Nur-Marken-Produkt", "data-favorites-list");
    }

    @Test
    void foreignAndUnknownTagIdsAnswerNotFound() throws Exception {
        var foreign = tags.createTag("admin", "Fremder Tag");

        mvc.perform(get("/collections").param("tag", foreign.getId().toString()).with(user("max")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/collections").param("tag", "999999999").with(user("max")))
                .andExpect(status().isNotFound());
        String own = mvc.perform(get("/collections").with(user("max")))
                .andReturn().getResponse().getContentAsString();
        assertThat(own).doesNotContain("Fremder Tag");
    }

    @Test
    void tagManagementUsesCsrfFixedRedirectsAndFavoritesDoNotCountTowardsLimit() throws Exception {
        Product favorite = products.saveAndFlush(new Product("Favorit außerhalb des Limits", null));
        users.addFavoriteProduct("max", favorite.getId());
        int max = tags.getMaxTagsPerUser();

        mvc.perform(post("/tags").param("name", "Ohne Token").with(user("max")))
                .andExpect(status().isForbidden());
        assertThat(tags.getTagOptionsForUser("max")).isEmpty();

        for (int i = 0; i < max; i++) {
            mvc.perform(post("/tags").param("name", "Tag " + i).with(user("max")).with(csrf()))
                    .andExpect(redirectedUrl("/collections/tags"));
        }
        assertThat(tags.getTagOptionsForUser("max")).hasSize(max);

        String full = mvc.perform(get("/collections/tags").with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(full).contains(max + " von " + max + " eigenen Tags", "Favoriten zählen nicht dazu",
                        "maximale Anzahl")
                .doesNotContain("action=\"/tags\"");

        mvc.perform(post("/tags").param("name", "Zu viel").with(user("max")).with(csrf()))
                .andExpect(redirectedUrl("/collections/tags"))
                .andExpect(flash().attributeExists("tagError"));

        long first = tags.getTagOptionsForUser("max").getFirst().getId();
        mvc.perform(post("/tags/{id}/delete", first).with(user("max")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/tags/{id}/delete", first).with(user("admin")).with(csrf()))
                .andExpect(redirectedUrl("/collections/tags"))
                .andExpect(flash().attributeExists("tagError"));
        assertThat(tags.getTagOptionsForUser("max")).hasSize(max);
        mvc.perform(post("/tags/{id}/delete", first).with(user("max")).with(csrf()))
                .andExpect(redirectedUrl("/collections/tags"));
        assertThat(tags.getTagOptionsForUser("max")).hasSize(max - 1);
    }
}
