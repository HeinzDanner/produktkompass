ALTER TABLE brands ADD COLUMN company_id BIGINT REFERENCES companies(id);
CREATE INDEX idx_brands_company ON brands(company_id);

ALTER TABLE off_brands ADD COLUMN brand_id BIGINT REFERENCES brands(id);
ALTER TABLE off_brands ADD COLUMN mapping_source VARCHAR(10);
ALTER TABLE off_brands ADD CONSTRAINT chk_off_brands_mapping_source
    CHECK (mapping_source IS NULL OR mapping_source IN ('MANUAL', 'AUTO'));
CREATE INDEX idx_off_brands_brand ON off_brands(brand_id);
