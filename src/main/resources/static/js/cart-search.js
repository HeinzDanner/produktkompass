(() => {
    const form = document.getElementById('cart-search-form');
    if (!form) return;
    const guest = form.hasAttribute('data-guest-search');
    const tagSearch = document.querySelector('.cart-tag-search');
    const chips = [...tagSearch.querySelectorAll('[data-tag-key]')];
    const tagQuery = document.getElementById('cart-tag-query');
    const viewField = document.querySelector('[data-tag-view-value]');
    const tagQueryField = document.querySelector('[data-tag-query-value]');
    const viewNavigation = tagSearch.querySelector('[data-tag-view-navigation]');
    const viewButtons = [...tagSearch.querySelectorAll('[data-tag-view-switch]')];
    const tagFilter = tagSearch.querySelector('[data-tag-filter-form]');
    const limitHint = tagSearch.querySelector('[data-tag-limit-hint]');
    const limit = Number(tagSearch.querySelector('[data-tag-limit]')?.dataset.tagLimit) || 150;
    const notice = document.querySelector('[data-tag-notice]');
    const searchStatus = document.querySelector('[data-search-status]');
    const reset = document.querySelector('[data-tags-reset]');
    const list = document.querySelector('[data-cart-list]');
    const queryInput = document.getElementById('cart-query');
    const draftKey = `cart-search-query:${form.dataset.searchOwner}`;
    if (!guest && !new URL(location.href).searchParams.has('query')) {
        const draft = sessionStorage.getItem(draftKey);
        if (draft !== null) queryInput.value = draft;
    }
    if (!guest) queryInput.addEventListener('input', () => sessionStorage.setItem(draftKey, queryInput.value));
    let request;
    let dragged;
    let dragPreview;
    let preferenceWrites = Promise.resolve();
    let pendingWrites = 0;
    let currentItems = guest ? [] : [...list.querySelectorAll('[data-cart-row]')].map(row => ({
        id: row.dataset.cartRow,
        quantity: Number(row.querySelector('[data-cart-quantity]').textContent)
    }));
    const states = ['preferred', 'neutral', 'excluded'];
    const normalizeText = text => text.normalize('NFKC').toLocaleLowerCase('de').trim();
    const tagSearchTexts = new Map(chips.map(chip => [chip, normalizeText(chip.dataset.tagSearch)]));
    const chipsByUsage = [...chips].sort((a, b) => Number(b.dataset.tagProducts) - Number(a.dataset.tagProducts));

    function arrange() {
        const view = viewField?.value ?? 'labels';
        const terms = normalizeText(tagQuery.value).split(/\s+/).filter(Boolean);
        const available = chipsByUsage.filter(chip => chip.dataset.tagState === 'neutral'
            && (terms.length === 0 ? chip.dataset.tagOffered !== 'false' : chip.dataset.tagSearchable !== 'false')
            && (chip.dataset.tagView ?? 'labels') === view);
        const limited = terms.length === 0 && available.length > limit;
        const visible = new Set(limited ? available.slice(0, limit)
            : available.filter(chip => terms.every(term => tagSearchTexts.get(chip).includes(term))));
        if (limitHint) limitHint.hidden = !limited;
        const counts = { preferred: 0, neutral: 0, excluded: 0 };
        for (const chip of chips) {
            const state = chip.dataset.tagState;
            counts[state]++;
            const select = chip.querySelector('[data-tag-select]');
            select.value = state;
            for (const button of chip.querySelectorAll('[data-tag-toggle]')) {
                button.setAttribute('aria-pressed', String(button.dataset.tagToggle === state));
            }
            chip.hidden = state === 'neutral' && !visible.has(chip);
            select.disabled = chip.hidden;
            tagSearch.querySelector(`[data-tag-zone="${state}"] .tag-zone-chips`).append(chip);
        }
        tagSearch.querySelector('summary').textContent =
            `Tag-Suche · ${counts.preferred} bevorzugt · ${counts.excluded} ausgeschlossen`;
    }

    function applyViewParameters(target) {
        if (viewField) target.searchParams.set('tagView', viewField.value);
        if (tagQuery.value.trim()) target.searchParams.set('tagQuery', tagQuery.value);
        else target.searchParams.delete('tagQuery');
        return target;
    }

    function url(page = 0) {
        const result = new URL(form.getAttribute('action'), location.href);
        for (const [key, value] of new FormData(form)) {
            if (guest ? key !== '_csrf' && !key.startsWith('tag.') : key === 'categoryId') {
                result.searchParams.append(key, value);
            }
        }
        result.searchParams.set('query', document.getElementById('cart-query').value);
        if (!guest) result.searchParams.set('tagsExplicit', 'true');
        for (const chip of chips) {
            if (chip.dataset.tagState !== 'neutral') {
                result.searchParams.append(chip.dataset.tagState, chip.dataset.tagKey);
            }
        }
        if (page) result.searchParams.set('page', page);
        return applyViewParameters(result);
    }

    async function search(target = url()) {
        request?.abort();
        const current = new AbortController();
        request = current;
        const region = document.querySelector('.cart-results');
        region.setAttribute('aria-busy', 'true');
        searchStatus.textContent = 'Suche läuft …';
        searchStatus.classList.remove('field-error');
        try {
            const endpoint = new URL(form.dataset.resultsUrl, location.href);
            endpoint.search = target.search;
            const response = await fetch(endpoint, { signal: current.signal, headers: { Accept: 'text/html' } });
            if (!response.ok || response.redirected) throw new Error('Suchergebnisse konnten nicht geladen werden. Bitte erneut versuchen oder die Seite neu laden.');
            const documentResult = new DOMParser().parseFromString(await response.text(), 'text/html');
            const results = documentResult.querySelector('.cart-results');
            if (!results) throw new Error('Ungültige Suchantwort. Bitte die Seite neu laden.');
            if (current.signal.aborted) return;
            region.replaceWith(results);
            searchStatus.textContent = results.hidden ? 'Keine Produkte gefunden.'
                : results.querySelector('#cart-results-heading').textContent;
            document.dispatchEvent(new CustomEvent('cart:sync', { detail: { items: currentItems } }));
            history.replaceState(null, '', target);
            document.dispatchEvent(new CustomEvent('product-images:refresh'));
        } catch (error) {
            if (error.name !== 'AbortError' && request === current) {
                searchStatus.textContent = `${error.message} Die bisherigen Treffer wurden nicht aktualisiert.`;
                searchStatus.classList.add('field-error');
            }
        } finally {
            if (request === current) document.querySelector('.cart-results').removeAttribute('aria-busy');
        }
    }

    function assign(chip, state) {
        if (!states.includes(state)) return;
        chip.dataset.tagState = state;
        notice.textContent = state === 'excluded'
            ? 'Produkte mit diesem Tag werden aus den Suchergebnissen ausgeblendet.' : '';
        arrange();
        queuePreferenceSave();
    }

    function queuePreferenceSave() {
        void savePreferences().catch(error => {
            console.error('Tag-Auswahl konnte nicht gespeichert werden.', error);
            notice.textContent = 'Tag-Auswahl konnte nicht gespeichert werden. Bitte die Seite neu laden.';
        });
    }

    function runSearch(target) {
        void search(target).catch(error => {
            console.error('Produktsuche fehlgeschlagen.', error);
            searchStatus.textContent = 'Suche fehlgeschlagen. Bitte die Seite neu laden.';
            searchStatus.classList.add('field-error');
        });
    }

    function savePreferences() {
        if (guest) return Promise.resolve(true);
        const preferenceForm = document.querySelector('[data-tag-preferences]');
        const body = new URLSearchParams(new FormData(preferenceForm));
        for (const chip of chips) {
            if (chip.dataset.tagState !== 'neutral') body.append(chip.dataset.tagState, chip.dataset.tagKey);
        }
        pendingWrites++;
        preferenceWrites = preferenceWrites.then(async () => {
            try {
                const response = await fetch(preferenceForm.getAttribute('action'), {
                    method: 'POST', body, keepalive: true, headers: { Accept: 'application/json' }
                });
                if (!response.ok || response.redirected ||
                    !response.headers.get('content-type')?.includes('application/json')) {
                    throw new Error('Tag-Auswahl konnte nicht gespeichert werden. Bitte erneut anwenden oder die Seite neu laden.');
                }
                return true;
            } catch (error) {
                notice.textContent = error.message;
                return false;
            } finally {
                pendingWrites--;
            }
        });
        return preferenceWrites;
    }

    form.addEventListener('submit', event => {
        event.preventDefault();
        if (guest) {
            location.assign(url());
            return;
        }
        sessionStorage.setItem(draftKey, queryInput.value);
        queuePreferenceSave();
        runSearch();
    });
    tagQuery.addEventListener('input', () => {
        if (tagQueryField) tagQueryField.value = tagQuery.value;
        arrange();
    });
    if (tagFilter) {
        tagFilter.querySelector('[data-tag-filter-submit]').hidden = true;
        tagFilter.addEventListener('submit', event => event.preventDefault());
    }
    if (viewNavigation && viewField) {
        viewNavigation.addEventListener('submit', event => {
            event.preventDefault();
            if (!viewButtons.includes(event.submitter)) return;
            viewField.value = event.submitter.value;
            for (const button of viewButtons) {
                if (button === event.submitter) button.setAttribute('aria-current', 'true');
                else button.removeAttribute('aria-current');
            }
            arrange();
            const current = new URL(location.href);
            current.searchParams.set('tagView', viewField.value);
            history.replaceState(null, '', current);
        });
    }
    for (const chip of chips) {
        chip.querySelector('[data-tag-fallback]').hidden = true;
        chip.querySelector('[data-tag-toggles]').hidden = false;
        for (const button of chip.querySelectorAll('[data-tag-toggle]')) {
            button.addEventListener('click', () => {
                assign(chip, chip.dataset.tagState === button.dataset.tagToggle ? 'neutral' : button.dataset.tagToggle);
                if (chip.hidden) tagQuery.focus();
                else button.focus();
            });
        }
        chip.querySelector('[data-tag-select]').addEventListener('change', event => assign(chip, event.target.value));
        chip.addEventListener('dragstart', event => {
            dragged = chip;
            dragPreview?.remove();
            dragPreview = chip.cloneNode(true);
            const bounds = chip.getBoundingClientRect();
            dragPreview.classList.add('tag-drag-preview');
            dragPreview.style.width = `${bounds.width}px`;
            dragPreview.setAttribute('aria-hidden', 'true');
            tagSearch.append(dragPreview);
            event.dataTransfer.setData('text/plain', chip.dataset.tagKey);
            event.dataTransfer.effectAllowed = 'move';
            event.dataTransfer.setDragImage(dragPreview,
                Math.max(0, Math.min(event.clientX - bounds.left, bounds.width)),
                Math.max(0, Math.min(event.clientY - bounds.top, bounds.height)));
        });
        chip.addEventListener('dragend', () => {
            dragged = null;
            dragPreview?.remove();
            dragPreview = null;
        });
    }
    for (const zone of tagSearch.querySelectorAll('[data-tag-zone]')) {
        zone.addEventListener('dragover', event => {
            if (dragged) event.preventDefault();
        });
        zone.addEventListener('drop', event => {
            if (!dragged) return;
            event.preventDefault();
            dragPreview?.remove();
            dragPreview = null;
            assign(dragged, zone.dataset.tagZone);
            if (dragged.hidden) tagQuery.focus();
            else dragged.querySelector('[data-tag-toggle]').focus();
            dragged = null;
        });
    }
    reset.hidden = false;
    const resetLink = document.querySelector('[data-tags-reset-link]');
    if (resetLink) resetLink.hidden = true;
    reset.addEventListener('click', () => {
        chips.forEach(chip => { chip.dataset.tagState = 'neutral'; });
        notice.textContent = 'Alle Tags sind wieder neutral.';
        arrange();
        queuePreferenceSave();
    });
    document.addEventListener('click', async event => {
        const link = event.target.closest(guest ? '[data-tag-page-link]' : '.cart-results nav a');
        if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
        if (link) {
            event.preventDefault();
            const target = applyViewParameters(new URL(link.href));
            if (guest) location.assign(target);
            else runSearch(target);
            return;
        }
        const navigation = event.target.closest('a[href]');
        if (!navigation || navigation.target || navigation.hasAttribute('download')
            || new URL(navigation.href).origin !== location.origin || pendingWrites === 0) return;
        event.preventDefault();
        async function waitForPreferences() {
            const writes = preferenceWrites;
            const saved = await writes;
            return writes === preferenceWrites ? saved : waitForPreferences();
        }
        try {
            const saved = await waitForPreferences();
            if (saved) location.assign(navigation.href);
        } catch (error) {
            console.error('Tag-Auswahl konnte nicht gespeichert werden.', error);
            notice.textContent = 'Tag-Auswahl konnte nicht gespeichert werden. Bitte die Seite neu laden.';
        }
    });
    document.addEventListener('cart:changed', event => {
        if (guest) return;
        const items = event.detail.items;
        if (!Array.isArray(items)) return;
        currentItems = items;
        const ids = new Set(items.map(item => String(item.id)));
        for (const row of list.querySelectorAll('[data-cart-row]')) {
            if (!ids.has(row.dataset.cartRow)) row.remove();
        }
        for (const item of items) {
            let row = [...list.children].find(entry => entry.dataset.cartRow === String(item.id));
            if (!row) {
                row = document.querySelector('[data-cart-row-template]').content.firstElementChild.cloneNode(true);
                row.dataset.cartRow = item.id;
                const link = row.querySelector('[data-cart-item-link]');
                link.textContent = item.name;
                link.setAttribute('title', item.name);
                link.href = link.getAttribute('href').replace(/\/0$/, `/${item.id}`);
                const panel = row.querySelector('[data-cart-product]');
                panel.dataset.cartProduct = item.id;
                panel.dataset.cartName = item.name;
                const changeForm = panel.querySelector('form');
                changeForm.setAttribute('action', changeForm.getAttribute('action').replace(/\/0$/, `/${item.id}`));
                panel.querySelector('[data-cart-quantity]').setAttribute('aria-label', `Menge in der Einkaufsliste: ${item.name}`);
                panel.querySelector('.cart-increase').setAttribute('aria-label', `Menge erhöhen: ${item.name}`);
                list.append(row);
            }
            list.append(row);
        }
        document.dispatchEvent(new CustomEvent('cart:sync', { detail: { items } }));
        document.querySelector('[data-cart-empty]').hidden = items.length > 0;
        document.querySelector('[data-cart-actions]').hidden = items.length === 0;
        const summary = document.querySelector('[data-cart-summary]');
        summary.textContent = `Meine Einkaufsliste (${items.length})`;
        summary.setAttribute('aria-label', `Meine Einkaufsliste: ${items.length} Artikel`);
    });
    arrange();
})();
