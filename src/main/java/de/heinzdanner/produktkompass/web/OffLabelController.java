package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.OffLabelService;
import de.heinzdanner.produktkompass.product.OffLabelVisibility;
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
public class OffLabelController {
    private static final String PATH = "/admin/off-labels";

    private final OffLabelService labels;

    public OffLabelController(OffLabelService labels) {
        this.labels = labels;
    }

    @GetMapping(PATH)
    public String page(@RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "ALL") OffLabelService.Filter filter,
                       @RequestParam(defaultValue = "0") int page, Model model) {
        var labelPage = labels.page(query, filter, page);
        Map<String, String> filters = filters(query, filter);
        model.addAttribute("labelPage", labelPage);
        model.addAttribute("query", query);
        model.addAttribute("selectedFilter", filter);
        model.addAttribute("filters", OffLabelService.Filter.values());
        model.addAttribute("visibilities", OffLabelVisibility.values());
        model.addAttribute("minProducts", labels.getMinProducts());
        model.addAttribute("formContext", AdminListLinks.withPage(filters, labelPage.getNumber()));
        model.addAttribute("previousUrl", AdminListLinks.pageUrl(PATH, filters, labelPage.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl(PATH, filters, labelPage.getNumber() + 1));
        return "admin-off-labels";
    }

    @PostMapping(PATH)
    public String save(@ModelAttribute OffLabelBatchForm form,
                       @RequestParam(defaultValue = "") String query,
                       @RequestParam(defaultValue = "ALL") OffLabelService.Filter filter,
                       @RequestParam(defaultValue = "0") int page, RedirectAttributes redirect) {
        var result = labels.update(form.getRows().stream()
                .map(row -> row == null ? null
                        : new OffLabelService.Change(row.getId(), row.getOriginal(), row.getVisibility()))
                .toList());
        AdminBatchMessages.flash(result, redirect);
        return "redirect:" + AdminListLinks.pageUrl(PATH, filters(query, filter), page);
    }

    private static Map<String, String> filters(String query, OffLabelService.Filter filter) {
        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("query", query);
        filters.put("filter", filter == OffLabelService.Filter.ALL ? "" : filter.name());
        return filters;
    }
}
