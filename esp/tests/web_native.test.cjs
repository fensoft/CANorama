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
 browser=await chromium.launch({executablePath:process.env.BROWSER_PATH,headless:true});const page=await browser.newPage({viewport:{width:1360,height:1000}}),errors=[];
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
 const captured=await(await fetch(base+'/api/frames?after=0&limit=200')).json();assert.ok(captured.frames.some(f=>f.id===0&&f.data==='1234223344556677'&&f.direction==='tx'));
 await page.locator('#keys').fill('15');await page.locator('#keys-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent==='Masque 15 appliqué.');
 await page.locator('#simulation-form button').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('définitions DBC'));
 await page.locator('#replay-period').fill('20');await page.locator('#replay-variation').fill('0');await page.getByRole('button',{name:'Périodique',exact:true}).click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('démarré'));
 await page.locator('#stop').click();await page.waitForFunction(()=>document.querySelector('#notice').textContent.includes('sont arrêtés'));
 await page.setViewportSize({width:390,height:844});assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth),true);
 if(process.env.WEB_SCREENSHOT)await page.screenshot({path:process.env.WEB_SCREENSHOT,fullPage:true});
 assert.deepEqual(errors,[]);await browser.close();browser=null;await stop();
 const again=await start(),saved=await(await fetch(`http://127.0.0.1:${again.http}/api/presets`)).json();assert.equal(saved[0].name,'Native persistant');
 const restarted=await(await fetch(`http://127.0.0.1:${again.http}/api/status`)).json();assert.equal(restarted.keys,0);assert.equal(restarted.dbc.hash,status.dbc.hash);
 console.log('PASS native Windows + Edge: raw TX observed, real 767296-byte DBC gzip publish/hash/parser, signal TX preserves unrelated bytes, presets persistence after restart, replay stop, keys, simulation, responsive UI, no JS errors');
})().catch(error=>{console.error(error);process.exitCode=1;}).finally(async()=>{if(browser)await browser.close();await stop();console.log('Native test data retained:',data);});
