export function bindPagedPicker({
    input, search, previous, next, status, endpoint, queryParam, updateOptions,
    loadingText, errorText, resultHint = "", loadInitially = false
}) {
    let page = 0;
    let query = "";
    let totalPages = 0;
    let loading = false;

    async function load(targetPage, targetQuery) {
        if (loading) return;
        loading = true;
        search.disabled = previous.disabled = next.disabled = true;
        status.textContent = loadingText;
        try {
            const url = new URL(endpoint, location.origin);
            url.search = new URLSearchParams({ [queryParam]: targetQuery, page: targetPage, size: 20 });
            const response = await fetch(url, { headers: { Accept: "application/json" } });
            if (!response.ok) throw new Error(`HTTP ${response.status}`);
            const result = await response.json();
            updateOptions(result.content);
            page = result.page;
            query = targetQuery;
            totalPages = result.totalPages;
            status.textContent = `${result.totalElements} Treffer; Seite ${totalPages ? page + 1 : 0} von ${totalPages}.${resultHint}`;
        } catch (error) {
            status.textContent = `${errorText} (${error.message}). Bitte erneut versuchen.`;
        } finally {
            loading = false;
            search.disabled = false;
            updatePaging();
        }
    }

    // Paging buttons stay hidden until a result has more than one page.
    function updatePaging() {
        previous.hidden = next.hidden = totalPages <= 1;
        previous.disabled = page <= 0;
        next.disabled = page + 1 >= totalPages;
    }

    updatePaging();

    const searchFirstPage = () => { void load(0, input.value.trim()); };
    search.addEventListener("click", searchFirstPage);
    input.addEventListener("keydown", event => {
        if (event.key === "Enter") {
            event.preventDefault();
            searchFirstPage();
        }
    });
    previous.addEventListener("click", () => { void load(page - 1, query); });
    next.addEventListener("click", () => { void load(page + 1, query); });
    if (loadInitially) void load(0, "");
}
