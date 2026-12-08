package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.CartSearchSpecifications;
import de.heinzdanner.produktkompass.cart.CartTagCatalog;
import de.heinzdanner.produktkompass.cart.TagState;
import de.heinzdanner.produktkompass.product.BrandService;
import de.heinzdanner.produktkompass.product.Brand;
import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.product.Company;
import de.heinzdanner.produktkompass.product.CompanyService;
import de.heinzdanner.produktkompass.product.NutritionGrade;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductLabel;
import de.heinzdanner.produktkompass.product.ProductSearch;
import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.user.AppUserService;
import de.heinzdanner.produktkompass.user.Role;
import de.heinzdanner.produktkompass.usertag.UserTag;
import de.heinzdanner.produktkompass.usertag.UserTagService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.security.Principal;
import de.heinzdanner.produktkompass.product.dto.OpenFoodFactsView;
import de.heinzdanner.produktkompass.product.dto.ProductDisplay;
import de.heinzdanner.produktkompass.product.dto.ProductSummary;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
public class ProductWebController {

    private final ProductService productService;
    private final AppUserService appUserService;
    private final BrandService brandService;
    private final CategoryService categoryService;
    private final CompanyService companyService;
    private final UserTagService userTagService;
    private final CartTagCatalog cartTags;

    public ProductWebController(ProductService productService,
                               AppUserService appUserService,
                               BrandService brandService,
                               CategoryService categoryService,
                               CompanyService companyService,
                               UserTagService userTagService,
                               CartTagCatalog cartTags) {
        this.productService = productService;
        this.appUserService = appUserService;
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.companyService = companyService;
        this.userTagService = userTagService;
        this.cartTags = cartTags;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/products")
    public String products(@RequestParam(required = false) String query,
                           @RequestParam(required = false) Long brandId,
                           @RequestParam(name = "categoryId", required = false) String categoryFilter,
                           @RequestParam(required = false) ProductLabel label,
                           @RequestParam(required = false) NutritionGrade nutritionGrade,
                           @RequestParam(required = false) Boolean madeInGermany,
                           @RequestParam(required = false) Long tagId,
                           @RequestParam(defaultValue = "false") boolean includeOpenFoodFactsLabels,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "20") int size,
                           @RequestParam(defaultValue = "") List<String> preferred,
                           @RequestParam(defaultValue = "") List<String> excluded,
                           @RequestParam Map<String, String> parameters,
                           Principal principal,
                           Model model) {
        Long categoryId = null;
        String offCategory = null;
        if (categoryFilter != null && !categoryFilter.isBlank()) {
            if (categoryFilter.startsWith("off:") && categoryFilter.length() > 4) {
                offCategory = categoryFilter.substring(4);
            } else {
                try {
                    categoryId = Long.valueOf(categoryFilter);
                } catch (NumberFormatException invalidCategory) {
                    throw new org.springframework.web.server.ResponseStatusException(
                            org.springframework.http.HttpStatus.BAD_REQUEST, "Ungültige Kategorie.", invalidCategory);
                }
            }
        }
        if (tagId != null) {
            userTagService.requireOwnedTag(principal == null ? null : principal.getName(), tagId);
        }
        Page<ProductSummary> results;
        if (principal == null) {
            if (parameters.keySet().stream().anyMatch(key -> key.startsWith("tag."))) {
                preferred = new ArrayList<>();
                excluded = new ArrayList<>();
                for (var entry : parameters.entrySet()) {
                    if (!entry.getKey().startsWith("tag.")) continue;
                    TagState state;
                    try {
                        state = TagState.fromValue(entry.getValue());
                    } catch (IllegalArgumentException exception) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ungültiger Tag-Zustand.", exception);
                    }
                    switch (state) {
                        case PREFERRED -> preferred.add(entry.getKey().substring(4));
                        case EXCLUDED -> excluded.add(entry.getKey().substring(4));
                        case NEUTRAL -> { }
                    }
                }
            }
            var tags = cartTags.resolve(null, preferred, excluded, true);
            var filter = ProductSearch.matching(
                    query, brandId, categoryId, label, nutritionGrade, madeInGermany, null, null,
                    includeOpenFoodFactsLabels).and(ProductSearch.offCategory(offCategory));
            results = productService.searchRankedPage(filter.and(
                    CartSearchSpecifications.matching(null, query, tags)), page, size);
            model.addAttribute("searchTags", tags.options());
            model.addAttribute("preferred", tags.selection().preferred());
            model.addAttribute("excluded", tags.selection().excluded());
            model.addAttribute("guestPreviousUrl", guestPageUrl(parameters, page - 1, tags.selection()));
            model.addAttribute("guestNextUrl", guestPageUrl(parameters, page + 1, tags.selection()));
        } else {
            results = productService.searchPage(query, brandId, categoryId, label, nutritionGrade,
                    madeInGermany, tagId, principal.getName(), includeOpenFoodFactsLabels, page, size, offCategory);
        }
        model.addAttribute("products", results.getContent());
        model.addAttribute("productPage", results);
        model.addAttribute("brands", brandService.getBrandOptions(
                brandId == null ? List.of() : List.of(brandId)));
        model.addAttribute("categories", categoryService.getCategoryOptions(
                categoryId == null ? List.of() : List.of(categoryId)));
        model.addAttribute("catalogCategories", categoryService.getPublicCategories());
        model.addAttribute("productLabels", ProductLabel.values());
        model.addAttribute("nutritionGrades", NutritionGrade.values());
        model.addAttribute("selectedQuery", query == null ? "" : query);
        model.addAttribute("selectedBrandId", brandId);
        model.addAttribute("selectedCategoryId", categoryId);
        model.addAttribute("selectedCategoryFilter", categoryFilter == null ? "" : categoryFilter);
        model.addAttribute("selectedOffCategory", offCategory);
        model.addAttribute("selectedLabel", label);
        model.addAttribute("selectedNutritionGrade", nutritionGrade);
        model.addAttribute("selectedMadeInGermany", madeInGermany);
        model.addAttribute("selectedTagId", tagId);
        model.addAttribute("includeOpenFoodFactsLabels", includeOpenFoodFactsLabels);
        model.addAttribute("hasActiveFilter", (query != null && !query.isBlank()) || brandId != null || categoryId != null || offCategory != null || label != null || nutritionGrade != null || madeInGermany != null || tagId != null
                || (principal == null && (!preferred.isEmpty() || !excluded.isEmpty())));
        addFavoriteIds(principal, model, results.getContent().stream().map(ProductSummary::id).toList());
        if (principal != null) {
            model.addAttribute("userTagOptions", userTagService.getTagOptionsForUser(principal.getName()));
        }
        return "products";
    }

    private String guestPageUrl(Map<String, String> parameters, int page,
                                CartSearchPreferences.Selection tags) {
        var url = UriComponentsBuilder.fromPath("/products");
        parameters.forEach((key, value) -> {
            if (!key.equals("page") && !key.startsWith("tag.") && !key.equals("preferred") && !key.equals("excluded")) {
                url.queryParam(key, value);
            }
        });
        tags.preferred().forEach(key -> url.queryParam("preferred", key));
        tags.excluded().forEach(key -> url.queryParam("excluded", key));
        return url.queryParam("page", Math.max(0, page)).build().encode().toUriString();
    }

    @GetMapping("/products/{id}")
    public String productDetail(@PathVariable Long id, Principal principal, Model model) {
        Product product = productService.getProductById(id)
                .orElse(null);

        if (product == null) {
            return "redirect:/products";
        }

        model.addAttribute("product", product);
        model.addAttribute("offView", OpenFoodFactsView.from(product.getOpenFoodFactsData()));
        model.addAttribute("display", ProductDisplay.from(product));
        model.addAttribute("image", de.heinzdanner.produktkompass.product.dto.ProductImage.from(product.getOpenFoodFactsData()));
        addFavoriteIds(principal, model, List.of(id));
        if (principal != null) {
            List<UserTag> userTags = userTagService.getTagOptionsForUser(principal.getName());
            model.addAttribute("userTags", userTags);
            model.addAttribute("assignedTagIds", userTagService.getAssignedTagIdsForProduct(principal.getName(), id));
        }
        return "product-detail";
    }

    @GetMapping("/products/{id}/similar")
    public String similarProducts(@PathVariable Long id, Principal principal, Model model) {
        Product product = productService.getProductById(id).orElse(null);
        if (product == null) {
            return "redirect:/products";
        }

        model.addAttribute("product", ProductSummary.fromEntity(product));
        var alternatives = productService.getAlternativeSelection(id);
        model.addAttribute("similarProducts", alternatives.products().stream().map(ProductSummary::fromEntity).toList());
        model.addAttribute("alternativeOrigin", alternatives.origin().name());
        var displayedIds = new ArrayList<Long>();
        displayedIds.add(id);
        displayedIds.addAll(alternatives.products().stream().map(Product::getId).toList());
        addFavoriteIds(principal, model, displayedIds);
        return "similar-products";
    }

    @GetMapping("/brands/{id}")
    public String brandDetail(@PathVariable Long id,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "20") int size,
                              Principal principal, Model model) {
        Brand brand = brandService.getBrandById(id).orElse(null);
        if (brand == null) {
            return "redirect:/products";
        }

        model.addAttribute("brand", brand);
        var results = productService.searchPage(null, id, null, null, null, null, null, null, page, size);
        model.addAttribute("products", results.getContent());
        model.addAttribute("productPage", results);
        addFavoriteIds(principal, model, results.getContent().stream().map(ProductSummary::id).toList());
        if (principal != null) {
            List<UserTag> userTags = userTagService.getTagOptionsForUser(principal.getName());
            model.addAttribute("userTags", userTags);
            model.addAttribute("assignedTagIds", userTagService.getAssignedTagIdsForBrand(principal.getName(), id));
        }
        return "brand-detail";
    }

    @GetMapping("/companies/{id}")
    public String companyDetail(@PathVariable Long id,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size, Principal principal, Model model) {
        Company company = companyService.getCompanyById(id).orElse(null);
        if (company == null) {
            return "redirect:/products";
        }

        model.addAttribute("company", company);
        var results = productService.getProductsForCompany(id, page, size);
        model.addAttribute("products", results.getContent());
        model.addAttribute("productPage", results);
        addFavoriteIds(principal, model, results.getContent().stream().map(ProductSummary::id).toList());
        return "company-detail";
    }

    private void addFavoriteIds(Principal principal, Model model, List<Long> productIds) {
        model.addAttribute("favoriteProductIds", principal == null ? Set.of()
                : appUserService.getFavoriteIdsForProducts(principal.getName(), productIds));
    }

    @GetMapping("/favorites")
    public String favorites(@RequestParam(defaultValue = "0") int page,
                            @RequestParam(defaultValue = "20") int size,
                            Principal principal, Model model) {
        if (principal == null) {
            return "redirect:/login";
        }

        var results = productService.getFavoriteProductPage(principal.getName(), page, size);
        model.addAttribute("products", results.getContent());
        model.addAttribute("productPage", results);
        model.addAttribute("favoriteProductIds", results.getContent().stream()
                .map(product -> product.id()).collect(Collectors.toSet()));
        return "favorites";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/register")
    public String register(Model model) {
        model.addAttribute("registrationRequest", new RegistrationForm());
        return "register";
    }

    @PostMapping("/register")
    public String registerUser(@Valid @ModelAttribute("registrationRequest") RegistrationForm registrationForm,
                              BindingResult bindingResult) {
        if (registrationForm.password() != null
                && registrationForm.confirmPassword() != null
                && !registrationForm.password().equals(registrationForm.confirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch",
                    "Die Passwörter stimmen nicht überein.");
        }

        if (bindingResult.hasErrors()) {
            return "register";
        }

        try {
            appUserService.registerUser(registrationForm.username(), registrationForm.password(), Role.USER);
            return "redirect:/login?registered";
        } catch (IllegalArgumentException ex) {
            bindingResult.rejectValue("username", "username.duplicate", ex.getMessage());
            return "register";
        }
    }

    @PostMapping(value = "/favorites/add/{id}", params = "ajax=true")
    @ResponseBody
    public FavoriteUpdate addFavoriteAjax(@PathVariable Long id, Principal principal) {
        appUserService.addFavoriteProduct(principal.getName(), id);
        return new FavoriteUpdate(id.toString(), true);
    }

    @PostMapping(value = "/favorites/remove/{id}", params = "ajax=true")
    @ResponseBody
    public FavoriteUpdate removeFavoriteAjax(@PathVariable Long id, Principal principal) {
        appUserService.removeFavoriteProduct(principal.getName(), id);
        return new FavoriteUpdate(id.toString(), false);
    }

    public record FavoriteUpdate(String productId, boolean favorite) {}

    @PostMapping(value = "/favorites/add/{id}", params = "!ajax")
    public RedirectView addFavorite(@PathVariable Long id, Principal principal,
                                    @RequestParam(required = false) String returnTo) {
        if (principal == null) {
            return new RedirectView("/login", true);
        }

        RedirectView redirect = favoriteRedirect(returnTo, "/products/" + id);
        appUserService.addFavoriteProduct(principal.getName(), id);
        return redirect;
    }

    @PostMapping(value = "/favorites/remove/{id}", params = "!ajax")
    public RedirectView removeFavorite(@PathVariable Long id, Principal principal,
                                       @RequestParam(required = false) String returnTo) {
        if (principal == null) {
            return new RedirectView("/login", true);
        }

        RedirectView redirect = favoriteRedirect(returnTo, "/favorites");
        appUserService.removeFavoriteProduct(principal.getName(), id);
        return redirect;
    }

    private RedirectView favoriteRedirect(String returnTo, String fallback) {
        String target = fallback;
        if (returnTo != null && !returnTo.isBlank()) {
            try {
                URI uri = URI.create(returnTo);
                String path = uri.getRawPath();
                if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getRawFragment() != null
                        || path == null || !path.matches("/(?:products(?:/[0-9]+(?:/similar)?)?|brands/[0-9]+|companies/[0-9]+|favorites|cart)")
                        || returnTo.chars().anyMatch(Character::isISOControl)) {
                    throw new IllegalArgumentException("Invalid return target");
                }
                target = returnTo;
            } catch (IllegalArgumentException ex) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ungültiges Rücksprungziel.", ex);
            }
        }
        RedirectView redirect = new RedirectView(target, true);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    public record RegistrationForm(
            @jakarta.validation.constraints.NotBlank(message = "Der Benutzername darf nicht leer sein.")
            @jakarta.validation.constraints.Size(min = 3, max = 50, message = "Der Benutzername muss zwischen 3 und 50 Zeichen lang sein.")
            String username,

            @jakarta.validation.constraints.NotBlank(message = "Das Passwort darf nicht leer sein.")
            @jakarta.validation.constraints.Pattern(
                    regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{8,}$",
                    message = "Das Passwort muss mindestens 8 Zeichen lang sein und Groß-, Kleinbuchstaben sowie eine Ziffer enthalten."
            )
            String password,

            @jakarta.validation.constraints.NotBlank(message = "Bitte bestätige das Passwort.")
            String confirmPassword
    ) {
        public RegistrationForm() {
            this(null, null, null);
        }
    }

}
