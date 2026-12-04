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
  if(typeof DecompressionStream==='undefined')throw Error('Ce navigateur ne prend pas en charge DecompressionStream gzip. Utilisez un navigateur récent pour la DBC ; le CAN brut reste disponible.');
  if(!compressed.length||compressed.length>1048576)throw Error('Archive gzip : taille compressée maximale 1 Mio.');
  if(meta.size!==undefined&&(!Number.isInteger(Number(meta.size))||Number(meta.size)<1||Number(meta.size)>2097152))throw Error('Métadonnée de taille DBC invalide.');
  const reader=new Blob([compressed]).stream().pipeThrough(new DecompressionStream('gzip')).getReader();
  const chunks=[];let size=0;
  try {while(true){const {value,done}=await reader.read();if(done)break;size+=value.length;if(size>2097152||(meta.size!==undefined&&size>Number(meta.size)))throw Error('DBC : taille décompressée dépassée.');chunks.push(value);}}
  catch(error){await reader.cancel().catch(()=>{});throw error;}finally{reader.releaseLock();}
  if(meta.size!==undefined&&size!==Number(meta.size))throw Error('DBC : taille décompressée incorrecte.');
  const bytes=new Uint8Array(size);let offset=0;for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.length;}
  const hash=sha256(bytes);if(meta.hash!==undefined&&(!/^[a-f0-9]{64}$/.test(meta.hash)||hash!==meta.hash))throw Error('DBC : empreinte SHA-256 incorrecte.');
  const text=new TextDecoder('utf-8',{fatal:true}).decode(bytes),parsed=DBC.parse(text);
  return {text,hash,size,...parsed};
 }
 function validatePresets(items) {
  if(!Array.isArray(items)||items.length>128)throw Error('La bibliothèque doit être un tableau de 128 modèles maximum.');
  return items.map(item=>{
   if(!item||typeof item.name!=='string'||!item.name.trim()||new TextEncoder().encode(item.name).length>96)throw Error('Chaque modèle exige un nom de 1 à 96 octets UTF-8.');
   const f=DBC.validateFrame(item),result={name:item.name.trim(),bus:f.bus,id:f.id,extended:f.extended,dlc:f.dlc,data:f.data};
   if(item.signal!==undefined||item.dbc_hash!==undefined){
    if(typeof item.signal!=='string'||!/^\w{1,256}$/.test(item.signal)||typeof item.dbc_hash!=='string'||!/^[a-f0-9]{64}$/.test(item.dbc_hash))throw Error('Signal variable ou référence DBC du modèle invalide.');
    result.signal=item.signal;result.dbc_hash=item.dbc_hash;
   }
   return result;
  });
 }
 const key=f=>`${f.bus}|${f.id}|${f.extended}`;
 function remember(state,frame){
  const id=key(frame),previous=state.last.get(id);
  if(previous?.seq&&frame.seq&&BigInt(previous.seq)>BigInt(frame.seq))return;
  state.last.delete(id);state.last.set(id,frame);if(state.last.size>512)state.last.delete(state.last.keys().next().value);
 }
 function ingest(state,response) {
  if(state.boot!==response.boot){state.boot=response.boot;state.after='0';state.frames=[];state.last.clear();return;}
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
 function replayVariations(frame,dbc,percent){
  DBC.validateFrame(frame);
  if(percent===0)return [];
  if(!frame.signal)throw Error('Ce modèle ne mémorise aucun signal variable. Choisissez Message > Signal puis enregistrez le modèle, ou utilisez 0 %.');
  if(!dbc||frame.dbc_hash!==dbc.hash)throw Error('La DBC du signal enregistré doit être chargée pour faire varier ce modèle.');
  const message=dbc?.messages.find(m=>m.id===frame.id&&m.extended===frame.extended&&m.dlc===frame.dlc);
  if(!message)throw Error('Chargez la DBC de ce modèle pour une variation contrôlée, ou choisissez 0 % pour un rejeu fixe.');
  return DBC.periodicRanges(message,DBC.bytes(frame.data),percent,frame.signal);
 }
 function createPreset(name,frame,selection,previous){
  let target=selection;
  if(!target&&previous&&previous.bus===frame.bus&&previous.id===frame.id&&previous.extended===frame.extended&&previous.dlc===frame.dlc&&previous.signal)target={signal:previous.signal,dbc_hash:previous.dbc_hash};
  return validatePresets([{name,...frame,...target}])[0];
 }
 return {sha256,readArchive,validatePresets,ingest,key,remember,signalChoices,replayVariations,createPreset};
})();

