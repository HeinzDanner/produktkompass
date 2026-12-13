package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.product.dto.ProductRequest;
import de.heinzdanner.produktkompass.product.dto.ProductResponse;
import de.heinzdanner.produktkompass.product.dto.ProductSummary;
import de.heinzdanner.produktkompass.user.AppUser;
import de.heinzdanner.produktkompass.usertag.UserTag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final BrandRepository brandRepository;
    private final CategoryRepository categoryRepository;
    private final CompanyRepository companyRepository;
    private final SourceRepository sourceRepository;
    private final AuditLogService auditLogService;

    public ProductService(ProductRepository productRepository,
                          BrandRepository brandRepository,
                          CategoryRepository categoryRepository,
                          CompanyRepository companyRepository,
                          SourceRepository sourceRepository,
                          AuditLogService auditLogService) {
        this.productRepository = productRepository;
        this.brandRepository = brandRepository;
        this.categoryRepository = categoryRepository;
        this.companyRepository = companyRepository;
        this.sourceRepository = sourceRepository;
        this.auditLogService = auditLogService;
    }

    public List<Product> getAllProducts() {
        return productRepository.findAllWithDetails();
    }

    public Page<ProductSummary> searchPage(String text, Long brandId, Long categoryId, ProductLabel label,
                                           NutritionGrade grade, Boolean madeInGermany, Long tagId,
                                           String username, int page, int size) {
        return searchPage(text, brandId, categoryId, label, grade, madeInGermany, tagId, username,
                false, page, size);
    }

    /**
     * @param includeOpenFoodFactsLabels when {@code true}, a label filter also matches products whose unverified
     *                                   OFF label tags contain an exact equivalent tag; editorial labels still match.
     */
    public Page<ProductSummary> searchPage(String text, Long brandId, Long categoryId, ProductLabel label,
                                           NutritionGrade grade, Boolean madeInGermany, Long tagId,
                                           String username, boolean includeOpenFoodFactsLabels,
                                           int page, int size) {
        return searchPage(text, brandId, categoryId, label, grade, madeInGermany, tagId, username,
                includeOpenFoodFactsLabels, page, size, null);
    }

    public Page<ProductSummary> searchPage(String text, Long brandId, Long categoryId, ProductLabel label,
                                           NutritionGrade grade, Boolean madeInGermany, Long tagId,
                                           String username, boolean includeOpenFoodFactsLabels,
                                           int page, int size, String offCategory) {
        var filter = ProductSearch.matching(text, brandId, categoryId, label, grade, madeInGermany, tagId,
                username, includeOpenFoodFactsLabels).and(ProductSearch.offCategory(offCategory));
        return searchRankedPage(filter.and(ProductSearch.ranking(username, text)), page, size);
    }

    public Page<Product> getAdminProductPage(String text, int page, int size) {
        return getAdminProductPage(text, ProductQualityFilter.ALL, page, size);
    }

    public Page<Product> getAdminProductPage(String text, ProductQualityFilter quality, int page, int size) {
        return getAdminProductPage(new AdminProductFilter(text, quality, null, null, null, null), page, size);
    }

    public Page<Product> getAdminProductPage(AdminProductFilter filter, int page, int size) {
        Page<Product> results = findPage(ProductSearch.adminMatching(filter), page, size);
        if (!results.isEmpty()) {
            List<Long> ids = results.getContent().stream().map(Product::getId).toList();
            productRepository.findPageSources(ids);
            productRepository.findPageCategories(ids);
        }
        return results;
    }

    /** Use the original name/ID cursor, even when saving changes the name or closes a gap. */
    public Optional<Long> getNextAdminProductId(AdminProductFilter filter, String originalName, Long currentId) {
        Specification<Product> afterCurrent = (product, query, builder) -> builder.and(
                builder.notEqual(product.get("id"), currentId),
                builder.or(builder.greaterThan(product.get("name"), originalName),
                        builder.and(builder.equal(product.get("name"), originalName),
                                builder.greaterThan(product.get("id"), currentId))));
        return productRepository.findBy(ProductSearch.adminMatching(filter).and(afterCurrent),
                query -> query.sortBy(Sort.by("name", "id")).first()).map(Product::getId);
    }

    /** Counts products with the given editorial gap in the database without loading them. */
    public long countAdminProducts(ProductQualityFilter quality) {
        return productRepository.count(ProductSearch.quality(quality));
    }

    public Page<ProductSummary> getProductsForCompany(Long companyId, int page, int size) {
        return findPage((product, query, builder) -> builder.equal(product.get("company").get("id"), companyId),
                page, size).map(ProductSummary::fromEntity);
    }

    public Page<ProductSummary> getFavoriteProductPage(String username, int page, int size) {
        return findPage((product, query, builder) -> {
            var favoriteFilter = query.subquery(Long.class);
            var owner = favoriteFilter.from(AppUser.class);
            favoriteFilter.select(owner.get("id")).where(
                    builder.equal(owner.get("username"), username),
                    builder.<Product, Set<Product>>isMember(product, owner.get("favoriteProducts")));
            return builder.exists(favoriteFilter);
        }, page, size).map(ProductSummary::fromEntity);
    }

    /**
     * Products tagged directly with an own tag. Brand assignments are intentionally not expanded.
     */
    public Page<ProductSummary> getTaggedProductPage(String username, Long tagId, int page, int size) {
        return findPage((product, query, builder) -> {
            var tagFilter = query.subquery(Long.class);
            var tag = tagFilter.from(UserTag.class);
            tagFilter.select(tag.get("id")).where(
                    builder.equal(tag.get("id"), tagId),
                    builder.equal(tag.get("owner").get("username"), username),
                    builder.<Product, Set<Product>>isMember(product, tag.get("products")));
            return builder.exists(tagFilter);
        }, page, size).map(ProductSummary::fromEntity);
    }

    public List<ProductOption> getProductOptions(List<Long> ids) {
        return ids.isEmpty() ? List.of() : productRepository.findAllById(ids).stream()
                .map(product -> new ProductOption(product.getId(), product.getName()))
                .toList();
    }

    public record ProductOption(Long id, String name) {
    }

    private Page<Product> findPage(Specification<Product> filter, int page, int size) {
        return findPage(filter, page, size, Sort.by("name").ascending().and(Sort.by("id")));
    }

    public Page<ProductSummary> searchRankedPage(Specification<Product> filter, int page, int size) {
        return findPage(filter, page, size, Sort.unsorted()).map(ProductSummary::fromEntity);
    }

    private Page<Product> findPage(Specification<Product> filter, int page, int size, Sort sort) {
        validatePage(page, size);
        Page<Product> results = productRepository.findAll(filter,
                PageRequest.of(page, size, sort));
        // Load collection data only for the bounded page, never in the paginated query.
        if (!results.isEmpty()) {
            productRepository.findPageCategories(results.getContent().stream().map(Product::getId).toList());
        }
        return results;
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page muss mindestens 0 sein; size muss zwischen 1 und 50 liegen.");
        }
    }

    public Optional<Product> getProductById(Long id) {
        Optional<Product> product = productRepository.findByIdWithDetails(id);
        product.ifPresent(this::initializeOffLabels);
        return product;
    }

    private void initializeOffLabels(Product product) {
        if (product.getOpenFoodFactsData() != null) {
            org.hibernate.Hibernate.initialize(product.getOpenFoodFactsData().getCatalogLabels());
        }
    }

    public List<Product> getAlternativeProducts(Long productId) {
        return getAlternativeSelection(productId).products();
    }

    public enum AlternativeOrigin { EDITORIAL, AUTOMATIC, NONE }

    public record AlternativeSelection(List<Product> products, AlternativeOrigin origin) {
        public AlternativeSelection {
            products = List.copyOf(products);
        }
    }

    public AlternativeSelection getAlternativeSelection(Long productId) {
        Optional<Product> baseProductOptional = productRepository.findByIdWithDetails(productId);
        if (baseProductOptional.isEmpty()) {
            return new AlternativeSelection(List.of(), AlternativeOrigin.NONE);
        }

        Product baseProduct = baseProductOptional.get();
        if (baseProduct.getAlternativeProducts() != null && !baseProduct.getAlternativeProducts().isEmpty()) {
            return new AlternativeSelection(baseProduct.getAlternativeProducts().stream().toList(),
                    AlternativeOrigin.EDITORIAL);
        }

        if (baseProduct.getCategories().isEmpty()) {
            return new AlternativeSelection(List.of(), AlternativeOrigin.NONE);
        }
        List<Long> ids = productRepository.findAutomaticAlternativeIds(productId, PageRequest.of(0, 6));
        if (ids.isEmpty()) {
            return new AlternativeSelection(List.of(), AlternativeOrigin.NONE);
        }
        List<Product> alternatives = productRepository.findAlternativeProductsByIds(ids);
        // Fetch each collection separately for the six selected products, without a collection-fetch page.
        productRepository.findPageCategories(ids);
        productRepository.findPageSources(ids);
        productRepository.findPageLabels(ids);
        productRepository.findPageAlternatives(ids);
        var byId = alternatives.stream().collect(java.util.stream.Collectors.toMap(Product::getId, product -> product));
        return new AlternativeSelection(ids.stream().map(id -> Objects.requireNonNull(byId.get(id),
                "Ausgewähltes Alternativprodukt wurde nicht gefunden: " + id)).toList(),
                AlternativeOrigin.AUTOMATIC);
    }

    public List<ProductResponse> getAlternativeProductResponses(Long productId) {
        return getAlternativeProducts(productId).stream().map(ProductResponse::fromEntity).toList();
    }

    public List<ProductSummary> getAlternativeProductSummaries(Long productId) {
        return getAlternativeProducts(productId).stream().map(ProductSummary::fromEntity).toList();
    }

    public List<Product> getProductsWithAlternatives() {
        return productRepository.findAllWithAlternatives();
    }

    public List<Product> searchProducts(String name, Long brandId, Long categoryId) {
        return searchProducts(name, brandId, categoryId, null, null, null);
    }

    public List<Product> searchProducts(String name, Long brandId, Long categoryId, ProductLabel label,
                                        NutritionGrade nutritionGrade, Boolean madeInGermany) {
        List<Product> products = productRepository.findAllWithDetails();

        if (name != null && !name.isBlank()) {
            String normalizedName = name.trim().toLowerCase();
            products = products.stream()
                    .filter(product -> matchesSearchTerm(product, normalizedName))
                    .toList();
        }

        if (brandId != null) {
            products = products.stream()
                    .filter(product -> product.getBrand() != null
                            && Objects.equals(product.getBrand().getId(), brandId))
                    .toList();
        }

        if (categoryId != null) {
            products = products.stream()
                    .filter(product -> product.getCategories() != null
                            && product.getCategories().stream()
                            .anyMatch(category -> Objects.equals(category.getId(), categoryId)))
                    .toList();
        }

        if (label != null) {
            products = products.stream()
                    .filter(product -> product.getLabels() != null && product.getLabels().contains(label))
                    .toList();
        }

        if (nutritionGrade != null) {
            products = products.stream()
                    .filter(product -> nutritionGrade.equals(product.getNutritionGrade()))
                    .toList();
        }

        if (madeInGermany != null) {
            products = products.stream()
                    .filter(product -> Objects.equals(product.getMadeInGermany(), madeInGermany))
                    .toList();
        }

        return products;
    }

    private boolean matchesSearchTerm(Product product, String searchTerm) {
        if (product.getName() != null && product.getName().toLowerCase().contains(searchTerm)) {
            return true;
        }
        if (product.getDescription() != null && product.getDescription().toLowerCase().contains(searchTerm)) {
            return true;
        }
        if (product.getBrand() != null && product.getBrand().getName() != null
                && product.getBrand().getName().toLowerCase().contains(searchTerm)) {
            return true;
        }
        if (product.getCompany() != null && product.getCompany().getName() != null
                && product.getCompany().getName().toLowerCase().contains(searchTerm)) {
            return true;
        }
        if (product.getCategories() != null && product.getCategories().stream()
                .anyMatch(category -> category.getName() != null && category.getName().toLowerCase().contains(searchTerm))) {
            return true;
        }
        return product.getLabels() != null && product.getLabels().stream()
                .map(Enum::name)
                .map(label -> label.toLowerCase().replace('_', ' '))
                .anyMatch(label -> label.contains(searchTerm));
    }

    public List<Product> searchProducts(String name, Long brandId) {
        return searchProducts(name, brandId, null);
    }

    public List<Product> searchProducts(String name) {
        return searchProducts(name, null, null);
    }

    public List<Product> getProductsByCategory(Long categoryId) {
        return productRepository.findByCategoryId(categoryId);
    }

    public List<Product> getProductsByBrand(Long brandId) {
        return productRepository.findAllWithDetails().stream()
                .filter(product -> product.getBrand() != null
                        && Objects.equals(product.getBrand().getId(), brandId))
                .toList();
    }

    public List<Product> getProductsByName(String name) {
        return searchProducts(name, null, null);
    }

    @Transactional
    public Product createProduct(ProductRequest request) {
        Product product = new Product(request.name(), request.description());

        product.setBrand(resolveBrand(request.brandId()));
        product.setCompany(resolveCompany(request.companyId()));
        product.setNutritionGrade(request.nutritionGrade() == null ? NutritionGrade.UNKNOWN : request.nutritionGrade());
        product.setPackagingType(request.packagingType());
        product.setPackageSize(request.packageSize());
        product.setMadeInGermany(request.madeInGermany());
        product.setContainsLactose(request.containsLactose() == null ? IngredientStatus.UNKNOWN : request.containsLactose());
        product.setContainsGluten(request.containsGluten() == null ? IngredientStatus.UNKNOWN : request.containsGluten());
        product.setContainsAlcohol(request.containsAlcohol() == null ? IngredientStatus.UNKNOWN : request.containsAlcohol());
        product.setContainsCaffeine(request.containsCaffeine() == null ? IngredientStatus.UNKNOWN : request.containsCaffeine());
        product.setLabels(new HashSet<>(request.labels()));
        product.setCategories(new HashSet<>(resolveCategories(request.categoryIds())));
        product.setSources(new HashSet<>(resolveSources(request.sourceIds())));
        product.setAlternativeProducts(new HashSet<>(resolveAlternatives(request.alternativeProductIds())));

        Product savedProduct = productRepository.save(product);
        auditLogService.logAction("Product", savedProduct.getId(), "CREATE", "Created product: " + savedProduct.getName());
        return savedProduct;
    }

    @Transactional
    public Optional<Product> updateProduct(Long id, ProductRequest request) {
        return productRepository.findById(id)
                .map(existingProduct -> {
                    existingProduct.setName(request.name());
                    existingProduct.setDescription(request.description());
                    existingProduct.setBrand(resolveBrand(request.brandId()));
                    existingProduct.setCompany(resolveCompany(request.companyId()));
                    existingProduct.setNutritionGrade(request.nutritionGrade() == null ? NutritionGrade.UNKNOWN : request.nutritionGrade());
                    existingProduct.setPackagingType(request.packagingType());
                    existingProduct.setPackageSize(request.packageSize());
                    existingProduct.setMadeInGermany(request.madeInGermany());
                    existingProduct.setContainsLactose(request.containsLactose() == null ? IngredientStatus.UNKNOWN : request.containsLactose());
                    existingProduct.setContainsGluten(request.containsGluten() == null ? IngredientStatus.UNKNOWN : request.containsGluten());
                    existingProduct.setContainsAlcohol(request.containsAlcohol() == null ? IngredientStatus.UNKNOWN : request.containsAlcohol());
                    existingProduct.setContainsCaffeine(request.containsCaffeine() == null ? IngredientStatus.UNKNOWN : request.containsCaffeine());
                    existingProduct.setLabels(new HashSet<>(request.labels()));
                    existingProduct.setCategories(new HashSet<>(resolveCategories(request.categoryIds())));
                    existingProduct.setSources(new HashSet<>(resolveSources(request.sourceIds())));
                    existingProduct.setAlternativeProducts(new HashSet<>(resolveAlternatives(request.alternativeProductIds())));
                    Product updatedProduct = productRepository.save(existingProduct);
                    initializeOffLabels(updatedProduct);
                    auditLogService.logAction("Product", updatedProduct.getId(), "UPDATE", "Updated product: " + updatedProduct.getName());
                    return updatedProduct;
                });
    }

    @Transactional
    public boolean deleteProduct(Long id) {
        if (!productRepository.existsById(id)) {
            return false;
        }

        productRepository.deleteById(id);
        auditLogService.logAction("Product", id, "DELETE", "Deleted product with id: " + id);
        return true;
    }

    private Brand resolveBrand(Long brandId) {
        if (brandId == null) {
            return null;
        }

        return brandRepository.findById(brandId)
                .orElseThrow(() -> new IllegalArgumentException("Marke nicht gefunden: " + brandId));
    }

    private Company resolveCompany(Long companyId) {
        if (companyId == null) {
            return null;
        }

        return companyRepository.findById(companyId)
                .orElseThrow(() -> new IllegalArgumentException("Unternehmen nicht gefunden: " + companyId));
    }

    private List<Category> resolveCategories(List<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return List.of();
        }

        List<Category> categories = categoryRepository.findAllById(categoryIds);
        if (categories.size() != new HashSet<>(categoryIds).size()) {
            throw new IllegalArgumentException("Eine oder mehrere Kategorien wurden nicht gefunden.");
        }
        return categories;
    }

    private List<Source> resolveSources(List<Long> sourceIds) {
        if (sourceIds == null || sourceIds.isEmpty()) {
            return List.of();
        }

        List<Source> sources = sourceRepository.findAllById(sourceIds);
        if (sources.size() != new HashSet<>(sourceIds).size()) {
            throw new IllegalArgumentException("Eine oder mehrere Quellen wurden nicht gefunden.");
        }
        return sources;
    }

    private List<Product> resolveAlternatives(List<Long> alternativeProductIds) {
        if (alternativeProductIds == null || alternativeProductIds.isEmpty()) {
            return List.of();
        }

        List<Product> alternatives = productRepository.findAllById(alternativeProductIds);
        if (alternatives.size() != new HashSet<>(alternativeProductIds).size()) {
            throw new IllegalArgumentException("Eine oder mehrere alternative Produkte wurden nicht gefunden.");
        }
        return alternatives;
    }
}
