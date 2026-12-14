import { test } from "node:test";
import assert from "node:assert/strict";
import { setImmediate } from "node:timers/promises";
import { bindPagedPicker } from "../../main/resources/static/js/paged-picker.js";

test("paging buttons are hidden for a single page and disabled at the edges", async t => {
    const [input, search, previous, next] = [1, 2, 3, 4].map(() => new EventTarget());
    const status = {};
    let totalPages = 1;
    globalThis.location = new URL("https://example.invalid");
    t.after(() => { delete globalThis.location; });
    t.mock.method(globalThis, "fetch", async url => {
        const page = Number(url.searchParams.get("page"));
        return { ok: true, json: async () => ({ page, totalPages, totalElements: totalPages * 20, content: [] }) };
    });
    bindPagedPicker({
        input, search, previous, next, status, endpoint: "/api/search", queryParam: "query",
        loadingText: "Lädt", errorText: "Fehler", updateOptions: () => {}
    });
    assert.equal(previous.hidden, true);
    assert.equal(next.hidden, true);

    input.value = "eins";
    search.dispatchEvent(new Event("click"));
    await setImmediate();
    assert.equal(previous.hidden, true);
    assert.equal(next.hidden, true);
    assert.match(status.textContent, /Seite 1 von 1/);

    totalPages = 3;
    search.dispatchEvent(new Event("click"));
    await setImmediate();
    assert.deepEqual([previous.hidden, next.hidden], [false, false]);
    assert.deepEqual([previous.disabled, next.disabled], [true, false]);
    next.dispatchEvent(new Event("click"));
    await setImmediate();
    assert.deepEqual([previous.disabled, next.disabled], [false, false]);
    next.dispatchEvent(new Event("click"));
    await setImmediate();
    assert.deepEqual([previous.disabled, next.disabled], [false, true]);

    totalPages = 0;
    search.dispatchEvent(new Event("click"));
    await setImmediate();
    assert.deepEqual([previous.hidden, next.hidden], [true, true]);
});

for (const queryParam of ["query", "name"]) {
    test(`search, paging and retry with ${queryParam}`, async t => {
        const input = new EventTarget();
        const search = new EventTarget();
        const previous = new EventTarget();
        const next = new EventTarget();
        const status = {};
        const pages = [];
        const loadInitially = queryParam === "query";
        globalThis.location = new URL("https://example.invalid");
        t.after(() => { delete globalThis.location; });
        t.mock.method(globalThis, "fetch", async url => {
            const page = Number(url.searchParams.get("page"));
            const text = url.searchParams.get(queryParam);
            pages.push([page, text]);
            if (text === "Fehler") return { ok: false, status: 503 };
            return { ok: true, json: async () => ({ page, totalPages: 2, totalElements: 21, content: [text] }) };
        });
        const selections = [];
        bindPagedPicker({
            input, search, previous, next, status, endpoint: "/api/search",
            queryParam, loadInitially, loadingText: "Lädt", errorText: "Fehler",
            updateOptions: items => selections.push(...items)
        });
        await setImmediate();
        assert.deepEqual(pages, loadInitially ? [[0, ""]] : []);
        input.value = " Milch ";
        const enter = Object.assign(new Event("keydown", { cancelable: true }), { key: "Enter" });
        input.dispatchEvent(enter);
        input.dispatchEvent(enter);
        assert.equal(enter.defaultPrevented, true);
        assert.equal(search.disabled, true);
        await setImmediate();
        input.value = "noch nicht gesucht";
        next.dispatchEvent(new Event("click"));
        await setImmediate();
        assert.equal(next.disabled, true);
        assert.equal(previous.disabled, false);
        previous.dispatchEvent(new Event("click"));
        await setImmediate();
        assert.deepEqual(pages.slice(loadInitially ? 1 : 0), [[0, "Milch"], [1, "Milch"], [0, "Milch"]]);
        input.value = "Fehler";
        search.dispatchEvent(new Event("click"));
        await setImmediate();
        assert.match(status.textContent, /HTTP 503/);
        assert.equal(search.disabled, false);
        assert.equal(selections.at(-1), "Milch");
        input.value = "Reis";
        search.dispatchEvent(new Event("click"));
        await setImmediate();
        assert.equal(selections.at(-1), "Reis");
    });
}
