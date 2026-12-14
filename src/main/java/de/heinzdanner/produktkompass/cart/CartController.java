package de.heinzdanner.produktkompass.cart;

import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.recipe.MealieClient;
import de.heinzdanner.produktkompass.retailer.RetailerShoppingListService;
import de.heinzdanner.produktkompass.user.AppUserService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.UriComponentsBuilder;
import jakarta.servlet.http.HttpSession;

import java.security.Principal;
import java.util.List;
import java.util.ArrayList;

@Controller
@RequestMapping("/cart")
public class CartController {
    private final CartService service;
    private final CartSearchService search;
    private final CartSearchPreferences preferences;
    private final AppUserService users;
    private final CategoryService categories;
    private final MealieClient mealie;
    private final RetailerShoppingListService shoppingLists;

    public CartController(CartService service, CartSearchService search, CartSearchPreferences preferences,
                          AppUserService users, CategoryService categories, MealieClient mealie,
                          RetailerShoppingListService shoppingLists) {
        this.service = service;
        this.search = search;
        this.preferences = preferences;
        this.users = users;
        this.categories = categories;
        this.mealie = mealie;
        this.shoppingLists = shoppingLists;
    }

    @GetMapping
    public String cart(Principal principal, Model model,
                       @RequestParam(defaultValue = "") String query,
                       @RequestParam(required = false) Long categoryId,
                       @RequestParam(defaultValue = "") List<String> preferred,
                       @RequestParam(defaultValue = "") List<String> excluded,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam MultiValueMap<String, String> parameters, HttpSession session) {
        var criteria = sessionCriteria(query, categoryId, parameters, session);
        model.addAttribute("items", service.items(principal.getName()));
        model.addAttribute("mealieConfigured", mealie.configured());
        model.addAttribute("savedListCount", shoppingLists.lists(principal.getName()).size());
        model.addAttribute("catalogCategories", categories.getPublicCategories());
        addSearchModel(principal.getName(), model, criteria, preferred, excluded, page, parameters, true);
        return "cart";
    }

    @GetMapping("/results")
    public String results(Principal principal, Model model,
                          @RequestParam(defaultValue = "") String query,
                          @RequestParam(required = false) Long categoryId,
                          @RequestParam(defaultValue = "") List<String> preferred,
                          @RequestParam(defaultValue = "") List<String> excluded,
                          @RequestParam(defaultValue = "0") int page,
                          @RequestParam MultiValueMap<String, String> parameters, HttpSession session) {
        var criteria = sessionCriteria(query, categoryId, parameters, session);
        addSearchModel(principal.getName(), model, criteria, preferred, excluded, page, parameters, false);
        return "cart :: results";
    }

    private record SearchCriteria(String query, Long categoryId) {}

    private SearchCriteria sessionCriteria(String query, Long categoryId, MultiValueMap<String, String> parameters,
                                           HttpSession session) {
        if (parameters.containsKey("query")) {
            session.setAttribute("cartSearchQuery", query);
            session.setAttribute("cartSearchCategory", categoryId);
            return new SearchCriteria(query, categoryId);
        }
        Object savedQuery = session.getAttribute("cartSearchQuery");
        Object savedCategory = session.getAttribute("cartSearchCategory");
        return new SearchCriteria(savedQuery instanceof String text ? text : "",
                savedCategory instanceof Long id ? id : null);
    }

