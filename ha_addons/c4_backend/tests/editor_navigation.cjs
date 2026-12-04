/* Run with Node: node tests/editor_navigation.cjs. No dependencies or network. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
let model;
const context = vm.createContext({
  C4Session: class {},
  Vue: { createApp: options => ({ mount: () => {
    model = options.data();
    for (const [k, fn] of Object.entries(options.methods)) model[k] = fn.bind(model);
    for (const [k, fn] of Object.entries(options.computed)) Object.defineProperty(model, k, {get: fn.bind(model)});
    model.$nextTick = fn => fn();
    model.$refs = {};
    return model;
  }}) },
});
vm.runInContext(fs.readFileSync(path.join(__dirname, '../app/static/editor.js'), 'utf8'), context);
const definition = { messages: [
  {name: 'ENGINE', frame_id: 0xb6, signals: [{name: 'RPM'}, {name: 'VEHICLE_SPEED'}]},
  {name: 'DOORS', frame_id: 0x220, signals: [{name: 'FRONT_LEFT'}, {name: 'REAR_LEFT'}]},
  {name: 'EMPTY', frame_id: 0x100, signals: []},
] };
model.adopt({id: 'one', definition});
model.messageFilter = '  vEhIcLe_sPeEd  ';
assert.equal(model.filteredMessages.length, 1, 'trimmed signal search finds its parent message');
assert.equal(model.filteredMessages[0].i, 0);
model.chooseMessage(0);
assert.equal(model.signalIndex, 1, 'choosing a signal match opens that signal');
model.messageFilter = '0x220';
assert.equal(model.filteredMessages[0].i, 1, 'search keeps original message index');
model.chooseMessage(1);
assert.equal(model.messageIndex, 1);
assert.equal(model.signalIndex, 0);
model.messageFilter = '544';
assert.equal(model.filteredMessages[0].m.name, 'DOORS', 'decimal CAN ID remains searchable');
model.messageFilter = '   ';
assert.equal(model.filteredMessages.length, 3, 'blank query shows every message');
model.messageFilter = 'nothing';
assert.equal(model.filteredMessages.length, 0);
assert.equal(model.message.name, 'DOORS', 'filtering does not switch the edited message');
model.revealMessage();
assert.equal(model.messageFilter, '');
assert.equal(model.messageIndex, 1);
model.messageFilter = 'nothing';
model.adopt({id: 'two', definition});
assert.equal(model.messageFilter, '', 'opening another project resets search');
model.messageFilter = 'nothing';
model.addMessage();
assert.equal(model.messageFilter, '', 'a newly created message is visible');
assert.equal(model.message.name, 'Message_1');
assert.equal(model.filteredMessages.length, 4);
assert.equal(definition.messages.length, 3, 'navigation does not mutate the server definition');
console.log('Navigation regression checks passed: signal/ID search, indexes, selection and filter resets.');
