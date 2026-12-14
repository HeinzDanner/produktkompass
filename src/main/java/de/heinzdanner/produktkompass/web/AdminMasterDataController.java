package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.BrandService;
import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.product.CompanyService;
import de.heinzdanner.produktkompass.product.SourceService;
import de.heinzdanner.produktkompass.product.MasterDataInUseException;
import de.heinzdanner.produktkompass.product.dto.BrandRequest;
import de.heinzdanner.produktkompass.product.dto.CategoryRequest;
import de.heinzdanner.produktkompass.product.dto.CompanyRequest;
import de.heinzdanner.produktkompass.product.dto.SourceRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * List, create, edit and delete pages for brands, companies, categories and sources.
 * All four types share one list template and the same handler flow; redirects always
 * point to the fixed list route of the type.
 */
@Controller
public class AdminMasterDataController {

    private static final int PAGE_SIZE = 20;
    private static final String SUCCESS = "adminSuccess";
    private static final String ERROR = "adminError";

    /** Static description of one master-data type for the shared list template. */
    public record MasterType(String key, String path, String title, String singular, String createLabel,
                             String requestName, String idName, String editView) {
    }

    static final MasterType BRANDS = new MasterType("brands", "/admin/brands", "Marken", "Marke",
            "Marke anlegen", "brandRequest", "brandId", "admin-brand-edit");
    static final MasterType COMPANIES = new MasterType("companies", "/admin/companies", "Unternehmen", "Unternehmen",
            "Unternehmen anlegen", "companyRequest", "companyId", "admin-company-edit");
    static final MasterType CATEGORIES = new MasterType("categories", "/admin/categories", "Kategorien", "Kategorie",
            "Kategorie anlegen", "categoryRequest", "categoryId", "admin-category-edit");
    static final MasterType SOURCES = new MasterType("sources", "/admin/sources", "Quellen", "Quelle",
            "Quelle anlegen", "sourceRequest", "sourceId", "admin-source-edit");

    private final BrandService brandService;
    private final CategoryService categoryService;
    private final CompanyService companyService;
    private final SourceService sourceService;

    public AdminMasterDataController(BrandService brandService, CategoryService categoryService,
                                     CompanyService companyService, SourceService sourceService) {
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.companyService = companyService;
        this.sourceService = sourceService;
    }

    // ---- list pages ----

    @GetMapping("/admin/brands")
    public String brands(@RequestParam(defaultValue = "") String query,
                         @RequestParam(defaultValue = "0") int page,
                         @RequestParam(defaultValue = "false") boolean create, Model model) {
        model.addAttribute(BRANDS.requestName(), new BrandRequest("", ""));
        model.addAttribute("createOpen", create);
        addCompanyOptions(model, null);
        return list(BRANDS, query, brandService.getBrandPage(query, page, PAGE_SIZE), model);
    }

    @GetMapping("/admin/companies")
    public String companies(@RequestParam(defaultValue = "") String query,
                            @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute(COMPANIES.requestName(), new CompanyRequest("", "", "", ""));
        return list(COMPANIES, query, companyService.getCompanyPage(query, page, PAGE_SIZE), model);
    }

    @GetMapping("/admin/categories")
    public String categories(@RequestParam(defaultValue = "") String query,
                             @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute(CATEGORIES.requestName(), new CategoryRequest("", ""));
        return list(CATEGORIES, query, categoryService.getCategoryPage(query, page, PAGE_SIZE), model);
    }

    @GetMapping("/admin/sources")
    public String sources(@RequestParam(defaultValue = "") String query,
                          @RequestParam(defaultValue = "0") int page, Model model) {
        model.addAttribute(SOURCES.requestName(), new SourceRequest("", "", "", null));
        return list(SOURCES, query, sourceService.getSourcePage(query, page, PAGE_SIZE), model);
    }

    // ---- create ----

    @PostMapping("/admin/brands")
    public String createBrand(@Valid @ModelAttribute("brandRequest") BrandRequest request, BindingResult result,
                              Model model, RedirectAttributes redirect) {
        addCompanyOptions(model, request.companyId());
        return create(BRANDS, result, model, redirect,
                () -> brandService.getBrandPage("", 0, PAGE_SIZE), () -> brandCreated(brandService.create(request), redirect));
    }

