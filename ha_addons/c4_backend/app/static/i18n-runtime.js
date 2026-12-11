/* Shared Ingress/OAuth localization runtime. Catalogs contain trusted UI text only. */
(function (global) {
  'use strict';
  const catalogs = global.C4_I18N_CATALOGS;
  const languages = ['en', 'fr', 'de', 'es', 'it'];
  const storageKey = 'canorama:locale';
  const supported = value => languages.includes(value);
  const resolve = preferences => {
    for (const preference of preferences || []) {
      const base = String(preference).toLowerCase().split(/[-_]/)[0];
      if (supported(base)) return base;
    }
    return 'en';
  };
  const automatic = () => resolve(global.navigator?.languages || [global.navigator?.language || 'en']);
  let choice = 'auto';
  try { const saved = global.localStorage.getItem(storageKey); if (supported(saved)) choice = saved; } catch (_) { /* Private/blocked storage is supported. */ }
  const initial = {choice, locale: choice === 'auto' ? automatic() : choice};
  const state = global.Vue?.reactive ? global.Vue.reactive(initial) : initial;
  const listeners = new Set();
  const applyLang = () => { if (global.document?.documentElement) global.document.documentElement.lang = state.locale; };
  function setLocale(value) {
    if (value !== 'auto' && !supported(value)) return;
    state.choice = value; state.locale = value === 'auto' ? automatic() : value;
    try { if (value === 'auto') global.localStorage.removeItem(storageKey); else global.localStorage.setItem(storageKey, value); } catch (_) { /* Selection still works in memory. */ }
    applyLang(); for (const listener of listeners) listener(state.locale);
  }
  // Aliases allow already displayed operation messages to follow a later locale switch.
  // Translation is only invoked on known UI fields, never on user/DBC data.
  const aliases = new Map();
  for (const [key, english] of Object.entries(catalogs.en)) {
    aliases.set(key, key);
    for (const locale of languages) if (catalogs[locale]?.[key]) aliases.set(catalogs[locale][key], key);
    aliases.set(english, key);
  }
  const fragments = [...aliases.keys()].filter(value => value.length > 10).sort((a,b) => b.length-a.length);
  const escapePattern = value => value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const templates = Object.keys(catalogs.en).filter(key => /\{[A-Za-z][A-Za-z0-9_]*\}/.test(key)).flatMap(key =>
    [...new Set([key, ...languages.map(locale => catalogs[locale]?.[key] ?? catalogs.en[key])])].map(format => {
      // Capture names follow each language's placeholder order. Never reinterpret
      // captured values as UI keys, except an explicitly nested error reason.
      const names = [], parts = format.split(/(\{[A-Za-z][A-Za-z0-9_]*\})/g);
      return {key, names, pattern:new RegExp('^'+parts.map(part => {
        if (/^\{[A-Za-z][A-Za-z0-9_]*\}$/.test(part)) {names.push(part.slice(1,-1));return '(.+?)';}
        return escapePattern(part);
      }).join('')+'$','u')};
    }));
  function t(value, parameters) {
    if (typeof value !== 'string') return value;
    const locale = state.locale;
    const key = aliases.get(value);
    let translated = key === undefined ? undefined : catalogs[locale]?.[key] ?? catalogs.en[key];
    if (translated === undefined) {
      // Composed errors retain unknown technical suffixes and data verbatim.
      const trimmed = value.trim(), trimmedKey = aliases.get(trimmed);
      if (trimmedKey !== undefined) translated = value.slice(0,value.indexOf(trimmed)) + (catalogs[locale]?.[trimmedKey] ?? catalogs.en[trimmedKey]) + value.slice(value.indexOf(trimmed)+trimmed.length);
      else {
        const template = templates.find(item => item.pattern.test(value));
        if (template) {
          const matches = value.match(template.pattern), values = Object.fromEntries(template.names.map((name,index)=>[name,matches[index+1]]));
          translated = (catalogs[locale]?.[template.key] ?? catalogs.en[template.key]).replace(/\{([A-Za-z][A-Za-z0-9_]*)\}/g, (match,name)=>name==='reason' ? t(values[name]) : values[name]??match);
        } else {
          const prefix = fragments.find(fragment => value.startsWith(fragment) && /[\s:;(]/u.test(value.charAt(fragment.length)));
          const location = /^(pages(?:\[[0-9]+\])?(?:\.[A-Za-z]+(?:\[[0-9]+\])?)*|favoriteSignals|overlays(?:\[[0-9]+\])?): (.+)$/u.exec(value);
          const compound = prefix && ['Données rechargées. Votre brouillon est conservé.','Données rechargées.','Connexion publique vérifiée.','Connexion publique non confirmée.','Appairage : '].includes(aliases.get(prefix));
          translated = prefix ? (catalogs[locale]?.[aliases.get(prefix)] ?? catalogs.en[aliases.get(prefix)]) + (compound ? t(value.slice(prefix.length)) : value.slice(prefix.length)) : location ? location[1]+': '+t(location[2]) : value;
        }
      }
    }
    return parameters ? translated.replace(/\{([A-Za-z][A-Za-z0-9_]*)\}/g, (match,name) => Object.hasOwn(parameters,name) ? String(parameters[name]) : match) : translated;
  }
  const number = value => new Intl.NumberFormat(state.locale, {maximumFractionDigits:3}).format(value);
  const date = value => new Date(value).toLocaleString(state.locale);
  function error(detail) {
    if (typeof detail === 'string') {
      // Python KeyError representations quote their message.
      if (detail.startsWith("'") && detail.endsWith("'")) return "'" + t(detail.slice(1,-1)) + "'";
      return t(detail);
    }
    if (Array.isArray(detail)) return detail.map(item => {
      if (!item || typeof item !== 'object') return String(item);
      const field = Array.isArray(item.loc) ? item.loc.join('.') : '';
      const reason = t(item.msg || item.type || 'Invalid value');
      return field ? field + ': ' + reason : reason;
    }).join(' · ');
    return detail == null ? '' : JSON.stringify(detail);
  }
  const sourceLabel = value => ({simulation:t('Simulation'),vehicle:t('Véhicule (déclaré)'),unverified:t('Non vérifiée')})[value] || value;
  const mixin = {computed:{localeChoice(){return state.choice;}, locale(){return state.locale;}}, methods:{tr:t, n:number, sourceLabel, setLocale}};
  applyLang();
  global.addEventListener?.('languagechange', () => {if(state.choice==='auto')setLocale('auto');});
  global.C4I18n = {state, catalogs, t, error, setLocale, resolve, number, date, mixin,
    subscribe(listener){listeners.add(listener);return()=>listeners.delete(listener);}};
})(globalThis);
