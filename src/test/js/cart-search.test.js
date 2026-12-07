const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/cart-search.js'), 'utf8');
const tick = () => new Promise(resolve => setImmediate(resolve));

function harness() {
    const listeners = new Map();
    const node = () => ({
        dataset: {}, hidden: false, value: '', textContent: '',
        addEventListener(type, handler) { this[type] = handler; },
        querySelectorAll() { return []; }
    });
    const form = Object.assign(node(), {
        dataset: { searchOwner: 'test' },
        hasAttribute: () => false
    });
    const reset = node();
    const tagSearch = Object.assign(node(), {
        querySelector: () => node()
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
        '[data-tag-preferences]': preferenceForm
    };
    const document = {
        getElementById: id => ({
            'cart-search-form': form, 'cart-query': query, 'cart-tag-query': tagQuery
        })[id],
        querySelector: selector => elements[selector] || null,
        addEventListener: (type, handler) => listeners.set(type, handler)
    };
    const requests = [];
    const location = { href: 'http://localhost/cart', origin: 'http://localhost', assign(url) { this.assigned = url; } };
    const context = {
        document, location, URL, URLSearchParams, Promise,
        FormData: class { [Symbol.iterator]() { return [][Symbol.iterator](); } },
        sessionStorage: { getItem: () => null, setItem() {} },
        fetch: () => new Promise(resolve => requests.push(resolve))
    };
    vm.runInNewContext(script, context);
    return { reset, notice, requests, location, click: listeners.get('click') };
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
