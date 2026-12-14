package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.OffBrandMappingService;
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
public class OffBrandMappingController {
    private static final String PATH = "/admin/off-brands";

    private final OffBrandMappingService mappings;

    public OffBrandMappingController(OffBrandMappingService mappings) {
        this.mappings = mappings;
    }

    @GetMapping(PATH)
    public String page(@RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "ALL") OffBrandMappingService.Filter filter,
                       @RequestParam(defaultValue = "PRODUCTS") OffBrandMappingService.Order sort,
                       @RequestParam(required = false) Long brandId,
                       @RequestParam(required = false) Integer minProducts,
                       @RequestParam(defaultValue = "0") int page, Model model) {
        var criteria = new OffBrandMappingService.Criteria(query, filter, sort, brandId, minProducts);
        var brandPage = mappings.page(criteria, page);
        Map<String, String> filters = filters(criteria);
        model.addAttribute("brandPage", brandPage);
        model.addAttribute("query", query);
        model.addAttribute("selectedFilter", filter);
        model.addAttribute("selectedSort", sort);
        model.addAttribute("brandId", brandId);
        model.addAttribute("minProducts", minProducts);
        model.addAttribute("filters", OffBrandMappingService.Filter.values());
        model.addAttribute("sorts", OffBrandMappingService.Order.values());
        model.addAttribute("brandOptions", mappings.brandOptions());
        model.addAttribute("formContext", AdminListLinks.withPage(filters, brandPage.getNumber()));
        model.addAttribute("previousUrl", AdminListLinks.pageUrl(PATH, filters, brandPage.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl(PATH, filters, brandPage.getNumber() + 1));
        return "admin-off-brands";
    }

    @PostMapping(PATH)
    public String save(@ModelAttribute OffBrandBatchForm form,
                       @RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "ALL") OffBrandMappingService.Filter filter,
                       @RequestParam(defaultValue = "PRODUCTS") OffBrandMappingService.Order sort,
                       @RequestParam(required = false) Long brandId,
                       @RequestParam(required = false) Integer minProducts,
                       @RequestParam(defaultValue = "0") int page, RedirectAttributes redirect) {
        var result = mappings.assignAll(form.getRows().stream()
                .map(row -> row == null ? null
                        : new OffBrandMappingService.Change(row.getId(), row.getOriginal(), row.getBrandId()))
                .toList());
        AdminBatchMessages.flash(result, redirect);
        var criteria = new OffBrandMappingService.Criteria(query, filter, sort, brandId, minProducts);
        return "redirect:" + AdminListLinks.pageUrl(PATH, filters(criteria), page);
    }

    private static Map<String, String> filters(OffBrandMappingService.Criteria criteria) {
        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("query", criteria.query());
        filters.put("filter", criteria.filter() == OffBrandMappingService.Filter.ALL ? "" : criteria.filter().name());
        filters.put("sort", criteria.order() == OffBrandMappingService.Order.PRODUCTS ? "" : criteria.order().name());
        filters.put("brandId", criteria.brandId() == null ? "" : criteria.brandId().toString());
        filters.put("minProducts", criteria.minProducts() == null ? "" : criteria.minProducts().toString());
        return filters;
    }
}
