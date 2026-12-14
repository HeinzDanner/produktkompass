package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.CartSearchSpecifications;
import de.heinzdanner.produktkompass.cart.CartTagCatalog;
import de.heinzdanner.produktkompass.cart.TagSearchRequest;
import de.heinzdanner.produktkompass.cart.TagSearchView;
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
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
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

import java.security.Principal;
import de.heinzdanner.produktkompass.product.dto.OpenFoodFactsView;
import de.heinzdanner.produktkompass.product.dto.ProductDisplay;
import de.heinzdanner.produktkompass.product.dto.ProductSummary;
import java.util.List;
import java.util.ArrayList;
import java.util.Set;

@Controller
public class ProductWebController {

    private final ProductService productService;
    private final AppUserService appUserService;
    private final BrandService brandService;
    private final CategoryService categoryService;
    private final CompanyService companyService;
    private final UserTagService userTagService;
    private final CartTagCatalog cartTags;
    private final Environment environment;

    public ProductWebController(ProductService productService,
                               AppUserService appUserService,
                               BrandService brandService,
                               CategoryService categoryService,
                               CompanyService companyService,
                               UserTagService userTagService,
                               CartTagCatalog cartTags, Environment environment) {
        this.productService = productService;
        this.appUserService = appUserService;
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.companyService = companyService;
        this.userTagService = userTagService;
        this.cartTags = cartTags;
        this.environment = environment;
    }