if(typeof document!=='undefined') (()=>{
 const $=id=>document.getElementById(id);
 const state={boot:null,after:'0',frames:[],last:new Map(),dbc:null,presets:[],libraryReady:false,mode:'dbc',edit:null,preview:null,dbcHash:null,decodedFrame:null};
 let polling=false,libraryBusy=false,dbcLoading=false;
 function node(tag,text,className){const el=document.createElement(tag);if(text!==undefined)el.textContent=text;if(className)el.className=className;return el;}
 function notice(message,error=false){$('notice').hidden=false;$('notice').textContent=message;$('notice').className=error?'error':'';}
 function action(fn){return async event=>{event?.preventDefault();try{await fn(event);}catch(error){notice(error.message,true);}};}
 async function api(url,body,options={}){
  const controller=new AbortController(),timeout=setTimeout(()=>controller.abort(),10000);
  try {
   const response=await fetch(url,{...options,signal:controller.signal,...(body===undefined?{}:{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})});
   if(!response.ok){let error;try{error=await response.json();}catch{}throw Error(error?.message||error?.error||`HTTP ${response.status} sur ${url}`);}
   if(options.binary)return response;return response.status===204?{}:await response.json();
  }finally{clearTimeout(timeout);}
 }
 function integer(text,min,max,label){if(!/^(?:0x[0-9a-f]+|\d+)$/i.test(String(text).trim()))throw Error(`${label} : entier requis.`);const n=Number(text);if(!Number.isSafeInteger(n)||n<min||n>max)throw Error(`${label} : valeur attendue entre ${min} et ${max}.`);return n;}
 function selectedMessage(){return $('signal').value===''?undefined:state.dbc?.messages[Number($('signal').value.split(':')[0])];}
 function selectedSignal(){return selectedMessage()?.signals[Number($('signal').value.split(':')[1])];}
 function refreshPreview(){
  try {
   let frame;
   if(state.mode==='raw')frame=DBC.validateFrame({bus:$('bus').value,id:integer($('raw-id').value,0,0x1fffffff,'ID'),extended:$('raw-type').value==='extended',dlc:integer($('raw-dlc').value,0,8,'DLC'),data:$('raw-data').value.replace(/\s/g,'')});
   else {
    const m=selectedMessage(),s=selectedSignal();if(!m||!s)throw Error('Choisissez une entrée Message > Signal DBC.');
    const identity={bus:$('bus').value,id:m.id,extended:m.extended},last=state.last.get(WebCAN.key(identity));
    const base=last?.dlc===m.dlc?DBC.bytes(last.data):undefined;
    const enumValue=$('enum').value;
    const bytes=DBC.encodeSignal(m,s.name,enumValue!==''?enumValue:$('physical').value.trim(),base,enumValue!=='');
    frame=DBC.validateFrame({...identity,dlc:m.dlc,data:DBC.hex(bytes)});
   }
   state.preview=frame;$('preview').textContent=frame.data.match(/../g)?.join(' ')||'(aucun octet)';
   $('preview-meta').textContent=`${frame.bus} · 0x${frame.id.toString(16).toUpperCase()} · ${frame.extended?'étendu':'standard'} · DLC ${frame.dlc}`;
   $('preview-error').textContent='';$('send').disabled=false;$('save').disabled=!state.libraryReady;
  }catch(error){state.preview=null;$('preview').textContent='—';$('preview-error').textContent=error.message;$('send').disabled=true;$('save').disabled=true;}
 }
 function fillPresetName(){const m=selectedMessage(),s=selectedSignal();if(m&&s)$('preset-name').value=`${m.name} > ${s.name}`.slice(0,96);}
 function chooseSignal(updateName=true){
  if(updateName)fillPresetName();
  const s=selectedSignal();$('enum').replaceChildren(new Option('Valeur physique libre',''));
  if(s){for(const [value,label]of Object.entries(s.values))$('enum').add(new Option(`${label} (${value})`,value));$('signal-info').textContent=`${s.length} bits · ${s.little?'Intel':'Motorola'} · ${s.signed?'signé':'non signé'} · × ${s.factor} + ${s.offset} · [${s.min} ; ${s.max}] ${s.unit}${s.mux?' · multiplex '+s.mux:''}`;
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
  $('result-count').textContent=`${choices.length} signal(s)${choices.length>200?' · 200 affichés, précisez votre recherche':''}`;
  if(!reset&&current)refreshPreview();else chooseSignal(!reset);
 }
 async function loadDBC(){
  if(dbcLoading)return;dbcLoading=true;
  try {
   const response=await api('/api/dbc',undefined,{binary:true});
   const hash=response.headers.get('X-DBC-Hash'),size=response.headers.get('X-DBC-Size');
   if(!hash||!size)throw Error('Métadonnées DBC absentes (X-DBC-Hash / X-DBC-Size).');
   const compressed=new Uint8Array(await response.arrayBuffer()),dbc=await WebCAN.readArchive(compressed,{hash,size});
   state.dbc=dbc;state.dbcHash=dbc.hash;const bad=dbc.messages.filter(m=>m.errors.length).length;
   $('dbc-state').textContent=`${dbc.messages.length} messages · ${dbc.size.toLocaleString('fr-FR')} octets · SHA-256 ${dbc.hash.slice(0,12)}…${bad?` · ${bad} message(s) non encodable(s), diagnostics dans l’aperçu`:''}`;searchSignals(true);renderDecoded();
  }finally{dbcLoading=false;}
 }
 function mode(value){state.mode=value;$('dbc-editor').hidden=value!=='dbc';$('raw-editor').hidden=value!=='raw';$('mode-dbc').setAttribute('aria-pressed',String(value==='dbc'));$('mode-raw').setAttribute('aria-pressed',String(value==='raw'));refreshPreview();}
 async function saveLibrary(next){if(!state.libraryReady)throw Error('La bibliothèque doit être chargée avant toute modification.');if(libraryBusy)throw Error('Sauvegarde déjà en cours.');libraryBusy=true;try{const validated=WebCAN.validatePresets(next);await api('/api/presets',validated);state.presets=validated;cancelEdit();renderPresets();}finally{libraryBusy=false;}}
 async function send(frame){const {bus,id,extended,dlc,data}=frame,payload={bus,id,extended,dlc,data};const response=await api('/api/send',payload);WebCAN.remember(state,{...payload,seq:response.seq});}
 function editPreset(index){const p=state.presets[index];state.edit=index;$('bus').value=p.bus;$('raw-id').value='0x'+p.id.toString(16);$('raw-type').value=p.extended?'extended':'standard';$('raw-dlc').value=p.dlc;$('raw-data').value=p.data;$('preset-name').value=p.name;$('cancel-edit').hidden=false;mode('raw');$('compose').scrollIntoView({behavior:'smooth'});}
 function cancelEdit(){state.edit=null;$('cancel-edit').hidden=true;$('preset-name').value='';}
 function renderPresets(){
  $('presets').replaceChildren();$('preset-count').textContent=`${state.presets.length} / 128`;
  if(!state.presets.length)$('presets').append(node('p','Aucun modèle enregistré. Composez une trame pour commencer.','muted'));
  state.presets.forEach((p,index)=>{
   const card=node('article',undefined,'preset-card');card.append(node('h3',p.name),node('p',`${p.bus} · 0x${p.id.toString(16).toUpperCase()} · ${p.extended?'étendu':'standard'} · DLC ${p.dlc} · ${p.data||'∅'}`,'muted mono'));
   card.append(node('p',p.signal?`Signal variable : ${p.signal}`:'Aucun signal variable sélectionné · modèle brut','muted'));
   const row=node('div',undefined,'row');
   const actions=[['Envoyer',async()=>{await send(p);notice(`Modèle « ${p.name} » envoyé.`);}],['Modifier',()=>editPreset(index)],['Dupliquer',()=>{let name=p.name;while(new TextEncoder().encode(name+' (copie)').length>96)name=Array.from(name).slice(0,-1).join('');return saveLibrary([...state.presets,{...p,name:name+' (copie)'}]);}],['Périodique',async()=>{
    const percent=integer($('replay-variation').value,0,100,'Variation'),variations=WebCAN.replayVariations(p,state.dbc,percent);
    await api('/api/replay',{index,period_ms:integer($('replay-period').value,20,60000,'Intervalle'),variations});
    const rhythm=variations[0];
    notice(`Envoi périodique de « ${p.name} » démarré · ${rhythm?.discrete?`changement d’état après ${rhythm.hold_min===rhythm.hold_max?rhythm.hold_min:`${rhythm.hold_min} à ${rhythm.hold_max}`} envois`:variations.length?`aléatoire ±${percent} % du range DBC autour de la valeur enregistrée`:'valeurs fixes (variation nulle ou résolution insuffisante)'}.`);
   }],['Supprimer',()=>saveLibrary(state.presets.filter((_,i)=>i!==index))]];
   for(const [label,fn]of actions){const button=node('button',label,'secondary');button.type='button';button.addEventListener('click',action(fn));row.append(button);}card.append(row);$('presets').append(card);
  });
 }
 function renderDecoded(){
  const frame=state.decodedFrame;$('decoded-signals').replaceChildren();
  if(!frame){$('decode-frame').textContent='';$('decode-status').textContent='Cliquez sur une trame du moniteur pour afficher ses signaux.';return;}
  $('decode-frame').textContent=`${frame.bus} · 0x${frame.id.toString(16).toUpperCase()} · ${frame.extended?'étendu':'standard'} · séquence ${frame.seq} · ${frame.data.match(/../g)?.join(' ')||'∅'}`;
  try{
   if(!state.dbc)throw Error('Chargez une DBC pour décoder cette trame.');
   const decoded=DBC.decodeFrame(state.dbc,frame);
   $('decode-status').textContent=`${decoded.message} · ${decoded.signals.length} signal(s) actif(s) · DBC active`;
   for(const signal of decoded.signals){const row=node('tr');for(const value of [signal.name,signal.value,signal.unit,signal.label||'—',signal.raw])row.append(node('td',value));$('decoded-signals').append(row);}
  }catch(error){$('decode-status').textContent=error.message;}
 }
 function selectFrame(frame){state.decodedFrame={...frame,boot:state.boot};renderDecoded();renderFrames();$('decode').scrollIntoView({behavior:matchMedia('(prefers-reduced-motion: reduce)').matches?'auto':'smooth',block:'nearest'});}
 function renderFrames(){
  const bus=$('filter-bus').value,direction=$('filter-direction').value,idText=$('filter-id').value.trim();let id;
  try{if(idText)id=integer(idText,0,0x1fffffff,'Filtre ID');$('filter-id').setCustomValidity('');}catch(error){$('filter-id').setCustomValidity(error.message);return;}
  const frames=state.frames.filter(f=>(!bus||f.bus===bus)&&(!direction||f.direction===direction)&&(id===undefined||f.id===id));
  const fragment=document.createDocumentFragment();for(const f of frames.slice().reverse()){const row=node('tr',undefined,'frame-row');row.tabIndex=0;row.setAttribute('aria-selected',String(state.decodedFrame?.seq===f.seq&&state.decodedFrame?.boot===state.boot));row.setAttribute('aria-label',`Décoder la trame ${f.seq}, ${f.bus}, ID 0x${f.id.toString(16).toUpperCase()}`);row.onclick=()=>selectFrame(f);row.onkeydown=event=>{if(event.key==='Enter'||event.key===' '){event.preventDefault();selectFrame(f);}};for(const text of [f.seq,f.timestamp_us,f.bus,f.direction.toUpperCase(),'0x'+f.id.toString(16).toUpperCase(),f.extended?'Étendu':'Standard',f.dlc,f.data.match(/../g)?.join(' ')||'∅'])row.append(node('td',String(text)));fragment.append(row);}$('frames').replaceChildren(fragment);
  $('monitor-info').textContent=`${frames.length} trame(s) affichée(s), ${state.frames.length} retenue(s) · Horloge monotone en µs · Dernière séquence ${state.after}`;
 }
 function renderStatus(status){
  $('status').replaceChildren();for(const [label,value]of [['Source',typeof status.backend==='string'?status.backend:JSON.stringify(status.backend)],['Simulation',status.simulation?'Active':'Arrêtée'],['Capacité tampon',status.capacity],['Trames perdues',status.lost],['Sorties KEY',status.keys],['Horloge (µs)',status.clock_us]]){const el=node('div',label,'metric');el.append(node('strong',String(value??'—')));$('status').append(el);}
  $('storage-error').hidden=!status.storage_error;$('storage-error').textContent=status.storage_error||'';
  // Avoid overwriting a control while the user is editing it.
  if(!document.activeElement?.closest('#simulation-form')){$('simulation-enabled').checked=!!status.simulation;$('simulation-period').value=status.period_ms||1000;}
 }
 async function poll(){
  if(polling)return;polling=true;
  try{const response=await api(`/api/frames?after=${encodeURIComponent(state.after)}&limit=200`);WebCAN.ingest(state,response);renderStatus(response);renderFrames();refreshPreview();$('connection').textContent='Source connectée';$('connection').className='badge';}
  catch(error){$('connection').textContent='Source inaccessible';$('connection').className='badge offline';$('storage-error').hidden=false;$('storage-error').textContent=error.message;}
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
  if(file.size>1048576)throw Error('Archive gzip maximale : 1 Mio.');
  const compressed=new Uint8Array(await file.arrayBuffer()),dbc=await WebCAN.readArchive(compressed);
  await api('/api/dbc',undefined,{method:'POST',headers:{'Content-Type':'application/gzip','X-DBC-Hash':dbc.hash,'X-DBC-Size':String(dbc.size)},body:compressed});
  await loadDBC();notice('DBC publiée et vérifiée.');$('dbc-file').value='';
 });
 $('send').onclick=action(async()=>{refreshPreview();if(!state.preview)throw Error('Corrigez la trame avant envoi.');await send(state.preview);notice('Trame envoyée.');});
 $('save').onclick=action(async()=>{
  refreshPreview();if(!state.preview)throw Error('Corrigez la trame avant sauvegarde.');
  const selection=state.mode==='dbc'?{signal:selectedSignal().name,dbc_hash:state.dbcHash}:null;
  const p=WebCAN.createPreset($('preset-name').value,state.preview,selection,state.edit===null?null:state.presets[state.edit]),next=state.presets.slice();if(state.edit===null)next.push(p);else next[state.edit]=p;
  await saveLibrary(next);cancelEdit();notice('Modèle sauvegardé.');
 });
 $('cancel-edit').onclick=cancelEdit;
 $('stop').onclick=action(async()=>{await api('/api/replay',{stop:true});notice('Tous les envois périodiques sont arrêtés.');});
 $('export').onclick=action(()=>{if(!state.libraryReady)throw Error('La bibliothèque doit être chargée avant son export.');const url=URL.createObjectURL(new Blob([JSON.stringify(state.presets,null,2)],{type:'application/json'}));const a=node('a');a.href=url;a.download='bibliotheque-can.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);});
 $('import').onchange=action(async()=>{const file=$('import').files[0];if(!file)return;if(file.size>262144)throw Error('Fichier JSON trop volumineux (256 Kio maximum).');const items=WebCAN.validatePresets(JSON.parse(await file.text()));await api('/api/replay',{stop:true});await saveLibrary(items);cancelEdit();notice('Bibliothèque importée ; les envois périodiques sont arrêtés.');$('import').value='';});
 for(const id of ['filter-bus','filter-id','filter-direction'])$(id).oninput=renderFrames;
 $('clear').onclick=()=>{state.frames=[];renderFrames();};
 $('keys').oninput=()=>{try{$('keys-bits').textContent=integer($('keys').value,0,15,'Masque').toString(2).padStart(4,'0');}catch{$('keys-bits').textContent='—';}};
 $('keys-form').onsubmit=action(async()=>{const value=integer($('keys').value,0,15,'Masque');await api('/api/keys',{value});notice(`Masque ${value} appliqué.`);});
 $('backend-form').onsubmit=action(async()=>{await api('/api/backend',{mode:$('backend').value});notice('Source sélectionnée.');});
 $('simulation-form').onsubmit=action(async()=>{
  const definitions=(state.dbc?.messages||[]).filter(m=>!m.errors.length).slice(0,256).map(({id,extended,dlc})=>({id,extended,dlc}));
  await api('/api/simulation',{enabled:$('simulation-enabled').checked,period_ms:integer($('simulation-period').value,20,60000,'Période'),...(state.dbc?{definitions}:{})});notice(`Simulation mise à jour${state.dbc?` · ${definitions.length} définitions DBC`:''}.`);
 });
 action(async()=>{const [presets,status]=await Promise.all([api('/api/presets'),api('/api/status')]);state.presets=WebCAN.validatePresets(presets);state.libraryReady=true;renderPresets();renderStatus(status);state.boot=status.boot;if(status.dbc?.hash)await loadDBC();})().finally(()=>{refreshPreview();poll();});
})();
