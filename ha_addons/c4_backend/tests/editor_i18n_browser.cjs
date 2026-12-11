/* Real offline Chromium/Vue rendering and reactive locale regression. */
const assert=require('node:assert/strict'),fs=require('node:fs'),path=require('node:path'),http=require('node:http'),os=require('node:os');
const {spawn}=require('node:child_process');
const root=path.resolve(__dirname,'../app/static');
const profile=fs.mkdtempSync(path.join(process.env.TEMP||os.tmpdir(),'canorama-i18n-'));
const account={id:'a'.repeat(32),device_name:'Source',device_id:'fixture'};
const errors=[],requests=[];
let heldOperation;
const server=http.createServer((req,res)=>{
 requests.push(req.url);
 if(req.url.startsWith('/api/')){
  res.setHeader('content-type','application/json');
  const url=req.url.split('?')[0];
  if(url==='/api/v1/pending-fixture'){heldOperation=res;return;}
  const value=url==='/api/v1/access'?{accounts:[account],requests:[]}:url==='/api/v1/access/login'?{token:'private-fixture-token'}:url==='/api/v1/session'?{account}:url==='/api/v1/editor/decoder'?{bindings:[]}:url==='/api/v1/mcp-admin'?{settings:{enabled:false,account_ids:[account.id],public_url:''},accounts:[account],tokens:[],clients:[],pending:[]}:url.includes('/proposals')?{items:[],total:0}:url.includes('/dumps')&&url.includes('accounts')?{items:[],total:0}:[];
  res.end(JSON.stringify(value));return;
 }
 const name=req.url.split('?')[0]==='/'?'index.html':decodeURIComponent(req.url.split('?')[0].replace(/^\/static\//,''));
 const file=path.resolve(root,name);if(!file.startsWith(root+path.sep)&&file!==path.join(root,'index.html')){res.writeHead(404);res.end();return;}
 if(!fs.existsSync(file)){res.writeHead(404);res.end();return;}
 res.setHeader('content-type',({'.html':'text/html','.js':'text/javascript','.css':'text/css','.json':'application/json'})[path.extname(file)]||'text/plain');res.end(fs.readFileSync(file));
});
let child,socket,id=0;const pending=new Map();
const pause=ms=>new Promise(r=>setTimeout(r,ms));
async function until(fn,label){const end=Date.now()+15000;while(Date.now()<end){if(await fn())return;await pause(50);}throw Error('Timeout: '+label);}
function send(method,params={}){return new Promise((resolve,reject)=>{const seq=++id;const timeout=setTimeout(()=>reject(Error(method+' timeout')),10000);pending.set(seq,{resolve:v=>{clearTimeout(timeout);resolve(v);},reject});socket.send(JSON.stringify({id:seq,method,params}));});}
async function evaluate(expression){const result=await send('Runtime.evaluate',{expression,awaitPromise:true,returnByValue:true});if(result.exceptionDetails)throw Error(JSON.stringify(result.exceptionDetails));return result.result.value;}
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 child=spawn(process.env.C4_TEST_BROWSER||'C:/Program Files/BraveSoftware/Brave-Browser/Application/brave.exe',['--headless=new','--no-sandbox','--disable-gpu','--no-first-run','--no-default-browser-check','--remote-debugging-port=0','--user-data-dir='+profile,'about:blank'],{windowsHide:true,stdio:'ignore'});
 const portFile=path.join(profile,'DevToolsActivePort');await until(()=>fs.existsSync(portFile),'browser startup');
 const port=fs.readFileSync(portFile,'utf8').split('\n')[0];const pages=await(await fetch('http://127.0.0.1:'+port+'/json')).json();
 socket=new WebSocket(pages.find(p=>p.type==='page').webSocketDebuggerUrl);await new Promise((resolve,reject)=>{socket.onopen=resolve;socket.onerror=reject;});
 socket.addEventListener('message',event=>{const data=JSON.parse(event.data),task=pending.get(data.id);if(task){pending.delete(data.id);data.error?task.reject(Error(data.error.message)):task.resolve(data.result);}if(data.method==='Runtime.exceptionThrown')errors.push(data.params.exceptionDetails.text);if(data.method==='Runtime.consoleAPICalled'&&['error','warning'].includes(data.params.type))errors.push(data.params.args.map(a=>a.value||a.description).join(' '));});
 await send('Runtime.enable');await send('Page.enable');await send('Page.navigate',{url:'http://127.0.0.1:'+server.address().port+'/'});
 await until(()=>evaluate('!!document.querySelector("#app")?._vnode?.component'),'Vue mount');
 const headings={en:'Choose an account',fr:'Choisir un compte',de:'Konto auswählen',es:'Elegir una cuenta',it:'Scegli un account'};
 for(const [locale,heading]of Object.entries(headings)){
  await evaluate(`C4I18n.setLocale('${locale}')`);await until(()=>evaluate(`document.querySelector('.account-login h1')?.textContent===${JSON.stringify(heading)}`),'render '+locale);
  assert.equal(await evaluate('document.documentElement.lang'),locale);
 }
 await evaluate(`window.testModel=document.querySelector('#app')._vnode.component.proxy;document.querySelector('.account-card').click()`);
 await until(()=>evaluate('testModel.connected&&!testModel.busy'),'login');
 await evaluate(`testModel.adopt({id:'draft',revision:1,definition:{title:'Source',bus:'LS.CONF',source:'Source',confidence:'unknown',messages:[{name:'Source',comment:'Source',frame_id:123,length:8,signals:[]}]}});testModel.draft.title='private draft';window.savedDraft=testModel.draft;window.savedAccount=testModel.currentAccount;window.pendingComplete=false;void testModel.task(async()=>{await testModel.mcpRequest('pending-fixture');window.pendingComplete=true;});`);
 await until(()=>!!heldOperation,'pending operation request');
 const count=requests.length;
 for(const locale of ['en','fr','de','es','it']){
  await evaluate(`C4I18n.setLocale('${locale}')`);await pause(30);
  assert.equal(await evaluate(`testModel.draft===savedDraft&&testModel.currentAccount===savedAccount&&testModel.busy&&testModel.draft.title==='private draft'&&testModel.message.name==='Source'`),true);
  assert.equal(await evaluate('document.querySelector(".language-selector select").value'),locale);
 }
 assert.equal(requests.length,count,'locale switches must not trigger fetches');
 assert.equal(await evaluate('pendingComplete'),false,'pending operation survives locale switches');
 heldOperation.end(JSON.stringify({ok:true}));
 await until(()=>evaluate('pendingComplete&&!testModel.busy'),'pending operation completion');
 for(const tab of ['addresses','mcp','research','pairing']){
  await evaluate(`testModel.tab='${tab}'`);await pause(70);
  for(const locale of ['en','fr','de','es','it']){await evaluate(`C4I18n.setLocale('${locale}')`);await pause(15);}
 }
 assert.deepEqual(errors,[],'no Vue/browser runtime warnings or errors');
 console.log('PASS real Chromium: all five rendered locales, signed-out/in selector, every component, reactive draft/auth/busy preservation, no locale fetches.');
})().catch(error=>{console.error(error);process.exitCode=1;}).finally(async()=>{if(socket?.readyState===WebSocket.OPEN){try{await send('Browser.close');}catch(_){}}socket?.close();child?.kill();server.close();});