    @PostMapping("/admin/companies")
    public String createCompany(@Valid @ModelAttribute("companyRequest") CompanyRequest request, BindingResult result,
                                Model model, RedirectAttributes redirect) {
        return create(COMPANIES, result, model, redirect,
                () -> companyService.getCompanyPage("", 0, PAGE_SIZE), () -> companyService.createCompany(request));
    }

    @PostMapping("/admin/categories")
    public String createCategory(@Valid @ModelAttribute("categoryRequest") CategoryRequest request, BindingResult result,
                                 Model model, RedirectAttributes redirect) {
        return create(CATEGORIES, result, model, redirect,
                () -> categoryService.getCategoryPage("", 0, PAGE_SIZE), () -> categoryService.createCategory(request));
    }

    @PostMapping("/admin/sources")
    public String createSource(@Valid @ModelAttribute("sourceRequest") SourceRequest request, BindingResult result,
                               Model model, RedirectAttributes redirect) {
        return create(SOURCES, result, model, redirect,
                () -> sourceService.getSourcePage("", 0, PAGE_SIZE), () -> sourceService.createSource(request));
    }

    // ---- edit forms ----

    @GetMapping("/admin/brands/{id}/edit")
    public String editBrandForm(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        var request = brandService.getBrandById(id).map(brand -> new BrandRequest(brand.getName(), brand.getDescription(),
                brand.getCompany() == null ? null : brand.getCompany().getId()));
        addCompanyOptions(model, request.map(BrandRequest::companyId).orElse(null));
        return editForm(BRANDS, id, model, redirect, request);
    }

    @GetMapping("/admin/companies/{id}/edit")
    public String editCompanyForm(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        return editForm(COMPANIES, id, model, redirect, companyService.getCompanyById(id)
                .map(company -> new CompanyRequest(company.getName(), company.getWebsite(),
                        company.getCountry(), company.getDescription())));
    }

    @GetMapping("/admin/categories/{id}/edit")
    public String editCategoryForm(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        return editForm(CATEGORIES, id, model, redirect, categoryService.getCategoryById(id)
                .map(category -> new CategoryRequest(category.getName(), category.getDescription())));
    }

    @GetMapping("/admin/sources/{id}/edit")
    public String editSourceForm(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        return editForm(SOURCES, id, model, redirect, sourceService.getSourceById(id)
                .map(source -> new SourceRequest(source.getTitle(), source.getUrl(),
                        source.getType(), source.getVerifiedAt())));
    }

    // ---- update ----

    @PostMapping("/admin/brands/{id}")
    public String updateBrand(@PathVariable Long id, @Valid @ModelAttribute("brandRequest") BrandRequest request,
                              BindingResult result, Model model, RedirectAttributes redirect) {
        addCompanyOptions(model, request.companyId());
        return update(BRANDS, id, result, model, redirect, () -> brandService.updateBrand(id, request));
    }

    @PostMapping("/admin/companies/{id}")
    public String updateCompany(@PathVariable Long id, @Valid @ModelAttribute("companyRequest") CompanyRequest request,
                                BindingResult result, Model model, RedirectAttributes redirect) {
        return update(COMPANIES, id, result, model, redirect, () -> companyService.updateCompany(id, request));
    }

    @PostMapping("/admin/categories/{id}")
    public String updateCategory(@PathVariable Long id, @Valid @ModelAttribute("categoryRequest") CategoryRequest request,
                                 BindingResult result, Model model, RedirectAttributes redirect) {
        return update(CATEGORIES, id, result, model, redirect, () -> categoryService.updateCategory(id, request));
    }

    @PostMapping("/admin/sources/{id}")
    public String updateSource(@PathVariable Long id, @Valid @ModelAttribute("sourceRequest") SourceRequest request,
                               BindingResult result, Model model, RedirectAttributes redirect) {
        return update(SOURCES, id, result, model, redirect, () -> sourceService.updateSource(id, request));
    }

    // ---- delete ----

    @PostMapping("/admin/brands/{id}/delete")
    public String deleteBrand(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirm, RedirectAttributes redirect) {
        return delete(BRANDS, id, confirm, redirect, () -> brandService.deleteBrand(id));
    }

    @PostMapping("/admin/companies/{id}/delete")
    public String deleteCompany(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirm, RedirectAttributes redirect) {
        return delete(COMPANIES, id, confirm, redirect, () -> companyService.deleteCompany(id));
    }

    @PostMapping("/admin/categories/{id}/delete")
    public String deleteCategory(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirm, RedirectAttributes redirect) {
        return delete(CATEGORIES, id, confirm, redirect, () -> categoryService.deleteCategory(id));
    }

