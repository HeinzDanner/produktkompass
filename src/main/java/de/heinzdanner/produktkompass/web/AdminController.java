package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.product.BrandService;
import de.heinzdanner.produktkompass.product.Category;
import de.heinzdanner.produktkompass.product.CategoryService;
import de.heinzdanner.produktkompass.product.CompanyService;
import de.heinzdanner.produktkompass.product.IngredientStatus;
import de.heinzdanner.produktkompass.product.NutritionGrade;
import de.heinzdanner.produktkompass.product.OffCategoryMappingService;
import de.heinzdanner.produktkompass.product.PackagingType;
import de.heinzdanner.produktkompass.product.Product;
import de.heinzdanner.produktkompass.product.ProductLabel;
import de.heinzdanner.produktkompass.product.ProductQualityFilter;
import de.heinzdanner.produktkompass.product.ProductService;
import de.heinzdanner.produktkompass.product.Source;
import de.heinzdanner.produktkompass.product.SourceService;
import de.heinzdanner.produktkompass.product.dto.ProductRequest;
import de.heinzdanner.produktkompass.report.ProductReportService;
import de.heinzdanner.produktkompass.report.ReportStatus;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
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

    public AdminController(ProductService productService,
                           BrandService brandService,
                           CategoryService categoryService,
                           CompanyService companyService,
                           SourceService sourceService,
                           AuditLogService auditLogService,
                           ProductReportService reportService,
                           OffCategoryMappingService categoryMappingService) {
        this.productService = productService;
        this.brandService = brandService;
        this.categoryService = categoryService;
        this.companyService = companyService;
        this.sourceService = sourceService;
        this.auditLogService = auditLogService;
        this.reportService = reportService;
        this.categoryMappingService = categoryMappingService;
    }

    /** One overview tile; {@code url} is always built from fixed routes and enum names. */
    public record AdminTile(String label, long count, String url) {
    }

    /** One row of the admin product table. */
    public record AdminProductRow(Product product, String categories, String allCategories,
                                  int sourceCount, List<ProductQualityFilter> gaps) {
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
                        "/admin/category-mappings?unmappedOnly=true"));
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
    public String productList(@RequestParam(defaultValue = "") String query,
                              @RequestParam(defaultValue = "ALL") ProductQualityFilter quality,
                              @RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "20") int size,
                              Model model) {
        var productPage = productService.getAdminProductPage(query, quality, page, size);
        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("query", query);
        filters.put("quality", quality == ProductQualityFilter.ALL ? "" : quality.name());
        filters.put("size", size == 20 ? "" : String.valueOf(size));

        model.addAttribute("productPage", productPage);
        model.addAttribute("productRows", productPage.getContent().stream().map(this::toRow).toList());
        model.addAttribute("selectedQuery", query);
        model.addAttribute("selectedQuality", quality);
        model.addAttribute("qualityFilters", ProductQualityFilter.values());
        model.addAttribute("previousUrl", AdminListLinks.pageUrl("/admin/products", filters, productPage.getNumber() - 1));
        model.addAttribute("nextUrl", AdminListLinks.pageUrl("/admin/products", filters, productPage.getNumber() + 1));
        return "admin-products";
    }

    private AdminProductRow toRow(Product product) {
        List<String> names = product.getCategories().stream()
                .map(Category::getName)
                .sorted(Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .toList();
        String visible = String.join(", ", names.subList(0, Math.min(VISIBLE_CATEGORIES, names.size())));
        if (names.size() > VISIBLE_CATEGORIES) {
            visible += " +" + (names.size() - VISIBLE_CATEGORIES);
        }
        return new AdminProductRow(product, visible, String.join(", ", names),
                product.getSources().size(), ProductQualityFilter.gapsOf(product));
    }

    @GetMapping("/admin/products/new")
    public String newProductForm(Model model) {
        if (!model.containsAttribute("productRequest")) {
            model.addAttribute("productRequest", emptyProductRequest());
        }
        populateSharedLists(model);
        return "admin-product-new";
    }

    @PostMapping("/admin/products")
    public String createProduct(@Valid @ModelAttribute("productRequest") ProductRequest productRequest,
                                BindingResult bindingResult,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            populateSharedLists(model);
            return "admin-product-new";
        }

        productService.createProduct(productRequest);
        redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde angelegt.");
        return PRODUCT_LIST_REDIRECT;
    }

    @GetMapping("/admin/products/{id}/edit")
    public String editProductForm(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        Product product = productService.getProductById(id).orElse(null);
        if (product == null) {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
            return PRODUCT_LIST_REDIRECT;
        }

        if (!model.containsAttribute("productRequest")) {
            model.addAttribute("productRequest", toProductRequest(product));
        }
        model.addAttribute("productId", id);
        populateSharedLists(model);
        populateAlternativeOptions(model, id, (ProductRequest) model.getAttribute("productRequest"));
        return "admin-product-edit";
    }

    @PostMapping("/admin/products/{id}")
    public String updateProduct(@PathVariable Long id,
                                @Valid @ModelAttribute("productRequest") ProductRequest productRequest,
                                BindingResult bindingResult,
                                Model model,
                                RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            model.addAttribute("productId", id);
            populateSharedLists(model);
            populateAlternativeOptions(model, id, productRequest);
            return "admin-product-edit";
        }

        if (productService.updateProduct(id, productRequest).isEmpty()) {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
        } else {
            redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde aktualisiert.");
        }
        return PRODUCT_LIST_REDIRECT;
    }

    @PostMapping("/admin/products/{id}/delete")
    public String deleteProduct(@PathVariable Long id,
                                @RequestParam(defaultValue = "false") boolean confirm,
                                RedirectAttributes redirectAttributes) {
        if (!confirm) {
            redirectAttributes.addFlashAttribute(ERROR,
                    "Bitte bestätige das Löschen mit dem Häkchen „Ja, endgültig löschen“.");
            redirectAttributes.addAttribute("id", id);
            return "redirect:/admin/products/{id}/edit";
        }
        if (productService.deleteProduct(id)) {
            redirectAttributes.addFlashAttribute(SUCCESS, "Produkt wurde gelöscht.");
        } else {
            redirectAttributes.addFlashAttribute(ERROR, PRODUCT_NOT_FOUND);
        }
        return PRODUCT_LIST_REDIRECT;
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