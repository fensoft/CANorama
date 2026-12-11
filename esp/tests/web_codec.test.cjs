/* Run with Node >=18, or VS Code's Electron with ELECTRON_RUN_AS_NODE=1. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const source = path.join(__dirname, '../web/dbc.js');
assert.ok(fs.existsSync(source), 'browser DBC codec must exist');
vm.runInThisContext(fs.readFileSync(path.join(__dirname,'../web/i18n.js'),'utf8'));
CANI18n.setLanguage('fr');
vm.runInThisContext(fs.readFileSync(source, 'utf8'));
let passed = 0;
function test(name, fn) { fn(); console.log('PASS', name); passed++; }
const header = 'BO_ 42 Example: 8 ECU\n';
const signal = (name, bits, scale='1,0', range='0|0') => ` SG_ ${name} : ${bits} (${scale}) [${range}] "" ECU\n`;
function msg(lines) { return DBC.parse(header+lines).messages[0]; }
test('simulation compiles complete exact signal bounds, enums and mux branches without truncation',()=>{
 const input=DBC.parse('BO_ 42 Drift: 8 ECU\n SG_ Speed : 0|16@1+ (0.5,-20) [-20|80] "" ECU\n SG_ Mode : 16|8@1+ (1,0) [0|255] "" ECU\nVAL_ 42 Mode 0 "Off" 10 "On";\nBO_ 43 Mux: 2 ECU\n SG_ Selector M : 0|4@1+ (1,0) [0|15] "" ECU\n SG_ A m1 : 8|8@1+ (1,0) [10|20] "" ECU\n SG_ B m3 : 8|8@1+ (1,0) [30|40] "" ECU\nBO_ 44 Signed: 8 ECU\n SG_ Wide : 7|64@0- (-1,0) [0|0] "" ECU\n');
 const result=DBC.simulationDefinitions(input);
 assert.equal(result.definitions.length,4);assert.deepEqual(result.excluded,[]);
 const [normal,a,b,wide]=result.definitions;
 assert.equal(normal.variations[0].min,'0');assert.equal(normal.variations[0].max,'200');
 assert.deepEqual(normal.variations[1].values,['0','10']);
 assert.equal(DBC.decodeSignal(input.messages[1],'Selector',DBC.bytes(a.data)),'1');
 assert.equal(DBC.decodeSignal(input.messages[1],'Selector',DBC.bytes(b.data)),'3');
 assert.equal(wide.variations[0].max,'18446744073709551615');assert.equal(wide.variations[0].signed,true);
 assert.deepEqual(wide.variations[0].bits.slice(0,8),[56,57,58,59,60,61,62,63]);
 const many=DBC.parse(Array.from({length:300},(_,i)=>`BO_ ${i} Message${i}: 1 ECU\n SG_ Value : 0|8@1+ (1,0) [0|255] "" ECU\n`).join(''));
 assert.equal(DBC.simulationDefinitions(many).definitions.length,300);
 const overlap=DBC.parse(header+signal('A','0|8@1+')+signal('B','0|8@1+'));
 assert.equal(DBC.simulationDefinitions(overlap).definitions.length,0);assert.equal(DBC.simulationDefinitions(overlap).excluded.length,1);
});
test('simulation keeps numeric signals with isolated sentinel labels outside their physical range',()=>{
 const d=DBC.parse('BO_ 42 Time: 1 ECU\n SG_ Seconds : 0|8@1+ (0.1,0) [0|25.3] "s" ECU\nVAL_ 42 Seconds 254 "Unavailable";\n');
 const c=DBC.simulationDefinitions(d);assert.equal(c.definitions.length,1);assert.deepEqual(c.excluded,[]);
 assert.equal(c.definitions[0].variations[0].min,'0');assert.equal(c.definitions[0].variations[0].max,'253');
 assert.equal(c.definitions[0].variations[0].values,undefined);
});
test('Intel signed preserves unrelated bits and leaves input unchanged', () => {
 const m=msg(signal('Value','3|12@1-')); const input=new Uint8Array(8).fill(255);
 const out=DBC.encodeSignal(m,'Value','-31',input); assert.equal(DBC.decodeSignal(m,'Value',out),'-31');
 assert.equal(out[0]&7,7); assert.equal(out[1]&128,128); assert.equal(input[0],255);
});
test('Motorola crosses byte boundaries with DBC sawtooth numbering', () => {
 const m=msg(signal('Value','3|12@0+')); const out=DBC.encodeSignal(m,'Value','2748',new Uint8Array(8).fill(240));
 assert.equal(out[0],250); assert.equal(out[1],188); assert.equal(DBC.decodeSignal(m,'Value',out),'2748');
});
test('64-bit unsigned and signed integers retain every bit', () => {
 for(const [bits,value] of [['0|64@1+','18446744073709551615'],['7|64@0-','-9223372036854775808']]) {
  const m=msg(signal('Wide',bits)); assert.equal(DBC.decodeSignal(m,'Wide',DBC.encodeSignal(m,'Wide',value)) ,value);
 }
});
test('physical scaling uses exact decimal arithmetic and rejects rounding', () => {
 const m=msg(signal('Value','0|16@1-','0.1,-40','-100|100'));
 assert.equal(DBC.decodeSignal(m,'Value',DBC.encodeSignal(m,'Value','-12.3')),'-12.3');
 assert.throws(()=>DBC.encodeSignal(m,'Value','-12.34'),/représentable/);
 assert.throws(()=>DBC.encodeSignal(m,'Value','101'),/limite/);
 assert.throws(()=>DBC.encodeSignal(m,'Value',9007199254740992),/texte/);
});
test('simple multiplexing selects selector while preserving remaining bits', () => {
 const m=msg(' SG_ Mode M : 0|4@1+ (1,0) [0|15] "" ECU\n SG_ Value m3 : 8|8@1+ (1,0) [0|255] "" ECU\n');
 const out=DBC.encodeSignal(m,'Value','21',new Uint8Array(8).fill(240));
 assert.equal(out[0],243); assert.equal(out[1],21); assert.equal(DBC.decodeSignal(m,'Mode',out),'3');
});
test('enum labels parse and encode raw enum values', () => {
 const m=DBC.parse(header+signal('State','0|8@1+')+'VAL_ 42 State 0 "Arrêt" 2 "En marche";').messages[0];
 assert.equal(m.signals[0].values['2'],'En marche');
 assert.equal(DBC.encodeSignal(m,'State','2',undefined,true)[0],2);
});
test('invalid layouts and unsupported multiplex/float constructs have diagnostics', () => {
 for(const content of [header+signal('Bad','63|2@1+'),header+signal('Bad','0|0@1+'),header+signal('Bad','0|8@1+','0,0'),header+' SG_ Bad m1M : 0|8@1+ (1,0) [0|0] "" ECU',header+signal('Bad','0|8@1+')+'SIG_VALTYPE_ 42 Bad : 1;',header+signal('Bad','0|8@1+')+'SG_MUL_VAL_ 42 Bad Selector 1-3;']) {
  const parsed=DBC.parse(content); assert.ok(parsed.messages[0].errors.length,content);
  assert.throws(()=>DBC.encodeSignal(parsed.messages[0],'Bad','1'));
 }
 assert.throws(()=>DBC.parse('BO_ malformed'),/BO_/);
});
test('extended IDs and raw validation reject invalid CAN and accept empty DLC',()=>{
 const m=DBC.parse('BO_ 2147485696 Extended: 0 ECU').messages[0]; assert.equal(m.id,2048); assert.equal(m.extended,true);
 assert.equal(DBC.validateFrame({bus:'Confort',id:0,extended:false,dlc:0,data:''}).data,'');
 for(const frame of [{id:2048},{dlc:1,data:''},{extended:1},{bus:'Other'}]) assert.throws(()=>DBC.validateFrame({bus:'Confort',id:1,extended:false,dlc:0,data:'',...frame}));
});
test('actual embedded DBC parses and searches all message/signal names',()=>{
 const real=DBC.parse(fs.readFileSync(path.join(__dirname,'../../android/app/assets/dbc/comfort-embedded.dbc'),'utf8'));
 assert.ok(real.messages.length>100); assert.ok(real.messages.some(m=>m.name==='VEHICLE_ALERT_LOG_2'));
 const m=real.messages.find(m=>m.name==='VEHICLE_ALERT_LOG_2'); assert.equal(m.errors.length,0);
 const bytes=DBC.encodeSignal(m,'FAULT_LOG_NPCI_2','4660'); assert.equal(bytes[0],18); assert.equal(bytes[1],52);
});
test('periodic variation is centered, bounded and expressed in exact raw steps',()=>{
 const m=msg(signal('Value','0|8@1+','0.5,-20','-20|80'));
 const base=DBC.encodeSignal(m,'Value','30');
 assert.deepEqual(DBC.periodicRanges(m,base,5,'Value'),[{bits:[0,1,2,3,4,5,6,7],signed:false,min:'90',max:'110'}]);
 assert.equal(DBC.periodicRanges(m,DBC.encodeSignal(m,'Value','-20'),5,'Value')[0].min,'0');
 assert.equal(DBC.periodicRanges(m,DBC.encodeSignal(m,'Value','80'),5,'Value')[0].max,'200');
 assert.deepEqual(DBC.periodicRanges(m,base,0,'Value'),[]);
});
test('periodic bounds preserve signed 64-bit precision, Motorola order and negative factors',()=>{
 const wide=msg(signal('Value','7|64@0-','1,0','-9223372036854775808|9223372036854775807'));
 const bounds=DBC.periodicRanges(wide,DBC.encodeSignal(wide,'Value','0'),5,'Value')[0];
 assert.deepEqual(bounds.bits.slice(0,8),[56,57,58,59,60,61,62,63]);
 assert.equal(bounds.signed,true);assert.equal(bounds.min,'8301034833169298228');assert.equal(bounds.max,'10145709240540253388');
 const reverse=msg(signal('Value','0|8@1+','-0.5,80','-20|80'));
 assert.equal(DBC.periodicRanges(reverse,DBC.encodeSignal(reverse,'Value','30'),5,'Value')[0].min,'90');
});
test('periodic variation freezes enums, booleans, mux selectors and inactive branches',()=>{
 const m=msg(signal('Mode M','0|4@1+')+signal('Active m1','8|8@1+','1,0','0|200')+signal('Inactive m2','8|8@1+','1,0','0|200')+signal('Flag','16|1@1+')+signal('Enum','24|8@1+','1,0','0|200')+'VAL_ 42 Enum 0 "Off" 1 "On" ;\n');
 const base=DBC.encodeSignal(m,'Active','100');
 const ranges=DBC.periodicRanges(m,base,5,'Active');assert.equal(ranges.length,1);assert.deepEqual(ranges[0].bits,[8,9,10,11,12,13,14,15]);
});
test('fixed aliases elsewhere do not block the chosen signal, but target aliases are rejected',()=>{
 const m=msg(signal('Wanted','0|8@1+','1,0','0|200')+signal('AliasA','8|8@1+','1,0','0|200')+signal('AliasB','8|8@1+','1,0','0|200'));
 const base=DBC.encodeSignal(m,'Wanted','100');
 assert.deepEqual(DBC.periodicRanges(m,base,5,'Wanted')[0].bits,[0,1,2,3,4,5,6,7]);
 assert.throws(()=>DBC.periodicRanges(m,base,5,'AliasA'),/superpos/);
});
test('one-bit state toggles after 2 to 10 sends and two-bit state holds for 3',()=>{
 const one=msg(signal('Flag','3|1@1+','1,0','0|1'));
 assert.deepEqual(DBC.periodicRanges(one,DBC.encodeSignal(one,'Flag','0'),5,'Flag'),[{bits:[3],signed:false,min:'0',max:'1',discrete:true,hold_min:2,hold_max:10}]);
 const two=msg(signal('State','0|2@1+','1,0','0|3'));
 assert.deepEqual(DBC.periodicRanges(two,DBC.encodeSignal(two,'State','2'),5,'State'),[{bits:[0,1],signed:false,min:'0',max:'3',discrete:true,hold_min:3,hold_max:3}]);
 assert.deepEqual(DBC.periodicRanges(one,DBC.encodeSignal(one,'Flag','0'),0,'Flag'),[],'0 percent stays strictly fixed');
});
test('discrete enums only use named valid values and signed bias stays exact',()=>{
 const m=msg(signal('State','0|3@1-','1,0','-4|3')+'VAL_ 42 State -3 "Low" 0 "Idle" 2 "High" ;\n');
 assert.deepEqual(DBC.periodicRanges(m,DBC.encodeSignal(m,'State','0'),5,'State'),[{bits:[0,1,2],signed:true,min:'1',max:'6',discrete:true,hold_min:4,hold_max:4,values:['1','4','6']}]);
});
test('clicked-frame decoding returns exact physical/raw values, units and enum labels',()=>{
 const dbc=DBC.parse(header+signal('Value','0|8@1+','0.5,-20','-20|80')+signal('State','8|8@1+')+'VAL_ 42 State 1 "Active" ;\n');
 const decoded=DBC.decodeFrame(dbc,{bus:'Confort',id:42,extended:false,dlc:8,data:'6401000000000000'});
 assert.equal(decoded.message,'Example');
 assert.deepEqual(decoded.signals.map(s=>[s.name,s.value,s.raw,s.label]),[['Value','30','100',''],['State','1','1','Active']]);
 assert.throws(()=>DBC.decodeFrame(dbc,{bus:'Confort',id:42,extended:true,dlc:8,data:'6401000000000000'}),/DBC/,'standard and extended identity stay distinct');
 assert.throws(()=>DBC.decodeFrame(dbc,{bus:'Confort',id:42,extended:false,dlc:1,data:'64'}),/DLC/);
});
test('frame inspection excludes inactive mux branches and keeps 64-bit integer precision',()=>{
 const mux=DBC.parse(header+signal('Mode M','0|8@1+')+signal('One m1','8|8@1+')+signal('Two m2','8|8@1+'));
 assert.deepEqual(DBC.decodeFrame(mux,{bus:'Confort',id:42,extended:false,dlc:8,data:'0109000000000000'}).signals.map(s=>s.name),['Mode','One']);
 const wide=DBC.parse(header+signal('Count','0|64@1+'));
 assert.equal(DBC.decodeFrame(wide,{bus:'Confort',id:42,extended:false,dlc:8,data:'FFFFFFFFFFFFFFFF'}).signals[0].value,'18446744073709551615');
});
console.log(`${passed} codec tests passed`);
