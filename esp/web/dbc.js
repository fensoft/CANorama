/* Browser-only classic CAN DBC codec. Physical values remain exact decimal strings. */
'use strict';
globalThis.DBC = (() => {
 const integer = /^[-+]?\d+$/;
 function decimal(value) {
  if(typeof value !== 'string') throw Error('Valeur requise en texte pour préserver les entiers 64 bits.');
  const m=value.trim().match(/^([+-]?)(\d+)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/);
  if(!m || Math.abs(Number(m[4]||0))>100) throw Error('Nombre décimal invalide.');
  let n=BigInt(m[2]+(m[3]||''))*(m[1]==='-'?-1n:1n), p=(m[3]||'').length-Number(m[4]||0);
  return p>=0 ? [n,10n**BigInt(p)] : [n*10n**BigInt(-p),1n];
 }
 function format(n,d) {
  const negative=n<0n; if(negative)n=-n;
  let result=(n/d).toString(), r=n%d;
  if(r) { result+='.'; for(let i=0;r && i<210;i++){r*=10n;result+=(r/d).toString();r%=d;} if(r)throw Error('Décimal non fini.'); }
  return (negative?'-':'')+result;
 }
 function positions(s) {
  const p=[]; let bit=s.start;
  for(let i=0;i<s.length;i++){p.push(bit);bit=s.little?bit+1:(bit%8===0?bit+15:bit-1);}
  return p;
 }
 function parse(text) {
  const messages=[], byId=new Map(), pending=[]; let current;
  for(const [index,line] of text.split(/\r?\n/).entries()) {
   const l=line.trim(); let m;
   if(/^BO_\s/.test(l)) {
    m=l.match(/^BO_\s+(\d+)\s+(\w+)\s*:\s*(\d+)\s+/); if(!m)throw Error(`BO_ invalide ligne ${index+1}`);
    const encoded=Number(m[1]), extended=encoded>=0x80000000, id=extended?encoded-0x80000000:encoded;
    current={name:m[2],id,extended,dlc:Number(m[3]),signals:[],errors:[],dbcId:m[1]};
    if(id>(extended?0x1fffffff:0x7ff)||encoded>0xffffffff||current.dlc>8)current.errors.push('Trame hors CAN classique.');
    if(byId.has(m[1]))current.errors.push('Identifiant DBC dupliqué.');
    messages.push(current);byId.set(m[1],current);
   } else if(/^SG_\s/.test(l)) {
    if(!current)throw Error(`Signal sans message ligne ${index+1}`);
    m=l.match(/^SG_\s+(\w+)(?:\s+(M|m\d+))?\s*:\s*(\d+)\|(\d+)@([01])([+-])\s*\(([^,]+),([^)]+)\)\s*\[([^|]+)\|([^\]]+)\]\s*"([^"]*)"/);
    if(!m){current.errors.push(`Signal non pris en charge ligne ${index+1}: ${l}`);continue;}
    const s={name:m[1],mux:m[2]||'',start:Number(m[3]),length:Number(m[4]),little:m[5]==='1',signed:m[6]==='-',factor:m[7].trim(),offset:m[8].trim(),min:m[9].trim(),max:m[10].trim(),unit:m[11],values:{}};
    try {if(!s.length||s.length>64||positions(s).some(p=>p>=current.dlc*8))throw Error('Bits hors DLC ou longueur invalide');if(decimal(s.factor)[0]===0n)throw Error('Facteur nul');decimal(s.offset);decimal(s.min);decimal(s.max);}catch(e){current.errors.push(`${s.name}: ${e.message}`);}
    if(current.signals.some(x=>x.name===s.name))current.errors.push(`Signal dupliqué: ${s.name}`);
    current.signals.push(s);
   } else if(/^(VAL_|SIG_VALTYPE_|SG_MUL_VAL_)\s/.test(l)) pending.push(l);
  }
  for(const l of pending) {
   const m=l.match(/^(VAL_|SIG_VALTYPE_|SG_MUL_VAL_)\s+(\d+)\s+(\w+)\s*(.*)/);if(!m)continue;
   const message=byId.get(m[2]);if(!message)continue;
   const s=message.signals.find(s=>s.name===m[3]);if(!s)continue;
   if(m[1]!=='VAL_'){message.errors.push(`${m[1]} non pris en charge pour ${s.name}`);continue;}
   for(const v of m[4].matchAll(/(-?\d+)\s+"((?:\\.|[^"\\])*)"/g))s.values[v[1]]=v[2].replace(/\\(["\\])/g,'$1');
  }
  for(const m of messages){const selectors=m.signals.filter(s=>s.mux==='M');if(selectors.length>1||m.signals.some(s=>s.mux.startsWith('m'))&&selectors.length!==1)m.errors.push('Multiplexage simple sans sélecteur unique.');}
  if(!messages.length)throw Error('Aucun message BO_ dans cette DBC.');
  return {messages};
 }
 function signal(message,name) {
  if(message.errors.length)throw Error(message.errors.join('\n'));
  const s=message.signals.find(s=>s.name===name);if(!s)throw Error('Signal inconnu.');return s;
 }
 function rawRead(s,bytes) {
  let raw=0n;positions(s).forEach((p,i)=>{if((bytes[p>>3]>>(p%8))&1)raw|=1n<<BigInt(s.little?i:s.length-1-i);});
  if(s.signed&&(raw&(1n<<BigInt(s.length-1))))raw-=1n<<BigInt(s.length);return raw;
 }
 function rawWrite(s,raw,bytes) {
  const min=s.signed?-(1n<<BigInt(s.length-1)):0n,max=(1n<<BigInt(s.length-(s.signed?1:0)))-1n;
  if(raw<min||raw>max)throw Error('Valeur non représentable dans les bits du signal.');
  if(raw<0n)raw+=1n<<BigInt(s.length);
  positions(s).forEach((p,i)=>{const mask=1<<(p%8);bytes[p>>3]=(bytes[p>>3]&~mask)|(Number((raw>>BigInt(s.little?i:s.length-1-i))&1n)<<(p%8));});
 }
 function decodeSignal(message,name,bytes) {
  const s=signal(message,name),raw=rawRead(s,bytes),[f,fd]=decimal(s.factor),[o,od]=decimal(s.offset);
  return format(raw*f*od+o*fd,fd*od);
 }
 function encodeSignal(message,name,value,base,rawEnum=false) {
  const s=signal(message,name),bytes=base?Uint8Array.from(base):new Uint8Array(message.dlc);
  if(bytes.length!==message.dlc)throw Error('Octets de base incompatibles avec DLC.');
  let raw;
  if(rawEnum){if(typeof value!=='string'||!integer.test(value)||!(value in s.values))throw Error('Valeur énumérée inconnue.');raw=BigInt(value);}
  else {
   const [v,vd]=decimal(value),[f,fd]=decimal(s.factor),[o,od]=decimal(s.offset);
   const numerator=(v*od-o*vd)*fd, denominator=vd*od*f;
   if(numerator%denominator!==0n)throw Error('Valeur physique non représentable exactement.');
   raw=numerator/denominator;
   const [lo,ld]=decimal(s.min),[hi,hd]=decimal(s.max);
   if((lo!==0n||hi!==0n)&&(v*ld<lo*vd||v*hd>hi*vd))throw Error('Valeur hors limites DBC.');
  }
  rawWrite(s,raw,bytes);
  if(s.mux.startsWith('m'))rawWrite(message.signals.find(s=>s.mux==='M'),BigInt(s.mux.slice(1)),bytes);
  return bytes;
 }
 function validateFrame(frame) {
  if(!['Confort','Chargeur CD'].includes(frame.bus)||typeof frame.extended!=='boolean'||!Number.isInteger(frame.id)||frame.id<0||frame.id>(frame.extended?0x1fffffff:0x7ff)||!Number.isInteger(frame.dlc)||frame.dlc<0||frame.dlc>8||typeof frame.data!=='string'||!new RegExp(`^[0-9A-Fa-f]{${frame.dlc*2}}$`).test(frame.data))throw Error('Trame CAN invalide (bus, ID, type, DLC ou octets).');
  return {...frame,data:frame.data.toUpperCase()};
 }
 const hex=bytes=>Array.from(bytes,b=>b.toString(16).padStart(2,'0')).join('').toUpperCase();
 const bytes=hex=>Uint8Array.from(hex.match(/../g)||[],s=>parseInt(s,16));
 function replayLayout(message,base,signalName){
  const chosen=signal(message,signalName),selector=message.signals.find(s=>s.mux==='M');
  if(base.length!==message.dlc)throw Error('Octets incompatibles avec DLC.');
  const active=message.signals.filter(s=>!s.mux.startsWith('m')||(selector&&rawRead(selector,base)===BigInt(s.mux.slice(1))));
  if(!active.includes(chosen))throw Error('Signal multiplexé inactif.');
  const bits=positions(chosen),occupied=new Set(bits);
  if(active.some(s=>s!==chosen&&positions(s).some(p=>occupied.has(p))))throw Error('Signaux DBC actifs superposés : fusion impossible.');
  return {signal_bits:bits,context_bits:selector?positions(selector):[]};
 }
 function periodicRanges(message,base,percent=5,signalName){
  signal(message,signalName);
  if(message.errors.length)throw Error(message.errors.join('\n'));
  if(base.length!==message.dlc||!Number.isInteger(percent)||percent<0||percent>100)throw Error('Variation périodique invalide.');
  const floor=(n,d)=>n>=0n?n/d:-((-n+d-1n)/d),ceil=(n,d)=>-floor(-n,d);
  const selector=message.signals.find(s=>s.mux==='M');
  const active=message.signals.filter(s=>!s.mux.startsWith('m')||(selector&&rawRead(selector,base)===BigInt(s.mux.slice(1))));
  const ranges=[];
  for(const s of active){
   if(s.name!==signalName||s.mux==='M'||percent===0)continue;
   // Only overlaps with the chosen signal matter; every other field stays fixed.
   const bits=positions(s),occupied=new Set(bits);
   if(active.some(other=>other!==s&&positions(other).some(bit=>occupied.has(bit))))throw Error('Signaux DBC actifs superposés : variation impossible.');
   const rawMin=s.signed?-(1n<<BigInt(s.length-1)):0n,rawMax=(1n<<BigInt(s.length-(s.signed?1:0)))-1n;
   let low=rawMin,high=rawMax;
   const [lo,ld]=decimal(s.min),[hi,hd]=decimal(s.max),[f,fd]=decimal(s.factor),[o,od]=decimal(s.offset);
   if(lo!==0n||hi!==0n){
    const inverse=(v,d)=>{let n=(v*od-o*d)*fd,den=d*od*f;if(den<0n){n=-n;den=-den;}return [n,den];};
    let a=inverse(lo,ld),b=inverse(hi,hd);if(a[0]*b[1]>b[0]*a[1])[a,b]=[b,a];
    const lower=ceil(...a),upper=floor(...b);if(lower>low)low=lower;if(upper<high)high=upper;
   }
   const center=rawRead(s,base);if(low>high||center<low||center>high)throw Error(`${s.name} : valeur enregistrée hors limites DBC.`);
   if(s.length<=4||Object.keys(s.values).length){
    let values;
    if(Object.keys(s.values).length){
     const named=Object.keys(s.values).map(BigInt).filter(v=>v>=low&&v<=high).sort((a,b)=>a<b?-1:a>b?1:0);
     if(!named.some(v=>v===center))throw Error(`${s.name} : choisissez un état décrit dans la DBC.`);
     if(named.length<2)continue;
     if(named.length>512)throw Error('512 états énumérés maximum pour le rejeu.');
     low=named[0];high=named[named.length-1];values=named.map(v=>String(v-rawMin));
    }
    if(low===high)continue;
    const hold=s.length===1?2:s.length+1;
    ranges.push({bits:s.little?bits:bits.reverse(),signed:s.signed,min:String(low-rawMin),max:String(high-rawMin),discrete:true,hold_min:hold,hold_max:s.length===1?10:hold,...(values?{values}:{})});
    continue;
   }
   const radius=(high-low)*BigInt(percent)/100n;
   let min=center-radius,max=center+radius;if(min<low)min=low;if(max>high)max=high;
   if(min===max)continue;
   // Signed integers are biased to unsigned monotonic coordinates on the wire.
   ranges.push({bits:s.little?bits:bits.reverse(),signed:s.signed,min:String(min-rawMin),max:String(max-rawMin)});
  }
  return ranges;
 }
 // Compile DBC once in the browser; the source only needs raw coordinates.
 function simulationDefinitions(dbc){
  const definitions=[],excluded=[];let signals=0;
  const floor=(n,d)=>n>=0n?n/d:-((-n+d-1n)/d),ceil=(n,d)=>-floor(-n,d);
  function bounds(s){
   const bias=s.signed?1n<<BigInt(s.length-1):0n;
   let low=-bias,high=(1n<<BigInt(s.length))-1n-bias;
   const [lo,ld]=decimal(s.min),[hi,hd]=decimal(s.max),[f,fd]=decimal(s.factor),[o,od]=decimal(s.offset);
   if(lo!==0n||hi!==0n){
    if(lo*hd>hi*ld)throw Error(`${s.name} : limites DBC inversées.`);
    const inverse=(v,d)=>{let n=(v*od-o*d)*fd,den=d*od*f;if(den<0n){n=-n;den=-den;}return [n,den];};
    let a=inverse(lo,ld),b=inverse(hi,hd);if(a[0]*b[1]>b[0]*a[1])[a,b]=[b,a];
    const lower=ceil(...a),upper=floor(...b);
    if(lower>low)low=lower;if(upper<high)high=upper;
   }
   if(low>high)throw Error(`${s.name} : aucune valeur représentable.`);
   const named=Object.keys(s.values).map(BigInt).filter(v=>v>=low&&v<=high).sort((a,b)=>a<b?-1:a>b?1:0);
   // A lone sentinel label is not an enum: valid physical values still drift.
   if(named.length<2&&low!==high)named.length=0;
   if(named.length>512)throw Error(`${s.name} : plus de 512 états.`);
   return {low,high,bias,named};
  }
  for(const message of dbc.messages){
   try{
    if(message.errors.length)throw Error(message.errors.join(' '));
    if(!message.signals.length)throw Error('Aucun signal.');
    const selector=message.signals.find(s=>s.mux==='M');
    const branches=[...new Set(message.signals.filter(s=>s.mux.startsWith('m')).map(s=>s.mux.slice(1)))];
    const variants=branches.length?branches:[null],compiled=[];
    for(const branch of variants){
     const data=new Uint8Array(message.dlc),variations=[],occupied=new Set();
     const active=message.signals.filter(s=>!s.mux.startsWith('m')||s.mux===`m${branch}`);
     for(const s of active){
      const {low,high,bias,named}=bounds(s),bits=positions(s);
      if(bits.some(bit=>occupied.has(bit)))throw Error('Signaux actifs superposés.');
      bits.forEach(bit=>occupied.add(bit));
      if(s===selector&&branch!==null){
       const value=BigInt(branch);if(value<low||value>high)throw Error('Sélecteur hors limites.');
       rawWrite(s,value,data);continue;
      }
      rawWrite(s,named.length?named[Math.floor(named.length/2)]:low+(high-low)/2n,data);
      variations.push({bits:s.little?bits:bits.reverse(),signed:s.signed,min:String(low+bias),max:String(high+bias),...(named.length?{discrete:true,hold_min:1,hold_max:1,values:named.map(v=>String(v+bias))}:{})});
     }
     compiled.push({bus:'Confort',id:message.id,extended:message.extended,dlc:message.dlc,data:hex(data),variations});
    }
    definitions.push(...compiled);signals+=message.signals.length;
   }catch(error){excluded.push(`${message.name} : ${error.message}`);}
  }
  return {definitions,signals,excluded};
 }
 function decodeFrame(dbc,frame){
  validateFrame(frame);
  const message=dbc?.messages.find(m=>m.id===frame.id&&m.extended===frame.extended);
  if(!message)throw Error('Aucun message correspondant dans la DBC active.');
  if(message.dlc!==frame.dlc)throw Error(`DLC incompatible : ${frame.dlc} reçu, ${message.dlc} attendu.`);
  if(message.errors.length)throw Error(message.errors.join('\n'));
  const data=bytes(frame.data),selector=message.signals.find(s=>s.mux==='M');
  const signals=message.signals.filter(s=>!s.mux.startsWith('m')||(selector&&rawRead(selector,data)===BigInt(s.mux.slice(1)))).map(s=>{
   const raw=String(rawRead(s,data));return {name:s.name,raw,value:decodeSignal(message,s.name,data),unit:s.unit,label:s.values[raw]||''};
  });
  return {message:message.name,signals};
 }
 return {parse,encodeSignal,decodeSignal,decodeFrame,validateFrame,hex,bytes,periodicRanges,replayLayout,simulationDefinitions};
})();
