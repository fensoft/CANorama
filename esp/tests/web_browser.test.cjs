/* Optional browser integration test. Set PLAYWRIGHT_CORE_PATH to playwright-core,
   and BROWSER_PATH to a Chromium/Edge executable; no npm install is required. */
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const http=require('node:http');
const zlib=require('node:zlib');
const crypto=require('node:crypto');
const {chromium}=require(process.env.PLAYWRIGHT_CORE_PATH||'playwright-core');
const dbc='BO_ 42 Example: 8 ECU\n SG_ Value : 0|4@1+ (1,0) [0|15] "" ECU\n SG_ Other : 4|4@1+ (1,0) [0|15] "" ECU\nBO_ 43 Wide: 8 ECU\n SG_ Counter : 0|64@1+ (1,0) [0|0] "" ECU\n';
let archive=zlib.gzipSync(dbc),hash=crypto.createHash('sha256').update(dbc).digest('hex'),size=Buffer.byteLength(dbc),presets=[];
let boot='browser-test';let seq=1;const commands=[];
let frames=[{seq:'1',timestamp_us:'1000',bus:'Confort',id:42,extended:false,dlc:8,data:'AF00000000000000',direction:'rx'}];
const metadata=()=>({boot,capacity:500,lost:'0',latest:String(seq),oldest:'1',clock_us:'2000',backend:'simulated',simulation:false,period_ms:1000,keys:0,dbc:{hash,size,compressed:archive.length},storage_error:''});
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
   if(url.pathname==='/api/send'){frames.push({...data,seq:String(++seq),timestamp_us:String(seq*1000),direction:'tx'});return json({seq:String(seq)});}
   if(url.pathname==='/api/backend'&&data.mode==='hardware'){res.statusCode=409;return json({message:'CAN matériel indisponible'});}
   return json({ok:true});
  }
  const files={'/':'index.html','/index.html':'index.html','/style.css':'style.css','/dbc.js':'dbc.js','/app.js':'app.js'};
  if(!files[url.pathname]){res.statusCode=404;return res.end();}
  res.setHeader('Content-Type',url.pathname.endsWith('.css')?'text/css':url.pathname.endsWith('.js')?'text/javascript':'text/html');res.end(fs.readFileSync(path.join(__dirname,'../web',files[url.pathname])));
 }catch(error){res.statusCode=500;res.end(JSON.stringify({message:error.message}));}
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true});
 try{
  const page=await browser.newPage({viewport:{width:1360,height:1000}});const errors=[];page.on('pageerror',error=>errors.push(error.message));
  await page.goto(`http://127.0.0.1:${server.address().port}/`);
  await page.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));
  await page.waitForFunction(()=>document.querySelector('#frames').children.length===1);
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
  await page.getByRole('button',{name:'Dupliquer',exact:true}).click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===2);
  await page.getByRole('button',{name:'Modifier',exact:true}).first().click();await page.locator('#raw-data').fill('01 02 03 04 05 06 07 08');await page.locator('#preset-name').fill('Modifié');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelector('.preset-card h3').textContent==='Modifié');
  assert.equal(presets[0].signal,'Other','raw editing retains the selected random target');
  await page.locator('#replay-period').fill('250');await page.getByRole('button',{name:'Périodique',exact:true}).first().click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('démarré'));
  assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].period_ms===250));await page.locator('#stop').click();
  await page.locator('#raw-id').fill('2048');assert.equal(await page.locator('#send').isDisabled(),true);
  await page.locator('#raw-type').selectOption('extended');assert.equal(await page.locator('#send').isDisabled(),false);
  await page.locator('#mode-dbc').click();await page.locator('#search').fill('Counter');await page.locator('#physical').fill('18446744073709551615');assert.equal(await page.locator('#preview').textContent(),'FF FF FF FF FF FF FF FF',await page.locator('#preview-error').textContent());
  await page.locator('#send').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Trame envoyée.');
  await page.locator('#simulation-enabled').check();await page.locator('#simulation-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('définitions DBC'));
  assert.equal(commands.find(c=>c[0]==='/api/simulation')[1].definitions.length,2);
  await page.locator('#keys').fill('15');await page.locator('#keys-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Masque 15 appliqué.');
  assert.equal(await page.locator('#keys-bits').textContent(),'1111');
  await page.locator('#backend').selectOption('hardware');await page.locator('#backend-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='CAN matériel indisponible');
  await page.locator('#dbc-file').setInputFiles({name:'reference.dbc.gz',mimeType:'application/gzip',buffer:archive});await page.waitForFunction(()=>document.querySelector('#notice').textContent==='DBC publiée et vérifiée.');assert.ok(commands.some(c=>c[0]==='dbc'));
  const download=page.waitForEvent('download');await page.locator('#export').click();assert.equal((await download).suggestedFilename(),'bibliotheque-can.json');
  await page.locator('#import').setInputFiles({name:'library.json',mimeType:'application/json',buffer:Buffer.from(JSON.stringify([{name:'Importé',bus:'Chargeur CD',id:12,extended:false,dlc:0,data:''}]))});await page.waitForFunction(()=>document.querySelector('.preset-card h3').textContent==='Importé');
  assert.equal(presets[0].bus,'Chargeur CD');assert.ok(commands.some(c=>c[0]==='/api/replay'&&c[1].stop===true));
  await page.getByRole('button',{name:'Supprimer',exact:true}).click();await page.waitForFunction(()=>!document.querySelector('.preset-card'));
  await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true);
  await page.locator('#compose').scrollIntoViewIfNeeded();if(process.env.WEB_SCREENSHOT)await page.screenshot({path:process.env.WEB_SCREENSHOT,fullPage:true});
  const slow=await browser.newPage();await slow.route('**/api/presets',async route=>{await new Promise(resolve=>setTimeout(resolve,1000));await route.continue();});
  await slow.goto(`http://127.0.0.1:${server.address().port}/`);await slow.locator('#mode-raw').click();await slow.locator('#preset-name').fill('Raw custom name');assert.equal(await slow.locator('#save').isDisabled(),true,'saving before the initial library loads would overwrite existing presets');
  await slow.waitForFunction(()=>document.querySelector('#dbc-state').textContent.includes('2 messages'));assert.equal(await slow.locator('#preset-name').inputValue(),'Raw custom name','background DBC loading must preserve a typed raw model name');await slow.close();
  assert.deepEqual(errors,[]);console.log('PASS browser: DBC exact send/preserve bits, raw validation, CRUD, periodic start/stop, simulation definitions, keys, HTTP error, gzip publish, import/export, responsive layout, no page errors');
 }finally{await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;}).finally(()=>server.close());
