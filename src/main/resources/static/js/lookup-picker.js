import { bindPagedPicker } from "./paged-picker.js";

(() => {
    document.querySelectorAll("select[data-lookup-url]").forEach((select, index) => {
        const controls = document.createElement("div");
        controls.className = "lookup-controls";
        const label = select.getAttribute("aria-label") || "Einträge";
        const input = document.createElement("input");
        input.type = "search";
        input.placeholder = `${label} suchen`;
        input.setAttribute("aria-label", `${label} suchen`);
        const button = text => {
            const element = document.createElement("button");
            element.type = "button";
            element.className = "button secondary";
            element.textContent = text;
            return element;
        };
        const search = button("Suchen");
        const previous = button("Zurück");
        const next = button("Weiter");
        const actions = document.createElement("div");
        actions.className = "picker-actions";
        actions.append(input, search, previous, next);
        const status = document.createElement("p");
        status.id = `lookup-status-${index}`;
        status.className = "hint picker-status";
        status.setAttribute("role", "status");
        status.setAttribute("aria-live", "polite");
        select.setAttribute("aria-describedby", status.id);
        controls.append(actions, status);
        select.insertAdjacentElement("afterend", controls);
        bindPagedPicker({
            input, search, previous, next, status, endpoint: select.dataset.lookupUrl, queryParam: "query",
            loadingText: "Einträge werden geladen …", errorText: "Einträge konnten nicht geladen werden",
            resultHint: " Ausgewählte Einträge bleiben erhalten.", loadInitially: true,
            updateOptions(items) {
                // Preserve current selections, including changes made while the request was pending.
                const retained = Array.from(select.options)
                    .filter(option => option.selected || option.value === "")
                    .map(option => {
                        const copy = option.cloneNode(true);
                        copy.selected = option.selected;
                        return copy;
                    });
                const ids = new Set(retained.map(option => option.value));
                const options = items.filter(item => !ids.has(String(item.id)))
                    .map(item => new Option(item.name || item.title, String(item.id)));
                const hadSelection = retained.some(option => option.selected);
                select.replaceChildren(...retained, ...options);
                if (!hadSelection) select.selectedIndex = -1;
            }
        });
    });
})();
