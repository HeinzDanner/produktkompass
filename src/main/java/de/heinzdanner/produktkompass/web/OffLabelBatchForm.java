package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.OffLabelVisibility;

import java.util.ArrayList;
import java.util.List;

/** Binds the indexed rows ({@code rows[0].id}, ...) of the OFF label table form. */
public class OffLabelBatchForm {
    private List<Row> rows = new ArrayList<>();

    public List<Row> getRows() { return rows; }
    public void setRows(List<Row> rows) { this.rows = rows; }

    public static class Row {
        private Long id;
        private OffLabelVisibility original;
        private OffLabelVisibility visibility;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public OffLabelVisibility getOriginal() { return original; }
        public void setOriginal(OffLabelVisibility original) { this.original = original; }
        public OffLabelVisibility getVisibility() { return visibility; }
        public void setVisibility(OffLabelVisibility visibility) { this.visibility = visibility; }
    }
}