    private void addSearchModel(String username, Model model, SearchCriteria criteria, List<String> preferred,
                                List<String> excluded, int page, MultiValueMap<String, String> parameters,
                                boolean includeTagOptions) {
        String view = TagSearchView.validate(parameters.getFirst("tagView"));
        String tagQuery = parameters.getFirst("tagQuery");
        var selection = requestedSelection(username, preferred, excluded, parameters);
        var result = search.search(username, criteria.query(), criteria.categoryId(), selection, page, includeTagOptions);
        model.addAttribute("productPage", result.page());
        model.addAttribute("searchTags", result.tags());
        model.addAttribute("preferred", result.preferred());
        model.addAttribute("excluded", result.excluded());
        model.addAttribute("selectedQuery", criteria.query());
        model.addAttribute("selectedCategoryId", criteria.categoryId());
        model.addAttribute("selectedTagView", view);
        model.addAttribute("selectedTagQuery", tagQuery);
        if (includeTagOptions) {
            var carry = new ArrayList<TagSearchView.Parameter>();
            carry.add(new TagSearchView.Parameter("query", criteria.query()));
            if (criteria.categoryId() != null) {
                carry.add(new TagSearchView.Parameter("categoryId", criteria.categoryId().toString()));
            }
            if (parameters.containsKey("page")) carry.add(new TagSearchView.Parameter("page", Integer.toString(page)));
            carry.add(new TagSearchView.Parameter("tagsExplicit", "true"));
            result.preferred().forEach(key -> carry.add(new TagSearchView.Parameter("preferred", key)));
            result.excluded().forEach(key -> carry.add(new TagSearchView.Parameter("excluded", key)));
            model.addAttribute("tagUi", TagSearchView.of(view, tagQuery, "/cart", carry, result.tags()));
        }
        model.addAttribute("favoriteProductIds", users.getFavoriteIdsForProducts(username,
                result.page().getContent().stream().map(product -> product.id()).toList()));
    }

    private TagSearchRequest requestedSelection(String username, List<String> preferred,
                                                List<String> excluded, MultiValueMap<String, String> parameters) {
        if (!TagSearchRequest.explicit(parameters)) {
            var saved = preferences.load(username);
            return new TagSearchRequest(saved.preferred(), saved.excluded(), List.of());
        }
        return TagSearchRequest.from(preferred, excluded, parameters);
    }

    @PostMapping
    public String applyPreferences(Principal principal,
            @RequestParam(defaultValue = "") String query, @RequestParam(required = false) Long categoryId,
            @RequestParam MultiValueMap<String, String> parameters) {
        var tagView = parameters.getFirst("tagView");
        TagSearchView.validate(tagView);
        var selection = requestedSelection(principal.getName(), List.of(), List.of(), parameters);
        preferences.save(principal.getName(), selection);
        return cartRedirect(query, categoryId, tagView, parameters.getFirst("tagQuery"));
    }

    @PostMapping("/preferences/reset")
    public String resetPreferences(Principal principal, @RequestParam(defaultValue = "") String query,
                                   @RequestParam(required = false) Long categoryId,
                                   @RequestParam(required = false) String tagView,
                                   @RequestParam(required = false) String tagQuery) {
        TagSearchView.validate(tagView);
        preferences.save(principal.getName(), List.of(), List.of());
        return cartRedirect(query, categoryId, tagView, tagQuery);
    }

    private String cartRedirect(String query, Long categoryId, String tagView, String tagQuery) {
        var target = UriComponentsBuilder.fromPath("/cart").queryParam("query", query);
        if (categoryId != null) target.queryParam("categoryId", categoryId);
        if (tagView != null) target.queryParam("tagView", tagView);
        if (tagQuery != null && !tagQuery.isBlank()) target.queryParam("tagQuery", tagQuery);
        return "redirect:" + target.build().encode().toUriString();
    }

    @PostMapping("/preferences")
    @ResponseBody
    public CartSearchPreferences.Selection savePreferences(Principal principal,
            @RequestParam(defaultValue = "") List<String> preferred,
            @RequestParam(defaultValue = "") List<String> excluded) {
        return preferences.save(principal.getName(), preferred, excluded);
    }

    @PostMapping(value = "/items/{id}", params = "ajax=true")
    @ResponseBody
    public CartUpdate change(@PathVariable long id, @RequestParam CartService.Action action, Principal principal) {
        var item = service.change(principal.getName(), id, action);
        return new CartUpdate(item.productId(), item.quantity(), service.items(principal.getName()));
    }

    public record CartUpdate(long productId, int quantity, List<CartService.CartRow> items) {}

    @PostMapping(value = "/items/{id}", params = "!ajax")
    public String changeWithRedirect(@PathVariable long id, @RequestParam CartService.Action action, Principal principal) {
        service.change(principal.getName(), id, action);
        return "redirect:/cart";
    }
}
