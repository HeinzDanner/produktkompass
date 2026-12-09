package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.product.dto.ProductSummary;
import de.heinzdanner.produktkompass.user.AppUserService;
import de.heinzdanner.produktkompass.usertag.UserTag;
import de.heinzdanner.produktkompass.usertag.UserTagService;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * "Meine Sammlungen": favorites and own tags in one view. Favorites are not user tags and never
 * count towards the tag limit. Unknown and foreign tag ids both answer 404 so the response does not
 * reveal whether a tag id exists.
 */
@Controller
public class CollectionsController {

    private final ProductService productService;
    private final UserTagService userTagService;
    private final AppUserService appUserService;

    public CollectionsController(ProductService productService, UserTagService userTagService,
                                 AppUserService appUserService) {
        this.productService = productService;
        this.userTagService = userTagService;
        this.appUserService = appUserService;
    }

    @GetMapping("/collections")
    public String collections(@RequestParam(name = "tag", required = false) Long tagId,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "20") int size,
                              Principal principal, Model model) {
        if (principal == null) {
            return "redirect:/login";
        }
        String username = principal.getName();
        List<UserTag> tags = addChipData(username, model);

        if (tagId == null) {
            Page<ProductSummary> results = productService.getFavoriteProductPage(username, page, size);
            model.addAttribute("view", "favorites");
            addProducts(model, results, results.getContent().stream()
                    .map(ProductSummary::id).collect(Collectors.toSet()));
            return "collections";
        }

        userTagService.requireOwnedTag(username, tagId);
        UserTag activeTag = tags.stream().filter(tag -> tag.getId().equals(tagId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tag wurde nicht gefunden."));
        Page<ProductSummary> results = productService.getTaggedProductPage(username, tagId, page, size);
        model.addAttribute("view", "tag");
        model.addAttribute("activeTag", activeTag);
        model.addAttribute("tagBrands", userTagService.getBrandsForTag(username, tagId));
        addProducts(model, results, appUserService.getFavoriteIdsForProducts(username,
                results.getContent().stream().map(ProductSummary::id).toList()));
        return "collections";
    }

    @GetMapping("/collections/tags")
    public String manageTags(Principal principal, Model model) {
        if (principal == null) {
            return "redirect:/login";
        }
        addChipData(principal.getName(), model);
        model.addAttribute("view", "manage");
        model.addAttribute("tagDetails", userTagService.getTagsForUser(principal.getName()));
        return "collections";
    }

    private List<UserTag> addChipData(String username, Model model) {
        List<UserTag> tags = userTagService.getTagOptionsForUser(username);
        model.addAttribute("tags", tags);
        model.addAttribute("maxTags", userTagService.getMaxTagsPerUser());
        return tags;
    }

    private void addProducts(Model model, Page<ProductSummary> results, Set<Long> favoriteIds) {
        model.addAttribute("products", results.getContent());
        model.addAttribute("productPage", results);
        model.addAttribute("favoriteProductIds", favoriteIds);
    }
}
