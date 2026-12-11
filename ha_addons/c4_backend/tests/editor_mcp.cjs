/* Isolated MCP management component: no network or private data. */
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
async function run(){
  let poll,cleared=false,revoked=[];
  const {TextDecoder}=require('node:util');
  const {URL:NativeURL}=require('node:url');
  const context=vm.createContext({console,Blob,TextEncoder,TextDecoder,URL:class extends NativeURL {static createObjectURL(){return 'blob:preview';}static revokeObjectURL(url){revoked.push(url);}},
    setInterval:(fn,delay)=>{assert.equal(delay,5000);poll=fn;return 3;},clearInterval:id=>{assert.equal(id,3);cleared=true;},
    DOMParser:class {parseFromString(text){const bad=text.includes('<script');return {documentElement:{localName:'svg',namespaceURI:'http://www.w3.org/2000/svg'},
      querySelector:()=>null,querySelectorAll:()=>bad?[{localName:'script',namespaceURI:'http://www.w3.org/2000/svg',attributes:[]}]:[]};}}});
  vm.runInContext(fs.readFileSync(path.join(__dirname,'../app/static/mcp.js'),'utf8'),context);
  const definition=context.C4McpPanel;
  assert.ok(!definition.template.includes('allow_proposals')&&!definition.template.includes('allowProposals'),'draft permission is not an optional checkbox');
  assert.equal(definition.data().section,'oauth','OAuth must be the default tab');
  const oauthTab=definition.template.indexOf('id="mcp-oauth-panel"');
  const advancedTab=definition.template.indexOf('id="mcp-advanced-panel"');
  assert.ok(oauthTab>=0&&advancedTab>oauthTab,'separate OAuth and advanced tab panels');
  const oauthContent=definition.template.slice(oauthTab,advancedTab);
  const advancedContent=definition.template.slice(advancedTab);
  assert.ok(oauthContent.includes('Demandes d’autorisation'));
  for(const marker of ['v-model="form.public_url"','@submit.prevent="createToken"','windowsTokenSetup','Tableau de bord local']){
    assert.ok(!oauthContent.includes(marker),'technical/manual controls must not be in OAuth tab: '+marker);
    assert.ok(advancedContent.includes(marker),'advanced tab contains '+marker);
  }
  const vueContext=vm.createContext({console,document:{createElement:()=>({})}});
  vm.runInContext(fs.readFileSync(path.join(__dirname,'../app/static/vendor/vue.global.prod.js'),'utf8'),vueContext);
  assert.equal(typeof vueContext.Vue.compile(definition.template,{decodeEntities:value=>value}),'function');
  assert.ok(definition.template.includes('<h2>{{ tr("1. Activer l’accès" ) }}</h2>'));
  assert.ok(definition.template.includes('<h2>{{ tr("2. Connecter Codex" ) }}</h2>'));
  assert.ok(advancedContent.includes('v-show="section===\'advanced\'"'),'advanced content hidden by default');
  assert.ok(definition.template.includes('role="tablist"'));assert.equal(definition.template.split('v-model="form.public_url"').length,2);
  assert.ok(definition.template.includes(':value="endpoint" readonly'),'client connection URL remains visible');
  assert.ok(definition.template.includes('OAuth recommandé'));
  const response=()=>({settings:{enabled:true,account_id:'a'.repeat(32),public_url:'https://example.test',mcp_url:'https://example.test/api/c4_vts/mcp',oauth_available:true,configured_token_active:true},
    accounts:[{id:'a'.repeat(32),device_name:'Fixture'}],tokens:[],clients:[],pending:[]});
  function model(request){const m={...definition.data(),request,currentAccount:{id:'a'.repeat(32)},accounts:[],projects:[{id:'b'.repeat(32),title:'Fixture',revision:2}]};
    for(const[k,v]of Object.entries(definition.methods))m[k]=v.bind(m);
    for(const[k,v]of Object.entries(definition.computed||{}))Object.defineProperty(m,k,{get:()=>v.call(m)});
    return m;}
  const quiet=model(async()=>response());await quiet.reload();
  const disableCalls=[];const disable=model(async(p,o)=>{disableCalls.push([p,o]);return response();});
  await disable.reload();disable.form.enabled=false;disable.form.account_ids=[];await disable.saveSettings();
  const disabledSave=disableCalls.find(c=>c[1]?.method==='PUT');
  assert.ok(disabledSave,'MCP can be disabled after clearing all selected devices');
  assert.equal(JSON.parse(disabledSave[1].body).account_ids.length,0);
  assert.ok(!quiet.codexConfig.includes('scopes ='),'no proposal-specific OAuth setup');
  assert.ok(!quiet.tokenConfig.includes('scopes ='),'manual bearer config does not imply OAuth rights');
  quiet.selectSection('advanced');quiet.newToken='synthetic';quiet.selectSection('oauth');
  assert.equal(quiet.section,'oauth');assert.equal(quiet.newToken,'','switching back to OAuth forgets newly displayed secrets');
  quiet.selectSection('unknown');assert.equal(quiet.section,'oauth');
  let finishRefresh;quiet.request=()=>new Promise(resolve=>finishRefresh=resolve);
  const background=quiet.reload(true,true);
  assert.equal(quiet.busy,false,'background polling must not disable controls');
  const save=quiet.run(async()=>({saved:true}),data=>{quiet.notice='Saved';});
  assert.equal(quiet.busy,true,'explicit actions still block duplicate clicks');await save;
  quiet.request=async()=>({...response(),settings:{...response().settings,mcp_url:'https://new.test/api/c4_vts/mcp'}});
  const followup=quiet.run(()=>quiet.api('mcp-admin'),data=>quiet.applyState(data),true);
  assert.equal(quiet.busy,true,'a foreground action must retain its lock through its final state refresh');await followup;
  assert.equal(quiet.endpoint,'https://new.test/api/c4_vts/mcp','post-action refresh must not be blocked by older polling');
  finishRefresh({...response(),tokens:[{id:'obsolete'}]});await background;
  assert.equal(quiet.tokens.length,0,'older background response must not overwrite a completed action');
  const periodic=model(async()=>response());definition.mounted.call(periodic);for(let i=0;i<10;i++)await Promise.resolve();
  let finishTick,tickCalls=0;periodic.request=()=>{tickCalls++;return new Promise(resolve=>finishTick=resolve);};
  const tick=poll();assert.equal(periodic.busy,false);await poll();assert.equal(tickCalls,1,'timer must coalesce background refreshes');
  finishTick(response());await tick;definition.beforeUnmount.call(periodic);
  const calls=[];
  const m=model(async(p,o)=>{calls.push([p,o]);return p==='mcp-admin/tokens'?{token:'once-only-secret',id:'token',expires_at:100}:response();});
  await m.reload();assert.equal(m.form.public_url,'https://example.test');
  m.form.public_url='https://draft.test';await m.reload(true);assert.equal(m.form.public_url,'https://draft.test');
  await m.saveSettings();assert.equal(JSON.parse(calls.find(c=>c[1]?.method==='PUT')[1].body).public_url,'https://draft.test');
  m.tokenLabel='Test';await m.createToken();assert.equal(m.newToken,'once-only-secret');
  assert.ok(m.windowsTokenSetup.includes("Read-Host 'Paste the CANorama key'"));
  assert.ok(m.windowsTokenSetup.includes("[Environment]::SetEnvironmentVariable('CANORAMA_MCP_TOKEN',$env:CANORAMA_MCP_TOKEN,'User')"));
  assert.ok(!m.windowsTokenSetup.includes(m.newToken));assert.ok(!m.tokenConfig.includes(m.newToken));assert.ok(m.tokenConfig.includes('bearer_token_env_var = "CANORAMA_MCP_TOKEN"'));
  assert.ok(definition.template.includes('pas une clé API OpenAI'));assert.ok(definition.template.includes('Redémarrez complètement Codex et toutes les fenêtres VS Code'));
  assert.ok(definition.template.includes('Liste mes bases DBC CANorama'));assert.ok(definition.template.includes('Ne collez jamais la clé dans une conversation'));
  const reveal=definition.template.match(/<div v-if="newToken"[\s\S]*?<\/div>/u)[0];assert.ok(reveal.includes(':value="windowsTokenSetup"'));assert.ok(reveal.includes(':value="tokenConfig"'));
  assert.ok(calls.every(c=>!c[1].method||['PUT','POST'].includes(c[1].method)));assert.equal(calls.filter(c=>c[0]==='mcp-admin/tokens').length,1);
  assert.ok(!('allow_proposals' in JSON.parse(calls.find(c=>c[0]==='mcp-admin/tokens')[1].body)));
  const writerCalls=[];const writer=model(async(p,o)=>{writerCalls.push([p,o]);return p==='mcp-admin/tokens'?{token:'writer-key',id:'w'}:response();});
  await writer.reload();writer.tokenLabel='Drafts';await writer.createToken();
  assert.ok(!('allow_proposals' in JSON.parse(writerCalls.find(c=>c[0]==='mcp-admin/tokens')[1].body)));
  assert.ok(!m.codexConfig.includes('once-only-secret'));m.clearToken();assert.equal(m.newToken,'');
  assert.ok(calls.filter(c=>c[1]?.method).every(c=>c[1].headers['X-C4-MCP-Management']==='1'));
  await m.revokeToken({id:'configured'});assert.ok(calls.some(c=>c[0]==='mcp-admin/tokens/configured'&&c[1].method==='DELETE'));assert.equal(m.savedSettings.configured_token_active,false);
  await m.decide({id:'pending'},false);assert.equal(JSON.parse(calls.find(c=>c[0]==='mcp-admin/decisions/pending')[1].body).approved,false);
  assert.equal(calls.some(c=>c[0]==='mcp-admin/test'),false);await m.testConnection();assert.ok(calls.some(c=>c[0]==='mcp-admin/test'));
  const raw='\ufeff{ "format": "CANorama.dashboard", "version": 1 }\n';
  await m.chooseFile({target:{files:[{name:'fixture.json',size:raw.length,arrayBuffer:async()=>new TextEncoder().encode(raw)}]}});
  assert.equal(m.documentText,raw);assert.equal(calls.some(c=>c[0]==='mcp-admin/backups/import'),false);
  m.backupName='Fixture';await m.importBackup();assert.equal(JSON.parse(calls.find(c=>c[0]==='mcp-admin/backups/import')[1].body).document,raw);
  m.currentAccount=null;const count=calls.length;await m.importBackup();assert.equal(calls.length,count);assert.ok(m.error);m.currentAccount={id:'a'.repeat(32)};
  m.projectId='b'.repeat(32);
  m.request=async(p,o)=>{calls.push([p,o]);return {svg:'<svg xmlns="http://www.w3.org/2000/svg"></svg>',warnings:['Representative'],validation:{valid:true,errors:[]}};};
  await m.previewDashboard();assert.equal(m.previewUrl,'blob:preview');assert.equal(JSON.parse(calls.at(-1)[1].body).revision,2);
  m.request=async()=>({svg:'<svg><script>alert(1)</script></svg>',validation:{valid:true},warnings:[]});await m.previewDashboard();assert.equal(m.previewUrl,'');assert.ok(m.error);
  assert.throws(()=>m.safeSvg('<?xml-stylesheet href="https://example.test/x.css"?><svg/>'));
  const normalParser=context.DOMParser;
  for(const attribute of [{name:'onclick',value:'alert(1)'},{name:'href',value:'https://example.test'}, {name:'fill',value:'url(https://example.test)'}]){
    context.DOMParser=class{parseFromString(){return {documentElement:{localName:'svg',namespaceURI:'http://www.w3.org/2000/svg'},querySelector:()=>null,
      querySelectorAll:()=>[{localName:'rect',namespaceURI:'http://www.w3.org/2000/svg',attributes:[attribute]}]};}};
    assert.throws(()=>m.safeSvg('<svg/>'));
  }
  context.DOMParser=normalParser;
  const noAccess=model(async()=>{const e=Error('Forbidden');e.status=403;throw e;});await noAccess.reload();assert.equal(noAccess.denied,true);assert.match(noAccess.error,/Home Assistant/);
  let resolve;const late=model(()=>new Promise(r=>resolve=r));const pending=late.reload();definition.beforeUnmount.call(late);resolve(response());await pending;assert.equal(late.initialized,false);
  const fileModel=model(async()=>response());await fileModel.chooseFile({target:{files:[{name:'huge',size:33554433,text:()=>{throw Error('must not read');}}]}});assert.equal(fileModel.documentText,'');assert.ok(fileModel.error);
  let finishFile;const stale=model(async()=>response());const first=stale.chooseFile({target:{files:[{name:'old',size:2,text:()=>new Promise(r=>finishFile=r)}]}});
  await stale.chooseFile({target:{files:[{name:'new',size:2,text:async()=>'{}'}]}});finishFile('{"old":1}');await first;assert.equal(stale.documentText,'{}');
  cleared=false;const auto=model(async()=>response());definition.mounted.call(auto);for(let i=0;i<10;i++)await Promise.resolve();assert.equal(auto.initialized,true);assert.equal(typeof poll,'function');
  auto.form.public_url='https://unsaved.test';await poll();assert.equal(auto.form.public_url,'https://unsaved.test');
  auto.newToken='ephemeral';auto.previewUrl='blob:preview';definition.beforeUnmount.call(auto);assert.equal(auto.newToken,'');assert.ok(revoked.includes('blob:preview'));assert.equal(cleared,true);
  const defaultsCalls=[];context.parent={document:{querySelector:name=>{assert.equal(name,'home-assistant');return {hass:{config:{external_url:'https://ha.fensoft.info'}}};}}};
  const defaults=model(async(p,o)=>{defaultsCalls.push([p,o]);return response();});defaults.currentAccount={id:'c'.repeat(32),device_name:'Compte courant'};
  definition.mounted.call(defaults);for(let i=0;i<12;i++)await Promise.resolve();assert.deepEqual(Array.from(defaults.form.account_ids),['c'.repeat(32)]);assert.equal(defaults.form.public_url,'https://ha.fensoft.info');assert.ok(defaultsCalls.every(c=>!c[1].method));
  defaults.form.public_url='https://draft.test';await defaults.reload(true);assert.equal(defaults.form.public_url,'https://draft.test');defaults.resetSettings();assert.equal(defaults.form.public_url,'https://ha.fensoft.info');
  defaults.tokenLabel='Current';defaults.request=async(p,o)=>{defaultsCalls.push([p,o]);return p.endsWith('/tokens')?{token:'key'}:response();};await defaults.createToken();assert.equal(JSON.parse(defaultsCalls.find(c=>c[0].endsWith('/tokens'))[1].body).account_id,'c'.repeat(32));
  defaults.currentAccount={id:'d'.repeat(32),device_name:'Autre'};definition.watch.currentAccount.call(defaults);assert.deepEqual(Array.from(defaults.form.account_ids),['c'.repeat(32)],'switching current account must not reassign the selected shared devices');assert.equal(defaults.newToken,'');definition.beforeUnmount.call(defaults);
  for(const external of [undefined,'http://ha.test','https://ha.test/path','https://user:pass@ha.test','not a URL']){
    context.parent={document:{querySelector:()=>({hass:{config:{external_url:external}}})}};const fallback=model(async()=>response());await fallback.reload();assert.equal(fallback.readHaPublicUrl(),'');assert.equal(fallback.form.public_url,'https://example.test');
  }
  Object.defineProperty(context,'parent',{configurable:true,get(){throw Error('Cross origin');}});const crossed=model(async()=>response());assert.equal(crossed.readHaPublicUrl(),'');await crossed.reload();assert.equal(crossed.form.public_url,'https://example.test');delete context.parent;
  const disabled=model(async()=>({...response(),settings:{...response().settings,enabled:false}}));disabled.currentAccount={id:'e'.repeat(32)};await disabled.reload();assert.equal(disabled.form.enabled,false);

  const A='a'.repeat(32),B='b'.repeat(32),C='c'.repeat(32),multiCalls=[];
  const devices=[{id:A,device_name:'Phone A'},{id:B,device_name:'Tablet B'},{id:C,device_name:'New C'}];
  const grant={id:'oauth/family',account_id:A,account_ids:[A],label:'Existing OAuth'};
  const multiResponse=()=>({...response(),settings:{...response().settings,account_ids:[A,B]},accounts:devices,tokens:[grant]});
  const multi=model(async(p,o)=>{multiCalls.push([p,o]);return p==='mcp-admin/tokens'?{token:'multi-key'}:multiResponse();});
  await multi.reload();assert.deepEqual(Array.from(multi.form.account_ids),[A,B],'saved explicit device list must load');
  await multi.saveSettings();multi.tokenLabel='Two devices';await multi.createToken();await multi.decide({id:'two'},true);
  for(const endpoint of ['mcp-admin','mcp-admin/tokens','mcp-admin/decisions/two']){
    const call=multiCalls.find(([p,o])=>p===endpoint&&['PUT','POST'].includes(o.method));
    assert.deepEqual(JSON.parse(call[1].body).account_ids,[A,B],endpoint+' must receive the exact selected device set');assert.equal(JSON.parse(call[1].body).account_id,A,'primary compatibility ID belongs to the selected set');
  }
  assert.equal(multiCalls.some(([p])=>p.endsWith('/accounts')),false,'default selection changes never edit existing connections');
  multi.form.account_ids=[];multi.tokenLabel='Empty';const emptyCount=multiCalls.length;
  await multi.saveSettings();await multi.createToken();await multi.decide({id:'empty'},true);
  assert.equal(multiCalls.length,emptyCount,'empty shared selection blocks save, issue, and approval');assert.ok(multi.error);
  multi.form.account_ids=[B];multi.startEditingAccounts(grant);assert.deepEqual(Array.from(multi.editAccountIds),[A]);
  multi.editAccountIds=[A,B];await multi.reload(true,true);assert.deepEqual(Array.from(multi.editAccountIds),[A,B],'polling preserves grant edits');
  assert.deepEqual(Array.from(multi.form.account_ids),[B],'polling preserves unsaved defaults');
  assert.equal(multi.accountNames(multi.tokenAccountIds(grant)),'Phone A');assert.equal(multi.accountNames([A,B]),'Phone A, Tablet B');assert.deepEqual(grant.account_ids,[A],'opening and changing the editor never mutate the original grant');
  const editCount=multiCalls.length;multi.editAccountIds=[];await multi.saveTokenAccounts(grant);assert.equal(multiCalls.length,editCount,'empty grant edits blocked');
  multi.editAccountIds=[B];await multi.saveTokenAccounts(grant);
  const edited=multiCalls.find(([p,o])=>p==='mcp-admin/tokens/oauth%2Ffamily/accounts'&&o.method==='PUT');
  assert.deepEqual(JSON.parse(edited[1].body),{account_ids:[B]});assert.equal(multi.editTokenId,'');
  assert.deepEqual(Array.from(multi.form.account_ids),[B]);
  multi.startEditingAccounts({id:'configured',account_id:A});assert.equal(multi.editTokenId,'','bootstrap credential is not editable');
  multi.startEditingAccounts({...grant,account_ids:undefined});assert.deepEqual(Array.from(multi.editAccountIds),[A],'single-account grants remain editable');
  multi.editAccountIds=[B];multi.cancelEditAccounts();assert.equal(multi.editTokenId,'');
  assert.deepEqual(Array.from(multi.form.account_ids),[B],'cancel does not change default devices');
  let finishEdit,pendingEditCalls=0;multi.startEditingAccounts(grant);multi.editAccountIds=[B];multi.request=()=>{pendingEditCalls++;return new Promise(resolve=>finishEdit=resolve);};
  const editing=multi.saveTokenAccounts(grant);assert.equal(multi.busy,true);await multi.saveTokenAccounts(grant);assert.equal(pendingEditCalls,1,'busy edit cannot submit a duplicate');multi.currentAccount={id:C};definition.watch.currentAccount.call(multi);
  assert.equal(multi.editTokenId,'');assert.equal(multi.busy,false);assert.equal(multi.newToken,'');assert.deepEqual(Array.from(multi.form.account_ids),[B]);
  finishEdit({});await editing;assert.equal(multi.notice,'','old account edit response ignored');
  const noSaved=model(async()=>({...response(),accounts:devices,settings:{...response().settings}}));await noSaved.reload();
  assert.deepEqual(Array.from(noSaved.form.account_ids),[A],'no saved list defaults to current account, never all devices');
  noSaved.applyState({...response(),accounts:[...devices,{id:'d'.repeat(32),device_name:'Later'}]},true);
  assert.deepEqual(Array.from(noSaved.form.account_ids),[A],'newly paired devices never gain access automatically');
  const freshInstall=model(async()=>({...multiResponse(),settings:{...response().settings,account_ids:[],account_selection_configured:false}}));await freshInstall.reload();assert.deepEqual(Array.from(freshInstall.form.account_ids),[A],'new installation starts with current device only');freshInstall.applyState({...multiResponse(),settings:{...response().settings,account_ids:[],account_selection_configured:false}},true);assert.deepEqual(Array.from(freshInstall.form.account_ids),[A],'new installation never auto-adds another paired device');
  const explicitlyEmpty=model(async()=>({...multiResponse(),settings:{...response().settings,account_ids:[]}}));await explicitlyEmpty.reload();assert.equal(explicitlyEmpty.form.account_ids.length,0,'explicit empty list must not fall back to another device');
  noSaved.accounts=devices;noSaved.applyState({...response(),accounts:[]},true);assert.equal(noSaved.accountChoices.length,0,'authoritative empty paired-device list must not revive stale props');
  noSaved.form.account_ids=[B];noSaved.documentText='{}';noSaved.backupName='Local';const localCalls=[];
  noSaved.request=async(p,o)=>{localCalls.push([p,o]);return {};};await noSaved.importBackup();
  assert.equal(JSON.parse(localCalls[0][1].body).account_id,A,'local dashboard import remains on authenticated account');
  assert.ok(!definition.template.includes('v-html'));assert.ok(!fs.readFileSync(path.join(__dirname,'../app/static/mcp.js'),'utf8').includes('localStorage'));
  console.log('PASS MCP management settings/token/consent/file/preview/stale-response checks');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
