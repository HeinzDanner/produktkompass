package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.product.AdminProductFilter;
import de.heinzdanner.produktkompass.product.BrandService;
import de.heinzdanner.produktkompass.product.Category;
import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.product.CompanyService;
import de.heinzdanner.produktkompass.product.IngredientStatus;
import de.heinzdanner.produktkompass.product.NutritionGrade;
import de.heinzdanner.produktkompass.product.OffBrandMappingService;
import de.heinzdanner.produktkompass.product.OffCategoryMappingService;
import de.heinzdanner.produktkompass.product.PackagingType;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductLabel;
import de.heinzdanner.produktkompass.product.ProductQualityFilter;
import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.product.Source;
import de.heinzdanner.produktkompass.product.SourceService;
import de.heinzdanner.produktkompass.product.dto.ProductRequest;
import de.heinzdanner.produktkompass.product.dto.OpenFoodFactsView;
import de.heinzdanner.produktkompass.report.ProductReportService;
import de.heinzdanner.produktkompass.report.ReportStatus;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Controller
public class AdminController {

    static final String PRODUCT_LIST_REDIRECT = "redirect:/admin/products";
    private static final String SUCCESS = "adminSuccess";
    private static final String ERROR = "adminError";
    private static final String PRODUCT_NOT_FOUND = "Produkt wurde nicht gefunden.";
    private static final int VISIBLE_CATEGORIES = 2;

    private final ProductService productService;
    private final BrandService brandService;
    private final CategoryService categoryService;
    private final CompanyService companyService;
    private final SourceService sourceService;
    private final AuditLogService auditLogService;
    private final ProductReportService reportService;
    private final OffCategoryMappingService categoryMappingService;
    private final OffBrandMappingService offBrandMappingService;

    public AdminController(ProductService productService,
                           BrandService brandService,
                           CategoryService categoryService,
                           CompanyService companyService,
                           SourceService sourceService,
                           AuditLogService auditLogService,
                           ProductReportService reportService,
                           OffCategoryMappingService categoryMappingService,
                           OffBrandMappingService offBrandMappingService) {
        this.productService = productService;
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.companyService = companyService;
        this.sourceService = sourceService;
        this.auditLogService = auditLogService;
        this.reportService = reportService;
        this.categoryMappingService = categoryMappingService;
        this.offBrandMappingService = offBrandMappingService;
    }

    /** One overview tile; {@code url} is always built from fixed routes and enum names. */
    public record AdminTile(String label, long count, String url) {
    }

    /** One row of the admin product table. */
    public record AdminProductRow(Product product, String categories, String allCategories,
                                  int sourceCount, List<ProductQualityFilter> gaps, String editUrl) {
    }

    public enum SaveAction { SAVE, NEXT }

    @ModelAttribute("selection")
    public AdminProductFilter selection(@RequestParam(defaultValue = "") String query,
                                        @RequestParam(defaultValue = "ALL") ProductQualityFilter quality,
                                        @RequestParam(required = false) Long filterBrandId,
                                        @RequestParam(required = false) Long filterCompanyId,
                                        @RequestParam(required = false) Long filterCategoryId,
                                        @RequestParam(required = false) Long filterSourceId) {
        for (Long id : new Long[]{filterBrandId, filterCompanyId, filterCategoryId, filterSourceId}) {
            if (id != null && id <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filter-IDs müssen positiv sein.");
            }
        }
        return new AdminProductFilter(query, quality, filterBrandId, filterCompanyId, filterCategoryId, filterSourceId);
    }

    @GetMapping("/admin")
    public String overview(Model model) {
        List<AdminTile> tiles = List.of(
                productTile(ProductQualityFilter.ALL, "Produkte gesamt"),
                productTile(ProductQualityFilter.MISSING_BRAND, "Ohne Marke"),
                productTile(ProductQualityFilter.MISSING_COMPANY, "Ohne Unternehmen"),
                productTile(ProductQualityFilter.MISSING_CATEGORY, "Ohne Kategorie"),
                productTile(ProductQualityFilter.MISSING_SOURCES, "Ohne Quellen"),
                productTile(ProductQualityFilter.MISSING_REVIEW_DATE, "Quelle ohne Prüfdatum"),
                new AdminTile("Offene Meldungen", reportService.countByStatus(ReportStatus.OPEN),
                        "/admin/reports?status=" + ReportStatus.OPEN.name()),
                new AdminTile("Nicht zugeordnete OFF-Kategorien", categoryMappingService.countUnmapped(),
                        "/admin/category-mappings?unmappedOnly=true"),
                new AdminTile("Nicht zugeordnete OFF-Marken (ab " + offBrandMappingService.getMinProducts()
                        + " Produkten)", offBrandMappingService.unmappedCount(),
                        "/admin/off-brands?filter=" + OffBrandMappingService.Filter.UNMAPPED.name()
                                + "&minProducts=" + offBrandMappingService.getMinProducts()));
        model.addAttribute("tiles", tiles);
        return "admin";
    }

