const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const kotlin = fs.readFileSync(path.join(__dirname,
  "overlay/app/src/full/kotlin/io/homeassistant/companion/android/homecar/ProjectionAuthBridge.kt"), "utf8");
const script = kotlin.match(/val SCRIPT = """([\s\S]*?)"""\.trimIndent\(\)/)[1];
async function test(legacy) {
  const pending = new Map();
  const nativeRequests = [];
  const window = {homeCarNativeAuth:{postMessage: raw => nativeRequests.push(JSON.parse(raw))}};
  window.top = window;
  vm.runInNewContext(script, {window, queueMicrotask});
  window.externalBus = msg => {
    assert.ok(pending.has(msg.id), "reply must arrive after frontend registers promise");
    pending.get(msg.id)(msg);
  };
  function request(payload) {
    if (legacy) window.externalApp.externalBus(JSON.stringify(payload));
    else window.externalAppV2.postMessage(JSON.stringify({type:"externalBus",payload}));
    return new Promise(resolve => pending.set(payload.id, resolve));
  }
  const response = await request({type:"config/get",id:1});
  assert.equal(response.success,true);
  assert.equal(response.result.hasSplashscreen,false);
  assert.equal(nativeRequests.length,0);
  const tokenPromise = new Promise(resolve => {
    window.externalAuthSetToken = (ok,token) => resolve({ok,token});
  });
  const payload = {callback:"externalAuthSetToken",force:true};
  if (legacy) window.externalApp.getExternalAuth(JSON.stringify(payload));
  else window.externalAppV2.postMessage(JSON.stringify({type:"getExternalAuth",payload}));
  assert.equal(nativeRequests.length,1);
  assert.equal(nativeRequests[0].type,"getExternalAuth");
  assert.equal(nativeRequests[0].payload.callback,"externalAuthSetToken");
  window.homeCarNativeAuth.onmessage({data:JSON.stringify({kind:"auth",ok:true,token:{access_token:"TEST_ONLY",expires_in:60}})});
  const auth = await tokenPromise;
  assert.equal(auth.ok,true);
  assert.equal(auth.token.access_token,"TEST_ONLY");
  const unsupported = await request({type:"webrtc/stream/start",id:2});
  assert.equal(unsupported.success,false);
  assert.equal(nativeRequests.length,1);
}
(async()=>{
  const timeout = setTimeout(()=>{throw new Error("bootstrap timed out")},3000);
  try {await test(false);await test(true);console.log("Projection auth bootstrap: V2 and V1 passed");}
  finally {clearTimeout(timeout);}
})().catch(err=>{console.error(err);process.exitCode=1});
