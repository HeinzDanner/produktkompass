const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/favorites.js'), 'utf8');

function harness({ guest = false, favoritesList = false, href = 'http://localhost/collections?page=1' } = {}) {
    const listeners = new Map();
    const requests = [];
    const makeButton = () => ({
        attributes: { 'aria-pressed': 'false' }, disabled: false,
        setAttribute(name, value) { this.attributes[name] = value; },
        getAttribute(name) { return this.attributes[name]; },
        focus() { this.focused = true; }
    });
    class HTMLFormElement {
        constructor() {
            this.dataset = {
                favoriteId: '23', favoriteName: 'Testprodukt',
                favoriteAuth: guest ? 'false' : 'true',
                favoriteAdd: '/favorites/add/23', favoriteRemove: '/favorites/remove/23'
            };
            this.button = makeButton();
            this.feedback = { textContent: '' };
            this.action = this.dataset.favoriteAdd;
            this.isConnected = true;
        }
        matches(selector) { return selector === '[data-favorite-id]'; }
        getAttribute(name) { return name === 'action' ? this.action : null; }
        setAttribute(name, value) { if (name === 'action') this.action = value; }
        querySelector(selector) {
            return selector === '.favorite-heart' ? this.button : this.feedback;
        }
    }
    const form = new HTMLFormElement();
    const currentForms = [form];
    const updatedList = { querySelector: () => ({ focus() { updatedList.focused = true; } }) };
    const pageFeedback = { textContent: '' };
    const list = favoritesList ? {
        replaceWith(value) { this.replacement = value; },
        querySelectorAll() { return currentForms.map(item => item.button); }
    } : null;
    const document = {
        addEventListener(type, handler) { listeners.set(type, handler); },
        dispatchEvent(event) { listeners.get(event.type)?.(event); },
        querySelector(selector) {
            if (selector === '[data-favorites-list]') return list;
            if (selector === '[data-favorite-page-feedback]') return pageFeedback;
            return null;
        },
        querySelectorAll(selector) {
            if (selector === '[data-favorite-id]') return currentForms;
            if (selector === '[data-favorites-list] [data-favorite-id] .favorite-heart') {
                return currentForms.map(item => item.button);
            }
            return [];
        }
    };
    const context = {
        document, HTMLFormElement, URLSearchParams,
        FormData: class { *[Symbol.iterator]() { yield ['_csrf', 'synthetic-token']; } },
        CustomEvent: class { constructor(type) { this.type = type; } },
        DOMParser: class { parseFromString() { return { querySelector: () => updatedList }; } },
        location: { href },
        fetch: (url, options) => new Promise(resolve => requests.push({ url, options, resolve }))
    };
    vm.runInNewContext(script, context);
    function submit(target = form) {
        let prevented = false;
        const promise = listeners.get('submit')({ target, preventDefault() { prevented = true; } });
        return { promise, get prevented() { return prevented; } };
    }
    return { form, currentForms, requests, list, updatedList, pageFeedback, document, submit, HTMLFormElement };
}

function response({ ok = true, redirected = false, type = 'application/json', result = {} } = {}) {
    return { ok, redirected, status: ok ? 200 : 403, headers: { get: () => type },
        json: async () => result, text: async () => '<html></html>' };
}

test('heart adds and removes in place and keeps CSRF protection', async () => {
    const h = harness();
    const add = h.submit();
    assert.equal(add.prevented, true);
    assert.equal(h.form.button.disabled, true);
    assert.equal(h.requests[0].url, '/favorites/add/23');
    assert.equal(h.requests[0].options.body.get('_csrf'), 'synthetic-token');
    assert.equal(h.requests[0].options.body.get('ajax'), 'true');
    h.requests[0].resolve(response({ result: { productId: '23', favorite: true } }));
    await add.promise;
    assert.equal(h.form.button.attributes['aria-pressed'], 'true');
    assert.equal(h.form.button.attributes['aria-label'], 'Favorit entfernen: Testprodukt');
    assert.equal(h.form.action, '/favorites/remove/23');
    assert.equal(h.form.button.disabled, false);
    assert.equal(h.form.button.focused, true);
    const remove = h.submit();
    h.requests[1].resolve(response({ result: { productId: '23', favorite: false } }));
    await remove.promise;
    assert.equal(h.form.action, '/favorites/add/23');
    assert.equal(h.form.button.attributes['aria-pressed'], 'false');
});

