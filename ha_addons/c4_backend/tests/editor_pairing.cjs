/* Behavioral checks for Ingress account selection and late pairing responses. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
async function run() {
  const pending = [], updates = []; let token = '';
  const context = vm.createContext({AbortController, DOMException,
    fetch:(url, options) => new Promise(resolve => pending.push({url, options, resolve}))});
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../app/static/pairing.js'), 'utf8'), context);
  const access = new context.C4Accounts({token:()=>token, update:data=>updates.push(data)});
  const reply = (data, status=200) => ({ok:status<300, status, json:async()=>data});
  const listing = access.refresh();
  assert.equal(pending[0].url, 'api/v1/access');
  assert.equal(pending[0].options.cache, 'no-store');
  pending[0].resolve(reply({accounts:[{id:'phone'}],requests:[]})); await listing;
  assert.equal(updates[0].accounts[0].id, 'phone');
  const selected = access.select('phone');
  assert.equal(pending[1].url, 'api/v1/access/login');
  assert.deepEqual(JSON.parse(pending[1].options.body), {account_id:'phone'});
  pending[1].resolve(reply({token:'browser-session'})); assert.equal(await selected,'browser-session');
  token = 'admin'; const decision = access.decide('request-1', 'accept');
  assert.equal(pending[2].options.headers.Authorization, 'Bearer admin');
  assert.equal(pending[2].url, 'api/v1/access/requests/request-1/accept');
  pending[2].resolve(reply({id:'phone'})); await decision;
  const stale = access.refresh(); access.invalidate();
  assert(pending[3].options.signal.aborted);
  pending[3].resolve(reply({accounts:[{id:'stale'}],requests:[]}));
  await assert.rejects(stale, {name:'AbortError'}); assert.equal(updates.length,1);
  token=''; const outside = access.refresh();
  pending[4].resolve(reply({},401)); await outside;
  assert.equal(updates.at(-1).available,false);
  console.log('PASS account selection, approval, no cache, stale response and non-Ingress fallback');
}
module.exports = run();
