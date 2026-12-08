const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/cart-search.js'), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));

function harness({ withChip = false, guest = false, formEntries = [] } = {}) {
    const listeners = new Map();
    const node = () => ({
        dataset: {}, hidden: false, value: '', textContent: '',
        attributes: {},
        classList: { add() {}, remove() {} },
        addEventListener(type, handler) { this[type] = handler; },
        setAttribute(name, value) { this.attributes[name] = value; },
        removeAttribute(name) { delete this.attributes[name]; },
        focus() { this.focused = true; },
        querySelectorAll() { return []; }
    });
    const form = Object.assign(node(), {
        dataset: { searchOwner: 'test' },
        hasAttribute: () => guest,
        getAttribute: () => guest ? '/products' : '/cart'
    });
    const reset = node();
    const select = node();
    const fallback = node();
    const toggles = node();
    toggles.hidden = true;
    const preferred = Object.assign(node(), { dataset: { tagToggle: 'preferred' } });
    const excluded = Object.assign(node(), { dataset: { tagToggle: 'excluded' } });
    const chip = Object.assign(node(), {
        dataset: { tagKey: 'label:BIO', tagState: 'neutral', tagSearch: 'Bio Produkt', tagName: 'Bio' },
        querySelector: selector => ({
            '[data-tag-select]': select, '[data-tag-fallback]': fallback, '[data-tag-toggles]': toggles
        })[selector],
        querySelectorAll: selector => selector === '[data-tag-toggle]' ? [preferred, excluded] : []
    });
    const tagSearch = Object.assign(node(), {
        querySelector: () => ({ ...node(), append() {} }),
        querySelectorAll: selector => selector === '[data-tag-key]' && withChip ? [chip] : []
    });
    const query = node();
    const tagQuery = node();
    const notice = node();
    const list = node();
    const preferenceForm = { getAttribute: () => '/cart/preferences' };
    const elements = {
        '.cart-tag-search': tagSearch,
        '[data-tag-notice]': notice,
        '[data-search-status]': node(),
        '[data-tags-reset]': reset,
        '[data-cart-list]': list,
        '[data-tag-preferences]': preferenceForm,
        '.cart-results': node()
    };
    const document = {
        getElementById: id => ({
            'cart-search-form': form, 'cart-query': query, 'cart-tag-query': tagQuery
        })[id],
        querySelector: selector => elements[selector] || null,
        addEventListener: (type, handler) => listeners.set(type, handler)
    };
    const requests = [];
    const bodies = [];
    const urls = [];
    const location = { href: `http://localhost/${guest ? 'products' : 'cart'}`, origin: 'http://localhost', assign(url) { this.assigned = url; } };
    const context = {
        document, location, URL, URLSearchParams, Promise, AbortController,
        FormData: class { [Symbol.iterator]() { return formEntries[Symbol.iterator](); } },
        sessionStorage: { getItem: () => null, setItem() {} },
        fetch: (url, options) => {
            urls.push(url);
            bodies.push(options.body);
            return new Promise(resolve => requests.push(resolve));
        }
    };
    vm.runInNewContext(script, context);
    return { reset, notice, requests, bodies, urls, location, form, chip, select, fallback, toggles,
        preferred, excluded, tagQuery, click: listeners.get('click') };
}

function response(ok) {
    return { ok, redirected: false, headers: { get: () => 'application/json' } };
}

test('navigation waits for writes added while an earlier write is pending', async () => {
    const h = harness();
    h.reset.click();
    await tick();
    let prevented = false;
    const navigation = { href: 'http://localhost/products', target: '', hasAttribute: () => false };
    const navigating = h.click({
        target: { closest: selector => selector === 'a[href]' ? navigation : null },
        preventDefault: () => { prevented = true; }
    });
    h.reset.click();
    h.requests[0](response(true));
    await tick();
    assert.equal(prevented, true);
    assert.equal(h.location.assigned, undefined);
    assert.equal(h.requests.length, 2);
    h.requests[1](response(true));
    await navigating;
    assert.equal(h.location.assigned, navigation.href);
});