    @PostMapping("/admin/sources/{id}/delete")
    public String deleteSource(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean confirm, RedirectAttributes redirect) {
        return delete(SOURCES, id, confirm, redirect, () -> sourceService.deleteSource(id));
    }

    // ---- shared flow ----

    private String list(MasterType type, String query, Page<?> page, Model model) {
        Map<String, String> filters = Map.of("query", query);
        model.addAttribute("master", type);
        model.addAttribute("items", page);
        model.addAttribute("selectedQuery", query);
        model.addAttribute("previousUrl", AdminListLinks.pageUrl(type.path(), filters, page.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl(type.path(), filters, page.getNumber() + 1));
        if (!model.containsAttribute("createOpen")) {
            model.addAttribute("createOpen", false);
        }
        return "admin-master-data";
    }

    private String create(MasterType type, BindingResult result, Model model, RedirectAttributes redirect,
                          Supplier<Page<?>> firstPage, Runnable action) {
        if (result.hasErrors()) {
            model.addAttribute("createOpen", true);
            return list(type, "", firstPage.get(), model);
        }
        action.run();
        if (!redirect.getFlashAttributes().containsKey(SUCCESS)) {
            redirect.addFlashAttribute(SUCCESS, type.singular() + " wurde angelegt.");
        }
        return redirectTo(type);
    }

    private static void brandCreated(BrandService.Creation creation, RedirectAttributes redirect) {
        int mapped = creation.autoMappedOffBrands();
        if (mapped == 0) return;
        redirect.addFlashAttribute(SUCCESS, "Marke wurde angelegt. " + mapped
                + (mapped == 1 ? " OFF-Marke" : " OFF-Marken") + " automatisch zugeordnet.");
        redirect.addFlashAttribute("adminSuccessUrl", "/admin/off-brands?brandId=" + creation.brand().getId());
        redirect.addFlashAttribute("adminSuccessLink", "Zuordnungen anzeigen");
    }

    private void addCompanyOptions(Model model, Long selectedId) {
        model.addAttribute("companyOptions",
                companyService.getCompanyOptions(selectedId == null ? List.of() : List.of(selectedId)));
    }

    private String editForm(MasterType type, Long id, Model model, RedirectAttributes redirect,
                            Optional<?> request) {
        if (request.isEmpty()) {
            redirect.addFlashAttribute(ERROR, type.singular() + " wurde nicht gefunden.");
            return redirectTo(type);
        }
        if (!model.containsAttribute(type.requestName())) {
            model.addAttribute(type.requestName(), request.get());
        }
        model.addAttribute(type.idName(), id);
        return type.editView();
    }

    private String update(MasterType type, Long id, BindingResult result, Model model, RedirectAttributes redirect,
                          Supplier<Optional<?>> action) {
        if (result.hasErrors()) {
            model.addAttribute(type.idName(), id);
            return type.editView();
        }
        if (action.get().isEmpty()) {
            redirect.addFlashAttribute(ERROR, type.singular() + " wurde nicht gefunden.");
        } else {
            redirect.addFlashAttribute(SUCCESS, type.singular() + " wurde aktualisiert.");
        }
        return redirectTo(type);
    }

    private String delete(MasterType type, Long id, boolean confirm, RedirectAttributes redirect, Supplier<Boolean> action) {
        if (!confirm) {
            redirect.addFlashAttribute(ERROR, "Bitte bestätige das Löschen mit dem Häkchen „Ja, endgültig löschen“.");
            return "redirect:" + type.path() + "/" + id + "/edit";
        }
        try {
            if (Boolean.TRUE.equals(action.get())) {
                redirect.addFlashAttribute(SUCCESS, type.singular() + " wurde gelöscht.");
            } else {
                redirect.addFlashAttribute(ERROR, type.singular() + " wurde nicht gefunden.");
            }
        } catch (MasterDataInUseException exception) {
            redirect.addFlashAttribute(ERROR, exception.getReason());
            redirect.addFlashAttribute("adminErrorUrl", exception.getUsageUrl());
            redirect.addFlashAttribute("adminErrorLink", exception.getUsageLink());
            return "redirect:" + type.path() + "/" + id + "/edit";
        }
        return redirectTo(type);
    }

    private static String redirectTo(MasterType type) {
        return "redirect:" + type.path();
    }
}