    @ModelAttribute("showDemoAdmin")
    public boolean showDemoAdmin() {
        return !environment.acceptsProfiles(Profiles.of("prod"));
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/products";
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
                           @RequestParam MultiValueMap<String, String> parameters,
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
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ungültige Kategorie.", invalidCategory);
                }
            }
        }
        if (tagId != null) {
            userTagService.requireOwnedTag(principal == null ? null : principal.getName(), tagId);
        }
        Page<ProductSummary> results;
        if (principal == null) {
            String view = TagSearchView.validate(parameters.getFirst("tagView"));
            var selection = TagSearchRequest.from(preferred, excluded, parameters);
            var tags = cartTags.resolve(null, selection.preferred(), selection.excluded(), selection.neutral(), true);
            preferred = tags.selection().preferred();
            excluded = tags.selection().excluded();
            var filter = ProductSearch.matching(
                    query, brandId, categoryId, label, nutritionGrade, madeInGermany, null, null,
                    includeOpenFoodFactsLabels).and(ProductSearch.offCategory(offCategory));
            results = productService.searchRankedPage(filter.and(
                    CartSearchSpecifications.matching(null, query, tags)), page, size);
            model.addAttribute("searchTags", tags.options());
            model.addAttribute("preferred", tags.selection().preferred());
            model.addAttribute("excluded", tags.selection().excluded());
            var carry = catalogViewParameters(parameters, tags.selection());
            String tagQuery = parameters.getFirst("tagQuery");
            model.addAttribute("tagUi", TagSearchView.of(view, tagQuery, "/products", carry, tags.options()));
            model.addAttribute("guestPreviousUrl", guestPageUrl(carry, page - 1, view, tagQuery));
            model.addAttribute("guestNextUrl", guestPageUrl(carry, page + 1, view, tagQuery));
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

    private static List<TagSearchView.Parameter> catalogViewParameters(MultiValueMap<String, String> parameters,
                                                                      CartSearchPreferences.Selection tags) {
        Set<String> searchParameters = Set.of("query", "brandId", "categoryId", "label", "nutritionGrade",
                "madeInGermany", "tagId", "includeOpenFoodFactsLabels", "page", "size");
        var carry = new ArrayList<TagSearchView.Parameter>();
        parameters.forEach((key, values) -> {
            if (searchParameters.contains(key)) values.forEach(value -> carry.add(new TagSearchView.Parameter(key, value)));
        });
        tags.preferred().forEach(key -> carry.add(new TagSearchView.Parameter("preferred", key)));
        tags.excluded().forEach(key -> carry.add(new TagSearchView.Parameter("excluded", key)));
        return carry;
    }

    private String guestPageUrl(List<TagSearchView.Parameter> parameters, int page, String view, String tagQuery) {
        var url = UriComponentsBuilder.fromPath("/products");
        parameters.forEach(param -> {
            if (!param.name().equals("page")) url.queryParam(param.name(), param.value());
        });
        if (!view.equals("labels")) url.queryParam("tagView", view);
        if (tagQuery != null && !tagQuery.isBlank()) url.queryParam("tagQuery", tagQuery);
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
    public String favorites() {
        return "redirect:/collections";
    }

    @GetMapping("/login")
    public String login(@RequestParam(name = "mode", required = false) String mode, Model model) {
        if ("register".equals(mode)) {
            model.addAttribute("showRegistration", true);
            model.addAttribute("registrationRequest", new RegistrationForm());
        }
        return "login";
    }

    @GetMapping("/register")
    public String redirectToRegistration() {
        return "redirect:/login?mode=register";
    }

    @PostMapping("/register")
    public String registerUser(@Valid @ModelAttribute("registrationRequest") RegistrationForm registrationForm,
                              BindingResult bindingResult, Model model) {
        if (registrationForm.password() != null
                && registrationForm.confirmPassword() != null
                && !registrationForm.password().equals(registrationForm.confirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "password.mismatch",
                    "Die Passwörter stimmen nicht überein.");
        }

        if (!bindingResult.hasErrors()) {
            try {
                appUserService.registerUser(registrationForm.username(), registrationForm.password(), Role.USER);
                return "redirect:/login?registered";
            } catch (IllegalArgumentException ex) {
                bindingResult.rejectValue("username", "username.duplicate", ex.getMessage());
            }
        }

        // Rebuild errors without rejected password values before rendering the form.
        var clean = new org.springframework.validation.BeanPropertyBindingResult(
                new RegistrationForm(registrationForm.username(), null, null), "registrationRequest");
        for (var error : bindingResult.getAllErrors()) {
            if (error instanceof org.springframework.validation.FieldError field) {
                clean.rejectValue(field.getField(), field.getCode(), field.getDefaultMessage());
            } else {
                clean.reject(error.getCode(), error.getDefaultMessage());
            }
        }
        model.addAttribute("registrationRequest", clean.getTarget());
        model.addAttribute(BindingResult.MODEL_KEY_PREFIX + "registrationRequest", clean);
        model.addAttribute("showRegistration", true);
        return "login";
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
    public RedirectView addFavorite(@PathVariable Long id, Principal principal) {
        if (principal == null) {
            return new RedirectView("/login", true);
        }

        appUserService.addFavoriteProduct(principal.getName(), id);
        return favoriteRedirectToProducts();
    }

    @PostMapping(value = "/favorites/remove/{id}", params = "!ajax")
    public RedirectView removeFavorite(@PathVariable Long id, Principal principal) {
        if (principal == null) {
            return new RedirectView("/login", true);
        }

        appUserService.removeFavoriteProduct(principal.getName(), id);
        return favoriteRedirectToCollections();
    }

    private RedirectView favoriteRedirectToProducts() {
        RedirectView redirect = new RedirectView("/products", true);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    private RedirectView favoriteRedirectToCollections() {
        RedirectView redirect = new RedirectView("/collections", true);
        redirect.setExposeModelAttributes(false);
        return redirect;
    }

    public record RegistrationForm(
            @jakarta.validation.constraints.NotBlank(message = "Der Benutzername darf nicht leer sein.")
            @jakarta.validation.constraints.Size(min = 3, max = 50, message = "Der Benutzername muss zwischen 3 und 50 Zeichen lang sein.")
            String username,

            @de.heinzdanner.produktkompass.validation.StrongPassword
            String password,

            @jakarta.validation.constraints.NotBlank(message = "Bitte bestätige das Passwort.")
            String confirmPassword
    ) {
        public RegistrationForm() {
            this(null, null, null);
        }
    }

}