test('navigation stays on page and shows an error when the latest save fails', async () => {
    const h = harness();
    h.reset.click();
    await tick();
    const navigation = { href: 'http://localhost/products', target: '', hasAttribute: () => false };
    const navigating = h.click({
        target: { closest: selector => selector === 'a[href]' ? navigation : null },
        preventDefault() {}
    });

    h.requests[0](response(false));
    await navigating;
    assert.equal(h.location.assigned, undefined);
    assert.match(h.notice.textContent, /nicht gespeichert/);
});

test('tag toggles switch states, expose pressed state and repeat to neutral without guest writes', () => {
    const h = harness({ withChip: true, guest: true });
    assert.equal(h.fallback.hidden, true);
    assert.equal(h.toggles.hidden, false);
    h.preferred.click();
    assert.equal(h.chip.dataset.tagState, 'preferred');
    assert.equal(h.select.value, 'preferred');
    assert.equal(h.preferred.attributes['aria-pressed'], 'true');
    assert.equal(h.excluded.attributes['aria-pressed'], 'false');
    assert.equal(h.preferred.focused, true);
    h.form.submit({ preventDefault() {} });
    assert.equal(h.location.assigned.searchParams.get('preferred'), 'label:BIO');
    h.excluded.click();
    assert.equal(h.select.value, 'excluded');
    assert.equal(h.preferred.attributes['aria-pressed'], 'false');
    assert.equal(h.excluded.attributes['aria-pressed'], 'true');
    h.excluded.click();
    assert.equal(h.select.value, 'neutral');
    assert.equal(h.excluded.attributes['aria-pressed'], 'false');
    h.form.submit({ preventDefault() {} });
    assert.equal(h.location.assigned.searchParams.has('excluded'), false);
    assert.equal(h.location.assigned.searchParams.has('preferred'), false);
    assert.equal(h.requests.length, 0);
});

test('signed-in tag toggles persist selection and resetting clears it', async () => {
    const h = harness({ withChip: true });
    h.preferred.click();
    await tick();
    assert.equal(h.bodies[0].get('preferred'), 'label:BIO');
    h.requests[0](response(true));
    await tick();
    h.reset.click();
    await tick();
    assert.equal(h.select.value, 'neutral');
    assert.equal(h.preferred.attributes['aria-pressed'], 'false');
    assert.equal(h.bodies[1].has('preferred'), false);
    h.requests[1](response(true));
    await tick();
});

test('returning a filtered tag to neutral moves keyboard focus to the tag search', () => {
    const h = harness({ withChip: true, guest: true });
    h.preferred.click();
    h.tagQuery.value = 'unmatched';
    h.tagQuery.input();
    assert.equal(h.chip.hidden, false);
    h.preferred.click();
    assert.equal(h.chip.hidden, true);
    assert.equal(h.tagQuery.focused, true);
});

test('signed-in search sends the selected category without exposing POST fields in the URL', () => {
    const h = harness({ formEntries: [
        ['tagsExplicit', 'true'], ['query', 'alt'], ['categoryId', '7'], ['_csrf', 'synthetic-token']
    ] });
    h.form.submit({ preventDefault() {} });
    const target = h.urls.map(url => new URL(url)).find(url => url.searchParams.has('categoryId'));
    assert.equal(target.searchParams.get('categoryId'), '7');
    assert.deepEqual(target.searchParams.getAll('tagsExplicit'), ['true']);
    assert.deepEqual(target.searchParams.getAll('query'), ['']);
    assert.equal(target.searchParams.has('_csrf'), false);
});

test('guest search preserves category and other catalog filters', () => {
    const h = harness({ guest: true, formEntries: [['categoryId', '7'], ['size', '12']] });
    h.form.submit({ preventDefault() {} });
    assert.equal(h.location.assigned.searchParams.get('categoryId'), '7');
    assert.equal(h.location.assigned.searchParams.get('size'), '12');
});
