// Run with Node 22+. Test the actual page without contacting Google or any relay.
import assert from "node:assert/strict";
import fs from "node:fs";
import vm from "node:vm";
const html = fs.readFileSync(new URL("../site/link.html", import.meta.url), "utf8");
const script = html.split('<script type="module">')[1].split("</script>")[0].replace(/import .*?;/, "");
const api = await import("data:text/javascript;base64," +
  fs.readFileSync(new URL("../site/link-crypto.js", import.meta.url)).toString("base64"));
const storage = new Map();
const tv = "192.168.1.20:40001";
const pair = await crypto.subtle.generateKey({ name: "ECDH", namedCurve: "P-256" }, true, ["deriveBits"]);
const key = api.base64Url(await crypto.subtle.exportKey("raw", pair.publicKey));
const challenge = api.base64Url(crypto.getRandomValues(new Uint8Array(32)));
let submit, google, target;
const nodes = {};
function run(hash) {
  const ctx = {
    ...api, crypto, URL, URLSearchParams, TextEncoder,
    sessionStorage: {
      setItem: (k, v) => storage.set(k, v), getItem: k => storage.get(k) ?? null,
      removeItem: k => storage.delete(k),
    },
    document: { getElementById: id => nodes[id] ??= {
      value: "", setAttribute() {}, focus() {}, addEventListener(n, f) { if (n === "submit") submit = f; },
    } },
    location: { search: hash ? "?v=direct2" : "", hash, assign(u) { if (hash) google = u; else target = u; }, replace(u) { target = u; } },
    history: { replaceState() {} },
    fetch() { throw Error("Unexpected outbound request"); },
  };
  vm.runInNewContext(script, ctx);
  return ctx;
}
run("#" + new URLSearchParams({ tv, key, challenge }));
assert.equal(nodes.manual.hidden, true);
await submit({ preventDefault() {} });
assert.equal(google.hostname, "accounts.google.com");
assert.equal(google.searchParams.get("code_challenge"), challenge);
assert.equal(google.searchParams.get("code_challenge_method"), "S256");
const params = new URLSearchParams({ state: google.searchParams.get("state"), code: "dummy-google-code", scope: "drive.readonly" });
const callback = run("");
for (const [prefix, ip] of [["GT","10.0.0.202"],["VN","192.168.1.57"],["VFFWC","172.16.2.1"],["WKPJZ","192.168.4.4"]]) {
  const code = prefix + "ABCDEFGH";
  assert.equal(callback.laptopAddress(code), "http://" + ip + ":8787/" + code);
}
assert.equal(callback.laptopAddress("99ABCDEFGH"), null);
nodes.code.value = "gtabc defgh";
await submit({preventDefault() {}});
assert.equal(target, "http://10.0.0.202:8787/GTABCDEFGH");
await callback.finish(params);
assert.equal(storage.size, 0);
nodes.send.onclick();
assert.equal(new URL(target).host, tv);
assert(!target.includes("dummy-google-code"));
const payload = JSON.parse(Buffer.from(target.split("/finish#")[1], "base64url"));
assert(payload.epk && payload.iv && payload.ct);
await callback.finish(params);
assert.match(nodes.status.textContent, /expired/);
for (const host of ["8.8.8.8:8888", "127.0.0.1:9999", "10.0.0.1:80", "10.0.0.1:2222@example.org"]) {
  assert.equal(callback.validTV({ tv: host, key, challenge }), false);
}
console.log("Direct pairing page passed");
