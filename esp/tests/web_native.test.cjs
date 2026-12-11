/* Real Windows server + Edge integration; browser dependencies as web_browser.test.cjs. */
const assert=require('node:assert/strict');
const fs=require('node:fs');
const os=require('node:os');
const path=require('node:path');
const zlib=require('node:zlib');
const {spawn}=require('node:child_process');
const {chromium}=require(process.env.PLAYWRIGHT_CORE_PATH||'playwright-core');
const executable=path.resolve(process.env.CAN_BRIDGE_EXE||path.join(__dirname,'../build-native/can-bridge.exe'));
const data=fs.mkdtempSync(path.join(os.tmpdir(),'can-web-native-'));
let child,browser;
async function start(){
 child=spawn(executable,['--web','0','--tcp','0','--bind','127.0.0.1','--data',data,'--web-root',path.resolve(__dirname,'../web')],{windowsHide:true,stdio:['ignore','pipe','pipe']});
 return await new Promise((resolve,reject)=>{
  let output='',errors='';const timer=setTimeout(()=>reject(Error('Server startup timeout '+output+errors)),10000);
  child.stderr.on('data',chunk=>errors+=chunk);child.on('error',reject);child.on('exit',code=>{clearTimeout(timer);reject(Error(`Server exited ${code}: ${errors}`));});
  child.stdout.on('data',chunk=>{output+=chunk;if(output.includes('\n')){clearTimeout(timer);resolve(JSON.parse(output.split('\n')[0]));}});
 });
}
async function stop(){if(child&&child.exitCode===null){const exited=new Promise(resolve=>child.once('exit',resolve));child.kill();await exited;}}
(async()=>{
 const ports=await start(),base=`http://127.0.0.1:${ports.http}`;
 browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true});const page=await browser.newPage({locale:'fr-FR',viewport:{width:1360,height:1000}}),errors=[];
 page.on('pageerror',error=>errors.push(error.message));await page.goto(base);
 await page.waitForFunction(()=>document.querySelector('#connection').textContent==='Source connectée');
 await page.locator('#mode-raw').click();await page.locator('#raw-id').fill('0');await page.locator('#raw-data').fill('F0 11 22 33 44 55 66 77');await page.locator('#send').click();
 await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Trame envoyée.');
 await page.waitForFunction(()=>document.querySelector('#frames').children.length>=1);
 await page.locator('#preset-name').fill('Native persistant');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===1);
 const dbc=fs.readFileSync(path.join(__dirname,'../../android/app/assets/dbc/comfort-embedded.dbc'));
 await page.locator('#dbc-file').setInputFiles({name:'comfort.dbc.gz',mimeType:'application/gzip',buffer:zlib.gzipSync(dbc)});
 await page.waitForFunction(()=>document.querySelector('#notice').textContent==='DBC publiée et vérifiée.',{timeout:15000});
 const status=await (await fetch(base+'/api/status')).json();assert.equal(status.dbc.size,dbc.length);
 await page.locator('#mode-dbc').click();await page.locator('#search').fill('VEHICLE_ALERT_LOG_2 > FAULT_LOG_NPCI_2');await page.locator('#signal').selectOption({label:'0x0 · VEHICLE_ALERT_LOG_2 > FAULT_LOG_NPCI_2'});await page.locator('#physical').fill('4660');
 assert.equal(await page.locator('#preview').textContent(),'12 34 22 33 44 55 66 77');await page.locator('#send').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Trame envoyée.');
 const captured=await(await fetch(base+'/api/frames?after=0&limit=200')).json();assert.ok(captured.frames.some(f=>f.id===0&&f.data==='1234223344556677'&&f.direction==='rx'));
 await page.locator('#preset-name').fill('Merge A');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===2);
 await page.locator('#search').fill('VEHICLE_ALERT_LOG_2 > FAULT_LOG_BYTE_1');await page.locator('#signal').selectOption({label:'0x0 · VEHICLE_ALERT_LOG_2 > FAULT_LOG_BYTE_1'});await page.locator('#physical').fill('199');
 await page.locator('#preset-name').fill('Merge B');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===3);
 await page.locator('#mode-raw').click();await page.locator('#raw-id').fill('43');await page.locator('#raw-dlc').fill('1');await page.locator('#raw-data').fill('AA');
 await page.locator('#preset-name').fill('Autre ID');await page.locator('#save').click();await page.waitForFunction(()=>document.querySelectorAll('.preset-card').length===4);
 await page.locator('nav a[href="#controls"]').click();
 await page.locator('#keys').fill('15');await page.locator('#keys-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Masque 15 appliqué.');
 await page.locator('#simulation-period').fill('50');await page.locator('#simulation-drift').fill('5');
 await page.locator('#simulation-toggle').click();await page.waitForFunction(()=>document.querySelector('#simulation-toggle').textContent==='Stop'&&BigInt(document.querySelector('#simulation-count').textContent.replace(/[\s\u202f\u00a0]/g,''))>0n);
 const sim=await(await fetch(base+'/api/status')).json();assert.ok(sim.simulation_definitions>100);assert.ok(sim.simulation_signals>100);
 await page.reload();await page.waitForFunction(()=>document.querySelector('#simulation-toggle').textContent==='Stop');
 await page.locator('nav a[href="#controls"]').click();await page.locator('#simulation-toggle').click();
 await page.waitForFunction(()=>document.querySelector('#simulation-toggle').textContent==='Start');
 const stopped=await(await fetch(base+'/api/status')).json();await new Promise(resolve=>setTimeout(resolve,100));
 assert.equal((await(await fetch(base+'/api/status')).json()).simulation_sent,stopped.simulation_sent,'stopped counter remains stable');
 const plays=page.locator('[data-replay-index]');
 assert.equal(await page.locator('#replay-settings').getAttribute('open'),null,'playback settings start collapsed');assert.equal(await page.locator('#stop').isVisible(),true,'global stop stays visible');await page.locator('#replay-settings > summary').click();
  await page.locator('#replay-period').fill('20');await page.locator('#replay-variation').fill('0');await plays.nth(0).click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('démarré'));
 await page.locator('#stop').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('sont arrêtés'));
 await plays.nth(1).click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('Merge A'));
 await plays.nth(2).click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('Merge B'));
 const mergedStatus=await(await fetch(base+'/api/status')).json();assert.equal(mergedStatus.periodic_groups,1);
 // Poll HTTP here: waitForFunction treats an async predicate's Promise as truthy.
 for(let attempt=0;attempt<100;attempt++){
  const r=await(await fetch(base+'/api/frames?after='+mergedStatus.latest+'&limit=200')).json();
  if(r.frames.filter(f=>f.direction==='rx'&&f.id===0).length>=3)break;
  await new Promise(resolve=>setTimeout(resolve,20));
 }
 await page.locator('#stop').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('sont arrêtés'));
 const merged=await(await fetch(base+'/api/frames?after='+mergedStatus.latest+'&limit=200')).json();const mergedTx=merged.frames.filter(f=>f.direction==='rx'&&f.id===0);
 assert.ok(mergedTx.length>=3,JSON.stringify({after:mergedStatus.latest,merged}));assert.ok(mergedTx.every(f=>f.data==='1234C73344556677'),'two UI selections merge into one complete source frame: '+JSON.stringify(mergedTx));
 // Start two signals on ID 0 plus a raw model on ID 43, then pause them individually.
 await plays.nth(1).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="1"]').getAttribute('aria-pressed')==='true');
 await plays.nth(2).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="2"]').getAttribute('aria-pressed')==='true');
 await plays.nth(3).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="3"]').getAttribute('aria-pressed')==='true');
 assert.equal((await(await fetch(base+'/api/status')).json()).periodic_groups,2,'two IDs run concurrently');
 await plays.nth(1).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="1"]').getAttribute('aria-pressed')==='false');
 assert.equal((await(await fetch(base+'/api/status')).json()).periodic_groups,2,'pausing one merged signal leaves both IDs running');
 await page.reload();await page.waitForFunction(()=>document.querySelector('[data-replay-index="3"]')?.getAttribute('aria-pressed')==='true');
 assert.equal(await plays.nth(1).getAttribute('aria-pressed'),'false');assert.equal(await plays.nth(2).getAttribute('aria-pressed'),'true','reload restores per-model source state');
 await page.locator('.preset-reset').nth(1).click();
 await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('remis à zéro'));
 await page.waitForFunction(()=>document.querySelectorAll('.preset-value')[1].textContent==='Dernière valeur : 0');
 const resetStatus=await(await fetch(base+'/api/status')).json();
 await new Promise(resolve=>setTimeout(resolve,80));
 const resetFrames=await(await fetch(base+'/api/frames?after='+resetStatus.latest+'&limit=200')).json();
 assert.ok(resetFrames.frames.some(f=>f.id===0),'other signal keeps shared ID emitting');
 assert.ok(resetFrames.frames.filter(f=>f.id===0).every(f=>f.data==='0000C73344556677'),'paused field is really zero on CAN, others preserved');
 assert.equal((await(await fetch(base+'/api/presets')).json())[1].data,'1234223344556677','reset does not change stored preset');
 await plays.nth(2).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="2"]').getAttribute('aria-pressed')==='false');
 const onlyOther=await(await fetch(base+'/api/status')).json();assert.equal(onlyOther.periodic_groups,1);
 await new Promise(resolve=>setTimeout(resolve,80));const remaining=await(await fetch(base+'/api/frames?after='+onlyOther.latest+'&limit=200')).json();
 assert.ok(remaining.frames.length>0&&remaining.frames.every(f=>f.id===43),'pausing all signals of ID 0 leaves only ID 43 emitting');
 await plays.nth(3).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="3"]').getAttribute('aria-pressed')==='false');
 const allPaused=await(await fetch(base+'/api/status')).json();assert.equal(allPaused.periodic_groups,0);assert.equal(allPaused.periodic,false);
 await new Promise(resolve=>setTimeout(resolve,80));assert.equal((await(await fetch(base+'/api/status')).json()).latest,allPaused.latest,'all paused emits nothing');
 await plays.nth(1).click();await page.waitForFunction(()=>document.querySelector('[data-replay-index="1"]').getAttribute('aria-pressed')==='true');
 assert.equal((await(await fetch(base+'/api/status')).json()).periodic_groups,1,'play resumes one paused model');
 await page.locator('#stop').click();await page.waitForFunction(()=>[...document.querySelectorAll('[data-replay-index]')].every(b=>b.getAttribute('aria-pressed')==='false'));
 await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true);
 if(process.env.WEB_SCREENSHOT)await page.screenshot({path:process.env.WEB_SCREENSHOT,fullPage:true});
 assert.deepEqual(errors,[]);await browser.close();browser=null;await stop();
 const again=await start(),saved=await(await fetch(`http://127.0.0.1:${again.http}/api/presets`)).json();assert.equal(saved[0].name,'Native persistant');
 const restarted=await(await fetch(`http://127.0.0.1:${again.http}/api/status`)).json();assert.equal(restarted.keys,0);assert.equal(restarted.dbc.hash,status.dbc.hash);
 console.log('PASS native Windows + Edge: vehicle RX, real DBC, merged signals, multiple simultaneous IDs, per-model play/pause, source state after reload, global stop, persistence, keys, responsive UI, no JS errors');
})().catch(error=>{console.error(error);process.exitCode=1;}).finally(async()=>{if(browser)await browser.close();await stop();console.log('Native test data retained:',data);});
