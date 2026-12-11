/* Execute the actual nonce-authorized OAuth script in an isolated offline DOM. */
const assert=require('node:assert/strict'),vm=require('node:vm'),fs=require('node:fs');
const {script}=JSON.parse(fs.readFileSync(0,'utf8'));
(async()=>{
 const nodes=new Map(['oauth.title','oauth.heading','oauth.before','oauth.after','oauth.instructions','oauth.redirect','oauth.waiting','Language','Automatic (browser)'].map(key=>[key,{dataset:{i18n:key},textContent:''}]));
 const status=nodes.get('oauth.waiting'),language={value:'',addEventListener(type,fn){this.change=fn;}};
 let callbacks=[],pollResult={status:'waiting'},failure=false,redirect='';
 const context=vm.createContext({console,Intl,navigator:{languages:['de-AT']},
  localStorage:{getItem(){throw Error('blocked');},setItem(){throw Error('blocked');},removeItem(){throw Error('blocked');}},
  document:{documentElement:{lang:''},querySelectorAll:()=>[...nodes.values()],getElementById:id=>id==='status'?status:language},
  fetch:async()=>({ok:!failure,json:async()=>pollResult}),setTimeout:fn=>callbacks.push(fn),location:{assign:value=>redirect=value}});
 vm.runInContext(script,context);await new Promise(r=>setImmediate(r));
 assert.equal(context.C4I18n.state.locale,'de');assert.equal(callbacks.length,1);
 for(const locale of ['en','fr','de','es','it']){
  language.change({target:{value:locale}});
  assert.equal(context.document.documentElement.lang,locale);
  assert.equal(status.textContent,context.C4I18n.catalogs[locale]['oauth.waiting']);
 }
 failure=true;callbacks.shift()();await new Promise(r=>setImmediate(r));
 assert.equal(status.dataset.i18n,'oauth.expired');
 for(const locale of ['en','fr','de','es','it']){context.C4I18n.setLocale(locale);assert.equal(status.textContent,context.C4I18n.catalogs[locale]['oauth.expired']);}
 assert.equal(redirect,'','locale changes and failed polling cannot redirect');
 failure=false;pollResult={status:'complete',redirect_uri:'https://example.invalid/callback'};await context.poll();
 assert.equal(redirect,pollResult.redirect_uri);
 console.log('PASS OAuth: five rendered locales, blocked storage, reactive waiting/expired status, polling and completion.');
})().catch(error=>{console.error(error);process.exitCode=1;});
