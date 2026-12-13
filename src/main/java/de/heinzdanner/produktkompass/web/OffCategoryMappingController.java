package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.product.OffCategoryMappingService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

@Controller
public class OffCategoryMappingController {
    private static final String PATH = "/admin/category-mappings";

    private final OffCategoryMappingService mappings;
    private final CategoryService categories;

    public OffCategoryMappingController(OffCategoryMappingService mappings, CategoryService categories) {
        this.mappings = mappings;
        this.categories = categories;
    }

    @GetMapping(PATH)
    public String page(@RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "false") boolean unmappedOnly,
                       @RequestParam(defaultValue = "NAME") OffCategoryMappingService.Order sort,
                       @RequestParam(defaultValue = "0") int page, Model model) {
        var mappingPage = mappings.page(query, unmappedOnly, sort, page);
        Map<String, String> filters = filters(query, unmappedOnly, sort);
        model.addAttribute("mappingPage", mappingPage);
        model.addAttribute("categories", categories.getPublicCategories());
        model.addAttribute("query", query);
        model.addAttribute("unmappedOnly", unmappedOnly);
        model.addAttribute("selectedSort", sort);
        model.addAttribute("sorts", OffCategoryMappingService.Order.values());
        model.addAttribute("formContext", AdminListLinks.withPage(filters, mappingPage.getNumber()));
        model.addAttribute("previousUrl", AdminListLinks.pageUrl(PATH, filters, mappingPage.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl(PATH, filters, mappingPage.getNumber() + 1));
        return "admin-category-mappings";
    }

    @PostMapping(PATH)
    public String save(@ModelAttribute CategoryMappingBatchForm form,
                       @RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "false") boolean unmappedOnly,
                       @RequestParam(defaultValue = "NAME") OffCategoryMappingService.Order sort,
                       @RequestParam(defaultValue = "0") int page, RedirectAttributes redirect) {
        var result = mappings.assignAll(form.getRows().stream()
                .map(row -> row == null ? null
                        : new OffCategoryMappingService.MappingChange(row.getValue(), row.getOriginal(), row.getCategoryId()))
                .toList());
        AdminBatchMessages.flash(result, redirect);
        return "redirect:" + AdminListLinks.pageUrl(PATH, filters(query, unmappedOnly, sort), page);
    }

    private static Map<String, String> filters(String query, boolean unmappedOnly,
                                               OffCategoryMappingService.Order sort) {
        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("query", query);
        filters.put("unmappedOnly", unmappedOnly ? "true" : "");
        filters.put("sort", sort == OffCategoryMappingService.Order.NAME ? "" : sort.name());
        return filters;
    }
}
