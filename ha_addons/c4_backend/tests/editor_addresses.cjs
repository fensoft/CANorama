/* Isolated component logic: no network, personal data or browser account. */
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
async function run(){
  let poll,cleared=false;
  const context=vm.createContext({console,confirm:()=>true,setInterval:(fn,delay)=>{assert.equal(delay,10000);poll=fn;return 7;},clearInterval:id=>{assert.equal(id,7);cleared=true;}});vm.runInContext(fs.readFileSync(path.join(__dirname,'../app/static/favorite-addresses.js'),'utf8'),context);
  const definition=context.C4FavoriteAddressesPanel;
  function model(request){const m={...definition.data(),request};for(const[k,v]of Object.entries(definition.methods))m[k]=v.bind(m);return m;}
  const row={id:'11111111-1111-4111-8111-111111111111',name:'École',address:'12 rue Exemple',enabled:true,updated_at:'2026-12-09T00:00:00Z'};
  const calls=[];const m=model(async(p,o)=>{calls.push([p,o]);return o?.method==='DELETE'?null:o?.method?row:{revision:1,items:[row]};});
  await m.reload();assert.equal(m.items.length,1);m.edit(row);assert.equal(m.form.name,'École');m.form.address='Brouillon';await m.reload();assert.equal(m.form.address,'Brouillon');
  await m.save();assert.equal(calls.at(-1)[1].method,'PUT');assert.equal(m.notice,'Adresse enregistrée.');
  await m.remove(row);assert.equal(m.items.length,0);assert.equal(m.editingId,'');
  m.newAddress();m.form.name='';m.form.address='';const before=calls.length;await m.save();assert.equal(calls.length,before);assert.ok(m.error);
  let resolve;const late=model(()=>new Promise(r=>resolve=r));const load=late.reload();definition.beforeUnmount.call(late);resolve({revision:2,items:[row]});await load;assert.equal(late.items.length,0);
  const failed=model(async()=>{throw Error('Indisponible');});failed.items=[row];await failed.reload();assert.equal(failed.items.length,1);assert.equal(failed.error,'Indisponible');assert.equal(failed.busy,false);
  const auto=model(async()=>({revision:2,items:[row]}));definition.mounted.call(auto);await Promise.resolve();await Promise.resolve();
  assert.equal(typeof poll,'function');auto.form.address='Draft';auto.notice='Saved';await poll();assert.equal(auto.form.address,'Draft');assert.equal(auto.notice,'Saved');
  definition.beforeUnmount.call(auto);assert.equal(cleared,true);
  console.log('PASS favorite-address component CRUD/draft/stale-response checks');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
