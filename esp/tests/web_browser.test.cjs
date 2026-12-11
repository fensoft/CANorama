/* Optional browser integration test. Set PLAYWRIGHT_CORE_PATH to playwright-core,
   and BROWSER_PATH to a Chromium/Edge executable; no npm install is required. */
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const http=require('node:http');
const zlib=require('node:zlib');
const crypto=require('node:crypto');
const {chromium}=require(process.env.PLAYWRIGHT_CORE_PATH||'playwright-core');
const dbc='BO_ 42 Example: 8 ECU\n SG_ Value : 0|4@1+ (1,0) [0|15] "" ECU\n SG_ Other : 4|4@1+ (1,0) [0|15] "" ECU\nBO_ 43 Wide: 8 ECU\n SG_ Counter : 0|64@1+ (1,0) [0|0] "" ECU\nVAL_ 42 Other 0 "Run" 10 "Stop";\n';
let archive=zlib.gzipSync(dbc),hash=crypto.createHash('sha256').update(dbc).digest('hex'),size=Buffer.byteLength(dbc),presets=[];
let boot='browser-test';let seq=1;const commands=[];let replays=[],replayFailure=false,replayStateSupported=true;
let simulation=false,simulationPeriod=1000,simulationDrift=5;
let frames=[{seq:'1',timestamp_us:'1000',bus:'Confort',id:42,extended:false,dlc:8,data:'AF00000000000000',direction:'rx'}];
const metadata=()=>({boot,capacity:500,lost:'0',latest:String(seq),oldest:'1',clock_us:'2000',backend:'simulated',simulation,simulation_drift:true,simulation_sent:simulation?'12':'0',simulation_definitions:2,simulation_signals:3,drift_percent:simulationDrift,period_ms:simulationPeriod,keys:0,dbc:{hash,size,compressed:archive.length},storage_error:'',replay_reset:true,...(replayStateSupported?{replays}:{})});
const server=http.createServer(async(req,res)=>{
 try{
  const url=new URL(req.url,'http://localhost');let body=[];for await(const chunk of req)body.push(chunk);body=Buffer.concat(body);
  const json=value=>{res.setHeader('Content-Type','application/json');res.end(JSON.stringify(value));};
  if(url.pathname==='/api/dbc'){
   if(req.method==='POST'){
    const raw=zlib.gunzipSync(body);assert.equal(req.headers['x-dbc-hash'],crypto.createHash('sha256').update(raw).digest('hex'));assert.equal(Number(req.headers['x-dbc-size']),raw.length);
    archive=body;hash=req.headers['x-dbc-hash'];size=raw.length;commands.push(['dbc']);return json({ok:true});
   }
   res.setHeader('Content-Type','application/gzip');res.setHeader('X-DBC-Hash',hash);res.setHeader('X-DBC-Size',String(size));return res.end(archive);
  }
  if(url.pathname==='/api/status')return json(metadata());
  if(url.pathname==='/api/frames')return json({...metadata(),frames:frames.filter(f=>BigInt(f.seq)>BigInt(url.searchParams.get('after')||'0')).slice(0,200)});
  if(url.pathname==='/api/presets'){
   if(req.method==='POST'){presets=JSON.parse(body);commands.push(['presets',presets]);}return json(presets);
  }
  if(url.pathname.startsWith('/api/')){
   const data=JSON.parse(body);commands.push([url.pathname,data]);
   if(url.pathname==='/api/simulation'){simulation=data.enabled;simulationPeriod=data.period_ms||simulationPeriod;simulationDrift=data.drift_percent??simulationDrift;return json(metadata());}
   if(url.pathname==='/api/replay'){
    if(replayFailure){res.statusCode=503;return json({message:'Rejeu indisponible'});}
    if(data.stop)replays=[];
    else if(data.reset){
     const preset=presets[data.index],previous=[...frames].reverse().find(f=>f.bus===preset.bus&&f.id===preset.id&&f.extended===preset.extended)||preset;
     const bytes=Buffer.from(previous.data,'hex'),zero=Buffer.from(data.data,'hex');
     for(const bit of data.signal_bits||Array.from({length:preset.dlc*8},(_,i)=>i)){const flag=1<<(bit%8);bytes[bit>>3]=(bytes[bit>>3]&~flag)|(zero[bit>>3]&flag);}
     frames.push({...preset,data:bytes.toString('hex').toUpperCase(),seq:String(++seq),timestamp_us:String(seq*1000),direction:'tx'});
     replays=replays.map(r=>r.index===data.index?{...r,paused:true}:r);
    }
    else {replays=replays.filter(r=>r.index!==data.index);replays.push({index:data.index,paused:data.paused===true});}
    return json(metadata());
   }
   if(url.pathname==='/api/send'){frames.push({...data,seq:String(++seq),timestamp_us:String(seq*1000),direction:'tx'});return json({seq:String(seq)});}
   if(url.pathname==='/api/backend'&&data.mode==='hardware'){res.statusCode=409;return json({message:'CAN matériel indisponible'});}
   return json({ok:true});
  }
  const files={'/':'index.html','/index.html':'index.html','/style.css':'style.css','/i18n.js':'i18n.js','/dbc.js':'dbc.js','/app.js':'app.js'};
  if(!files[url.pathname]){res.statusCode=404;return res.end();}
  res.setHeader('Content-Type',url.pathname.endsWith('.css')?'text/css':url.pathname.endsWith('.js')?'text/javascript':'text/html');res.end(fs.readFileSync(path.join(__dirname,'../web',files[url.pathname])));
 }catch(error){res.statusCode=500;res.end(JSON.stringify({message:error.message}));}
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true});
 try{
  // Isolated fixture-only locale checks: language changes must never send controls.
  presets=[{name:'Mon modèle <script>user</script>',bus:'Confort',id:42,extended:false,dlc:8,data:'AF00000000000000'}];
  for(const locale of ['en-GB','fr-CA','de-CH','es-MX','it-IT']){
   const localized=await browser.newPage({locale,viewport:{width:1360,height:1000}}),pageErrors=[];
   localized.on('pageerror',error=>pageErrors.push(error.message));
   await localized.goto(`http://127.0.0.1:${server.address().port}/`);
   await localized.waitForFunction(()=>document.querySelector('#frames').children.length===1&&document.querySelectorAll('.preset-card').length===1);
   const language=locale.slice(0,2);
   assert.equal(await localized.locator('html').getAttribute('lang'),language);
   assert.equal(await localized.title(),await localized.evaluate(()=>CANI18n.t('appTitle')));
   assert.equal(await localized.locator('#send').textContent(),await localized.evaluate(()=>CANI18n.t('sendOnce')));
   assert.equal(await localized.locator('#simulation-state').textContent(),await localized.evaluate(()=>CANI18n.t('stopped')));
   assert.ok((await localized.locator('#status').textContent()).includes(await localized.evaluate(()=>CANI18n.t('simulated'))));
   assert.equal(await localized.locator('.preset-card h3').textContent(),'Mon modèle <script>user</script>','user data stays literal');
   await localized.locator('.preset-info > summary').click();
   await localized.locator('#frames tr').click();
   await localized.locator('#mode-raw').click();
   await localized.locator('#raw-id').fill('0x7ff');
   await localized.locator('#preset-name').fill('Custom unsigned 18446744073709551615');
   await localized.locator('#raw-data').fill('not hex');
   const before=commands.length;
   for(const target of ['en','fr','de','es','it']){
    await localized.locator('#language').selectOption(target);
    assert.equal(await localized.locator('html').getAttribute('lang'),target);
    assert.equal(await localized.locator('#raw-id').inputValue(),'0x7ff');
    assert.equal(await localized.locator('#raw-data').inputValue(),'not hex');
    assert.equal(await localized.locator('#preset-name').inputValue(),'Custom unsigned 18446744073709551615');
    assert.notEqual(await localized.locator('.preset-info').getAttribute('open'),null);
    assert.notEqual(await localized.locator('#decode').getAttribute('open'),null);
    assert.equal(await localized.locator('#preview-error').textContent(),await localized.evaluate(()=>CANI18n.t('invalidFrame')));
    assert.equal(await localized.locator('.preset-reset').getAttribute('aria-label'),await localized.evaluate(()=>CANI18n.t('resetTitle')));
    assert.ok((await localized.locator('#monitor-info').textContent()).includes(await localized.evaluate(()=>CANI18n.t('log'))));
    assert.equal(await localized.locator('#bus').inputValue(),'Confort','wire bus selection is unchanged');
    assert.equal(await localized.locator('#decode-frame').textContent(),await localized.evaluate(()=>CANI18n.t('decodedMeta',{bus:'Confort',id:'2A',type:CANI18n.t('standardLower'),seq:'1',data:'AF 00 00 00 00 00 00 00'})));
   }
   assert.equal(commands.length,before,'language switching sends no CAN/control command');
   await localized.reload();assert.equal(await localized.locator('#language').inputValue(),'it','explicit locale persists');
   await localized.locator('#language').selectOption('auto');assert.equal(await localized.locator('html').getAttribute('lang'),language);
   await localized.evaluate(()=>{Object.defineProperty(navigator,'languages',{configurable:true,value:['es-AR']});window.dispatchEvent(new Event('languagechange'));});
   assert.equal(await localized.locator('html').getAttribute('lang'),'es','automatic language follows browser changes live');
   await localized.locator('#language').selectOption('de');
   await localized.evaluate(()=>{Object.defineProperty(navigator,'languages',{configurable:true,value:['it-IT']});window.dispatchEvent(new Event('languagechange'));});
   assert.equal(await localized.locator('html').getAttribute('lang'),'de','explicit language ignores browser changes');
   await localized.setViewportSize({width:390,height:844});
   assert.equal(await localized.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true,'localized mobile layout has no horizontal overflow');
   await localized.close();assert.deepEqual(pageErrors,[]);
  }
  presets=[];
  const page=await browser.newPage({locale:'fr-FR',viewport:{width:1360,height:1000}});const errors=[];page.on('pageerror',error=>errors.push(error.message));
  await page.emulateMedia({colorScheme:'dark'});
  await page.goto(`http://127.0.0.1:${server.address().port}/`);
  await page.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));
  assert.equal(await page.locator('html').getAttribute('data-theme'),'dark','system dark preference applies initially');
  assert.equal(await page.locator('html').evaluate(el=>getComputedStyle(el).colorScheme),'dark','native controls use the dark color scheme');
  assert.notEqual(await page.locator('#raw-data').evaluate(el=>getComputedStyle(el).backgroundColor),'rgb(255, 255, 255)','inputs are dark too');
  await page.emulateMedia({colorScheme:'light'});await page.waitForFunction(()=>document.documentElement.dataset.theme==='light');
  await page.locator('#theme-toggle').click();assert.equal(await page.locator('html').getAttribute('data-theme'),'dark');
  await page.reload();await page.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));
  assert.equal(await page.locator('html').getAttribute('data-theme'),'dark','explicit theme survives reload despite a light system');
  await page.locator('#theme-toggle').click();assert.equal(await page.locator('html').getAttribute('data-theme'),'light');
  const blockedTheme=await browser.newPage({locale:'fr-FR'});blockedTheme.on('pageerror',error=>errors.push(error.message));
  await blockedTheme.addInitScript(()=>Object.defineProperty(window,'localStorage',{get(){throw new DOMException('Unavailable','SecurityError');}}));
  await blockedTheme.emulateMedia({colorScheme:'dark'});await blockedTheme.goto(`http://127.0.0.1:${server.address().port}/`);
  await blockedTheme.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));
  assert.equal(await blockedTheme.locator('html').getAttribute('data-theme'),'dark');
  await blockedTheme.locator('#language').selectOption('de');assert.equal(await blockedTheme.locator('html').getAttribute('lang'),'de','language works with blocked storage');
  await blockedTheme.locator('#language').selectOption('auto');assert.equal(await blockedTheme.locator('html').getAttribute('lang'),'fr');
  await blockedTheme.locator('#theme-toggle').click();assert.equal(await blockedTheme.locator('html').getAttribute('data-theme'),'light','toggle works when browser storage is blocked');await blockedTheme.close();
  await page.waitForFunction(()=>document.querySelector('#frames').children.length===1);
  assert.equal(await page.locator('main > details.panel').count(),6,'all main panels can collapse');
  await page.locator('#compose > summary').click();assert.equal(await page.locator('#compose').getAttribute('open'),null);
  await page.locator('nav a[href="#compose"]').click();assert.notEqual(await page.locator('#compose').getAttribute('open'),null,'navigation opens a folded panel');
  await page.locator('#frames tr').first().click();
  assert.ok((await page.locator('#decode-status').textContent()).includes('Example'));
  assert.equal(await page.locator('#decoded-signals tr').first().locator('td').nth(1).textContent(),'15');
  assert.equal(await page.locator('#message').count(),0,'message and signal share a single selector');
  assert.deepEqual(await page.locator('#signal option').allTextContents(),['0x2A · Example > Value','0x2A · Example > Other','0x2B · Wide > Counter']);
  await page.locator('#search').fill('Example > Other');assert.equal(await page.locator('#signal option').count(),1);assert.equal(await page.locator('#signal option:checked').textContent(),'0x2A · Example > Other');
  assert.equal(await page.locator('#preset-name').inputValue(),'Example > Other');
  await page.locator('#physical').fill('3');const selected=await page.locator('#signal').inputValue();
  await page.locator('#search').fill('0x2A');assert.equal(await page.locator('#signal').inputValue(),selected);assert.equal(await page.locator('#physical').inputValue(),'3');
  await page.locator('#search').fill('NO_MATCH_EXPECTED');assert.equal(await page.locator('#send').isDisabled(),true);await page.locator('#search').fill('Example');
  await page.locator('#bus').selectOption('Chargeur CD');await page.locator('#physical').fill('2');assert.equal(await page.locator('#preview').textContent(),'02 00 00 00 00 00 00 00');await page.locator('#bus').selectOption('Confort');
  await page.locator('#physical').fill('2');assert.equal(await page.locator('#preview').textContent(),'A2 00 00 00 00 00 00 00');
  await page.locator('#send').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Trame envoyée.');
  assert.equal(commands.find(c=>c[0]==='/api/send')[1].data,'A200000000000000');
  await page.locator('#signal').selectOption({label:'0x2A · Example > Other'});await page.locator('#physical').fill('3');assert.equal(await page.locator('#preview').textContent(),'32 00 00 00 00 00 00 00');
  await page.locator('#preset-name').fill('Premier modèle');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===1);
  assert.equal(presets[0].signal,'Other');assert.equal(presets[0].dbc_hash,hash);
  assert.equal(await page.locator('.preset-info').first().getAttribute('open'),null,'models start collapsed');
  await page.waitForFunction(()=>document.querySelector('.preset-value').textContent.includes('10'));
  assert.match(await page.locator('.preset-value').first().textContent(),/Stop/,'reproduce reset with an enum label');
  const commandCountBeforeReset=commands.length;
  await page.getByRole('button',{name:'Remettre le signal à zéro',exact:true}).click();
  await page.waitForFunction(()=>document.querySelector('.preset-value').textContent==='Dernière valeur : 0 · Run');
  assert.equal(commands.length,commandCountBeforeReset+1,'reset sends an actual CAN reset command');
  assert.equal(commands.at(-1)[1].reset,true);
  assert.equal(frames.at(-1).data,'0200000000000000','real zero preserves unrelated bits');
  assert.equal(presets[0].data,'3200000000000000','reset does not modify saved preset');
  assert.equal(await page.locator('.preset-info').first().evaluate(el=>el.open),false,'reset does not unfold model');
  frames.push({...frames[0],seq:String(++seq),data:'A700000000000000'});
  await page.waitForFunction(sequence=>document.querySelector('#monitor-info').textContent.endsWith(sequence),String(seq));
  assert.equal(await page.locator('.preset-value').first().textContent(),'Dernière valeur : 10 · Stop','display continues reflecting actual CAN values');
  await page.locator('.preset-info>summary').first().click();
  frames.push({...frames[0],seq:String(++seq),data:'0200000000000000'});
  await page.waitForFunction(()=>document.querySelector('.preset-value').textContent==='Dernière valeur : 0 · Run');
  assert.equal(await page.locator('.preset-info').first().evaluate(el=>el.open),true,'polling preserves expanded state');
  await page.locator('.preset-info>summary').first().click();
  assert.ok((await page.locator('.preset-card').first().boundingBox()).height<=60,'compact desktop card');
  await page.setViewportSize({width:390,height:844});
  assert.ok((await page.locator('.preset-card').first().boundingBox()).height<=95,'compact mobile card');
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true);
  await page.setViewportSize({width:1360,height:1000});
  await page.getByRole('button',{name:'Dupliquer',exact:true}).click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===2);
  await page.getByRole('button',{name:'Modifier',exact:true}).first().click();await page.locator('#raw-data').fill('01 02 03 04 05 06 07 08');await page.locator('#preset-name').fill('Modifié');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelector('.preset-card h3').textContent==='Modifié');
  assert.equal(presets[0].signal,'Other','raw editing retains the selected random target');
  replayStateSupported=false;
  const legacy=await browser.newPage({locale:'fr-FR'});await legacy.goto(`http://127.0.0.1:${server.address().port}/`);
  await legacy.waitForFunction(()=>document.querySelectorAll('.preset-card').length===2&&document.querySelector('#connection').textContent==='Source connectée');
  assert.equal(await legacy.locator('[data-replay-index="0"]').isDisabled(),true,'old source without replay state cannot pretend play/pause works');
  assert.match(await legacy.locator('#storage-error').textContent(),/version|jour|redémarr/i);
  await legacy.locator('#import').setInputFiles({name:'unchanged.json',mimeType:'application/json',buffer:Buffer.from(JSON.stringify(presets))});
  await legacy.waitForFunction(()=>document.querySelector('#notice').textContent.length>0);
  assert.match(await legacy.locator('#notice').textContent(),/importée/,'legacy source still supports JSON import after its global stop');
  await legacy.close();replayStateSupported=true;
  const replayButton=page.locator('[data-replay-index="0"]');
  assert.equal(await replayButton.textContent(),'▶');
  assert.equal(await page.locator('.preset-card').first().getByText('Trame brute',{exact:true}).count(),0,'raw-frame disclosure removed from models');
  assert.equal(await page.locator('.preset-info').first().getAttribute('open'),null);
  assert.equal(await replayButton.isVisible(),true,'top-right actions remain usable when the model is folded');
  assert.equal(await page.locator('#replay-settings').getAttribute('open'),null,'playback settings start collapsed');assert.equal(await page.locator('#stop').isVisible(),true,'global stop stays visible');await page.locator('#replay-settings > summary').click();
  await page.locator('#replay-period').fill('250');await replayButton.click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('démarré'));
  assert.equal(await replayButton.textContent(),'⏸');assert.equal(await replayButton.getAttribute('aria-pressed'),'true');
  replayFailure=true;await replayButton.click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Rejeu indisponible');
  assert.equal(await replayButton.getAttribute('aria-pressed'),'true','failed pause never claims source stopped');replayFailure=false;
  assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].period_ms===250&&JSON.stringify(c[1].signal_bits)==='[4,5,6,7]'));
  await replayButton.click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="0"]').getAttribute('aria-pressed')==='false');
  assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].index===0&&c[1].paused===true),'pause is targeted');
  await replayButton.click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="0"]').getAttribute('aria-pressed')==='true');
  assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].index===0&&c[1].paused===false),'play resumes existing source configuration');
  await page.locator('#stop').click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="0"]').getAttribute('aria-pressed')==='false');
  await page.locator('#replay-variation').fill('0');await replayButton.click();
  await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('valeurs fixes'));
  assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].variations?.length===0&&JSON.stringify(c[1].signal_bits)==='[4,5,6,7]'),'UI preserves signal mask at zero variation');
  await page.locator('#stop').click();
  await page.locator('#raw-id').fill('2048');assert.equal(await page.locator('#send').isDisabled(),true);
  await page.locator('#raw-type').selectOption('extended');assert.equal(await page.locator('#send').isDisabled(),false);
  await page.locator('#mode-dbc').click();await page.locator('#search').fill('Counter');await page.locator('#physical').fill('18446744073709551615');assert.equal(await page.locator('#preview').textContent(),'FF FF FF FF FF FF FF FF',await page.locator('#preview-error').textContent());
  await page.locator('#send').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Trame envoyée.');
  await page.locator('nav a[href="#controls"]').click();
  await page.locator('#simulation-drift').fill('7');await page.locator('#simulation-toggle').click();await page.waitForFunction(()=>document.querySelector('#simulation-toggle').textContent==='Stop');
  assert.equal(commands.find(c=>c[0]==='/api/simulation')[1].definitions.length,2);
  assert.equal(commands.find(c=>c[0]==='/api/simulation')[1].drift_percent,7);
  assert.equal(await page.locator('#simulation-count').textContent(),'12');
  await page.locator('#simulation-toggle').click();await page.waitForFunction(()=>document.querySelector('#simulation-toggle').textContent==='Start');
  assert.deepEqual(commands.filter(c=>c[0]==='/api/simulation').at(-1)[1],{enabled:false});
  await page.locator('#keys').fill('15');await page.locator('#keys-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Masque 15 appliqué.');
  assert.equal(await page.locator('#keys-bits').textContent(),'1111');
  await page.locator('#backend').selectOption('hardware');await page.locator('#backend-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='CAN matériel indisponible');
  await page.locator('#dbc-file').setInputFiles({name:'reference.dbc.gz',mimeType:'application/gzip',buffer:archive});await page.waitForFunction(()=>document.querySelector('#notice').textContent==='DBC publiée et vérifiée.');assert.ok(commands.some(c=>c[0]==='dbc'));
  await page.locator('#library-tools > summary').click();
  const download=page.waitForEvent('download');await page.locator('#export').click();assert.equal((await download).suggestedFilename(),'bibliotheque-can.json');
  await page.locator('#import').setInputFiles({name:'library.json',mimeType:'application/json',buffer:Buffer.from(JSON.stringify([{name:'Importé',bus:'Chargeur CD',id:12,extended:false,dlc:0,data:''}]))});await page.waitForFunction(()=>document.querySelector('.preset-card h3').textContent==='Importé');
  assert.equal(presets[0].bus,'Chargeur CD');assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].stop===true));
  await page.getByRole('button',{name:'Supprimer',exact:true}).click();await page.waitForFunction(()=>!document.querySelector('.preset-card'));
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true);
  await page.locator('#compose').scrollIntoViewIfNeeded();if(process.env.WEB_SCREENSHOT)await page.screenshot({path:process.env.WEB_SCREENSHOT,fullPage:true});
  const slow=await browser.newPage({locale:'fr-FR'});await slow.route('**/api/presets',async route=>{await new Promise(resolve=>setTimeout(resolve,1000));await route.continue();});
  await slow.goto(`http://127.0.0.1:${server.address().port}/`);await slow.locator('#mode-raw').click();await slow.locator('#preset-name').fill('Raw custom name');assert.equal(await slow.locator('#save').isDisabled(),true,'saving before the initial library loads would overwrite existing presets');
  await slow.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));assert.equal(await slow.locator('#preset-name').inputValue(),'Raw custom name','background DBC loading must preserve a typed raw model name');await slow.close();
  assert.deepEqual(errors,[]);console.log('PASS browser: DBC exact send/preserve bits, raw validation, CRUD, periodic start/stop, simulation definitions, keys, HTTP error, gzip publish, import/export, responsive layout, no page errors');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;}).finally(()=>server.close());
