const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm'),path=require('node:path');
const root=path.resolve(__dirname,'..');
for(const file of ['vehicle-simulator/assets/legacy-i18n.js','app/assets/legacy-i18n.js']){
 const src=fs.readFileSync(path.join(root,file),'utf8');
 function load(languages,saved){const writes=[];const c={navigator:{languages},localStorage:{getItem(){return saved},setItem(k,v){writes.push([k,v])}},Intl};c.globalThis=c;vm.createContext(c);vm.runInContext(src,c);return {i:c.LegacyI18n,writes};}
 assert.equal(load(['de-CH']).i.language,'de');assert.equal(load(['pt','it-IT']).i.language,'it');assert.equal(load(['pt']).i.language,'en');assert.equal(load(['de'],'es').i.language,'es');
 const {i,writes}=load(['fr']);for(const lang of ['en','fr','de','es','it']){i.set(lang);for(const source of Object.keys(i.catalogs)){assert.ok(i.t(source).trim(),lang+' '+source);assert.equal(i.t(source),i.catalogs[source][lang]);}}
 i.set('auto');assert.equal(i.language,'fr');assert.equal(writes.at(-1)[1],'auto');assert.equal(i.t('Custom signal name'),'Custom signal name');
 for(const [source,row] of Object.entries(i.catalogs))assert.deepEqual(Object.keys(row).sort(),['de','en','es','fr','it'],source);
}
const legacy=fs.readFileSync(path.join(root,'app/assets/app.js'),'utf8');assert.ok(legacy.includes("const KEY='c4vts-simulation-v1'"),'simulation storage contract preserved');assert.ok(legacy.includes("m.action==='Marqueur'"),'action identity preserved');
const entries=new Map();const element=()=>({value:'',innerHTML:'',textContent:'',tagName:'DIV',append(){},add(){},replaceChildren(){},setAttribute(){}});
const document={documentElement:{},activeElement:{tagName:'BODY'},getElementById(id){if(!entries.has(id))entries.set(id,element());return entries.get(id)},querySelectorAll(){return []},createElement:element};
const context={Intl,Date,JSON,console,document,navigator:{languages:['en']},localStorage:{getItem(){return null},setItem(){}},Option:class{},setInterval(){},window:{addEventListener(){}},alert(){},confirm(){return true}};context.globalThis=context;
vm.createContext(context);vm.runInContext(fs.readFileSync(path.join(root,'app/assets/legacy-i18n.js'),'utf8'),context);vm.runInContext(legacy,context);
vm.runInContext("state.sim.speed=73;state.trip={start:123,distance:12.3,litres:1};state.capture=true;state.frames=[{bus:'Confort',id:'0x123',time:1,data:'01'}];state.reminders=[{name:'Réglages',date:'2026-12-11'}];state.mappings=[{name:'Skip',action:'Marqueur',key:'KEY1'}];",context);
const before=vm.runInContext('JSON.stringify(state)',context);
for(const language of ['fr','de','es','it','en']){vm.runInContext("L.set('"+language+"');render()",context);assert.equal(vm.runInContext('JSON.stringify(state)',context),before,'language change preserves simulation state');assert.ok(vm.runInContext('maintenance()',context).includes('Réglages'),'user-entered reminder is not translated');}
vm.runInContext("press('Skip')",context);assert.equal(vm.runInContext('state.markers.length',context),1,'canonical marker action still executes');
assert.ok(vm.runInContext('learning()',context).includes('value="Marqueur"'),'localized option keeps canonical value');
assert.equal(vm.runInContext('state.frames[0].bus',context),'Confort','bus protocol unchanged');
// Recreate editable nodes when #app is replaced, just as a browser does.
let controls=[];
const app=document.getElementById('app');
app.querySelectorAll=()=>controls;
Object.defineProperty(app,'innerHTML',{set(html){
 for(const old of controls)entries.delete(old.id);controls=[];
 for(const match of html.matchAll(/<(input|select|textarea)\b([^>]*?)(?:>([\s\S]*?)<\/\1>|\/?\s*>)/g)){
  const attributes=match[2],id=/\bid="([^"]+)"/.exec(attributes)?.[1];if(!id)continue;
  const tagName=match[1].toUpperCase(),type=/\btype="([^"]+)"/.exec(attributes)?.[1]||(tagName==='INPUT'?'text':'select-one');
  const options=[...(match[3]||'').matchAll(/<option\b([^>]*)>([^<]*)<\/option>/g)].map(o=>({value:/\bvalue="([^"]*)"/.exec(o[1])?.[1]||o[2],selected:/\bselected\b/.test(o[1])}));
  const control={id,tagName,type,name:'',value:/\bvalue="([^"]*)"/.exec(attributes)?.[1]||(options.find(o=>o.selected)||options[0])?.value||'',checked:/\bchecked\b/.test(attributes),options,selectionStart:0,selectionEnd:0,selectionDirection:'none',focus(){document.activeElement=this},setSelectionRange(start,end,direction){this.selectionStart=start;this.selectionEnd=end;this.selectionDirection=direction},getAttribute(name){return name==='id'?id:null}};
  controls.push(control);entries.set(id,control);
 }
}});
let languageChanged;
const originalSelector=context.LegacyI18n.selector;
context.LegacyI18n.selector=function(parent,changed){languageChanged=changed;return originalSelector.call(this,parent,changed)};
for(const [page,draft] of [
 ['Entretien',{reminder:'Oil change Réglages',date:'2027-01-03'}],
 ['Apprentissage',{buttonName:'My steering button',action:'Marqueur',key:'KEY2'}],
 ['DBC',{dbus:'Chargeur CD',did:'0x5A0',dname:'My signal Réglages',confidence:'corroborée'}],
 ['Simulateur',{'sim-speed':'72.5'}]
]){
 vm.runInContext('setPage('+JSON.stringify(page)+')',context);
 for(const [id,value] of Object.entries(draft))entries.get(id).value=value;
 const focusId=Object.keys(draft).find(id=>entries.get(id).type==='text')||Object.keys(draft)[0];entries.get(focusId).focus();entries.get(focusId).setSelectionRange(2,5,'backward');
 const savedState=vm.runInContext('JSON.stringify(state)',context);
 for(const language of ['de','es','it','fr','en']){
  context.LegacyI18n.set(language);languageChanged();
  for(const [id,value] of Object.entries(draft))assert.equal(entries.get(id).value,value,page+' draft '+id+' retained in '+language);
  assert.equal(document.activeElement,entries.get(focusId),'input focus restored');assert.equal(entries.get(focusId).selectionStart,2);assert.equal(entries.get(focusId).selectionEnd,5);
  assert.equal(vm.runInContext('JSON.stringify(state)',context),savedState,'language switch does not save draft values');
 }
}
vm.runInContext("setPage('Entretien')",context);entries.get('reminder').value='Do not copy into another control type';
vm.runInContext("views.Entretien=()=>'<input id=\"reminder\" type=\"number\" value=\"7\">'",context);context.LegacyI18n.set('de');languageChanged();
assert.equal(entries.get('reminder').value,'7','matching IDs with a different control type do not inherit drafts');
console.log('PASS secondary web locale fallback/catalog/state contracts');
