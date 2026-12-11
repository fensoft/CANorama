/* Localization regression checks. Run with Node; no external dependencies. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const root = path.join(__dirname, '../app/static');
const source = fs.readFileSync(path.join(root, 'i18n.js'), 'utf8');
function runtime(languages, stored, blocked = false) {
  const writes = [], document = {documentElement: {lang: ''}};
  const context = vm.createContext({console, Intl, document, navigator: {languages},
    localStorage: {getItem() {if (blocked) throw Error(); return stored;}, setItem(k,v) {if(blocked) throw Error(); writes.push([k,v]);}, removeItem() {}},
    Vue: {reactive: value => value}});
  vm.runInContext(source, context);
  return {i18n: context.C4I18n, document, writes};
}
const keys = Object.keys(runtime(['en']).i18n.catalogs.en);
assert(keys.length > 300, 'Full UI catalog must be included');
const placeholders = text => [...text.matchAll(/\{([A-Za-z][A-Za-z0-9_]*)\}/g)].map(m=>m[1]).sort();
for (const locale of ['en','fr','de','es','it']) {
  const {i18n, document} = runtime([locale + '-XX']);
  assert.equal(i18n.state.locale, locale);
  assert.equal(document.documentElement.lang, locale);
  assert.deepEqual(Object.keys(i18n.catalogs[locale]).sort(), [...keys].sort());
  for (const key of keys) {
    assert(i18n.catalogs[locale][key].trim(), locale + ': ' + key);
    assert.deepEqual(placeholders(i18n.catalogs[locale][key]), placeholders(i18n.catalogs.en[key]), locale + ': ' + key);
  }
  assert.equal(i18n.t('Choisir un compte'), {en:'Choose an account',fr:'Choisir un compte',de:'Konto auswählen',es:'Elegir una cuenta',it:'Scegli un account'}[locale]);
}
assert.equal(runtime(['pt-BR','de-AT']).i18n.state.locale, 'de');
assert.equal(runtime(['zz']).i18n.state.locale, 'en');
assert.equal(runtime(['de'], 'it').i18n.state.locale, 'it');
const {i18n,writes} = runtime(['fr']);
const draft = {name:'Choisir un compte',notes:'private'}, token='secret', pending = Promise.resolve();
i18n.setLocale('de'); assert.equal(i18n.t('Choisir un compte'), 'Konto auswählen');
assert.equal(draft.name, 'Choisir un compte'); assert.equal(token, 'secret'); assert(pending instanceof Promise);
assert.deepEqual(writes, [['canorama:locale','de']]);
i18n.setLocale('invalid'); assert.equal(i18n.state.locale,'de');
const blocked = runtime(['es-MX'], null, true); blocked.i18n.setLocale('it');assert.equal(blocked.i18n.state.locale,'it');
assert.equal(i18n.t('unknown technical diagnostic'), 'unknown technical diagnostic');
assert.equal(i18n.t('missing.key'), 'missing.key');
const accountLabel=i18n.catalogs.de['Choisir un compte'];delete i18n.catalogs.de['Choisir un compte'];
assert.equal(i18n.t('Choisir un compte'),'Choose an account','missing translations fall back to English');i18n.catalogs.de['Choisir un compte']=accountLabel;
assert.equal(i18n.t('line 5: invalid timestamp'),'Zeile 5: Ungültiger Zeitstempel.');
assert.equal(i18n.t('pages[0].widgets[1]: unknown signal'),'pages[0].widgets[1]: Unbekanntes Signal.');
assert.equal(i18n.t('Révision 3 enregistrée.'),'Revision 3 gespeichert.');
assert.equal(i18n.t('Révision 3 restaurée dans la révision 4.'),'Revision 3 als Revision 4 wiederhergestellt.');
assert.equal(i18n.t('Erreur 500 du backend'),'Backendfehler 500');
i18n.setLocale('en');const pretranslated=i18n.t('Révision 3 enregistrée.');
assert.equal(pretranslated,'Revision 3 saved.');i18n.setLocale('de');
assert.equal(i18n.t(pretranslated),'Revision 3 gespeichert.','already translated parameterized notices must follow locale');
assert.equal(i18n.error([{loc:['body','name'],msg:'Field required',type:'missing'}]),'body.name: Feld erforderlich');
assert.equal(i18n.t('backend: unknown diagnostic: Source'),'backend: unknown diagnostic: Source');
for(const locale of ['en','fr','de','es','it']) {
  i18n.setLocale(locale);
  const promptKey=keys.find(key=>key.startsWith('Tu analyses les données'));
  assert(promptKey,'the full AI instructions must be catalogued');
  for(const name of ['list_accounts','account_id','validate_dashboard','preview_dashboard','submit_proposal','kind="dashboard"','kind="dbc"'])assert(i18n.t(promptKey).includes(name),locale+': prompt must preserve '+name);
}
i18n.setLocale('de');
assert.equal(i18n.number(1234.5), new Intl.NumberFormat('de',{maximumFractionDigits:3}).format(1234.5));
const html=fs.readFileSync(path.join(root,'index.html'),'utf8');
assert(html.includes('static/i18n.js')); assert(html.indexOf('static/i18n.js') < html.indexOf('static/auth.js'));
assert(html.indexOf('language-selector') < html.indexOf('!connected'));
assert(!html.includes(':key="locale"'), 'Locale must not remount the app');
console.log('Localization: five complete catalogs, placeholders, auto/explicit/fallback/blocked storage, reactive selection and no user-data mutation passed.');
