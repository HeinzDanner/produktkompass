import { bindPagedPicker } from "./paged-picker.js";

(() => {
    const picker = document.getElementById("alternativePicker");
    if (!picker) return;

    const select = document.getElementById("alternativeProductIds");
    const input = document.getElementById("alternativeSearch");
    const search = document.getElementById("alternativeSearchButton");
    const previous = document.getElementById("alternativePrevious");
    const next = document.getElementById("alternativeNext");
    const status = document.getElementById("alternativeSearchStatus");
    bindPagedPicker({
        input, search, previous, next, status, endpoint: picker.dataset.searchUrl, queryParam: "name",
        loadingText: "Alternativen werden geladen ...", errorText: "Alternativen konnten nicht geladen werden",
        updateOptions(products) {
            // Read selections after the request, so changes made during loading are preserved.
            const selected = Array.from(select.selectedOptions).map(option => option.cloneNode(true));
            select.replaceChildren(...selected);
            const ids = new Set(selected.map(option => option.value));
            for (const product of products) {
                const id = String(product.id);
                if (id !== picker.dataset.productId && !ids.has(id)) {
                    select.add(new Option(product.name, id));
                    ids.add(id);
                }
            }
        }
    });
})();
