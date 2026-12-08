(() => {
    const busy = new Set();
    const changed = new Map();
    let listBusy = false;

    function forms(id) {
        return [...document.querySelectorAll('[data-favorite-id]')]
            .filter(form => form.dataset.favoriteId === id);
    }

    function render(form, favorite) {
        const button = form.querySelector('.favorite-heart');
        const action = favorite ? 'Favorit entfernen' : 'Favorit hinzufügen';
        form.setAttribute('action', favorite ? form.dataset.favoriteRemove : form.dataset.favoriteAdd);
        button.setAttribute('aria-pressed', String(favorite));
        button.setAttribute('aria-label', `${action}: ${form.dataset.favoriteName}`);
        button.setAttribute('title', action);
    }

    function applyChanges() {
        for (const [id, favorite] of changed) {
            forms(id).forEach(form => render(form, favorite));
        }
        for (const id of busy) {
            forms(id).forEach(form => form.querySelector('.favorite-heart').disabled = true);
        }
    }

    document.addEventListener('product-images:refresh', applyChanges);
    document.addEventListener('submit', async event => {
        const form = event.target;
        if (!(form instanceof HTMLFormElement) || !form.matches('[data-favorite-id]')
            || form.dataset.favoriteAuth !== 'true') return;
        event.preventDefault();
        const id = form.dataset.favoriteId;
        const list = document.querySelector('[data-favorites-list]');
        if (busy.has(id) || (list && listBusy)) return;
        const pageFeedback = document.querySelector('[data-favorite-page-feedback]');
        pageFeedback.textContent = '';
        const favorite = form.querySelector('.favorite-heart').getAttribute('aria-pressed') !== 'true';
        busy.add(id);
        if (list) {
            listBusy = true;
            list.querySelectorAll('[data-favorite-id] .favorite-heart').forEach(button => button.disabled = true);
        }
        forms(id).forEach(item => {
            item.querySelector('[data-favorite-feedback]').textContent = '';
            item.querySelector('.favorite-heart').disabled = true;
        });
        try {
            const body = new URLSearchParams(new FormData(form));
            body.set('ajax', 'true');
            let response;
            try {
                response = await fetch(form.getAttribute('action'), {
                    method: 'POST', body, headers: { Accept: 'application/json' }
                });
            } catch {
                throw new Error('Speicherstatus unklar. Bitte die Seite neu laden und den Favoriten prüfen.');
            }
            if (response.redirected || !response.ok ||
                !response.headers.get('content-type')?.includes('application/json')) {
                throw new Error(response.status === 403 || response.redirected
                    ? 'Sitzung abgelaufen oder Sicherheitsprüfung fehlgeschlagen. Bitte neu anmelden oder die Seite neu laden.'
                    : 'Favorit konnte nicht gespeichert werden. Bitte erneut versuchen.');
            }
            let result;
            try {
                result = await response.json();
            } catch {
                throw new Error('Ungültige Antwort beim Speichern. Bitte die Seite neu laden.');
            }
            if (!result || result.productId !== id || result.favorite !== favorite) {
                throw new Error('Ungültige Antwort beim Speichern. Bitte die Seite neu laden.');
            }
            changed.set(id, favorite);
            forms(id).forEach(item => render(item, favorite));
            if (list) {
                try {
                    const refresh = await fetch(location.href, {
                        headers: { Accept: 'text/html' }, cache: 'no-store'
                    });
                    if (!refresh.ok || refresh.redirected) throw new Error('Aktualisierung fehlgeschlagen');
                    const html = new DOMParser().parseFromString(await refresh.text(), 'text/html');
                    const updated = html.querySelector('[data-favorites-list]');
                    if (!updated) throw new Error('Ungültige Antwort');
                    list.replaceWith(updated);
                    document.dispatchEvent(new CustomEvent('product-images:refresh'));
                    updated.querySelector('h1').focus();
                } catch {
                    throw new Error('Favorit wurde gespeichert, aber die Liste konnte nicht aktualisiert werden. Bitte die Seite neu laden.');
                }
            } else if (form.isConnected) {
                form.querySelector('.favorite-heart').disabled = false;
                form.querySelector('.favorite-heart').focus();
            }
        } catch (error) {
            const message = error instanceof Error ? error.message : 'Favorit konnte nicht gespeichert werden.';
            const visibleForms = forms(id);
            if (visibleForms.length === 0) pageFeedback.textContent = message;
            else visibleForms.forEach(item => item.querySelector('[data-favorite-feedback]').textContent = message);
        } finally {
            busy.delete(id);
            if (list) {
                listBusy = false;
                document.querySelectorAll('[data-favorites-list] [data-favorite-id] .favorite-heart')
                    .forEach(button => button.disabled = false);
            }
            forms(id).forEach(item => item.querySelector('.favorite-heart').disabled = false);
        }
    });
})();