test('guest retains the normal login flow', async () => {
    const h = harness({ guest: true });
    const submitted = h.submit();
    await submitted.promise;
    assert.equal(submitted.prevented, false);
    assert.equal(h.requests.length, 0);
});

test('failed or redirected requests show an error without changing the state', async () => {
    for (const failed of [response({ ok: false }), response({ redirected: true }),
        response({ result: { productId: '23', favorite: false } }), response({ result: null })]) {
        const h = harness();
        const submitted = h.submit();
        h.requests[0].resolve(failed);
        await submitted.promise;
        assert.equal(h.form.button.attributes['aria-pressed'], 'false');
        assert.notEqual(h.form.feedback.textContent, '');
        assert.equal(h.form.button.disabled, false);
    }
});

test('successful changes also update results loaded later', async () => {
    const h = harness();
    const submitted = h.submit();
    h.requests[0].resolve(response({ result: { productId: '23', favorite: true } }));
    await submitted.promise;
    const newForm = new h.HTMLFormElement();
    h.currentForms.push(newForm);
    h.document.dispatchEvent({ type: 'product-images:refresh' });
    assert.equal(newForm.button.attributes['aria-pressed'], 'true');
    assert.equal(newForm.action, '/favorites/remove/23');
});

test('a replaced result stays disabled while saving and errors remain visible when it disappears', async () => {
    const h = harness();
    const submitted = h.submit();
    const newForm = new h.HTMLFormElement();
    h.currentForms.splice(0, 1, newForm);
    h.document.dispatchEvent({ type: 'product-images:refresh' });
    assert.equal(newForm.button.disabled, true);
    h.currentForms.length = 0;
    h.requests[0].resolve(response({ ok: false }));
    await submitted.promise;
    assert.match(h.pageFeedback.textContent, /Sitzung abgelaufen/);
});

test('collections favorite view refreshes in place so a removed card disappears', async () => {
    const h = harness({ favoritesList: true });
    h.form.button.attributes['aria-pressed'] = 'true';
    h.form.action = '/favorites/remove/23';
    const submitted = h.submit();
    h.requests[0].resolve(response({ result: { productId: '23', favorite: false } }));
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(h.requests[1].url, 'http://localhost/collections?page=1');
    h.requests[1].resolve(response({ type: 'text/html' }));
    await submitted.promise;
    assert.equal(h.list.replacement, h.updatedList);
    assert.equal(h.updatedList.focused, true);
});

test('a refresh failure reports that the favorite was saved', async () => {
    const h = harness({ favoritesList: true });
    const submitted = h.submit();
    h.requests[0].resolve(response({ result: { productId: '23', favorite: true } }));
    await new Promise(resolve => setImmediate(resolve));
    h.requests[1].resolve(response({ ok: false }));
    await submitted.promise;
    assert.equal(h.form.button.attributes['aria-pressed'], 'true');
    assert.match(h.form.feedback.textContent, /wurde gespeichert.*nicht aktualisiert/);
});

test('collections tag view has no favorites list and keeps cards in place', async () => {
    const h = harness({ href: 'http://localhost/collections?tag=7' });
    h.form.button.attributes['aria-pressed'] = 'true';
    h.form.action = '/favorites/remove/23';
    const submitted = h.submit();
    h.requests[0].resolve(response({ result: { productId: '23', favorite: false } }));
    await submitted.promise;
    assert.equal(h.requests.length, 1);
    assert.equal(h.form.button.attributes['aria-pressed'], 'false');
    assert.equal(h.form.action, '/favorites/add/23');
});