import { test } from "node:test";
import assert from "node:assert/strict";
import { setImmediate } from "node:timers/promises";
import { bindPagedPicker } from "../../main/resources/static/js/paged-picker.js";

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
