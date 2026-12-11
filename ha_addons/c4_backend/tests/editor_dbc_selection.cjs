/* Node-only, synthetic deferred fetches. No browser, network or real storage. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
const root = path.join(__dirname, '../app/static');
const A = 'a'.repeat(32), B = 'b'.repeat(32), C = 'c'.repeat(32), D = 'd'.repeat(32);
const ACCOUNT_A = '1'.repeat(32), ACCOUNT_B = '2'.repeat(32);
const key = account => 'canorama:dbc-selection:' + account;
const project = (id, revision = 1) => ({id, revision, definition: {title: 'Synthetic ' + id[0], bus: 'Confort', source: '', messages: []}});
const deferred = () => { let resolve, reject; const promise = new Promise((a,b) => {resolve=a;reject=b;}); return {promise,resolve,reject}; };
const tick = () => new Promise(resolve => setImmediate(resolve));
const response = (data, status = 200) => ({ok:status>=200&&status<300,status,json:async()=>data});

function harness(initial = []) {
  const storage = new Map(initial), pending = [], confirmations = [];
  let model, session, storageBroken = false, discard = true;
  const context = vm.createContext({console, AbortController, DOMException,
    localStorage: {
      getItem:k=>{if(storageBroken)throw Error('Storage disabled');return storage.get(k)??null;},
      setItem:(k,v)=>{if(storageBroken)throw Error('Storage disabled');storage.set(k,String(v));},
      removeItem:k=>{if(storageBroken)throw Error('Storage disabled');storage.delete(k);}},
    window:{confirm:message=>{confirmations.push(message);return discard;}},
    fetch:(url,options)=>{const d=deferred();pending.push({url,options,...d});return d.promise;},
    Vue:{createApp:options=>({mount:()=>{
      model=options.data();
      for(const [name,fn] of Object.entries(options.methods))model[name]=fn.bind(model);
      for(const [name,fn] of Object.entries(options.computed))Object.defineProperty(model,name,{get:fn.bind(model)});
      return model;
    }})}});
  vm.runInContext(fs.readFileSync(path.join(root,'auth.js'),'utf8'),context);
  const Base=context.C4Session;
  context.C4Session=class extends Base {constructor(...args){super(...args);session=this;}};
  vm.runInContext(fs.readFileSync(path.join(root,'editor.js'),'utf8'),context);
  function lists(start, projects) {
    const calls=pending.slice(start,start+4);
    assert.equal(calls.length,4,'reload requests all four lists');
    for(const request of calls)request.resolve(response(request.url.endsWith('editor/dbcs')?projects:
      request.url.endsWith('editor/decoder')?{bindings:[]}:[]));
  }
  async function beginLogin(account, projects) {
    const start=pending.length;model.tokenInput='synthetic-'+account;
    const done=model.login();
    pending[start].resolve(response({account:{id:account,device_name:'Synthetic'}}));
    await tick();lists(start+1,projects);await tick();
    return {done,restore:pending[start+5]};
  }
  async function reload(projects) {
    const start=pending.length,done=model.reload();lists(start,projects);await tick();
    return {done,restore:pending[start+4]};
  }
  return {model,session,storage,pending,confirmations,lists,beginLogin,reload,
    breakStorage:()=>{storageBroken=true;},allowDiscard:value=>{discard=value;}};
}

const cases=[];
const test=(name,fn)=>cases.push([name,fn]);

test('remembers the last chosen ID per account and resumes latest server revision',async()=>{
  const h=harness([[key(ACCOUNT_A),B],[key(ACCOUNT_B),C]]);
  const first=await h.beginLogin(ACCOUNT_A,[{id:A,revision:99},{id:B,revision:7}]);
  assert.ok(first.restore,'remembered project is fetched after lists, not the first/latest-modified entry');
  assert.equal(first.restore.url,'api/v1/editor/dbcs/'+B);
  first.restore.resolve(response(project(B,7)));await first.done;
  assert.equal(h.model.project.id,B);assert.equal(h.model.project.revision,7);
  assert.equal(h.model.dbcSelectionKey(ACCOUNT_A),key(ACCOUNT_A));
  assert.equal(h.storage.get(key(ACCOUNT_A)),B);
  assert.ok([...h.storage.values()].every(value=>!value.includes('messages')),'no definitions or drafts cached');
  h.model.logout();
  assert.equal(h.storage.get(key(ACCOUNT_A)),B,'logout does not forget the selection');
  const second=await h.beginLogin(ACCOUNT_B,[{id:B,revision:7},{id:C,revision:2}]);
  assert.equal(second.restore.url,'api/v1/editor/dbcs/'+C);
  second.restore.resolve(response(project(C,2)));await second.done;
  assert.equal(h.model.project.id,C);assert.equal(h.storage.get(key(ACCOUNT_A)),B);
});

test('never chooses the first project and clears only an actually missing remembered ID',async()=>{
  const h=harness([[key(ACCOUNT_A),D],[key(ACCOUNT_B),B]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A,revision:1}]);await login.done;
  assert.equal(login.restore,undefined);assert.equal(h.model.project,null);
  assert.equal(h.storage.has(key(ACCOUNT_A)),false);assert.equal(h.storage.get(key(ACCOUNT_B)),B);
  h.model.logout();const resumed=await h.beginLogin(ACCOUNT_A,[{id:A,revision:10}]);await resumed.done;
  assert.equal(resumed.restore,undefined);assert.equal(h.model.project,null);
});

test('manual selection supersedes a pending automatic restore',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A},{id:B}]);assert.ok(login.restore);
  const selected=h.model.selectProject(B),manual=h.pending.at(-1);
  assert.equal(manual.url,'api/v1/editor/dbcs/'+B);
  manual.resolve(response(project(B)));await selected;
  login.restore.resolve(response(project(A)));await login.done;
  assert.equal(h.model.project.id,B);assert.equal(h.storage.get(key(ACCOUNT_A)),B);
});

test('superseding list refresh invalidates pending restore and removes a now-deleted ID',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);assert.ok(login.restore);
  const start=h.pending.length,refresh=h.model.reload();
  login.restore.resolve(response(project(A)));await tick();
  assert.equal(h.model.project,null,'old list snapshot cannot authorize adoption');
  h.lists(start,[{id:B}]);await refresh;await login.done;
  assert.equal(h.model.project,null);assert.equal(h.storage.has(key(ACCOUNT_A)),false);
});

test('logout and new-account login invalidate old restore without changing either preference',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const old=await h.beginLogin(ACCOUNT_A,[{id:A}]);assert.ok(old.restore);
  h.model.logout();const current=await h.beginLogin(ACCOUNT_B,[{id:B}]);await current.done;
  old.restore.resolve(response(project(A)));await old.done;
  assert.equal(h.model.currentAccount.id,ACCOUNT_B);assert.equal(h.model.project,null);
  assert.equal(h.storage.get(key(ACCOUNT_A)),A);assert.equal(h.storage.has(key(ACCOUNT_B)),false);
});

test('dirty or open drafts survive reload without background confirmation',async()=>{
  const h=harness();const login=await h.beginLogin(ACCOUNT_A,[{id:A},{id:B}]);await login.done;
  h.model.adopt(project(A));h.model.draft.title='Unsaved';h.storage.set(key(ACCOUNT_A),B);
  const dirty=h.model.draft;let refreshed=await h.reload([{id:A},{id:B}]);await refreshed.done;
  assert.equal(refreshed.restore,undefined);assert.equal(h.model.draft,dirty);assert.equal(h.model.draft.title,'Unsaved');
  h.model.project=null;const open=h.model.draft;
  refreshed=await h.reload([{id:A},{id:B}]);await refreshed.done;
  assert.equal(refreshed.restore,undefined);assert.equal(h.model.draft,open);assert.equal(h.confirmations.length,0);
});

test('clearing chooser only forgets preference after discard is allowed',async()=>{
  const h=harness([[key(ACCOUNT_B),B]]);const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);await login.done;
  h.model.adopt(project(A));h.model.draft.title='Dirty';h.allowDiscard(false);
  await h.model.selectProject('');assert.equal(h.model.project.id,A);assert.equal(h.storage.get(key(ACCOUNT_A)),A);
  h.allowDiscard(true);await h.model.selectProject('');
  assert.equal(h.model.project,null);assert.equal(h.model.draft,null);assert.equal(h.storage.has(key(ACCOUNT_A)),false);
  assert.equal(h.storage.get(key(ACCOUNT_B)),B);
});

test('storage failures never break authenticated editing or clearing',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);h.breakStorage();
  const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);await login.done;
  assert.equal(login.restore,undefined);assert.equal(h.model.connected,true);
  const selected=h.model.selectProject(A);h.pending.at(-1).resolve(response(project(A)));await selected;
  assert.equal(h.model.project.id,A);assert.equal(h.model.error,'');
  await h.model.selectProject('');assert.equal(h.model.project,null);assert.equal(h.model.error,'');
});

test('transient restore error preserves a valid preference and retries on reload',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);assert.ok(login.restore);
  login.restore.reject(new TypeError('Synthetic network error'));await login.done;
  assert.equal(h.storage.get(key(ACCOUNT_A)),A);assert.equal(h.model.project,null);assert.equal(h.model.connected,true);
  const retry=await h.reload([{id:A,revision:3}]);assert.ok(retry.restore);
  retry.restore.resolve(response(project(A,3)));await retry.done;
  assert.equal(h.model.project.revision,3);assert.equal(h.storage.get(key(ACCOUNT_A)),A);
});

test('detail 404 removes stale preference with actual auth status propagation',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);assert.ok(login.restore);
  login.restore.resolve(response({detail:'Synthetic missing project'},404));await login.done;
  assert.equal(h.storage.has(key(ACCOUNT_A)),false);assert.equal(h.model.project,null);assert.equal(h.model.connected,true);
});

test('another tab preference change cannot be cleared or overwritten by late restore',async()=>{
  for(const status of [200,404]){
    const h=harness([[key(ACCOUNT_A),A]]);
    const login=await h.beginLogin(ACCOUNT_A,[{id:A},{id:B}]);assert.ok(login.restore);
    h.storage.set(key(ACCOUNT_A),B);
    login.restore.resolve(response(status===200?project(A):{detail:'Synthetic missing'},status));await login.done;
    assert.equal(h.storage.get(key(ACCOUNT_A)),B);assert.equal(h.model.project,null);
  }
});

test('successful create and revision restore persist the adopted ID',async()=>{
  const h=harness();const login=await h.beginLogin(ACCOUNT_A,[]);await login.done;
  h.model.newProject={title:'Synthetic new',bus:'Confort',source:''};
  let start=h.pending.length,done=h.model.createProject();
  h.pending[start].resolve(response(project(D,1)));await tick();h.lists(start+1,[{id:D,revision:1}]);await done;
  assert.equal(h.storage.get(key(ACCOUNT_A)),D);
  h.storage.delete(key(ACCOUNT_A));start=h.pending.length;done=h.model.restore(1);
  h.pending[start].resolve(response(project(D,2)));await tick();h.lists(start+1,[{id:D,revision:2}]);await done;
  assert.equal(h.storage.get(key(ACCOUNT_A)),D);assert.equal(h.model.project.revision,2);
});

test('invalid remembered IDs never become request paths and failed manual loads do not persist',async()=>{
  const h=harness([[key(ACCOUNT_A),'../not-a-project']]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A},{id:B}]);await login.done;
  assert.equal(login.restore,undefined);assert.equal(h.storage.has(key(ACCOUNT_A)),false);
  h.model.adopt(project(A));
  const selected=h.model.selectProject(B);h.pending.at(-1).reject(new TypeError('Synthetic network error'));await selected;
  assert.equal(h.model.project.id,A);assert.equal(h.storage.get(key(ACCOUNT_A)),A);
});

test('explicit empty chooser cancels pending restore and an open create form blocks restoration',async()=>{
  const h=harness([[key(ACCOUNT_A),A]]);
  const login=await h.beginLogin(ACCOUNT_A,[{id:A}]);assert.ok(login.restore);
  await h.model.selectProject('');login.restore.resolve(response(project(A)));await login.done;
  assert.equal(h.model.project,null);assert.equal(h.storage.has(key(ACCOUNT_A)),false);
  h.storage.set(key(ACCOUNT_A),A);h.model.newOpen=true;
  const refresh=await h.reload([{id:A}]);await refresh.done;
  assert.equal(refresh.restore,undefined);assert.equal(h.model.project,null);assert.equal(h.storage.get(key(ACCOUNT_A)),A);
});

module.exports=(async()=>{
  const failures=[];
  for(const [name,fn] of cases){try{await fn();}catch(error){failures.push({name,error});console.error(name+': '+error.message);}}
  assert.equal(failures.length,0,failures.map(f=>f.name).join('\n'));
  console.log('DBC selection checks passed: '+cases.length+' account, storage, lifecycle and deferred-race cases.');
})();
