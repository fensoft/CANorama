/* Locale contract: pure runtime, no browser or CAN backend required. */
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const root=path.join(__dirname,'..');
const source=fs.readFileSync(path.join(root,'web/i18n.js'),'utf8');
function runtime(languages=['de-CH'],saved=null,blocked=false){
 const writes=[];const context={Intl,navigator:{languages},localStorage:{getItem(){if(blocked)throw Error('blocked');return saved;},setItem(k,v){if(blocked)throw Error('blocked');writes.push([k,v]);}},CustomEvent:class{constructor(type){this.type=type;}},dispatchEvent(){}};
 vm.createContext(context);vm.runInContext(source,context);return {i:context.CANI18n,writes,context};
}
const {i}=runtime();assert.equal(i.locale,'de');
assert.equal(runtime(['zz','es-MX']).i.locale,'es');
assert.equal(runtime(['pt-BR']).i.locale,'en');
assert.equal(runtime(['de'], 'it-IT').i.locale,'it');
assert.equal(runtime(['fr'], 'corrupt').i.locale,'fr');
const keys=Object.keys(i.catalogs.en).sort();assert.ok(keys.length>200,'all static and dynamic messages are catalogued');
const placeholders=text=>[...text.matchAll(/\{(\w+)\}/g)].map(m=>m[1]).sort();
for(const lang of ['en','fr','de','es','it']){
 assert.deepEqual(Object.keys(i.catalogs[lang]).sort(),keys,lang+' has full key parity');
 i.setLanguage(lang);
 for(const key of keys){assert.ok(i.catalogs[lang][key].trim(),lang+': '+key);assert.deepEqual(placeholders(i.catalogs[lang][key]),placeholders(i.catalogs.en[key]),key);assert.equal(i.t(key),i.catalogs[lang][key]);}
 assert.equal(i.locale,lang);
 const codec=runtime([lang]);vm.runInContext(fs.readFileSync(path.join(root,'web/dbc.js'),'utf8'),codec.context);
 assert.throws(()=>codec.context.DBC.validateFrame({}),error=>error.message===i.t('invalidFrame'),lang+' raw validation renders in the selected language');
 assert.throws(()=>codec.context.DBC.parse('BO_ invalid'),error=>error.message===i.t('boLine',{line:1}),lang+' parameterized codec diagnostics');
 const parsed=codec.context.DBC.parse('BO_ 42 USER_MESSAGE: 1 ECU\n SG_ USER_SIGNAL : 0|8@1+ (1,0) [0|255] "user/unit" ECU\nVAL_ 42 USER_SIGNAL 1 "USER_LABEL";');
 const decoded=codec.context.DBC.decodeFrame(parsed,{bus:'Confort',id:42,extended:false,dlc:1,data:'01'});
 assert.equal(decoded.message,'USER_MESSAGE');assert.equal(decoded.signals[0].name,'USER_SIGNAL');assert.equal(decoded.signals[0].unit,'user/unit');assert.equal(decoded.signals[0].label,'USER_LABEL');
}
assert.equal(i.t('missing.key'),'missing.key');
const fallback=i.catalogs.de.appTitle;delete i.catalogs.de.appTitle;i.setLanguage('de');assert.equal(i.t('appTitle'),i.catalogs.en.appTitle);i.catalogs.de.appTitle=fallback;
const blocked=runtime(['fr-FR'],null,true).i;blocked.setLanguage('es');assert.equal(blocked.locale,'es');blocked.setLanguage('auto');assert.equal(blocked.locale,'fr');
const persisted=runtime(['fr']);persisted.i.setLanguage('it');assert.deepEqual(persisted.writes,[['atelier-can-language','it']]);
assert.notEqual(runtime(['de']).i.number(12345.6),runtime(['en']).i.number(12345.6));
const exact=runtime(['de']).i;
assert.equal(exact.exact('18446744073709551615.125'),'18.446.744.073.709.551.615,125','localized exact values never round 64-bit integers');
assert.equal(exact.parseExact('3,125'),'3.125','locale decimal input converts only the decimal separator');
for(const language of ['fr','en','de','es','it']){
 exact.setLanguage(language);
 assert.equal(exact.parseExact('3,125'),'3.125','changing language must preserve a valid decimal draft: '+language);
 assert.equal(exact.parseExact('1.234,5'),'1.234,5','grouped input remains invalid: '+language);
}
exact.setLanguage('fr');
assert.equal(exact.parseExact('1.234,5'),'1.234,5','ambiguous grouped input is not silently reinterpreted');
const nested=exact.t('replayChanged',{name:'Source',state:exact.t('paused')});const message=exact.descriptor(nested);
exact.setLanguage('es');assert.equal(exact.resolve(message),'Envío periódico de «Source» en pausa.','semantic fragments switch but user names remain literal');
assert.equal(exact.diagnostic('Quota captures plein'),'Cuota de capturas llena');
assert.equal(exact.diagnostic('Unknown raw detail é'),'Unknown raw detail é');
for(const name of ['constructor','toString','__proto__'])assert.equal(exact.diagnostic(name),name,'unknown technical strings cannot resolve inherited object members');
assert.equal(exact.diagnostic('period_ms hors limites'),'period_ms fuera de límites','wire field names remain literal in known parameterized errors');
assert.equal(exact.diagnostic('Initialisation TWAI: ESP_ERR_NO_MEM'),'Inicialización TWAI: ESP_ERR_NO_MEM','known driver operation is localized with raw ESP error code');
assert.notEqual(exact.date(new Date('2026-12-11T12:00:00Z')),runtime(['en']).i.date(new Date('2026-12-11T12:00:00Z')));
for(const [file,token] of [['main/CMakeLists.txt','i18n.js'],['main/main.cpp','_binary_i18n_js_start'],['main/main.cpp','/i18n.js'],['native/main.cpp','/i18n.js'],['package-windows.py',"'i18n.js'"],['tests/web_browser.test.cjs',"'/i18n.js'"]])assert.ok(fs.readFileSync(path.join(root,file),'utf8').includes(token),file+' ships locale bundle');
const html=fs.readFileSync(path.join(root,'web/index.html'),'utf8');assert.ok(html.indexOf('/i18n.js')<html.indexOf('/dbc.js'));assert.ok(html.includes('id="language"'));
for(const match of html.matchAll(/data-i18n(?:-(?:title|placeholder|aria-label))?="([^"]+)"/g))assert.ok(Object.hasOwn(i.catalogs.en,match[1]),'authored markup key exists: '+match[1]);
for(const file of ['app.js','dbc.js'])for(const match of fs.readFileSync(path.join(root,'web',file),'utf8').matchAll(/CANI18n\.t\('([^']+)'/g))assert.ok(Object.hasOwn(i.catalogs.en,match[1]),'dynamic key exists: '+match[1]);
for(const lang of ['en','fr','de','es','it'])for(const value of Object.values(i.catalogs[lang]))assert.doesNotMatch(value,/[\p{L}]\?[\p{L}]|\uFFFD/u,'catalog text has no lossy-encoding placeholders');
i.setLanguage('en');
for(const file of ['core/bridge.cpp','core/storage.cpp','core/capture.cpp','core/plugin.cpp','core/json.hpp','main/physical_can.cpp','native/main.cpp','main/main.cpp']){
 for(const match of fs.readFileSync(path.join(root,file),'utf8').matchAll(/(?:runtime_error|fail)\(\s*"([^"\n]+)"/g))assert.ok(i.descriptor(i.diagnostic(match[1])).key,file+' known backend diagnostic has a catalogued presentation: '+match[1]);
}
console.log(`Web i18n runtime: ${keys.length} keys × 5 locales, negotiation/storage/fallback/packaging passed`);
