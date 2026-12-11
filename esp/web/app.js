'use strict';
globalThis.WebCAN = (() => {
 // SHA-256 also works on the ESP's plain HTTP origin where crypto.subtle is absent.
 function sha256(bytes) {
  const k=[0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2];
  const h=[0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19];
  const padded=new Uint8Array(Math.ceil((bytes.length+9)/64)*64);padded.set(bytes);padded[bytes.length]=128;
  const view=new DataView(padded.buffer);view.setUint32(padded.length-8,Math.floor(bytes.length/0x20000000));view.setUint32(padded.length-4,(bytes.length*8)>>>0);
  const w=new Uint32Array(64),rot=(n,b)=>(n>>>b)|(n<<(32-b));
  for(let offset=0;offset<padded.length;offset+=64){
   for(let i=0;i<16;i++)w[i]=view.getUint32(offset+i*4);
   for(let i=16;i<64;i++){const a=w[i-15],b=w[i-2];w[i]=(w[i-16]+(rot(a,7)^rot(a,18)^(a>>>3))+w[i-7]+(rot(b,17)^rot(b,19)^(b>>>10)))>>>0;}
   let [a,b,c,d,e,f,g,j]=h;
   for(let i=0;i<64;i++){const t1=(j+(rot(e,6)^rot(e,11)^rot(e,25))+((e&f)^(~e&g))+k[i]+w[i])>>>0,t2=((rot(a,2)^rot(a,13)^rot(a,22))+((a&b)^(a&c)^(b&c)))>>>0;j=g;g=f;f=e;e=(d+t1)>>>0;d=c;c=b;b=a;a=(t1+t2)>>>0;}
   [a,b,c,d,e,f,g,j].forEach((v,i)=>h[i]=(h[i]+v)>>>0);
  }
  return h.map(v=>v.toString(16).padStart(8,'0')).join('');
 }
 async function readArchive(compressed,meta={}) {
  try {
  if(typeof DecompressionStream==='undefined')throw Error(CANI18n.t('gzipUnsupported'));
  if(!compressed.length||compressed.length>1048576)throw Error(CANI18n.t('gzipLimit'));
  if(meta.size!==undefined&&(!Number.isInteger(Number(meta.size))||Number(meta.size)<1||Number(meta.size)>2097152))throw Error(CANI18n.t('sizeMetadata'));
  const reader=new Blob([compressed]).stream().pipeThrough(new DecompressionStream('gzip')).getReader();
  const chunks=[];let size=0;
  try {while(true){const {value,done}=await reader.read();if(done)break;size+=value.length;if(size>2097152||(meta.size!==undefined&&size>Number(meta.size)))throw Error(CANI18n.t('sizeExceeded'));chunks.push(value);}}
  catch(error){await reader.cancel().catch(()=>{});throw error;}finally{reader.releaseLock();}
  if(meta.size!==undefined&&size!==Number(meta.size))throw Error(CANI18n.t('sizeWrong'));
  const bytes=new Uint8Array(size);let offset=0;for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.length;}
  const hash=sha256(bytes);if(meta.hash!==undefined&&(!/^[a-f0-9]{64}$/.test(meta.hash)||hash!==meta.hash))throw Error(CANI18n.t('hashWrong'));
  const text=new TextDecoder('utf-8',{fatal:true}).decode(bytes),parsed=DBC.parse(text);
  return {text,hash,size,...parsed};
  }catch(error){
   // Browser gzip/UTF-8 diagnostics remain available as technical detail.
   if(CANI18n.descriptor(error.message).key)throw error;
   throw Error(CANI18n.t('archiveError',{detail:error.message}));
  }
 }
 function validatePresets(items) {
  if(!Array.isArray(items)||items.length>128)throw Error(CANI18n.t('presetsArray'));
  return items.map(item=>{
   if(!item||typeof item.name!=='string'||!item.name.trim()||new TextEncoder().encode(item.name).length>96)throw Error(CANI18n.t('presetNameRequired'));
   const f=DBC.validateFrame(item),result={name:item.name.trim(),bus:f.bus,id:f.id,extended:f.extended,dlc:f.dlc,data:f.data};
   if(item.signal!==undefined||item.dbc_hash!==undefined){
    if(typeof item.signal!=='string'||!/^\w{1,256}$/.test(item.signal)||typeof item.dbc_hash!=='string'||!/^[a-f0-9]{64}$/.test(item.dbc_hash))throw Error(CANI18n.t('presetReference'));
    result.signal=item.signal;result.dbc_hash=item.dbc_hash;
   }
   return result;
  });
 }
 const key=f=>`${f.bus}|${f.id}|${f.extended}`;
 function remember(state,frame){
  const id=key(frame),previous=state.last.get(id);
  // Composition may remember optimistic sends without source timestamps.
  // Only confirmed source frames belong in the monitor, independently of backlog.
  if(frame.direction&&frame.timestamp_us!==undefined){
   state.monitorLast??=new Map();const confirmed=state.monitorLast.get(id);
   if(!confirmed||BigInt(confirmed.seq)<=BigInt(frame.seq)){state.monitorLast.delete(id);state.monitorLast.set(id,frame);}
  }
  if(previous?.seq&&frame.seq&&BigInt(previous.seq)>BigInt(frame.seq))return;
  state.last.delete(id);state.last.set(id,frame);if(state.last.size>512)state.last.delete(state.last.keys().next().value);
 }
 function monitorFrames(state,latestOnly){const frames=latestOnly?Array.from(state.monitorLast?.values()||[]):state.frames;return frames.filter(f=>BigInt(f.seq)>BigInt(state.monitorAfter||'0'));}
 function ingest(state,response) {
  if(state.boot!==response.boot){state.boot=response.boot;state.after='0';state.monitorAfter='0';state.frames=[];state.last.clear();state.monitorLast?.clear();return;}
  for(const frame of response.frames||[]) {
   if(BigInt(frame.seq)<=BigInt(state.after))continue;
   state.after=frame.seq;state.frames.push(frame);remember(state,frame);
  }
  if(state.frames.length>300)state.frames.splice(0,state.frames.length-300);
 }
 function signalChoices(dbc,query){
  const terms=query.toLowerCase().trim().split(/[\s>]+/).filter(Boolean),choices=[];
  dbc?.messages.forEach((m,mi)=>m.signals.forEach((s,si)=>{
   const label=`0x${m.id.toString(16).toUpperCase()} · ${m.name} > ${s.name}${m.errors.length?' ⚠':''}`;
   const searchable=`${label} ${m.id}`.toLowerCase();
   if(terms.every(term=>searchable.includes(term)))choices.push({value:`${mi}:${si}`,label});
  }));
  return choices;
 }
 function matchesFrame(frame,query,dbc){
  const normalize=text=>text.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();
  const terms=normalize(query).trim().split(/\s+/).filter(Boolean);
  if(!terms.length)return true;
  const message=dbc?.messages.find(m=>m.id===frame.id&&m.extended===frame.extended);
  const searchable=normalize(`${frame.bus} ${frame.direction||''} 0x${frame.id.toString(16)} ${frame.id} ${frame.extended?CANI18n.t('extended'):CANI18n.t('standard')} ${frame.data} ${frame.data.match(/../g)?.join(' ')||''} ${message?.name||''} ${message?.signals.map(s=>s.name).join(' ')||''}`);
  return terms.every(term=>searchable.includes(term));
 }
 function replayVariations(frame,dbc,percent){
  DBC.validateFrame(frame);
  if(percent===0)return [];
  if(!frame.signal)throw Error(CANI18n.t('variableMissing'));
  if(!dbc||frame.dbc_hash!==dbc.hash)throw Error(CANI18n.t('variableDbc'));
  const message=dbc?.messages.find(m=>m.id===frame.id&&m.extended===frame.extended&&m.dlc===frame.dlc);
  if(!message)throw Error(CANI18n.t('loadPresetDbc'));
  return DBC.periodicRanges(message,DBC.bytes(frame.data),percent,frame.signal);
 }
 function replayFields(frame,dbc,percent){
  const variations=replayVariations(frame,dbc,percent);
  // Raw replay at 0% remains usable without the original DBC.
  if(!frame.signal||!dbc||frame.dbc_hash!==dbc.hash)return {variations};
  const message=dbc.messages.find(m=>m.id===frame.id&&m.extended===frame.extended&&m.dlc===frame.dlc);
  if(!message)throw Error(CANI18n.t('messageMissingSaved'));
  return {variations,...DBC.replayLayout(message,DBC.bytes(frame.data),frame.signal)};
 }
 function createPreset(name,frame,selection,previous){
  let target=selection;
  if(!target&&previous&&previous.bus===frame.bus&&previous.id===frame.id&&previous.extended===frame.extended&&previous.dlc===frame.dlc&&previous.signal)target={signal:previous.signal,dbc_hash:previous.dbc_hash};
  return validatePresets([{name,...frame,...target}])[0];
 }
 function presetLastValue(preset,last,dbc){
  const frame=last.get(key(preset));
  if(!frame)return '—';
  if(frame.dlc!==preset.dlc)return CANI18n.t('incompatibleDlc');
  if(preset.signal&&dbc&&preset.dbc_hash===dbc.hash){
   try{
    const signal=DBC.decodeFrame(dbc,frame).signals.find(s=>s.name===preset.signal);
    if(!signal)return CANI18n.t('inactiveSignal');
    return `${CANI18n.exact(signal.value)}${signal.unit?' '+signal.unit:''}${signal.label?' · '+signal.label:''}`;
   }catch{return CANI18n.t('decodeUnavailable');}
  }
  return `${frame.data.match(/../g)?.join(' ')||'∅'} (${CANI18n.t('raw')})`;
 }
 function resetFields(preset,dbc){
  if(!preset.signal)return {data:'00'.repeat(preset.dlc)};
  if(!dbc||preset.dbc_hash!==dbc.hash)throw Error(CANI18n.t('loadResetDbc'));
  const message=dbc.messages.find(m=>m.id===preset.id&&m.extended===preset.extended&&m.dlc===preset.dlc);
  if(!message)throw Error(CANI18n.t('messageMissing'));
  const base=DBC.bytes(preset.data),layout=DBC.replayLayout(message,base,preset.signal);
  return {data:DBC.hex(DBC.encodeSignal(message,preset.signal,'0',base)),...layout};
 }
 return {sha256,readArchive,validatePresets,ingest,key,remember,signalChoices,matchesFrame,monitorFrames,replayVariations,replayFields,createPreset,presetLastValue,resetFields};
})();

