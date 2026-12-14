package de.heinzdanner.produktkompass.web;

import java.util.ArrayList;
import java.util.List;

/** Binds the indexed rows ({@code rows[0].id}, ...) of the OFF brand mapping table form. */
public class OffBrandBatchForm {
    private List<Row> rows = new ArrayList<>();

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }

    public static class Row {
        private Long id;
        private Long original;
        private Long brandId;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getOriginal() { return original; }
        public void setOriginal(Long original) { this.original = original; }
        public Long getBrandId() { return brandId; }
        public void setBrandId(Long brandId) { this.brandId = brandId; }
    }
}
