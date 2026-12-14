const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/cart-search.js'), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));

function harness({ withChip = false, guest = false, formEntries = [], extraChips = [], tagLimit = 150 } = {}) {
    const listeners = new Map();
    const node = () => ({
        dataset: new Proxy({}, {
        set(target, key, value) { target[key] = String(value); return true; }
        }),
        hidden: false, value: '', textContent: '',
        attributes: {},
        classList: { add() {}, remove() {} },
        addEventListener(type, handler) { this[type] = handler; },
        setAttribute(name, value) { this.attributes[name] = value; },
        removeAttribute(name) { delete this.attributes[name]; },
        toggleAttribute(name, force = !Object.hasOwn(this.attributes, name)) {
            if (force) this.setAttribute(name, '');
            else this.removeAttribute(name);
            return force;
        },
        focus() { this.focused = true; },
        querySelectorAll() { return []; }
    });
    const form = Object.assign(node(), {
        dataset: { searchOwner: 'test' },
        hasAttribute: () => guest,
        getAttribute: () => guest ? '/products' : '/cart'
    });
    const reset = node();
    function makeChip(dataset) {
        const select = node();
        const fallback = node();
        const toggles = Object.assign(node(), { hidden: true });
        const preferred = Object.assign(node(), { dataset: { tagToggle: 'preferred' } });
        const excluded = Object.assign(node(), { dataset: { tagToggle: 'excluded' } });
        const chip = Object.assign(node(), {
            dataset: { tagState: 'neutral', tagProducts: '0', ...dataset },
            querySelector: selector => ({
                '[data-tag-select]': select, '[data-tag-fallback]': fallback, '[data-tag-toggles]': toggles
            })[selector],
            querySelectorAll: selector => selector === '[data-tag-toggle]' ? [preferred, excluded] : []
        });
        return { chip, select, fallback, toggles, preferred, excluded };
    }
    const first = makeChip({ tagKey: 'label:BIO', tagView: 'labels', tagSearch: 'Bio Produkt', tagName: 'Bio' });
    const extras = extraChips.map(makeChip);
    const chips = [...(withChip ? [first] : []), ...extras].map(item => item.chip);
    const viewField = Object.assign(node(), { value: 'labels' });
    const tagQueryField = node();
    const viewNavigation = node();
    const viewButtons = ['labels', 'brands', 'companies'].map(value => Object.assign(node(), { value }));
    viewButtons[0].setAttribute('aria-current', 'true');
    const filterButton = node();
    const filterForm = Object.assign(node(), { querySelector: () => filterButton });
    const limitHint = node();
    const matchLimit = Object.assign(node(), { dataset: { tagLimit: String(tagLimit) } });
    const tagSearch = Object.assign(node(), {
        querySelector: selector => ({
            '[data-tag-view-navigation]': viewNavigation, '[data-tag-filter-form]': filterForm,
            '[data-tag-limit-hint]': limitHint, '[data-tag-limit]': matchLimit
        })[selector] ?? { ...node(), append() {} },
        querySelectorAll: selector => ({
            '[data-tag-key]': chips, '[data-tag-view-switch]': viewButtons
        })[selector] ?? []
    });
    const query = node();
    const tagQuery = node();
    const notice = node();
    const list = node();
    list.children = [];
    list.querySelectorAll = () => list.children;
    list.append = row => {
        list.children = list.children.filter(child => child !== row);
        list.children.push(row);
    };
    function createRow() {
        const link = Object.assign(node(), { getAttribute: () => '/products/0' });
        const changeForm = Object.assign(node(), { getAttribute: () => '/cart/items/0' });
        const quantity = node();
        const increase = node();
        const panel = Object.assign(node(), {
            querySelector: selector => ({
                form: changeForm, '[data-cart-quantity]': quantity, '.cart-increase': increase
            })[selector]
        });
        return Object.assign(node(), {
            querySelector: selector => ({
                '[data-cart-item-link]': link, '[data-cart-product]': panel
            })[selector],
            remove() { list.children = list.children.filter(row => row !== this); }
        });
    }
    const empty = node();
    const actions = Object.assign(node(), { hidden: true });
    const summary = node();
    const preferenceForm = { getAttribute: () => '/cart/preferences' };
    const elements = {
        '.cart-tag-search': tagSearch,
        '[data-tag-notice]': notice,
        '[data-search-status]': node(),
        '[data-tags-reset]': reset,
        '[data-cart-list]': list,
        '[data-cart-row-template]': { content: { firstElementChild: { cloneNode: createRow } } },
        '[data-cart-empty]': empty,
        '[data-cart-actions]': actions,
        '[data-cart-summary]': summary,
        '[data-tag-preferences]': preferenceForm,
        '[data-tag-view-value]': viewField,
        '[data-tag-query-value]': tagQueryField,
        '.cart-results': node()
    };
    const document = {
        getElementById: id => ({
            'cart-search-form': form, 'cart-query': query, 'cart-tag-query': tagQuery
        })[id],
        querySelector: selector => elements[selector] || null,
        addEventListener: (type, handler) => listeners.set(type, handler),
        dispatchEvent: event => listeners.get(event.type)?.(event)
    };
    const requests = [];
    const bodies = [];
    const urls = [];
    const location = { href: `http://localhost/${guest ? 'products' : 'cart'}`, origin: 'http://localhost', assign(url) { this.assigned = url; } };
    const context = {
        document, location, URL, URLSearchParams, Promise, AbortController,
        history: { replaceState(_state, _unused, url) { location.href = url.href; } },
        CustomEvent: class { constructor(type, options) { this.type = type; this.detail = options.detail; } },
        FormData: class { [Symbol.iterator]() { return formEntries[Symbol.iterator](); } },
        sessionStorage: { getItem: () => null, setItem() {} },
        fetch: (url, options) => {
            urls.push(url);
            bodies.push(options.body);
            return new Promise(resolve => requests.push(resolve));
        }
    };
    vm.runInNewContext(script, context);
    return { reset, notice, requests, bodies, urls, location, form, ...first, extras, viewButtons, limitHint,
        tagQuery, click: listeners.get('click'), list, empty, actions, summary,
        switchView: index => viewNavigation.submit({ submitter: viewButtons[index], preventDefault() {} }),
        cartChanged: items => listeners.get('cart:changed')({ detail: { items } }) };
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

test('switches views without loading results, keeps chosen chips and limits tag filtering to the active view', () => {
    const h = harness({ withChip: true, guest: true, tagLimit: 1, formEntries: [['categoryId', '7']], extraChips: [
        { tagKey: 'offbrand:fiction', tagView: 'brands', tagSearch: 'Fiction brand', tagProducts: '3' },
        { tagKey: 'brand:42', tagView: 'brands', tagSearch: 'Frequent brand', tagProducts: '8' },
        { tagKey: 'company:1', tagView: 'companies', tagSearch: 'Fiction company', tagState: 'excluded' },
        { tagKey: 'company:2', tagView: 'companies', tagSearch: 'Fiction group' }
    ] });
    h.preferred.click();
    assert.equal(h.extras[0].chip.hidden, true);
    assert.equal(h.extras[2].chip.hidden, false);
    h.switchView(1);
    assert.equal(h.viewButtons[1].attributes['aria-current'], 'true');
    assert.equal(h.viewButtons[0].attributes['aria-current'], undefined);
    assert.equal(h.limitHint.hidden, false);
    assert.equal(h.extras[0].chip.hidden, true);
    assert.equal(h.extras[1].chip.hidden, false);
    assert.equal(h.extras[3].chip.hidden, true);
    assert.equal(h.chip.hidden, false);
    assert.equal(h.location.assigned, undefined);
    assert.equal(h.requests.length, 0);

    h.tagQuery.value = 'fiction';
    h.tagQuery.input();
    assert.equal(h.limitHint.hidden, true);
    assert.equal(h.extras[0].chip.hidden, false);
    assert.equal(h.extras[1].chip.hidden, true);
    assert.equal(h.extras[3].chip.hidden, true);
    h.switchView(2);
    assert.equal(h.extras[0].chip.hidden, true);
    assert.equal(h.extras[2].chip.hidden, false);
    assert.equal(h.extras[3].chip.hidden, false);
    assert.equal(h.chip.hidden, false);
    h.form.submit({ preventDefault() {} });
    assert.equal(h.location.assigned.searchParams.get('tagView'), 'companies');
    assert.equal(h.location.assigned.searchParams.get('tagQuery'), 'fiction');
    assert.equal(h.location.assigned.searchParams.get('preferred'), 'label:BIO');
    assert.equal(h.location.assigned.searchParams.get('excluded'), 'company:1');
    assert.equal(h.location.assigned.searchParams.get('categoryId'), '7');
});

test('tag search reveals rare OFF brands and labels but not editorially hidden tags', () => {
    const h = harness({ guest: true, extraChips: [
        { tagKey: 'offbrand:rare', tagView: 'brands', tagSearch: 'Rare brand', tagProducts: '1', tagOffered: 'false' },
        { tagKey: 'off:xx:rare', tagView: 'labels', tagSearch: 'Rare label', tagProducts: '1', tagOffered: 'false' },
        { tagKey: 'off:xx:hidden', tagView: 'labels', tagSearch: 'Rare hidden', tagOffered: 'false', tagSearchable: 'false' }
    ] });
    h.switchView(1);
    assert.equal(h.extras[0].chip.hidden, true);
    assert.equal(h.extras[0].select.disabled, true);
    h.tagQuery.value = 'rare';
    h.tagQuery.input();
    assert.equal(h.extras[0].chip.hidden, false);
    assert.equal(h.extras[0].select.disabled, false);
    h.extras[0].preferred.click();
    h.tagQuery.value = '';
    h.tagQuery.input();
    assert.equal(h.extras[0].chip.hidden, false);
    h.switchView(0);
    assert.equal(h.extras[1].chip.hidden, true);
    h.tagQuery.value = 'rare';
    h.tagQuery.input();
    assert.equal(h.extras[1].chip.hidden, false);
    assert.equal(h.extras[2].chip.hidden, true);
    h.extras[1].excluded.click();
    h.form.submit({ preventDefault() {} });
    assert.equal(h.location.assigned.searchParams.get('preferred'), 'offbrand:rare');
    assert.equal(h.location.assigned.searchParams.get('excluded'), 'off:xx:rare');
});

test('cart changes update row titles, product counts, empty guidance and actions', () => {
    const h = harness();
    const first = { id: 7, name: 'Synthetic long product name', quantity: 1 };
    h.cartChanged([first]);
    assert.equal(h.list.children.length, 1);
    const row = h.list.children[0];
    const link = row.querySelector('[data-cart-item-link]');
    assert.equal(link.textContent, first.name);
    assert.equal(link.attributes.title, first.name);
    assert.equal(link.href, '/products/7');
    assert.equal(h.summary.textContent, 'Meine Einkaufsliste (1)');
    assert.equal(h.summary.attributes['aria-label'], 'Meine Einkaufsliste: 1 Artikel');
    assert.equal(h.empty.hidden, true);
    assert.equal(h.actions.hidden, false);
    h.cartChanged([{ ...first, quantity: 2 }]);
    assert.equal(h.list.children[0], row);
    assert.equal(h.summary.textContent, 'Meine Einkaufsliste (1)');
    h.cartChanged([first, { id: 8, name: 'Second synthetic product', quantity: 1 }]);
    assert.equal(h.summary.textContent, 'Meine Einkaufsliste (2)');
    h.cartChanged([]);
    assert.equal(h.list.children.length, 0);
    assert.equal(h.summary.textContent, 'Meine Einkaufsliste (0)');
    assert.equal(h.summary.attributes['aria-label'], 'Meine Einkaufsliste: 0 Artikel');
    assert.equal(h.empty.hidden, false);
    assert.equal(h.actions.hidden, true);
});