if(typeof document!=='undefined') (()=>{
 const $=id=>document.getElementById(id);
 const themeRoot=document.documentElement,systemTheme=matchMedia('(prefers-color-scheme: dark)');
 function setTheme(theme,remember=false){
  themeRoot.dataset.theme=theme;const dark=theme==='dark',button=$('theme-toggle');
  button.textContent=dark?'☀':'☾';button.setAttribute('aria-pressed',String(dark));button.title=CANI18n.t(dark?'toLight':'toDark');button.setAttribute('aria-label',button.title);
  if(remember){themeRoot.dataset.themePreference=theme;try{localStorage.setItem('atelier-can-theme',theme);}catch{}}
 }
 setTheme(themeRoot.dataset.theme||(systemTheme.matches?'dark':'light'));
 $('theme-toggle').onclick=()=>setTheme(themeRoot.dataset.theme==='dark'?'light':'dark',true);
 systemTheme.addEventListener('change',event=>{if(themeRoot.dataset.themePreference==='system')setTheme(event.matches?'dark':'light');});
 const state={boot:null,after:'0',frames:[],last:new Map(),dbc:null,presets:[],libraryReady:false,mode:'dbc',edit:null,preview:null,dbcHash:null,decodedFrame:null,replays:null,replayRevision:0};
 let lastStatus=null,lastNotice=null,lastError=null;
 let polling=false,libraryBusy=false,dbcLoading=false,replayBusy=false,presetValues=[];
 let replayResetSupported=false;
 let simulationActive=false,simulationSupported=false,simulationBusy=false,simulationRevision=0;
 function node(tag,text,className){const el=document.createElement(tag);if(text!==undefined)el.textContent=text;if(className)el.className=className;return el;}
 function notice(message,error=false){lastNotice=CANI18n.descriptor(message);$('notice').hidden=false;$('notice').textContent=message;$('notice').className=error?'error':'';}
 function action(fn){return async event=>{event?.preventDefault();try{await fn(event);}catch(error){notice(presentError(error.message),true);}};}
 async function api(url,body,options={}){
  const controller=new AbortController(),timeout=setTimeout(()=>controller.abort(),10000);
  try {
   const response=await fetch(url,{...options,signal:controller.signal,...(body===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})});
   if(!response.ok){let error;try{error=await response.json();}catch{}throw Error(error?.message||error?.error||CANI18n.t('httpError',{status:response.status,url}));}
   if(options.binary)return response;return response.status===204?{}:await response.json();
  }finally{clearTimeout(timeout);}
 }
 function integer(text,min,max,label){if(!/^(?:0x[0-9a-f]+|\d+)$/i.test(String(text).trim()))throw Error(CANI18n.t('integerRequired',{label}));const n=Number(text);if(!Number.isSafeInteger(n)||n<min||n>max)throw Error(CANI18n.t('integerBounds',{label,min:CANI18n.number(min),max:CANI18n.number(max)}));return n;}
 function selectedMessage(){return $('signal').value===''?undefined:state.dbc?.messages[Number($('signal').value.split(':')[0])];}
 function selectedSignal(){return selectedMessage()?.signals[Number($('signal').value.split(':')[1])];}
 function refreshPreview(){
  try {
   let frame;
   if(state.mode==='raw')frame=DBC.validateFrame({bus:$('bus').value,id:integer($('raw-id').value,0,0x1fffffff,'ID'),extended:$('raw-type').value==='extended',dlc:integer($('raw-dlc').value,0,8,'DLC'),data:$('raw-data').value.replace(/\s/g,'')});
   else {
    const m=selectedMessage(),s=selectedSignal();if(!m||!s)throw Error(CANI18n.t('chooseSignal'));
    const identity={bus:$('bus').value,id:m.id,extended:m.extended},last=state.last.get(WebCAN.key(identity));
    const base=last?.dlc===m.dlc?DBC.bytes(last.data):undefined;
    const enumValue=$('enum').value;
    const bytes=DBC.encodeSignal(m,s.name,enumValue!==''?enumValue:CANI18n.parseExact($('physical').value),base,enumValue!=='');
    frame=DBC.validateFrame({...identity,dlc:m.dlc,data:DBC.hex(bytes)});
   }
   state.preview=frame;$('preview').textContent=frame.data.match(/../g)?.join(' ')||CANI18n.t('noBytes');
   $('preview-meta').textContent=`${frame.bus} · 0x${frame.id.toString(16).toUpperCase()} · ${frame.extended?CANI18n.t('extendedLower'):CANI18n.t('standardLower')} · DLC ${frame.dlc}`;
   $('preview-error').textContent='';$('send').disabled=false;$('save').disabled=!state.libraryReady;
  }catch(error){state.preview=null;$('preview').textContent='—';$('preview-error').textContent=error.message;$('send').disabled=true;$('save').disabled=true;}
 }
 function fillPresetName(){const m=selectedMessage(),s=selectedSignal();if(m&&s)$('preset-name').value=`${m.name} > ${s.name}`.slice(0,96);}
 function chooseSignal(updateName=true){
  if(updateName)fillPresetName();
  const s=selectedSignal();$('enum').replaceChildren(new Option(CANI18n.t('freeValue'),''));
  if(s){for(const [value,label]of Object.entries(s.values))$('enum').add(new Option(`${label} (${value})`,value));renderSignalInfo(s);
   const m=selectedMessage(),last=state.last.get(WebCAN.key({bus:$('bus').value,id:m.id,extended:m.extended}));
   try{$('physical').value=DBC.decodeSignal(m,s.name,last?.dlc===m.dlc?DBC.bytes(last.data):new Uint8Array(m.dlc));}catch{$('physical').value='0';}
  }else $('signal-info').textContent='';$('physical').disabled=false;refreshPreview();
 }
 function searchSignals(reset=false){
  const choices=WebCAN.signalChoices(state.dbc,$('search').value),previous=$('signal').value,visible=choices.slice(0,200);
  // Keep the current selection even when it falls beyond the first 200 matches.
  const current=choices.find(c=>c.value===previous);
  if(current&&!visible.some(c=>c.value===previous))visible[visible.length-1]=current;
  $('signal').replaceChildren();for(const choice of visible)$('signal').add(new Option(choice.label,choice.value));
  $('signal').disabled=!visible.length;
  if(current)$('signal').value=previous;
  else $('signal').selectedIndex=visible.length?0:-1;
  $('result-count').textContent=CANI18n.t('resultCount',{count:CANI18n.number(choices.length),more:choices.length>200?CANI18n.t('moreResults'):''});
  if(!reset&&current)refreshPreview();else chooseSignal(!reset);
 }
 async function loadDBC(){
  if(dbcLoading)return;dbcLoading=true;
  try {
   const response=await api('/api/dbc',undefined,{binary:true});
   const hash=response.headers.get('X-DBC-Hash'),size=response.headers.get('X-DBC-Size');
   if(!hash||!size)throw Error(CANI18n.t('metadataMissing'));
   const compressed=new Uint8Array(await response.arrayBuffer()),dbc=await WebCAN.readArchive(compressed,{hash,size});
   state.dbc=dbc;state.dbcHash=dbc.hash;
   $('dbc-state').textContent=dbcSummary(dbc);searchSignals(true);renderDecoded();
  }finally{dbcLoading=false;refreshPresetValues();}
 }
 function mode(value){state.mode=value;$('dbc-editor').hidden=value!=='dbc';$('raw-editor').hidden=value!=='raw';$('mode-dbc').setAttribute('aria-pressed',String(value==='dbc'));$('mode-raw').setAttribute('aria-pressed',String(value==='raw'));refreshPreview();}
 async function saveLibrary(next){if(!state.libraryReady)throw Error(CANI18n.t('libraryLoadFirst'));if(libraryBusy||replayBusy)throw Error(CANI18n.t('busy'));libraryBusy=true;state.replayRevision++;syncReplayButtons();try{const validated=WebCAN.validatePresets(next);await api('/api/presets',validated);state.presets=validated;state.replays=null;cancelEdit();renderPresets();renderStatus(await api('/api/status'));}finally{libraryBusy=false;state.replayRevision++;syncReplayButtons();}}
 async function send(frame){const {bus,id,extended,dlc,data}=frame,payload={bus,id,extended,dlc,data};const response=await api('/api/send',payload);WebCAN.remember(state,{...payload,seq:response.seq});refreshPresetValues();}
 function editPreset(index){const p=state.presets[index];state.edit=index;$('bus').value=p.bus;$('raw-id').value='0x'+p.id.toString(16);$('raw-type').value=p.extended?'extended':'standard';$('raw-dlc').value=p.dlc;$('raw-data').value=p.data;$('preset-name').value=p.name;$('cancel-edit').hidden=false;$('compose').open=true;mode('raw');$('compose').scrollIntoView({behavior:'smooth'});}
 function cancelEdit(){state.edit=null;$('cancel-edit').hidden=true;$('preset-name').value='';}
 function syncReplayButtons(){
  for(const button of document.querySelectorAll('[data-replay-index]')){
   const index=Number(button.dataset.replayIndex),entry=state.replays?.find(r=>r.index===index),playing=entry?.paused===false;
   button.textContent=playing?'⏸':'▶';button.setAttribute('aria-pressed',String(playing));
   button.setAttribute('aria-label',`${playing?CANI18n.t('pause'):entry?CANI18n.t('resume'):CANI18n.t('begin')} ${state.presets[index]?.name||CANI18n.t('preset')}`);
   button.title=state.replays===null?CANI18n.t('upgradeReplay'):playing?CANI18n.t('pauseTitle'):entry?CANI18n.t('resumeTitle'):CANI18n.t('beginTitle');
   button.className=playing?'replay-toggle':'replay-toggle secondary';button.disabled=replayBusy||libraryBusy||state.replays===null;
  }
 }
 async function replayCommand(payload){
  if(replayBusy||libraryBusy)throw Error(CANI18n.t('busy'));
  replayBusy=true;state.replayRevision++;syncReplayButtons();
  try{const response=await api('/api/replay',payload);renderStatus(response);if(!payload.stop&&!Array.isArray(response.replays))throw Error(CANI18n.t('oldSource'));}
  finally{replayBusy=false;state.replayRevision++;syncReplayButtons();}
 }
 async function toggleReplay(index){
  const p=state.presets[index],entry=state.replays?.find(r=>r.index===index);
  if(entry){
   const paused=!entry.paused;await replayCommand({index,paused});
   notice(CANI18n.t('replayChanged',{name:p.name,state:CANI18n.t(paused?'paused':'resumed')}));return;
  }
  const percent=integer($('replay-variation').value,0,100,CANI18n.t('variation')),fields=WebCAN.replayFields(p,state.dbc,percent),variations=fields.variations;
  await replayCommand({index,period_ms:integer($('replay-period').value,20,60000,CANI18n.t('intervalShort')),...fields});
  const rhythm=variations[0];
  notice(CANI18n.t('replayStarted',{name:p.name,rhythm:rhythm?.discrete?CANI18n.t('stateChange',{count:rhythm.hold_min===rhythm.hold_max?CANI18n.number(rhythm.hold_min):CANI18n.t('countRange',{min:CANI18n.number(rhythm.hold_min),max:CANI18n.number(rhythm.hold_max)})}):variations.length?CANI18n.t('randomVariation',{percent:CANI18n.number(percent)}):CANI18n.t('fixedValues')}));
 }
 function renderPresets(){
  presetValues=[];
  $('presets').replaceChildren();$('preset-count').textContent=`${state.presets.length} / 128`;
  if(!state.presets.length)$('presets').append(node('p',CANI18n.t('emptyLibrary'),'muted'));
  state.presets.forEach((p,index)=>{
   const card=node('article',undefined,'preset-card'),head=node('div',undefined,'preset-head'),info=node('details',undefined,'preset-info'),heading=node('summary');heading.append(node('h3',p.name));
   const value=node('span',undefined,'preset-value mono');heading.append(value);info.append(heading);presetValues.push({preset:p,output:value});
   const meta=node('p',`${p.bus} · 0x${p.id.toString(16).toUpperCase()}${p.signal?` · ${p.signal}`:''}`,'muted preset-meta');meta.title=`${meta.textContent} · ${p.extended?CANI18n.t('extended'):CANI18n.t('standard')} · DLC ${p.dlc} · ${p.data||'∅'}`;info.append(meta);
   const row=node('div',undefined,'preset-actions');
   const play=node('button','▶','replay-toggle secondary');play.type='button';play.dataset.replayIndex=String(index);play.addEventListener('click',action(()=>toggleReplay(index)));row.append(play);
   const reset=node('button','↺','secondary preset-reset');reset.type='button';reset.title=CANI18n.t('resetTitle');reset.setAttribute('aria-label',reset.title);
   reset.addEventListener('click',action(async()=>{
    if(!replayResetSupported)throw Error(CANI18n.t('upgradeReset'));
    await replayCommand({index,reset:true,...WebCAN.resetFields(p,state.dbc)});
    notice(CANI18n.t('resetDone',{name:p.name}));
   }));row.append(reset);
   const actions=[[CANI18n.t('send'),async()=>{await send(p);notice(CANI18n.t('presetSent',{name:p.name}));}],[CANI18n.t('edit'),()=>editPreset(index)],[CANI18n.t('duplicate'),()=>{let name=p.name;while(new TextEncoder().encode(name+CANI18n.t('copy')).length>96)name=Array.from(name).slice(0,-1).join('');return saveLibrary([...state.presets,{...p,name:name+CANI18n.t('copy')}]);}],[CANI18n.t('delete'),()=>saveLibrary(state.presets.filter((_,i)=>i!==index))]];
   const icons={[CANI18n.t('send')]:'↗',[CANI18n.t('edit')]:'✎',[CANI18n.t('duplicate')]:'⧉',[CANI18n.t('delete')]:'×'};
   for(const [label,fn]of actions){const button=node('button',undefined,'secondary preset-action'),icon=node('span',icons[label],'action-icon');icon.setAttribute('aria-hidden','true');button.append(icon,node('span',label,'action-label'));button.type='button';button.title=label;button.setAttribute('aria-label',label);button.addEventListener('click',action(fn));row.append(button);}head.append(info,row);card.append(head);$('presets').append(card);
  });
  syncReplayButtons();
  refreshPresetValues();
 }
 function refreshPresetValues(){
  for(const {preset,output}of presetValues){
   const text=CANI18n.t('lastValue',{value:WebCAN.presetLastValue(preset,state.last,state.dbc)});
   if(output.textContent!==text)output.textContent=text;
  }
 }
 function renderDecoded(){
  const frame=state.decodedFrame;$('decoded-signals').replaceChildren();
  if(!frame){$('decode-frame').textContent='';$('decode-status').textContent=CANI18n.t('clickFrame');return;}
  $('decode-frame').textContent=CANI18n.t('decodedMeta',{bus:frame.bus,id:frame.id.toString(16).toUpperCase(),type:CANI18n.t(frame.extended?'extendedLower':'standardLower'),seq:CANI18n.number(BigInt(frame.seq)),data:frame.data.match(/../g)?.join(' ')||'∅'});
  try{
   if(!state.dbc)throw Error(CANI18n.t('loadDecodeDbc'));
   const decoded=DBC.decodeFrame(state.dbc,frame);
   $('decode-status').textContent=CANI18n.t('decodedStatus',{message:decoded.message,count:CANI18n.number(decoded.signals.length)});
   for(const signal of decoded.signals){const row=node('tr');for(const value of [signal.name,CANI18n.exact(signal.value),signal.unit,signal.label||'—',signal.raw])row.append(node('td',value));$('decoded-signals').append(row);}
  }catch(error){$('decode-status').textContent=error.message;}
 }
 function selectFrame(frame){state.decodedFrame={...frame,boot:state.boot};$('decode').open=true;renderDecoded();renderFrames();$('decode').scrollIntoView({behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth',block:'nearest'});}
 document.querySelector('nav').addEventListener('click',event=>{const link=event.target.closest('a[href^="#"]');if(!link)return;const target=document.getElementById(link.hash.slice(1));if(target?.tagName==='DETAILS')target.open=true;});
 function renderFrames(){
  const bus=$('filter-bus').value,direction=$('filter-direction').value,idText=$('filter-id').value.trim();let id;
  try{if(idText)id=integer(idText,0,0x1fffffff,CANI18n.t('idFilter'));$('filter-id').setCustomValidity('');}catch(error){$('filter-id').setCustomValidity(error.message);return;}
  const query=$('monitor-search').value;
  const latestOnly=$('monitor-mode').getAttribute('aria-pressed')==='true',source=WebCAN.monitorFrames(state,latestOnly);
  const frames=source.filter(f=>(!bus||f.bus===bus)&&(!direction||f.direction===direction)&&(id===undefined||f.id===id)&&WebCAN.matchesFrame(f,query,state.dbc));
  const fragment=document.createDocumentFragment();for(const f of frames.slice().reverse()){const row=node('tr',undefined,'frame-row');row.tabIndex=0;row.setAttribute('aria-selected',String(state.decodedFrame?.seq===f.seq&&state.decodedFrame?.boot===state.boot));row.setAttribute('aria-label',CANI18n.t('decodeFrameAria',{seq:CANI18n.number(BigInt(f.seq)),bus:f.bus,id:f.id.toString(16).toUpperCase()}));row.onclick=()=>selectFrame(f);row.onkeydown=event=>{if(event.key==='Enter'||event.key===' '){event.preventDefault();selectFrame(f);}};for(const text of [CANI18n.number(BigInt(f.seq)),CANI18n.number(BigInt(f.timestamp_us)),f.bus,f.direction.toUpperCase(),'0x'+f.id.toString(16).toUpperCase(),f.extended?CANI18n.t('extended'):CANI18n.t('standard'),f.dlc,f.data.match(/../g)?.join(' ')||'∅'])row.append(node('td',String(text)));fragment.append(row);}$('frames').replaceChildren(fragment);
  $('monitor-capacity').textContent=latestOnly?CANI18n.t('perId'):CANI18n.t('frameLimit');
  $('monitor-info').textContent=CANI18n.t('monitorStatus',{mode:CANI18n.t(latestOnly?'latest':'log'),shown:CANI18n.number(frames.length),retained:CANI18n.number(source.length),seq:CANI18n.number(BigInt(state.after))});
 }
 function renderStatus(status,syncReplays=true,syncSimulation=true){
  lastStatus=status;
  if(state.backend!==status.backend && ['hardware','simulated'].includes(status.backend)){
   state.backend=status.backend;$('backend').value=status.backend;
  }
  replayResetSupported=status.replay_reset===true;
  const replaySupported=Array.isArray(status.replays);
  if(syncReplays){state.replays=replaySupported?status.replays:null;syncReplayButtons();}
  $('status').replaceChildren();for(const [label,value]of [[CANI18n.t('source'),['simulated','hardware'].includes(status.backend)?CANI18n.t(status.backend):JSON.stringify(status.backend)],[CANI18n.t('simulation'),status.simulation?CANI18n.t('active'):CANI18n.t('stopped')],[CANI18n.t('groups'),status.periodic_groups??0],[CANI18n.t('capacity'),status.capacity],[CANI18n.t('lost'),status.lost],[CANI18n.t('keys'),status.keys],[CANI18n.t('clock'),status.clock_us]]){const el=node('div',label,'metric');el.append(node('strong',value===undefined?'—':/^\d+$/.test(String(value))?CANI18n.number(BigInt(value)):String(value)));$('status').append(el);}
  const error=status.storage_error||status.backend_error||status.capture_error||(!replaySupported?CANI18n.t('oldSource'):'');
  $('storage-error').hidden=!error;lastError=CANI18n.descriptor(presentError(error));$('storage-error').textContent=presentError(error);
  if(syncSimulation&&!simulationBusy)renderSimulationStatus(status);
 }
 function renderSimulationStatus(status){
   simulationActive=!!status.simulation;simulationSupported=status.simulation_drift===true;
   $('simulation-toggle').textContent=simulationActive?CANI18n.t('stop'):CANI18n.t('start');
   $('simulation-toggle').classList.toggle('danger',simulationActive);
   $('simulation-toggle').disabled=!simulationSupported;
   $('simulation-apply').hidden=!simulationActive||!simulationSupported;
   $('simulation-state').textContent=simulationActive?CANI18n.t('running'):CANI18n.t('stopped');
   $('simulation-count').textContent=status.simulation_sent!==undefined?CANI18n.number(BigInt(status.simulation_sent)):'—';
   $('simulation-info').textContent=simulationSupported?CANI18n.t('simulationStats',{definitions:CANI18n.number(status.simulation_definitions??0),signals:CANI18n.number(status.simulation_signals??0)}):CANI18n.t('upgradeSimulationRestart');
   // Keep in-progress edits intact while polling authoritative source state.
   if(!document.activeElement?.closest('#simulation-form')){$('simulation-period').value=status.period_ms||1000;$('simulation-drift').value=status.drift_percent??5;}
 }
 async function poll(){
  if(polling)return;polling=true;
  const revision=state.replayRevision;
  const simRevision=simulationRevision;
  try{const response=await api(`/api/frames?after=${encodeURIComponent(state.after)}&limit=200`);WebCAN.ingest(state,response);renderStatus(response,!replayBusy&&!libraryBusy&&revision===state.replayRevision,simRevision===simulationRevision);renderFrames();refreshPreview();refreshPresetValues();$('connection').textContent=CANI18n.t('connected');$('connection').className='badge';}
  catch(error){$('connection').textContent=CANI18n.t('unreachable');$('connection').className='badge offline';$('storage-error').hidden=false;lastError=CANI18n.descriptor(presentError(error.message));$('storage-error').textContent=presentError(error.message);}
  finally{polling=false;setTimeout(poll,500);}
 }
 $('mode-dbc').onclick=()=>mode('dbc');$('mode-raw').onclick=()=>mode('raw');
 $('search').oninput=()=>searchSignals();$('signal').onchange=()=>chooseSignal();$('signal').onclick=fillPresetName;
 for(const id of ['physical','raw-id','raw-dlc','raw-data'])$(id).oninput=refreshPreview;
 for(const id of ['bus','raw-type'])$(id).onchange=refreshPreview;
 $('enum').onchange=()=>{$('physical').disabled=$('enum').value!=='';refreshPreview();};
 $('reload-dbc').onclick=action(loadDBC);
 $('dbc-file').onchange=action(async()=>{
  const file=$('dbc-file').files[0];if(!file)return;
  if(file.size>1048576)throw Error(CANI18n.t('gzipMax'));
  const compressed=new Uint8Array(await file.arrayBuffer()),dbc=await WebCAN.readArchive(compressed);
  await api('/api/dbc',undefined,{method:'POST',headers:{'Content-Type':'application/gzip','X-DBC-Hash':dbc.hash,'X-DBC-Size':String(dbc.size)},body:compressed});
  await loadDBC();notice(CANI18n.t('dbcPublished'));$('dbc-file').value='';
 });
 $('send').onclick=action(async()=>{refreshPreview();if(!state.preview)throw Error(CANI18n.t('correctFrame'));await send(state.preview);notice(CANI18n.t('frameSent'));});
 $('save').onclick=action(async()=>{
  refreshPreview();if(!state.preview)throw Error(CANI18n.t('correctSave'));
  const selection=state.mode==='dbc'?{signal:selectedSignal().name,dbc_hash:state.dbcHash}:null;
  const p=WebCAN.createPreset($('preset-name').value,state.preview,selection,state.edit===null?null:state.presets[state.edit]),next=state.presets.slice();if(state.edit===null)next.push(p);else next[state.edit]=p;
  await saveLibrary(next);cancelEdit();notice(CANI18n.t('presetSaved'));
 });
 $('cancel-edit').onclick=cancelEdit;
 $('stop').onclick=action(async()=>{await replayCommand({stop:true});notice(CANI18n.t('periodicStopped'));});
 $('export').onclick=action(()=>{if(!state.libraryReady)throw Error(CANI18n.t('loadExport'));const url=URL.createObjectURL(new Blob([JSON.stringify(state.presets,null,2)],{type:'application/json'}));const a=node('a');a.href=url;a.download='bibliotheque-can.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);});
 $('import').onchange=action(async()=>{const file=$('import').files[0];if(!file)return;if(file.size>262144)throw Error(CANI18n.t('importLimit'));const items=WebCAN.validatePresets(JSON.parse(await file.text()));await replayCommand({stop:true});await saveLibrary(items);cancelEdit();notice(CANI18n.t('imported'));$('import').value='';});
 for(const id of ['filter-bus','filter-id','filter-direction','monitor-search'])$(id).oninput=renderFrames;
 $('monitor-mode').onclick=()=>{const latest=$('monitor-mode').getAttribute('aria-pressed')!=='true';$('monitor-mode').setAttribute('aria-pressed',String(latest));$('monitor-mode').textContent=latest?CANI18n.t('latest'):CANI18n.t('log');renderFrames();};
 $('clear').onclick=()=>{state.frames=[];state.monitorAfter=state.after;renderFrames();};
 $('keys').oninput=()=>{try{$('keys-bits').textContent=integer($('keys').value,0,15,CANI18n.t('mask')).toString(2).padStart(4,'0');}catch{$('keys-bits').textContent='—';}};
 $('keys-form').onsubmit=action(async()=>{const value=integer($('keys').value,0,15,CANI18n.t('mask'));await api('/api/keys',{value});notice(CANI18n.t('maskApplied',{value}));});
 $('backend-form').onsubmit=action(async()=>{await api('/api/backend',{mode:$('backend').value});notice(CANI18n.t('sourceSelected'));});
 async function configureSimulation(toggle){
  if(simulationBusy)return;
  if(!simulationSupported)throw Error(CANI18n.t('upgradeSimulation'));
  const enabled=toggle?!simulationActive:simulationActive;
  let payload={enabled},catalogue;
  // Stop never depends on the DBC or on valid values in the settings inputs.
  if(enabled){
   payload.period_ms=integer($('simulation-period').value,20,60000,CANI18n.t('period'));
   payload.drift_percent=integer($('simulation-drift').value,0,100,CANI18n.t('drift'));
   if(toggle&&state.dbc){
    catalogue=DBC.simulationDefinitions(state.dbc);
    if(!catalogue.definitions.length)throw Error(CANI18n.t('noSimulatable')+catalogue.excluded.join(' '));
    payload.definitions=catalogue.definitions;
   }
  }
  simulationBusy=true;simulationRevision++;$('simulation-toggle').disabled=true;$('simulation-apply').disabled=true;
  try{
   const response=await api('/api/simulation',payload);
   simulationBusy=false;renderStatus(response);
   if(catalogue){
    state.simulationExclusionDbc=state.dbc?.text;
    $('simulation-excluded').replaceChildren(...catalogue.excluded.map(reason=>node('li',reason)));
    $('simulation-exclusions').hidden=!catalogue.excluded.length;
   }
   notice(enabled?CANI18n.t('simulationNotice',{state:CANI18n.t(toggle?'simulationStarted':'simulationUpdated'),drift:CANI18n.number(payload.drift_percent),catalogue:catalogue?CANI18n.t('simulationCatalogue',{count:CANI18n.number(catalogue.definitions.length),excluded:CANI18n.number(catalogue.excluded.length)}):''}):CANI18n.t('simulationStopped'));
  }finally{simulationBusy=false;$('simulation-toggle').disabled=!simulationSupported;$('simulation-apply').disabled=false;}
 }
 function dbcSummary(dbc){const bad=dbc.messages.filter(m=>m.errors.length).length;return CANI18n.t('dbcSummary',{count:CANI18n.number(dbc.messages.length),size:CANI18n.number(dbc.size),hash:dbc.hash.slice(0,12),bad:bad?CANI18n.t('badMessages',{count:CANI18n.number(bad)}):''});}
 function renderSignalInfo(s){$('signal-info').textContent=`${s.length} bits · ${s.little?'Intel':'Motorola'} · ${CANI18n.t(s.signed?'signed':'unsigned')} · × ${CANI18n.exact(s.factor)} + ${CANI18n.exact(s.offset)} · [${CANI18n.exact(s.min)} ; ${CANI18n.exact(s.max)}] ${s.unit}${s.mux?' · multiplex '+s.mux:''}`;}
 function presentError(value){
  // Only known backend diagnostics are mapped; unknown technical detail is kept.
  const known={'CAN matériel indisponible':'backendUnavailable','CAN en écoute seule (listen-only)':'listenOnly'};
  if(Object.hasOwn(known,value))return CANI18n.t(known[value]);
  if(['Failed to fetch','fetch failed','The operation was aborted.','signal is aborted without reason'].includes(value))return CANI18n.t('networkError',{detail:value});
  return CANI18n.diagnostic(value);
 }
 function redrawLanguage(){
  const retainedError=lastError,errorVisible=!$('storage-error').hidden;
  const fields=Array.from(document.querySelectorAll('input,select')).map(el=>[el,el.value,el.disabled]);
  const opened=Array.from(document.querySelectorAll('#presets details')).map(el=>el.open);
  const active=document.activeElement,focusCard=active?.closest('.preset-card'),focusIndex=focusCard?Array.from($('presets').children).indexOf(focusCard):-1,focusAction=focusCard?Array.from(focusCard.querySelectorAll('button')).indexOf(active):-1;
  if(state.dbc?.text)state.dbc={...state.dbc,...DBC.parse(state.dbc.text)};
  renderPresets();Array.from(document.querySelectorAll('#presets details')).forEach((el,i)=>el.open=opened[i]||false);
  if(state.dbc)$('dbc-state').textContent=dbcSummary(state.dbc);
  const s=selectedSignal();
  const free=$('enum').querySelector('option[value=""]');if(free)free.textContent=CANI18n.t('freeValue');
  if(s)renderSignalInfo(s);
  const choices=WebCAN.signalChoices(state.dbc,$('search').value);$('result-count').textContent=CANI18n.t('resultCount',{count:CANI18n.number(choices.length),more:choices.length>200?CANI18n.t('moreResults'):''});
  if(lastStatus)renderStatus(lastStatus,false,!simulationBusy);
  // Rendering simulation state must not overwrite edits, even outside focus.
  for(const [el,value,disabled]of fields){if(el.id!=='language'){el.value=value;el.disabled=disabled;}}
  $('monitor-mode').textContent=CANI18n.t($('monitor-mode').getAttribute('aria-pressed')==='true'?'latest':'log');
  $('connection').textContent=CANI18n.t($('connection').classList.contains('offline')?'unreachable':lastStatus?'connected':'connecting');
  if(lastNotice)$('notice').textContent=CANI18n.resolve(lastNotice);
  if(errorVisible&&retainedError){lastError=retainedError;$('storage-error').hidden=false;$('storage-error').textContent=CANI18n.resolve(retainedError);}
  if(state.simulationExclusionDbc){const excluded=DBC.simulationDefinitions(DBC.parse(state.simulationExclusionDbc)).excluded;$('simulation-excluded').replaceChildren(...excluded.map(reason=>node('li',reason)));}
  setTheme(themeRoot.dataset.theme);renderDecoded();renderFrames();refreshPreview();refreshPresetValues();
  if(focusIndex>=0)$('presets').children[focusIndex]?.querySelectorAll('button')[focusAction]?.focus({preventScroll:true});
 }
 $('language').onchange=()=>CANI18n.setLanguage($('language').value);
 globalThis.addEventListener('can-language-change',redrawLanguage);
 CANI18n.translateDocument();setTheme(themeRoot.dataset.theme);
 $('simulation-form').onsubmit=action(()=>configureSimulation(true));
 $('simulation-apply').onclick=action(()=>configureSimulation(false));
 action(async()=>{const [presets,status]=await Promise.all([api('/api/presets'),api('/api/status')]);state.presets=WebCAN.validatePresets(presets);state.libraryReady=true;renderPresets();renderStatus(status);state.boot=status.boot;if(status.dbc?.hash)await loadDBC();})().finally(()=>{refreshPreview();poll();});
})();
