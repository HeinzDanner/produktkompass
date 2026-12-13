const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const script = fs.readFileSync(path.join(__dirname, '../../main/resources/static/js/cart.js'), 'utf8');

function element({ svg = false, hidden = false } = {}) {
    const node = {
        attributes: {},
        textContent: '',
        disabled: false,
        isConnected: true,
        setAttribute(name, value) { this.attributes[name] = String(value); },
        getAttribute(name) { return this.attributes[name] ?? null; },
        hasAttribute(name) { return Object.hasOwn(this.attributes, name); },
        toggleAttribute(name, force = !this.hasAttribute(name)) {
            if (force) this.setAttribute(name, '');
            else delete this.attributes[name];
            return force;
        },
        focus() { this.focused = true; }
    };
    if (!svg) {
        Object.defineProperty(node, 'hidden', {
            get() { return this.hasAttribute('hidden'); },
            set(value) { this.toggleAttribute('hidden', value); }
        });
    }
    node.toggleAttribute('hidden', hidden);
    return node;
}

function harness() {
    const listeners = new Map();
    const changes = [];
    class Form {
        matches(selector) { return selector === '[data-cart-form]'; }
        getAttribute() { return '/cart/items/7'; }
        closest() { return this.panel; }
    }
    function panel() {
        const nodes = {
            '.cart-add': element(),
            '.cart-stepper': element({ hidden: true }),
            '[data-cart-quantity]': element(),
            '[data-cart-minus]': element(),
            '[data-cart-trash]': element({ svg: true, hidden: true }),
            '.cart-decrease': element(),
            '.cart-increase': element(),
            '[data-cart-feedback]': element()
        };
        // An SVG has no HTML hidden accessor; assigning an expando must not change its attribute.
        const result = {
            dataset: { cartProduct: '7', cartName: 'Synthetic product' },
            querySelector: selector => nodes[selector],
            querySelectorAll: () => [nodes['.cart-add'], nodes['.cart-decrease'], nodes['.cart-increase']]
        };
        result.form = Object.assign(new Form(), { panel: result });
        return result;
    }
    const panels = [panel(), panel()];
    const summary = element();
    const document = {
        querySelectorAll: () => panels,
        querySelector: () => summary,
        addEventListener(type, handler) { listeners.set(type, handler); },
        dispatchEvent(event) {
            if (event.type === 'cart:changed') changes.push(event.detail);
            listeners.get(event.type)?.(event);
        }
    };
    let response;
    const requests = [];
    vm.runInNewContext(script, {
        document, HTMLFormElement: Form, URLSearchParams, Error,
        FormData: class { [Symbol.iterator]() { return [['_csrf', 'synthetic-token']][Symbol.iterator](); } },
        CustomEvent: class { constructor(type, options) { this.type = type; this.detail = options.detail; } },
        fetch: async (url, options) => {
            requests.push({ url, options });
            return response;
        }
    });
    return {
        panels, changes, requests,
        sync(quantity) {
            document.dispatchEvent({ type: 'cart:sync', detail: {
                items: quantity ? [{ id: 7, quantity }] : []
            } });
        },
        async submit(action, quantity, { ok = true, productId = 7 } = {}) {
            response = {
                ok, status: ok ? 200 : 403, redirected: false,
                headers: { get: () => 'application/json' },
                json: async () => ({ productId, quantity, items: quantity ? [{ id: 7, quantity }] : [] })
            };
            await listeners.get('submit')({
                target: panels[0].form, submitter: { value: action },
                preventDefault() {}
            });
        }
    };
}

function assertQuantity(h, quantity) {
    for (const panel of h.panels) {
        const get = selector => panel.querySelector(selector);
        assert.equal(get('.cart-add').hidden, quantity > 0);
        assert.equal(get('.cart-stepper').hidden, quantity === 0);
        assert.equal(get('[data-cart-minus]').hidden, quantity === 1);
        assert.equal(get('[data-cart-trash]').hasAttribute('hidden'), quantity !== 1);
        assert.equal(Number(get('[data-cart-quantity]').textContent), quantity);
        assert.equal(get('.cart-decrease').getAttribute('aria-label'),
            `${quantity === 1 ? 'Aus der Einkaufsliste entfernen' : 'Menge verringern'}: Synthetic product`);
        for (const button of panel.querySelectorAll('button')) assert.equal(button.disabled, false);
    }
}

test('0 -> 1 -> 2 -> 1 -> 0 toggles HTML and SVG visibility and accessible labels in every panel', async () => {
    const h = harness();
    h.sync(0);
    assertQuantity(h, 0);
    for (const [action, quantity] of [
        ['INCREMENT', 1], ['INCREMENT', 2], ['DECREMENT', 1], ['DECREMENT', 0]
    ]) {
        await h.submit(action, quantity);
        assertQuantity(h, quantity);
        assert.equal(h.panels[0].querySelector('[data-cart-feedback]').textContent,
            quantity === 0 ? 'Aus der Einkaufsliste entfernt.' : `Gespeichert: ${quantity} in der Einkaufsliste.`);
        const target = quantity === 0 ? '.cart-add' : action === 'INCREMENT' ? '.cart-increase' : '.cart-decrease';
        assert.equal(h.panels[0].querySelector(target).focused, true);
        const request = h.requests.at(-1);
        assert.equal(request.url, '/cart/items/7');
        assert.equal(request.options.method, 'POST');
        assert.equal(request.options.body.get('action'), action);
        assert.equal(request.options.body.get('_csrf'), 'synthetic-token');
        assert.equal(request.options.body.get('ajax'), 'true');
    }
    assert.equal(h.changes.length, 4);
});

test('cart sync uses the same SVG visibility rules after search results or rows are replaced', () => {
    const h = harness();
    for (const quantity of [0, 1, 2, 1, 0]) {
        h.sync(quantity);
        assertQuantity(h, quantity);
    }
});

test('failed or invalid responses preserve quantities and show feedback without emitting a change', async () => {
    const h = harness();
    h.sync(1);
    await h.submit('INCREMENT', 2, { ok: false });
    assertQuantity(h, 1);
    assert.match(h.panels[0].querySelector('[data-cart-feedback]').textContent, /Sitzung abgelaufen/);
    await h.submit('INCREMENT', 2, { productId: 99 });
    assertQuantity(h, 1);
    assert.match(h.panels[0].querySelector('[data-cart-feedback]').textContent, /Ungültige Antwort/);
    assert.equal(h.changes.length, 0);
});
