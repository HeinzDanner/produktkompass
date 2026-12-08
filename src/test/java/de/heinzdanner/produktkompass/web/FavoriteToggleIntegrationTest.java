package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductRepository;
import de.heinzdanner.produktkompass.user.AppUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Transactional
class FavoriteToggleIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductRepository products;
    @Autowired private AppUserService users;
    private MockMvc mvc;
    private Long productId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        productId = products.saveAndFlush(new Product("Favorite toggle synthetic", null)).getId();
    }

    @Test
    void ajaxAddsAndRemovesForTheAuthenticatedUserOnly() throws Exception {
        mvc.perform(post("/favorites/add/{id}", productId).param("ajax", "true")
                        .with(user("max")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.favorite").value(true));
        assertThat(users.isFavoriteProduct("max", productId)).isTrue();
        assertThat(users.isFavoriteProduct("admin", productId)).isFalse();
        mvc.perform(post("/favorites/remove/{id}", productId).param("ajax", "true")
                        .with(user("max")).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.favorite").value(false));
        assertThat(users.isFavoriteProduct("max", productId)).isFalse();
    }

    @Test
    void ajaxRequiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(post("/favorites/add/{id}", productId).param("ajax", "true").with(user("max")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/favorites/add/{id}", productId).param("ajax", "true").with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(users.isFavoriteProduct("max", productId)).isFalse();
    }

    @Test
    void formsReturnToTheirOwnPageAndKeepFiltersWithoutJavascript() throws Exception {
        String catalog = mvc.perform(get(URI.create("/products?query=Favorite%20toggle&page=0&size=1")).with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(catalog).contains("name=\"returnTo\"",
                "value=\"/products?query=Favorite%20toggle&amp;page=0&amp;size=1\"", "favorites.js");
        String cart = mvc.perform(get(URI.create("/cart/results?query=Favorite%20toggle&page=0")).with(user("max")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(cart).contains("value=\"/cart?query=Favorite%20toggle&amp;page=0\"");

        String target = "/products?query=Favorite%20toggle&page=0&size=1";
        mvc.perform(post("/favorites/add/{id}", productId).param("returnTo", target)
                        .with(user("max")).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl(target));
        mvc.perform(post("/favorites/remove/{id}", productId).param("returnTo", "/cart?query=Favorite%20toggle")
                        .with(user("max")).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/cart?query=Favorite%20toggle"));
    }

    @Test
    void rejectsUnsafeReturnTargetsBeforeChangingFavorites() throws Exception {
        for (String target : new String[]{"https://example.invalid", "//example.invalid",
                "/\\example.invalid", "/products/../admin", "/products%2f%2fexample.invalid",
                "/products?query=x\r\nLocation: https://example.invalid", "/admin"}) {
            mvc.perform(post("/favorites/add/{id}", productId).param("returnTo", target)
                            .with(user("max")).with(csrf()))
                    .andExpect(status().isBadRequest());
            assertThat(users.isFavoriteProduct("max", productId)).isFalse();
        }
    }
}
