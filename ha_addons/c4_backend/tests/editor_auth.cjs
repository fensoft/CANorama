/* Run with Node: node tests/editor_auth.cjs. No dependencies or network. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.join(__dirname, '../app/static');
const deferred = () => { let resolve, reject; const promise = new Promise((a,b) => {resolve=a;reject=b;}); return {promise,resolve,reject}; };
async function run() {
  const storage = new Map(), pending = []; let model, session;
  const context = vm.createContext({console, AbortController, DOMException,
    localStorage: {getItem:k=>storage.get(k),setItem:(k,v)=>storage.set(k,v),removeItem:k=>storage.delete(k)},
    fetch:(url,options)=>{ const d=deferred(); pending.push({url,options,...d}); return d.promise; },
    Vue:{createApp:options=>({mount:()=>{ model=options.data(); for(const [k,v] of Object.entries(options.methods))model[k]=v.bind(model); return model; }})}});
  vm.runInContext(fs.readFileSync(path.join(root,'auth.js'),'utf8'),context);
  const Base=context.C4Session;
  context.C4Session=class extends Base {constructor(...args){super(...args);session=this;}};
  vm.runInContext(fs.readFileSync(path.join(root,'editor.js'),'utf8'),context);
  const response = data => ({ok:true,status:200,json:async()=>data});
  model.tokenInput='first'; const first=model.login();
  assert.equal(pending[0].url,'api/v1/trips?limit=1');
  model.logout(); assert(pending[0].options.signal.aborted);
  model.tokenInput='second'; const second=model.login();
  // An old network error must not disconnect or unlock the newer login.
  pending[0].reject(new TypeError('network failed')); await first;
  assert.equal(session.token,'second'); assert.equal(model.busy,true);
  pending[1].resolve(response([])); await new Promise(resolve=>setImmediate(resolve));
  assert.equal(storage.get('c4_vts:api_token'),'second');
  assert.equal(pending.length,6);
  for(const request of pending.slice(2)) request.resolve(response(request.url.endsWith('editor/decoder') ? {bindings:[]} : []));
  await second; assert.equal(model.connected,true); assert.equal(model.busy,false);
  const generation=session.generation, stale=session.request('trips');
  model.logout(); pending.at(-1).resolve(response([{id:999}]));
  await assert.rejects(stale,{name:'AbortError'});
  assert.equal(storage.size,0); assert.equal(model.connected,false); assert.equal(model.trips.length,0);
  assert(session.generation>generation);
  model.tokenInput='wrong'; const wrong=model.login();
  pending.at(-1).resolve({ok:false,status:401}); await wrong;
  assert.equal(storage.size,0); assert.equal(model.connected,false); assert.equal(model.busy,false);
  console.log('Auth regression checks passed: persistence, stale login, logout abort, late response, 401.');
}
module.exports = run();
