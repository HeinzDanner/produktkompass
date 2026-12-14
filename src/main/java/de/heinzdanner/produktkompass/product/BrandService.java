package de.heinzdanner.produktkompass.product;

import de.heinzdanner.produktkompass.audit.AuditLogService;
import de.heinzdanner.produktkompass.product.dto.BrandRequest;
import de.heinzdanner.produktkompass.product.dto.LookupOption;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Collection;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class BrandService {

    private final BrandRepository brandRepository;
    private final CompanyRepository companyRepository;
    private final AuditLogService auditLogService;
    private final MasterDataUsageService usageService;
    private final OffBrandAutoMapper autoMapper;

    /** Result of creating a brand, including OFF brands that were mapped automatically. */
    public record Creation(Brand brand, int autoMappedOffBrands) {}

    public BrandService(BrandRepository brandRepository, CompanyRepository companyRepository,
                        AuditLogService auditLogService, MasterDataUsageService usageService,
                        OffBrandAutoMapper autoMapper) {
        this.brandRepository = brandRepository;
        this.companyRepository = companyRepository;
        this.auditLogService = auditLogService;
        this.usageService = usageService;
        this.autoMapper = autoMapper;
    }

    public List<Brand> getAllBrands() {
        return brandRepository.findAll();
    }

    public Page<Brand> getBrandPage(String query, int page, int size) {
        return brandRepository.search(MasterDataPaging.pattern(query), MasterDataPaging.request(page, size, "name"));
    }

    public List<LookupOption> getBrandOptions(Collection<Long> selectedIds) {
        return MasterDataPaging.options(selectedIds, getBrandPage("", 0, 20).getContent(),
                brandRepository::findById, Brand::getId, Brand::getName);
    }

    public Optional<Brand> getBrandById(Long id) {
        return brandRepository.findById(id);
    }

    @Transactional
    public Brand createBrand(BrandRequest request) {
        return create(request).brand();
    }

    /** Creates a brand and maps still unmapped OFF brands with exactly the same normalized name. */
    @Transactional
    public Creation create(BrandRequest request) {
        Brand brand = new Brand(request.name(), request.description());
        brand.setCompany(resolveCompany(request.companyId()));
        Brand savedBrand = brandRepository.save(brand);
        auditLogService.logAction("Brand", savedBrand.getId(), "CREATE", "Created brand: " + savedBrand.getName());
        return new Creation(savedBrand, autoMapper.mapForNewBrand(savedBrand));
    }

    @Transactional
    public Optional<Brand> updateBrand(Long id, BrandRequest request) {
        return brandRepository.findById(id)
                .map(existingBrand -> {
                    existingBrand.setName(request.name());
                    existingBrand.setDescription(request.description());
                    existingBrand.setCompany(resolveCompany(request.companyId()));
                    Brand updatedBrand = brandRepository.save(existingBrand);
                    auditLogService.logAction("Brand", updatedBrand.getId(), "UPDATE", "Updated brand: " + updatedBrand.getName());
                    return updatedBrand;
                });
    }

    private Company resolveCompany(Long companyId) {
        if (companyId == null) return null;
        return companyRepository.findById(companyId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unternehmen nicht gefunden: " + companyId));
    }

    @Transactional
    public boolean deleteBrand(Long id) {
        if (!brandRepository.existsById(id)) {
            return false;
        }

        usageService.requireUnused(MasterDataUsageService.Type.BRAND, id);
        brandRepository.deleteById(id);
        auditLogService.logAction("Brand", id, "DELETE", "Deleted brand with id: " + id);
        return true;
    }
}
