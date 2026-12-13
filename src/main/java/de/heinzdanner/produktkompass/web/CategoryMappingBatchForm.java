package de.heinzdanner.produktkompass.web;

import java.util.ArrayList;
import java.util.List;

/** Binds the indexed rows ({@code rows[0].value}, ...) of the OFF category mapping table form. */
public class CategoryMappingBatchForm {
    private List<Row> rows = new ArrayList<>();

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }

    public static class Row {
        private String value;
        private Long original;
        private Long categoryId;

        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
        public Long getOriginal() { return original; }
        public void setOriginal(Long original) { this.original = original; }
        public Long getCategoryId() { return categoryId; }
        public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }
    }
}