    private AdminTile productTile(ProductQualityFilter filter, String label) {
        String url = filter == ProductQualityFilter.ALL
                ? "/admin/products"
                : "/admin/products?quality=" + filter.name();
        return new AdminTile(label, productService.countAdminProducts(filter), url);
    }

    @GetMapping("/admin/audit-log")
    public String auditLog(Model model) {
        model.addAttribute("auditLogs", auditLogService.getAllLogs());
        return "admin-audit-log";
    }

    @GetMapping("/admin/products")
    public String productList(@ModelAttribute("selection") AdminProductFilter selection,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "20") int size,
                              Model model) {
        var productPage = productService.getAdminProductPage(selection, page, size);
        Map<String, String> filters = AdminListLinks.productFilters(selection);
        filters.put("size", size == 20 ? "" : String.valueOf(size));

        model.addAttribute("productPage", productPage);
        model.addAttribute("productRows", productPage.getContent().stream().map(product -> toRow(product, selection)).toList());
        model.addAttribute("selectedQuery", selection.query());
        model.addAttribute("selectedQuality", selection.quality());
        model.addAttribute("selectionParameters", AdminListLinks.productFilters(selection));
        model.addAttribute("brandOptions", brandService.getBrandOptions(ids(selection.brandId())));
        model.addAttribute("companyOptions", companyService.getCompanyOptions(ids(selection.companyId())));
        model.addAttribute("categoryOptions", categoryService.getCategoryOptions(ids(selection.categoryId())));
        model.addAttribute("sourceOptions", sourceService.getSourceOptions(ids(selection.sourceId())));
        model.addAttribute("newProductUrl", AdminListLinks.url("/admin/products/new", filters));
        model.addAttribute("qualityFilters", ProductQualityFilter.values());
        model.addAttribute("previousUrl", AdminListLinks.pageUrl("/admin/products", filters, productPage.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl("/admin/products", filters, productPage.getNumber() + 1));
        return "admin-products";
    }

    private static List<Long> ids(Long id) {
        return id == null ? List.of() : List.of(id);
    }

    private AdminProductRow toRow(Product product, AdminProductFilter selection) {
        List<String> names = product.getCategories().stream()
                .map(Category::getName)
                .sorted(Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .toList();
        String visible = String.join(", ", names.subList(0, Math.min(VISIBLE_CATEGORIES, names.size())));
        if (names.size() > VISIBLE_CATEGORIES) {
            visible += " +" + (names.size() - VISIBLE_CATEGORIES);
        }
        return new AdminProductRow(product, visible, String.join(", ", names),
                product.getSources().size(), ProductQualityFilter.gapsOf(product),
                AdminListLinks.url("/admin/products/" + product.getId() + "/edit", AdminListLinks.productFilters(selection)));
    }

    @GetMapping("/admin/products/new")
    public String newProductForm(@ModelAttribute("selection") AdminProductFilter selection, Model model) {
        if (!model.containsAttribute("productRequest")) {
            model.addAttribute("productRequest", emptyProductRequest());
        }
        populateSharedLists(model);
        populateProductContext(model, selection, null);
        return "admin-product-new";
    }

    @PostMapping("/admin/products")
    public String createProduct(@Valid @ModelAttribute("productRequest") ProductRequest productRequest,
                                BindingResult bindingResult,
                                @ModelAttribute("selection") AdminProductFilter selection,
                                @RequestParam(defaultValue = "SAVE") SaveAction action,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateSharedLists(model);
            populateProductContext(model, selection, null);
            return "admin-product-new";
        }

        Product created = productService.createProduct(productRequest);
        redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde angelegt.");
        return afterSave(selection, action, action == SaveAction.NEXT
                ? productService.getNextAdminProductId(selection, created.getName(), created.getId()) : Optional.empty(),
                redirectAttributes);
    }

    @GetMapping("/admin/products/{id}/edit")
    public String editProductForm(@PathVariable Long id, @ModelAttribute("selection") AdminProductFilter selection,
                                  Model model, RedirectAttributes redirectAttributes) {
        Product product = productService.getProductById(id).orElse(null);
        if (product == null) {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
            return productListRedirect(selection);
        }

        if (!model.containsAttribute("productRequest")) {
            model.addAttribute("productRequest", toProductRequest(product));
        }
        model.addAttribute("productId", id);
        populateSharedLists(model);
        populateAlternativeOptions(model, id, (ProductRequest) model.getAttribute("productRequest"));
        populateProductContext(model, selection, product);
        return "admin-product-edit";
    }

    @PostMapping("/admin/products/{id}")
    public String updateProduct(@PathVariable Long id,
                                @Valid @ModelAttribute("productRequest") ProductRequest productRequest,
                                BindingResult bindingResult,
                                @ModelAttribute("selection") AdminProductFilter selection,
                                @RequestParam(defaultValue = "SAVE") SaveAction action,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        Product original = productService.getProductById(id).orElse(null);
        if (original == null) {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
            return productListRedirect(selection);
        }
        if (bindingResult.hasErrors()) {
            model.addAttribute("productId", id);
            populateSharedLists(model);
            populateAlternativeOptions(model, id, productRequest);
            populateProductContext(model, selection, original);
            return "admin-product-edit";
        }

        Optional<Long> next = action == SaveAction.NEXT
                ? productService.getNextAdminProductId(selection, original.getName(), id) : Optional.empty();
        if (productService.updateProduct(id, productRequest).isEmpty()) {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
            return productListRedirect(selection);
        } else {
            redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde aktualisiert.");
        }
        return afterSave(selection, action, next, redirectAttributes);
    }

    @PostMapping("/admin/products/{id}/delete")
    public String deleteProduct(@PathVariable Long id,
                                @RequestParam(defaultValue = "false") boolean confirm,
                                @ModelAttribute("selection") AdminProductFilter selection,
                                RedirectAttributes redirectAttributes) {
        if (!confirm) {
            redirectAttributes.addFlashAttribute(ERROR,
                    "Bitte bestätige das Löschen mit dem Häkchen „Ja, endgültig löschen“.");
            return "redirect:" + AdminListLinks.url("/admin/products/" + id + "/edit", AdminListLinks.productFilters(selection));
        }
        if (productService.deleteProduct(id)) {
            redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde gelöscht.");
        } else {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
        }
        return productListRedirect(selection);
    }

    private static String productListRedirect(AdminProductFilter selection) {
        return "redirect:" + AdminListLinks.url("/admin/products", AdminListLinks.productFilters(selection));
    }

    private static String afterSave(AdminProductFilter selection, SaveAction action, Optional<Long> next,
                                    RedirectAttributes redirect) {
        if (action == SaveAction.NEXT) {
            if (next.isPresent()) {
                return "redirect:" + AdminListLinks.url("/admin/products/" + next.get() + "/edit",
                        AdminListLinks.productFilters(selection));
            }
            redirect.addFlashAttribute(SUCCESS, "Keine weiteren Produkte in dieser Auswahl.");
        }
        return productListRedirect(selection);
    }

    private static void populateProductContext(Model model, AdminProductFilter selection, Product product) {
        model.addAttribute("selectionParameters", AdminListLinks.productFilters(selection));
        model.addAttribute("listUrl", AdminListLinks.url("/admin/products", AdminListLinks.productFilters(selection)));
        model.addAttribute("offData", product == null ? null : product.getOpenFoodFactsData());
        model.addAttribute("offView", product == null ? null : OpenFoodFactsView.from(product.getOpenFoodFactsData()));
    }

    private static ProductRequest emptyProductRequest() {
        return new ProductRequest(
                "", "", null, null,
                NutritionGrade.UNKNOWN, null, "", null,
                IngredientStatus.UNKNOWN, IngredientStatus.UNKNOWN, IngredientStatus.UNKNOWN, IngredientStatus.UNKNOWN,
                Set.<ProductLabel>of(),
                List.of(), List.of(), List.of());
    }

    /** Selected options plus a first page of master data and the enum values for the product form selects. */
    private void populateSharedLists(Model model) {
        ProductRequest request = (ProductRequest) model.getAttribute("productRequest");
        model.addAttribute("brandOptions", brandService.getBrandOptions(
                request == null || request.brandId() == null ? List.of() : List.of(request.brandId())));
        model.addAttribute("categoryOptions", categoryService.getCategoryOptions(request == null ? List.of() : request.categoryIds()));
        model.addAttribute("companyOptions", companyService.getCompanyOptions(
                request == null || request.companyId() == null ? List.of() : List.of(request.companyId())));
        model.addAttribute("sourceOptions", sourceService.getSourceOptions(request == null ? List.of() : request.sourceIds()));
        model.addAttribute("nutritionGrades", NutritionGrade.values());
        model.addAttribute("packagingTypes", PackagingType.values());
        model.addAttribute("ingredientStatuses", IngredientStatus.values());
        model.addAttribute("productLabels", ProductLabel.values());
    }

    private void populateAlternativeOptions(Model model, Long productId, ProductRequest request) {
        var options = new LinkedHashMap<Long, ProductService.ProductOption>();
        productService.getProductOptions(request.alternativeProductIds())
                .forEach(option -> options.put(option.id(), option));
        productService.searchPage(null, null, null, null, null, null, null, null, 0, 20)
                .forEach(product -> options.putIfAbsent(product.id(),
                        new ProductService.ProductOption(product.id(), product.name())));
        options.remove(productId);
        model.addAttribute("allProducts", options.values());
    }

    private ProductRequest toProductRequest(Product product) {
        return new ProductRequest(
                product.getName(),
                product.getDescription(),
                product.getBrand() != null ? product.getBrand().getId() : null,
                product.getCompany() != null ? product.getCompany().getId() : null,
                product.getNutritionGrade(),
                product.getPackagingType(),
                product.getPackageSize(),
                product.getMadeInGermany(),
                product.getContainsLactose(),
                product.getContainsGluten(),
                product.getContainsAlcohol(),
                product.getContainsCaffeine(),
                new HashSet<>(product.getLabels()),
                product.getCategories().stream().map(Category::getId).toList(),
                product.getSources().stream().map(Source::getId).toList(),
                product.getAlternativeProducts().stream().map(Product::getId).toList());
    }
}