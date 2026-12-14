package de.heinzdanner.produktkompass.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    interface TagUsage {
        Long getTagId();
        long getProducts();
    }

    interface CompanyMembership {
        Long getProductId();
        Long getCompanyId();
    }

    /** Products per editorial brand: own brand or a mapped OFF brand, each product counted once. */
    @Query("""
            SELECT b.id AS tagId, COUNT(DISTINCT p.id) AS products
            FROM Product p LEFT JOIN p.brand productBrand
                 LEFT JOIN p.openFoodFactsData data LEFT JOIN data.catalogBrands offBrand LEFT JOIN offBrand.brand mapped
                 JOIN Brand b ON b = productBrand OR b = mapped
            GROUP BY b.id
            """)
    List<TagUsage> brandUsage();

    /** Distinct product/company pairs via product company, editorial brand company or mapped OFF brand company. */
    @Query("""
            SELECT DISTINCT p.id AS productId, c.id AS companyId
            FROM Product p LEFT JOIN p.company productCompany
                 LEFT JOIN p.brand productBrand LEFT JOIN productBrand.company brandCompany
                 LEFT JOIN p.openFoodFactsData data LEFT JOIN data.catalogBrands offBrand
                 LEFT JOIN offBrand.brand mapped LEFT JOIN mapped.company mappedCompany
                 JOIN Company c ON c = productCompany OR c = brandCompany OR c = mappedCompany
            """)
    List<CompanyMembership> companyMemberships();

    @Override
    @EntityGraph(attributePaths = {"brand", "company", "openFoodFactsData"})
    Page<Product> findAll(Specification<Product> specification, Pageable pageable);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.categories WHERE p.id IN :ids")
    List<Product> findPageCategories(@Param("ids") List<Long> ids);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.sources WHERE p.id IN :ids")
    List<Product> findPageSources(@Param("ids") List<Long> ids);

    @Query("""
            SELECT candidate.id FROM Product candidate, Product base
            WHERE base.id = :productId AND candidate.id <> base.id
              AND EXISTS (
                SELECT category.id FROM Product categoryProduct JOIN categoryProduct.categories category
                WHERE categoryProduct.id = candidate.id AND category MEMBER OF base.categories
              )
            ORDER BY (
                CASE WHEN candidate.nutritionGrade = base.nutritionGrade
                  OR (candidate.nutritionGrade IS NULL AND base.nutritionGrade IS NULL) THEN 2 ELSE 0 END
                + CASE WHEN candidate.packagingType = base.packagingType
                  OR (candidate.packagingType IS NULL AND base.packagingType IS NULL) THEN 1 ELSE 0 END
                + CASE WHEN candidate.madeInGermany = base.madeInGermany
                  OR (candidate.madeInGermany IS NULL AND base.madeInGermany IS NULL) THEN 1 ELSE 0 END
                + (SELECT COUNT(DISTINCT matchingLabel) FROM Product labelProduct JOIN labelProduct.labels matchingLabel
                   WHERE labelProduct.id = candidate.id AND matchingLabel MEMBER OF base.labels)
            ) DESC, candidate.id ASC
            """)
    List<Long> findAutomaticAlternativeIds(@Param("productId") Long productId, Pageable pageable);

    @EntityGraph(attributePaths = {"brand", "company", "openFoodFactsData"})
    @Query("SELECT p FROM Product p WHERE p.id IN :ids")
    List<Product> findAlternativeProductsByIds(@Param("ids") List<Long> ids);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.labels WHERE p.id IN :ids")
    List<Product> findPageLabels(@Param("ids") List<Long> ids);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.alternativeProducts a LEFT JOIN FETCH a.brand WHERE p.id IN :ids")
    List<Product> findPageAlternatives(@Param("ids") List<Long> ids);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.brand b LEFT JOIN FETCH p.company c LEFT JOIN FETCH p.categories cat LEFT JOIN FETCH p.sources s LEFT JOIN FETCH p.labels LEFT JOIN FETCH p.openFoodFactsData")
    List<Product> findAllWithDetails();

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.brand b LEFT JOIN FETCH p.company c LEFT JOIN FETCH p.categories cat LEFT JOIN FETCH p.sources s LEFT JOIN FETCH p.labels LEFT JOIN FETCH p.alternativeProducts alt LEFT JOIN FETCH alt.brand LEFT JOIN FETCH p.openFoodFactsData WHERE p.id = :id")
    Optional<Product> findByIdWithDetails(@Param("id") Long id);

    @Query("SELECT DISTINCT p FROM Product p LEFT JOIN FETCH p.brand b LEFT JOIN FETCH p.company c LEFT JOIN FETCH p.categories cat LEFT JOIN FETCH p.sources s LEFT JOIN FETCH p.labels LEFT JOIN FETCH p.alternativeProducts alt LEFT JOIN FETCH alt.brand LEFT JOIN FETCH p.openFoodFactsData WHERE p.alternativeProducts IS NOT EMPTY")
    List<Product> findAllWithAlternatives();

    @Query("SELECT p FROM Product p JOIN p.categories c WHERE c.id = :categoryId")
    List<Product> findByCategoryId(@Param("categoryId") Long categoryId);

    List<Product> findByBrandId(Long brandId);
}
