/* Local browser check. Start a test backend seeded with B5, then run with Node.
 * Uses an installed Chromium browser and its debugging protocol; no npm packages.
 * C4_TEST_URL may select a loopback test server. Never points at production.
 */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {spawn} = require('node:child_process');
const url = new URL(process.env.C4_TEST_URL || 'http://127.0.0.1:8765');
assert(['localhost', '127.0.0.1'].includes(url.hostname), 'Use a local test server');
const browser = process.env.C4_TEST_BROWSER || 'C:/Program Files/BraveSoftware/Brave-Browser/Application/brave.exe';
const output = path.resolve(__dirname, '../../../android/app/build/ui-tests');
fs.mkdirSync(output, {recursive: true});
const profile = fs.mkdtempSync(path.join(output, 'browser-'));
const child = spawn(browser, ['--headless=new', '--disable-gpu', '--no-first-run', '--no-default-browser-check',
  '--remote-debugging-port=0', '--user-data-dir=' + profile, 'about:blank'], {windowsHide: true, stdio: 'ignore'});
const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
let socket, sequence = 0;
const pending = new Map(), errors = [];
async function until(fn, description) {
  const end = Date.now() + 15000;
  while (Date.now() < end) { const result = await fn(); if (result) return result; await pause(100); }
  throw Error('Timed out: ' + description);
}
function send(method, params = {}) {
  return new Promise((resolve, reject) => {
    const id = ++sequence;
    const timer = setTimeout(() => {pending.delete(id); reject(Error('Browser command timed out: ' + method));}, 15000);
    pending.set(id, {resolve: value => {clearTimeout(timer); resolve(value);}, reject: error => {clearTimeout(timer); reject(error);}});
    socket.send(JSON.stringify({id, method, params}));
  });
}
async function evaluate(expression) {
  const result = await send('Runtime.evaluate', {expression, awaitPromise: true, returnByValue: true});
  if (result.exceptionDetails) throw Error(JSON.stringify(result.exceptionDetails));
  return result.result.value;
}
async function screenshot(name) {
  const result = await send('Page.captureScreenshot', {format: 'png'});
  fs.writeFileSync(path.join(output, name + '.png'), Buffer.from(result.data, 'base64'));
}
(async () => {
  const portFile = path.join(profile, 'DevToolsActivePort');
  await until(() => fs.existsSync(portFile), 'browser startup');
  console.log('Headless browser started.');
  const port = fs.readFileSync(portFile, 'utf8').split('\n')[0];
  const pages = await (await fetch('http://127.0.0.1:' + port + '/json')).json();
  socket = new WebSocket(pages.find(p => p.type === 'page').webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  socket.onmessage = event => {
    const data = JSON.parse(event.data), task = pending.get(data.id);
    if (task) { pending.delete(data.id); data.error ? task.reject(Error(data.error.message)) : task.resolve(data.result); }
    if (data.method === 'Runtime.exceptionThrown') errors.push(data.params.exceptionDetails.text);
    if (data.method === 'Runtime.consoleAPICalled' && ['error', 'warning'].includes(data.params.type))
      errors.push(data.params.args.map(a => a.value || a.description).join(' '));
  };
  console.log('Browser debugging connected.');
  await send('Runtime.enable'); await send('Page.enable');
  await send('Emulation.setDeviceMetricsOverride', {width: 1440, height: 1000, deviceScaleFactor: 1, mobile: false});
  await send('Page.navigate', {url: url.href});
  await until(() => evaluate('!!document.querySelector("#app")?._vnode?.component'), 'Vue mount');
  await evaluate(`window.testModel = document.querySelector('#app')._vnode.component.proxy;
    testModel.tokenInput = 'test'; testModel.login();`);
  await until(() => evaluate('testModel.connected && !testModel.busy && testModel.projects.length'), 'test login');
  await evaluate(`testModel.selectProject(testModel.projects.find(p => p.title.includes('B5')).id)`);
  await until(() => evaluate('testModel.draft?.messages.length === 298 && !testModel.busy'), 'B5 selection');
  console.log('B5 opened: 298 messages.');
  await evaluate(`document.querySelector('.message-browser').scrollIntoView({block:'start'});`);
  const dimensions = await evaluate(`(() => {
    const list = document.querySelector('.message-list'), side = document.querySelector('.message-browser');
    const detail = side.nextElementSibling;
    return {listHeight:list.clientHeight, contents:list.scrollHeight, side:side.getBoundingClientRect().toJSON(), detail:detail.getBoundingClientRect().toJSON()};
  })()`);
  assert(dimensions.contents > dimensions.listHeight * 10, '298 messages scroll inside the bounded list');
  assert(dimensions.side.height < 900 && dimensions.side.width >= 300);
  assert(dimensions.detail.left > dimensions.side.right, 'detail sits beside list');
  await evaluate(`document.querySelector('.message-list').scrollTop = 100000`);
  assert(await evaluate(`document.querySelector('.message-list').scrollTop > 1000`));
  await screenshot('dbc-desktop');
  await evaluate(`const search=document.querySelector('.message-search input'); search.value='  rpm  '; search.dispatchEvent(new Event('input',{bubbles:true}));`);
  await until(() => evaluate(`document.querySelectorAll('.message-list .message').length > 0 && document.querySelectorAll('.message-list .message').length < 298`), 'signal filtering');
  await evaluate(`document.querySelector('.message-list .message').click()`);
  assert(await evaluate(`testModel.signal.name.toLowerCase().includes('rpm')`), 'click opens matched signal');
  await screenshot('dbc-search');
  await evaluate(`testModel.messageFilter = 'no-such-message-xyz'`);
  await until(() => evaluate(`!!document.querySelector('.message-hidden button') && document.querySelectorAll('.message-list .message').length===0`), 'empty state');
  await evaluate(`document.querySelector('.message-hidden button').click()`);
  await until(() => evaluate(`document.querySelectorAll('.message-list .message').length===298`), 'reveal selected');
  assert(await evaluate(`(() => {const a=document.querySelector('.message-list [aria-pressed="true"]').getBoundingClientRect(), b=document.querySelector('.message-list').getBoundingClientRect();return a.top>=b.top && a.bottom<=b.bottom;})()`), 'selected row is revealed');
  await send('Emulation.setDeviceMetricsOverride', {width: 390, height: 844, deviceScaleFactor: 1, mobile: true});
  await evaluate(`document.querySelector('.message-browser').scrollIntoView({block:'start'});`);
  const mobile = await evaluate(`(() => {const side=document.querySelector('.message-browser'), detail=side.nextElementSibling;return {width:document.documentElement.scrollWidth, side:side.getBoundingClientRect().toJSON(), detail:detail.getBoundingClientRect().toJSON(), scroll:document.querySelector('.message-list').clientHeight};})()`);
  assert(mobile.width <= 390, 'no horizontal page overflow');
  assert(mobile.side.height <= 340 && mobile.scroll >= 100, 'mobile list remains bounded and scrollable');
  assert(mobile.detail.top >= mobile.side.bottom, 'mobile detail follows list');
  await screenshot('dbc-mobile');
  // Long names and 29-bit IDs must share a row without overlapping or widening the page.
  await evaluate(`testModel.adopt({id:'extended-fixture',definition:{messages:[{
    name:'A_VERY_LONG_MESSAGE_NAME_WITHOUT_BREAKS_ABCDEFGHIJKLMNOPQRSTUVWXYZ',
    frame_id:536870911, extended:true, length:8, signals:[]
  }]}})`);
  await until(() => evaluate(`document.querySelector('.message-id').textContent==='0x1FFFFFFF'`), 'extended ID fixture');
  assert(await evaluate(`(() => {const a=document.querySelector('.message-id').getBoundingClientRect(),b=document.querySelector('.message-info').getBoundingClientRect();return a.right<=b.left && document.documentElement.scrollWidth<=390;})()`), 'extended ID and long message do not overlap');
  assert(await evaluate(`(() => {const name=document.querySelector('.message-info strong');return getComputedStyle(name).whiteSpace==='normal' && name.scrollWidth<=name.clientWidth && name.clientHeight>parseFloat(getComputedStyle(name).lineHeight)*2;})()`), 'long message names wrap fully instead of being truncated');
  await screenshot('dbc-long-name');
  assert.deepEqual(errors, [], 'no Vue/browser runtime warnings or errors');
  console.log('Browser navigation checks passed: B5 298 messages, desktop/mobile bounds, signal search, empty state and reveal.');
})().catch(error => {console.error(error); process.exitCode = 1;}).finally(async () => {
  if (socket?.readyState === WebSocket.OPEN) {
    try { await send('Browser.close'); } catch (_) { /* browser may close before acknowledging */ }
  }
  socket?.close(); child.kill();
});
