// Smoke test against public HA demo assets, served into an isolated browser context.
// Only anonymous GETs to the public demo are allowed. No cookie, service worker or socket is reused.
const assert = require("node:assert/strict");
const fs = require("node:fs/promises");
const os = require("node:os");
const path = require("node:path");
const {execFile} = require("node:child_process");
const {promisify} = require("node:util");
const {chromium} = require("playwright-core");
const run = promisify(execFile);

async function main() {
  const root = await fs.mkdtemp(path.join(os.tmpdir(), "homecar-demo-"));
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM || "chromium",
    chromiumSandbox: process.env.CHROMIUM_NO_SANDBOX !== "1"
  });
  try {
    const page = await browser.newPage({locale:"en-US", serviceWorkers:"block",
      viewport:{width:1180, height:760}});
    const origin = "https://homecar-fixture.invalid";
    const cache = new Map();
    const mime = {".js":"text/javascript",".json":"application/json",".css":"text/css",
      ".svg":"image/svg+xml",".woff2":"font/woff2",".png":"image/png",".jpg":"image/jpeg"};
    await page.routeWebSocket("**/*", socket => socket.close());
    await page.route("**/*", async route => {
      const req = route.request(), url = new URL(req.url());
      if (req.method() !== "GET" || url.origin !== origin) return route.abort();
      const asset = url.pathname + url.search;
      if (!cache.has(asset)) {
        const file = path.join(root, String(cache.size));
        cache.set(asset, run("curl", ["-fsS", "--max-time", "40", "--output", file,
          "https://demo.home-assistant.io" + asset]).then(() => file));
      }
      try {
        await route.fulfill({path:await cache.get(asset), contentType:mime[path.extname(url.pathname)] || "text/html"});
      } catch { await route.abort().catch(() => {}); }
    });
    await page.goto(origin, {waitUntil:"domcontentloaded"});
    await page.locator("hui-tile-card").first().waitFor({state:"visible", timeout:120000});
    await page.addScriptTag({path:path.resolve(__dirname, "../../modules/web/src/main/res/raw/homecar_controller.js")});
    const result = await page.evaluate(async () => {
      const api = window.homeCarController;
      const evidence = {click:0, action:0, moreInfo:0};
      document.addEventListener("click", () => evidence.click++, true);
      document.addEventListener("action", () => evidence.action++, true);
      document.addEventListener("hass-more-info", () => evidence.moreInfo++, true);
      for (let i=0; i<250; i++) {
        if (api.move("NEXT") !== "focused") break;
        let target = document.activeElement;
        while (target?.shadowRoot?.activeElement) target = target.shadowRoot.activeElement;
        for (let el=target; el; el=el.assignedSlot || el.parentElement || el.getRootNode().host) {
          if (el.localName !== "hui-tile-card") continue;
          api.arm();
          const outcome = api.confirm("DOM", true);
          await new Promise(resolve => setTimeout(resolve, 700));
          return {outcome, evidence};
        }
      }
      throw Error("No focusable tile in this demo revision");
    });
    assert.equal(result.outcome, "click_sent");
    assert.deepEqual(result.evidence, {click:1, action:1, moreInfo:1});
    console.log("PASS · One tile click, one Lovelace action, one more-info event.");
  } finally {
    await browser.close();
    await fs.rm(root, {recursive:true, force:true});
  }
}
main().catch(error => { console.error(error); process.exitCode=1; });
