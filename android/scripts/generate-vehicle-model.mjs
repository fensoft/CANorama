// Rebuild the offline vehicle display model from its versioned definition and exact DBC.
// Usage: node android/scripts/generate-vehicle-model.mjs [canonical.dbc]
import crypto from 'node:crypto';
import fs from 'node:fs/promises';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const hash = '8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf';
const dbc = await fs.readFile(
    globalThis.process?.argv?.[2] || path.join(root, 'android/app/build/c4-dashboard-presets-tests/B5_LS.CONF.dbc'),
    'utf8');
if (crypto.createHash('sha256').update(dbc).digest('hex') !== hash) throw Error('Exact audited DBC required');
const definition =
    JSON.parse(await fs.readFile(path.join(root, 'android/scripts/vehicle-model-definition.json'), 'utf8'));
if (definition.format !== 'CANorama.vehicle-model-definition' || definition.version !== 1 ||
    definition.dbcFingerprint !== hash)
  throw Error('Unsupported vehicle model definition');
const defs = {}, tables = {}, comments = {};
let message;
for (const line of dbc.split(/\r?\n/)) {
  const bo = line.match(/^BO_ (\d+)/);
  if (bo) message = bo[1];
  const sg = line.match(/^\s*SG_ (\w+).*?\(([\d.eE+-]+),([\d.eE+-]+)\)\s*\[([\d.eE+-]+)\|([\d.eE+-]+)\]\s*"([^"]*)"/);
  if (sg) defs[message + ':' + sg[1]] = {min: +sg[4], max: +sg[5], unit: sg[6]};
}
for (const m of dbc.matchAll(/^VAL_ (\d+) (\w+) ([\s\S]*?);/gm))
  tables[m[1] + ':' + m[2]] =
      Object.fromEntries([...m[3].matchAll(/(-?\d+)\s+"([^"]*)"/g)].map(v => [v[1], v[2].replace(/\s+/g, ' ')]));
for (const m of dbc.matchAll(/^CM_ SG_ (\d+) (\w+) "([^"]*)";/gm))
  comments[m[1] + ':' + m[2]] = m[3].replace(/\s+/g, ' ');
// Explicit physical sentinel limits; DBC scale/offset have already been applied.
const limits = {
  '485:BASS_VALUE': [-9, 9],
  '485:TREBLE_VALUE': [-9, 9],
  '421:VOLUME': [0, 30],
  '663:SPEED_DISPLAYED_ON_HUD': [0, 254],
  '869:TRACKS': [0, 254],
  '418:TRACKS': [0, 254],
  '933:TRACK_NUMBER': [0, 254],
  '482:TRACK_NUMBER': [0, 254],
  '933:DURATION_MINUTES': [0, 254],
  '933:ELAPSED_MINUTES': [0, 254],
  '482:ELAPSED_MINUTES': [0, 254],
  '933:ELAPSED_SECONDS': [0, 59],
  '482:ELAPSED_SECONDS': [0, 59]
};
for (const [k, [min, max]] of Object.entries(limits)) Object.assign(defs[k], {min, max});
const raw = {
  op: 'raw'
},
      input = (signal) => {
        if (!defs[signal]) throw Error('Unknown signal ' + signal);
        return {op: 'input', signal, min: defs[signal].min, max: defs[signal].max};
      };
const map = (value, values) => ({op: 'map', value, values}), add = (...args) => ({op: 'add', args}),
      mul = (...args) => ({op: 'mul', args}), range = (value, min, max) => ({op: 'range', value, min, max}),
      eq = (value, expected) => ({op: 'eq', value, expected}),
      when = (test, yes, no = null) => ({op: 'if', test, yes, no}),
      fmt = (value, suffix = '', decimals = 1) => ({op: 'format', value, suffix, decimals}),
      join = (args, separator = ' · ') => ({op: 'join', args, separator});
const labels = {
  '182:SPEED': 'Vitesse',
  '182:RPM': 'Régime moteur',
  '545:AUTONOMY': 'Autonomie',
  '545:TRIP_INSTANT_FUEL_CONSUMPTION': 'Consommation instantanée',
  '483:FRONT_LEFT_TEMPERATURE_SETPOINT': 'Consigne gauche',
  '483:FRONT_RIGHT_TEMPERATURE_SETPOINT': 'Consigne droite',
  '483:AIR_SPEED_LEVEL': 'Ventilation',
  '483:COMPRESSOR_STATUS': 'Compresseur',
  '677:NAME': 'Station',
  '549:FREQUENCY': 'Fréquence (conversion non validée)',
  '361:DISTANCE_TO_DESTINATION': 'Destination',
  '361:DISTANCE_TO_NEXT_MANEUVER': 'Prochaine manœuvre',
  '361:MANEUVER_PICTOGRAM_NUMBER': 'Instruction (table non validée)',
  '361:ARRIVAL_HOUR': 'Arrivée',
  '935:DISTANCE': 'Échéance kilométrique',
  '935:TIME': 'Échéance temporelle',
  '421:VOLUME': 'Volume OEM'
};
function label(k) {
  return labels[k] || (comments[k] || k.split(':')[1].replaceAll('_', ' ').toLowerCase()).split(/[.;]/)[0].slice(0, 82);
}
const invalid = /invalide|réservé|reserved|indétermin|non défini|non utilisé|inconnu|spare|unknown/i;
const numeric =
    /^(?:SPEED|RPM|VOLUME|LUMINOSITY|BASS_VALUE|TREBLE_VALUE|CURRENT_MEMORY|TRACKS|TRACK_NUMBER|CDC_CURRENT_DISC_NUMBER|PLAYLIST_TRACK_INDEX|PLAYLIST_TRACK_COUNT|DURATION_MINUTES|ELAPSED_MINUTES|ELAPSED_SECONDS|FILE_ELAPSED_MINUTES|FILE_ELAPSED_SECONDS|FIRST_CALL_MINUTES|FIRST_CALL_SECONDS|SPEED_DISPLAYED_ON_HUD)$/;
function expression(k, value = raw) {
  const name = k.split(':')[1], d = defs[k];
  if (k === '483:FRONT_LEFT_TEMPERATURE_SETPOINT' || k === '483:FRONT_RIGHT_TEMPERATURE_SETPOINT') {
    const side = name.includes('LEFT') ? 'LEFT' : 'RIGHT', lo = input('483:FRONT_' + side + '_MIN'),
          hi = input('483:FRONT_' + side + '_MAX');
    const offsets = Object.fromEntries(
        [-7, -6, -5, -4, -3, -2.5, -2, -1.5, -1, -.5, 0, .5, 1, 1.5, 2, 2.5, 3, 4, 5, 6, 7].map((x, n) => [n + 1, x]));
    return when(
        range(lo, 0, 1),
        when(
            range(hi, 0, 1),
            when(
                eq(lo, 1), when(eq(hi, 0), 'LO'),
                when(
                    eq(hi, 1), 'HI',
                    when(
                        eq(value, 0), 'Local',
                        when(
                            eq(value, 22), 'HI',
                            add(18, input('483:CENTER_TEMPERATURE_SETPOINT'), map(value, offsets))))))));
  }
  if (k.startsWith('720:') && name.includes('TEMP_SETPOINT')) return map(value, {0: 'Local', 22: 'HI'});
  if (k === '483:AIR_SPEED_LEVEL')
    return map(value, {
      0: 'Vitesse 1',
      1: 'Vitesse 2',
      2: 'Vitesse 3',
      3: 'Vitesse 4',
      4: 'Vitesse 5',
      5: 'Vitesse 6',
      6: 'Vitesse 7',
      7: 'Vitesse 8',
      15: 'Arrêt'
    });
  if (k === '483:COMPRESSOR_STATUS') return map(value, {0: 'Marche', 1: 'Arrêt'});
  if (k === '935:DISTANCE' || k === '935:TIME') return mul(value, map(input(k + '_SYMBOL'), {0: 1, 1: -1}));
  if (k === '268:VEHICLE_LOCK_STATE')
    return map(value, {1: 'Verrouillé', 2: 'Superverrouillé', 3: 'Déverrouillé', 4: 'Déverrouillage sélectif'});
  if (k === '296:GEAR_POSITION_TO_DISPLAY')
    return map(value, {
      0: 'P',
      1: 'R',
      2: 'N',
      3: 'D',
      4: '6e',
      5: '5e',
      6: '4e',
      7: '3e',
      8: '2e',
      9: '1re',
      11: 'Aucun rapport',
      12: '7e'
    });
  if (k === '296:GEARBOX_MODE')
    return map(
        value, {0: 'Automatique', 2: 'Auto + Sport', 4: 'Séquentiel', 5: 'Séquentiel + Sport', 6: 'Auto + Neige'});
  if (k === '424:ETAT_FONCT_LVV_RVV')
    return map(value, {
      0: 'Veille',
      1: 'Actif',
      2: 'Limitation en cours',
      3: 'Dépassement sans reprise',
      4: 'Dépassement avec reprise',
      6: 'Non activable',
      7: 'Défaut'
    });
  if (k === '424:CRUISE_CONTROL_SPEED') return when(eq(input('424:UNITE_CONSIGNE_LVV_RVV'), 0), value);
  if (k === '481:GENERAL_TPMS_STATUS')
    return map(value, {
      0: 'Surveillance indisponible',
      1: 'Surveillance indisponible',
      2: 'Pressions inadaptées à la charge',
      3: 'Pressions inadaptées à la vitesse',
      4: 'Surveillance en cours',
      7: 'OK'
    });
  if (k.startsWith('481:') && name.endsWith('WHEEL_STATUS'))
    return map(
        value, {1: 'Crevée', 2: 'Faiblement dégonflée', 4: 'Fortement dégonflée', 8: 'Non surveillée', 16: 'Normale'});
  if (k.startsWith('929:') && name.endsWith('TYRE_PRESSURE'))
    return when(
        {op: 'in', value: input('481:' + name.replace('TYRE_PRESSURE', 'WHEEL_STATUS')), values: [1, 2, 4, 16]}, value);
  if (k === '549:FREQUENCY' || k === '361:MANEUVER_PICTOGRAM_NUMBER') return map(value, {});
  if (k === '677:NAME') return {op: 'ascii', value: input(k)};
  if (k === '361:ARRIVAL_HOUR')
    return when(
        range(input('361:ARRIVAL_MINUTE'), 0, 59),
        join(
            [
              fmt(value, '', 0),
              when(
                  range(input('361:ARRIVAL_MINUTE'), 0, 9), join(['0', fmt(input('361:ARRIVAL_MINUTE'), '', 0)], ''),
                  fmt(input('361:ARRIVAL_MINUTE'), '', 0))
            ],
            ':'));
  if (k === '361:DISTANCE_TO_DESTINATION' || k === '361:DISTANCE_TO_NEXT_MANEUVER') {
    const dest = name.endsWith('DESTINATION'), u = input('535:DISTANCE_UNIT');
    const small = dest ? [10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 150, 200, 250, 300, 350, 400, 600, 800] :
                         [0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 150, 200, 250, 300, 350, 400, 600, 800];
    const km = dest ? [1.2, 1.4, 1.6, 1.8, 2.2, 2.4, 2.6, 2.8] :
                      [1, 1.2, 1.4, 1.6, 1.8, 2, 2.2, 2.4, 2.6, 2.8, 3, 4, 5, 6, 7, 8];
    const sm = map(value, Object.fromEntries(small.map((v, n) => [dest ? 10000 + n : n, v]))),
          lg = map(value, Object.fromEntries(km.map((v, n) => [dest ? 10018 + n : 19 + n, v])));
    return when(
        range(u, 0, 1),
        when(
            range(value, dest ? 10000 : 0, dest ? 10017 : 18), join([fmt(sm, '', 0), map(u, {0: 'm', 1: 'yd'})], ' '),
            join(
                [
                  fmt(when(range(value, dest ? 0 : 35, dest ? 9999 : 8190), dest ? value : add(value, -26), lg), '', 1),
                  map(u, {0: 'km', 1: 'miles'})
                ],
                ' ')));
  }
  if (k.startsWith('225:') && /^(FRONT|REAR)_(LEFT|MIDDLE|RIGHT)_STATUS$/.test(name)) {
    const state = input(name.startsWith('FRONT') ? '225:FRONT_STATUS' : '225:REAR_PARK_ASSIST_STATUS');
    return when(eq(input('225:AAS_DISPLAY_REQUEST'), 1), when(eq(state, 4), add(7, mul(value, -1))));
  }
  if (k.startsWith('296:') && name.includes('SEATBELT')) return map(value, {0: 'Pas de rappel', 1: 'Rappel ceinture'});
  if (k.startsWith('658:') && name.endsWith('SEATBELT_STATUS')) return map(value, {1: 'Ouverte', 2: 'Bouclée'});
  if (k === '737:AUTOMATIC_WIPING_STATUS') return map(value, {0: 'Fonction absente', 1: 'Inactif', 3: 'Actif'});
  if (k === '608:AUTOMATIC_REAR_WIPER_IN_REVERSE')
    return when(eq(input('608:INFORMATION_VALIDITY'), 0), map(value, {0: 'Désactivé', 1: 'Activé'}));
  if (['352', '416', '675'].includes(k.split(':')[0]))
    return when(
        eq(input('357:SRC_SEL'),
           k.startsWith('352:')     ? 2 :
               k.startsWith('416:') ? 3 :
                                      6),
        map(value, {0: 'Inactif', 1: 'Actif'}));
  if (numeric.test(name) || d.unit && d.unit !== 'frequency step') return value;
  const vs = Object.fromEntries(
      Object.entries(tables[k] || {})
          .filter(([n, v]) => !invalid.test(v) && !/initialisation|apprentissage|anti-pincement/i.test(v)));
  if (Object.keys(vs).length) return map(value, vs);
  if (d.min === 0 && d.max === 1) return map(value, {0: 'Inactif', 1: 'Actif'});
  return map(value, {});
}
function source(k) {
  const d = defs[k];
  if (!d) throw Error('Missing binding ' + k);
  const s = {
    key: 'dbc',
    dbc: hash,
    bus: 'Confort',
    signal: k,
    label: label(k),
    unit: d.unit || '',
    factor: 1,
    offset: 0,
    min: d.min,
    max: d.max,
    bounded: true
  };
  const e = expression(k);
  if (e !== raw) s.recipe = JSON.stringify(e);
  if (k === '545:AUTONOMY' || k === '545:TRIP_INSTANT_FUEL_CONSUMPTION') {
    s.guardSignal = k === '545:AUTONOMY' ? '545:CHECK_AUTONOMY' : '545:CHECK_CONSUMPTION';
    s.guardValue = 0;
  }
  if (k.startsWith('361:') && /DISTANCE_TO_|ARRIVAL_|MANEUVER_PICTOGRAM/.test(k)) {
    s.guardSignal = '361:NAVIGATION_STATUS';
    s.guardValue = 1;
  }
  if (k === '483:FRONT_LEFT_TEMPERATURE_SETPOINT' || k === '483:FRONT_RIGHT_TEMPERATURE_SETPOINT') s.unit = '°C';
  if (k === '421:VOLUME') {
    s.factor = 100 / 30;
    s.unit = '%';
  }
  if (k.startsWith('225:') && /^(FRONT|REAR)_(LEFT|MIDDLE|RIGHT)_STATUS$/.test(k.split(':')[1])) s.unit = 'barres';
  if (k === '535:LUMINOSITY') {
    s.factor = 100 / 15;
    s.unit = '%';
  }
  if (k === '361:ARRIVAL_HOUR') {
    s.min = 0;
    s.max = 23;
  }
  return s;
}
const hidden =
    /(?:CHECK_CONSUMPTION|CHECK_AUTONOMY|CENTER_TEMPERATURE_SETPOINT|FRONT_(?:LEFT|RIGHT)_(?:MIN|MAX)|DISTANCE_SYMBOL|TIME_SYMBOL|INFORMATION_VALIDITY|DISTANCE_UNIT|UNITE_CONSIGNE_LVV_RVV|ARRIVAL_MINUTE)$/;
function field(k) {
  return {source: source(k)};
}
function textExpression(s) {
  let e = s.recipe ? JSON.parse(s.recipe) : raw;
  const unit = s.unit && s.unit !== 'auto' ? ' ' + s.unit : '';
  if (e.op === 'raw')
    e = fmt(add(mul(raw, s.factor), s.offset), unit, Number.isInteger(s.factor) && s.unit !== 'bar' ? 0 : 1);
  return e;
}
function combine(a, b) {
  const s = {...a.source, label: a.source.label + ' / ' + b.source.label, unit: '', factor: 1, offset: 0};
  const replace = (e, k) => e && typeof e === 'object' ? Array.isArray(e) ? e.map(v => replace(v, k)) :
          e.op === 'raw'                                                  ? input(k) :
                           Object.fromEntries(Object.entries(e).map(([n, v]) => [n, replace(v, k)])) :
                                                         e;
  s.recipe = JSON.stringify(join([textExpression(a.source), replace(textExpression(b.source), b.source.signal)]));
  return {source: s};
}
function visibleFields(fields) {
  let list = fields.filter(k => !hidden.test(k) && k !== '225:AAS_DISPLAY_REQUEST').map(field);
  while (list.length > 24) list.splice(list.length - 2, 2, combine(list.at(-2), list.at(-1)));
  return list;
}
function panel(id, title, fields, n = 0) {
  const inputs = {};
  fields.forEach((f, i) => inputs['value' + (i + 1)] = f.source);
  return {
    id,
    type: 'portableValues',
    title,
    source: {key: ''},
    inputs,
    renderer: 'portable_panel',
    x: (n % 2) * 4,
    y: Math.floor(n / 2) * 2,
    w: 4,
    h: 2,
    unit: '',
    decimals: 1,
    autoPrecision: true,
    enabled: true,
    trigger: 'always',
    seconds: 3,
    priority: 50,
    position: 'top_right',
    min: 0,
    max: 100
  };
}
function openingPanel(id, title) {
  const i = panel(id, title, []);
  i.type = 'portableOpenings';
  i.h = 3;
  i.onText = 'Ouvert';
  i.offText = 'Fermé';
  Object
      .entries({
        frontLeft: 'FRONT_LEFT_DOOR_STATUS',
        frontRight: 'FRONT_RIGHT_DOOR_STATUS',
        rearLeft: 'REAR_LEFT_DOOR_STATUS',
        rearRight: 'REAR_RIGHT_DOOR_STATUS',
        trunk: 'TRUNK_STATUS_USER',
        bonnet: 'BONNET_STATUS',
        fuelCap: 'FUEL_CAP'
      })
      .forEach(([key, name]) => {
        const s = source('544:' + name);
        delete s.recipe;
        s.unit = '';
        i.inputs[key] = s;
      });
  return i;
}
const pages = [], widgets = [];
for (const sec of definition.pages) {
  const id = 'vehicle-' + sec.code.toLowerCase();
  pages.push({id, title: sec.title, family: sec.family, equipment: sec.equipment});
  if (sec.code === 'P09') {
    const i = openingPanel(id + '-openings', sec.title);
    i.page = id;
    i.w = 6;
    i.h = 5;
    widgets.push(i);
    const rear = panel(id + '-rear-window', 'Lunette arrière', [field('544:REAR_WINDOW_STATUS')]);
    rear.page = id;
    rear.x = 6;
    rear.w = 2;
    widgets.push(rear);
    continue;
  }
  const fields = visibleFields(sec.fields);
  for (let z = 0; z < fields.length; z += 6) {
    const item =
        panel(id + '-' + z, sec.title + (fields.length > 6 ? ' · ' + (z / 6 + 1) : ''), fields.slice(z, z + 6), z / 6);
    item.page = id;
    widgets.push(item);
  }
}
function leaf(k, op, values = []) {
  return {source: source(k), op, values};
}
const any = (...args) => ({any: args}), all = (...args) => ({all: args});
const overlays = [];
for (const sec of definition.overlays) {
  let fields = visibleFields(sec.fields);
  while (fields.length > 6) fields.splice(fields.length - 2, 2, combine(fields.at(-2), fields.at(-1)));
  const item = panel('vehicle-' + sec.code.toLowerCase(), sec.title, fields);
  if (sec.code === 'O01') Object.assign(item, openingPanel(item.id, sec.title, sec.fields));
  item.seconds = sec.seconds;
  item.priority = sec.priority;
  item.position = sec.position;
  let c;
  let change;
  switch (sec.code) {
    case 'O01':
      c = any(...sec.fields.map(k => leaf(k, 'eq', [1])));
      break;
    case 'O02':
    case 'O03':
      c =
          all(leaf('225:AAS_DISPLAY_REQUEST', 'eq', [1]),
              leaf(sec.code === 'O02' ? '225:FRONT_STATUS' : '225:REAR_PARK_ASSIST_STATUS', 'eq', [4]));
      break;
    case 'O04':
      change = sec.fields.filter(k => !k.startsWith('400:'));
      break;
    case 'O05':
      change = ['421:VOLUME', '357:MUTE'];
      break;
    case 'O06':
      c = leaf('296:LOW_FUEL', 'eq', [1]);
      break;
    case 'O07':
      c =
          any(leaf('481:GENERAL_TPMS_STATUS', 'in', [2, 3]),
              ...sec.fields.filter(k => k.endsWith('WHEEL_STATUS')).map(k => leaf(k, 'in', [1, 2, 4])));
      break;
    case 'O08':
      item.source = source(sec.fields[0]);
      item.trigger = 'below';
      item.threshold = 3;
      item.hysteresis = 2;
      break;
    case 'O09':
      c = any(leaf('360:COOLANT_TEMPERATURE_ALERT', 'eq', [1]), leaf('360:OIL_TEMPERATURE_ALERT', 'eq', [1]));
      break;
    case 'O10':
      c = leaf('360:OIL_PRESSURE_ALERT', 'eq', [1]);
      break;
    case 'O11':
      c = any(...sec.fields.filter(k => k.startsWith('296:')).map(k => leaf(k, 'eq', [1])));
      break;
    case 'O12':
      change = ['424:FONCT_ACT_LVV_RVV', '424:ETAT_FONCT_LVV_RVV', '424:CRUISE_CONTROL_SPEED'];
      break;
    case 'O13':
      change = ['296:GEAR_POSITION_TO_DISPLAY', '296:GEARBOX_MODE'];
      break;
    case 'O14':
      change = sec.fields;
      break;
    case 'O15':
      change = ['737:AUTOMATIC_WIPING_STATUS'];
      c = leaf(change[0], 'in', [1, 3]);
      break;
    case 'O16':
      c = leaf('935:ICON_STATUS_2', 'in', [1, 2]);
      break;
    case 'O17':
      change = sec.fields;
      c = leaf('268:VEHICLE_LOCK_STATE', 'in', [1, 2, 3, 4]);
      break;
    case 'O18':
      c = leaf('361:NAVIGATION_STATUS', 'eq', [1]);
      break;
    case 'O19':
      change = ['357:SRC_SEL'];
      break;
    case 'O20':
      change = ['296:PARKING_BRAKES'];
      break;
    default:
      c = leaf(sec.fields[0], 'known');
  }
  // Conditions compare raw physical codes, never enum display strings.
  const unrecipe = node => {
    if (node.source) {
      delete node.source.recipe;
      node.source.factor = 1;
      node.source.offset = 0;
    }
    if (node.any) node.any.forEach(unrecipe);
    if (node.all) node.all.forEach(unrecipe);
  };
  if (c) {
    unrecipe(c);
    item.condition = JSON.stringify(c);
  }
  if (change) {
    const s = source(change[0]);
    s.recipe = JSON.stringify({
      op: 'signature',
      args: change.map(k => {
        const x = source(k);
        return x.recipe ? JSON.parse(x.recipe.replaceAll('"op":"raw"', '"op":"input","signal":"' + k + '"')) : input(k);
      })
    });
    s.factor = 1;
    s.offset = 0;
    item.inputs.trigger = s;
    item.trigger = 'change';
  }
  overlays.push(item);
}
// Compose real instruments instead of turning every page into a list of values.
const shortLabels = {
  '246:MAIN_STATUS': 'Contact',
  '246:REVERSE_STATUS': 'Marche arrière',
  '353:FILTERED_FUEL_LEVEL': 'Carburant',
  '246:COOLANT_TEMPERATURE': 'Eau moteur',
  '353:ENGINE_OIL_TEMPERATURE': 'Huile moteur',
  '246:EXTERNAL_FILTERED_TEMPERATURE': 'Extérieur',
  '296:SIDELIGHTS': 'Position',
  '296:LOW_BEAM': 'Croisement',
  '296:FULL_BEAM': 'Route',
  '296:FRONT_FOG_LIGHTS': 'Antibrouillards AV',
  '296:REAR_FOG_LIGHTS': 'Antibrouillard AR',
  '296:LEFT_TURN': 'Clignotant gauche',
  '296:RIGHT_TURN': 'Clignotant droit',
  '658:SEATBELT_EQUIPPED_SEAT_COUNT': 'Places équipées',
  '296:FRONT_LEFT_SEATBELT': 'Rappel conducteur',
  '296:FRONT_RIGHT_SEATBELT': 'Rappel passager',
  '296:REAR_LEFT_SEATBELT': 'Rappel arrière gauche',
  '296:REAR_MIDDLE_SEATBELT': 'Rappel arrière centre',
  '296:REAR_SEATBELT_NOT_FASTENED': 'Rappel arrière',
  '929:SPARE_WHEEL_PRESSURE': 'Roue de secours',
  '481:GENERAL_TPMS_STATUS': 'Surveillance pneus',
  '400:CABIN_AIR_TEMPERATURE': 'Habitacle'
};
const colours = {
  blue: 0xff60a5fa,
  teal: 0xff38d9cf,
  amber: 0xfffbbf24,
  red: 0xfff87171,
  green: 0xff4ade80
};
Object.assign(shortLabels, {
  '673:MEAN_CONSUMPTION': 'Moyenne · parcours 1',
  '609:MEAN_CONSUMPTION': 'Moyenne · parcours 2',
  '673:TOTAL_DISTANCE': 'Distance · parcours 1',
  '609:TOTAL_DISTANCE': 'Distance · parcours 2',
  '481:FRONT_LEFT_WHEEL_STATUS': 'Pneu avant gauche',
  '481:FRONT_RIGHT_WHEEL_STATUS': 'Pneu avant droit'
});
const clone = x => JSON.parse(JSON.stringify(x));
function rawSource(k) {
  const s = source(k);
  delete s.recipe;
  s.factor = 1;
  s.offset = 0;
  return s;
}
function instrument(s, id) {
  s = clone(s);
  let kind = 'digital', on = 'Actif', off = 'Inactif', colour = 0;
  const name = s.signal.split(':')[1] || '', e = s.recipe ? JSON.parse(s.recipe) : null;
  if (e?.op === 'map' && e.value?.op === 'raw' && Object.keys(e.values).length === 2 && e.values[0] != null &&
      e.values[1] != null) {
    kind = 'led';
    on = String(e.values[1]);
    off = String(e.values[0]);
    s.min = Math.max(s.min, 0);
    s.max = Math.min(s.max, 1);
    delete s.recipe;
    colour = colours.teal;
  }
  if (name === 'SPEED' || name === 'RPM') {
    kind = 'dial';
    colour = name === 'SPEED' ? colours.teal : colours.blue;
  } else if (s.unit === 'barres') {
    kind = 'segments';
    colour = colours.amber;
  } else if (s.unit === '°C' && !name.includes('SETPOINT')) {
    kind = 'arc';
    colour = name.includes('EXTERNAL') ? colours.blue : colours.amber;
  } else if (s.unit === 'bar') {
    kind = 'arc';
    colour = colours.teal;
  } else if (s.signal === '545:TRIP_INSTANT_FUEL_CONSUMPTION') {
    kind = 'history';
    colour = colours.green;
  } else if (s.unit === '%' || name.includes('VOLUME') || name.includes('LUMINOSITY')) {
    kind = name.includes('FUEL') ? 'vertical' : 'bar';
    colour = colours.teal;
  } else if (name === 'AUTONOMY') {
    kind = 'arc';
    colour = colours.green;
  }
  if (/ALERT|SEATBELT|WARNING/.test(name) && kind === 'led') colour = colours.red;
  const min = Math.min(s.min * s.factor + s.offset, s.max * s.factor + s.offset),
        max = Math.max(s.min * s.factor + s.offset, s.max * s.factor + s.offset);
  const decimals = s.unit === '°C' || s.unit === 'bar' || /L\/100/.test(s.unit) ? 1 : 0;
  return {
    id,
    type: kind,
    renderer: kind,
    title: shortLabels[s.signal] || s.label,
    source: s,
    inputs: {},
    unit: name === 'RPM' ? 'tr/min' : s.unit || '',
    min: Number.isFinite(min) ? min : 0,
    max: Number.isFinite(max) && max > min ? max : min + 1,
    x: 0,
    y: 0,
    w: 2,
    h: 2,
    decimals,
    autoPrecision: false,
    color: colour | 0,
    onText: on,
    offText: off,
    enabled: true,
    trigger: 'always',
    seconds: 3,
    priority: 50,
    position: 'top_right'
  };
}
function composite(id, type, title, bindings) {
  const i = panel(id, title, []);
  i.type = type;
  i.renderer = 'vehicle_panel';
  i.inputs = {};
  for (const [key, signal] of Object.entries(bindings)) i.inputs[key] = rawSource(signal);
  return i;
}
const climateBindings = {
  center: '483:CENTER_TEMPERATURE_SETPOINT',
  leftCode: '483:FRONT_LEFT_TEMPERATURE_SETPOINT',
  rightCode: '483:FRONT_RIGHT_TEMPERATURE_SETPOINT',
  leftMin: '483:FRONT_LEFT_MIN',
  leftMax: '483:FRONT_LEFT_MAX',
  rightMin: '483:FRONT_RIGHT_MIN',
  rightMax: '483:FRONT_RIGHT_MAX',
  fan: '483:AIR_SPEED_LEVEL',
  auto: '483:AC_AUTOMATIC_MODE_STATUS',
  dual: '483:AC_DUAL_MODE',
  recirc: '483:AIR_RECYCLING_STATUS',
  compressor: '483:COMPRESSOR_STATUS',
  visibility: '483:VISIBILITY_MODE_STATUS',
  rearHeated: '483:REAR_WINDOW_HEATING_STATUS',
  leftDistribution: '483:FRONT_LEFT_AIRFLOW_DISTRIBUTION',
  rightDistribution: '483:FRONT_RIGHT_AIRFLOW_DISTRIBUTION'
};
function onPage(i, page, x, y, w, h) {
  return Object.assign(i, {page, x, y, w, h});
}
const visualWidgets = [];
for (const page of pages) {
  const original = widgets.filter(i => i.page === page.id),
        fields = original.flatMap(i => Object.values(i.inputs || {}));
  const put = (i, x, y, w, h) => visualWidgets.push(onPage(i, page.id, x, y, w, h));
  if (page.id === 'vehicle-p04') {
    put(openingPanel(page.id + '-openings', 'Ouvrants'), 0, 0, 4, 3);
    put(composite(page.id + '-climate', 'dualClimate', 'Climatisation', climateBindings), 4, 0, 4, 3);
    for (const [side, x] of [['FRONT', 0], ['REAR', 4]]) {
      const sources = ['LEFT', 'MIDDLE', 'RIGHT'].map((position, n) => {
        const s = source('225:' + side + '_' + position + '_STATUS');
        s.label = ['Gauche', 'Centre', 'Droite'][n];
        return {source: s};
      });
      const status = source(side === 'FRONT' ? '225:FRONT_STATUS' : '225:REAR_PARK_ASSIST_STATUS');
      status.label = 'État';
      sources.push({source: status});
      if (side === 'REAR') {
        const reverse = source('246:REVERSE_STATUS');
        reverse.label = 'Marche arrière';
        sources.push({source: reverse});
      }
      put(panel(
              page.id + '-parking-' + side.toLowerCase(),
              side === 'FRONT' ? 'Stationnement avant' : 'Stationnement arrière', sources),
          x, 3, 4, 2);
    }
    continue;
  }
  if (page.id === 'vehicle-p09') {
    visualWidgets.push(...original);
    continue;
  }
  if (page.id === 'vehicle-p10') {
    put(composite(page.id + '-lights', 'exteriorLights', 'Eclairage', {
          sidelights: '296:SIDELIGHTS',
          lowBeam: '296:LOW_BEAM',
          fullBeam: '296:FULL_BEAM',
          frontFog: '296:FRONT_FOG_LIGHTS',
          rearFog: '296:REAR_FOG_LIGHTS',
          leftTurn: '296:LEFT_TURN',
          rightTurn: '296:RIGHT_TURN'
        }),
        0, 0, 6, 5);
    put(instrument(source('246:BLINKERS_STATUS'), page.id + '-indicators'), 6, 0, 2, 2);
    continue;
  }
  if (page.id === 'vehicle-p11') {
    const belts = composite(page.id + '-belts', 'seatbelts', 'Ceintures', {
      frontLeft: '658:DRIVER_SEATBELT_STATUS',
      frontRight: '658:FRONT_PASSENGER_SEATBELT_STATUS',
      rearLeft: '658:REAR_ROW2_LEFT_SEATBELT_STATUS',
      rearCenter: '658:REAR_ROW2_CENTER_SEATBELT_STATUS',
      rearRight: '658:REAR_ROW2_RIGHT_SEATBELT_STATUS'
    });
    Object.assign(
        belts, {type: 'portableSeatbelts', renderer: 'portable_panel', onText: 'Ouverte', offText: 'Bouclée'});
    for (const s of Object.values(belts.inputs)) Object.assign(s, {min: 1, max: 2, factor: -1, offset: 2});
    put(belts, 0, 0, 6, 5);
    const extra = fields.filter(s => !Object.values(belts.inputs).some(b => b.signal === s.signal));
    put(panel(page.id + '-reminders', 'Rappels et places', extra.map(s => ({source: s}))), 6, 0, 2, 5);
    continue;
  }
  if (page.id === 'vehicle-p21') {
    put(composite(page.id + '-climate', 'dualClimate', 'Climatisation', climateBindings), 0, 0, 6, 5);
    const extra = fields.filter(s => !Object.values(climateBindings).includes(s.signal));
    extra.forEach((s, n) => put(instrument(s, page.id + '-extra-' + n), 6, n * 2, 2, 2));
    continue;
  }
  if (page.id === 'vehicle-p25') {
    const tyres = panel(page.id + '-tyres', 'Pneumatiques', []);
    tyres.type = 'portableTyres';
    ['frontLeft', 'frontRight', 'rearLeft', 'rearRight'].forEach((key, n) => tyres.inputs[key] = {
      ...fields[n],
      label: ['Avant gauche', 'Avant droit', 'Arrière gauche', 'Arrière droit'][n]
    });
    put(tyres, 0, 0, 6, 5);
    fields.slice(4).forEach(
        (s, n) => put(instrument(s, page.id + '-extra-' + n), 6, n === 0 ? 0 : n + 1, 2, n === 0 ? 2 : 1));
    continue;
  }
  if (page.id === 'vehicle-p26') {
    const radar = instrument(rawSource('246:REVERSE_STATUS'), page.id + '-radar');
    radar.type = 'radar';
    radar.renderer = 'radar';
    radar.title = 'Aide au stationnement';
    radar.source = {key: ''};
    radar.inputs = {reverse: rawSource('246:REVERSE_STATUS')};
    Object
        .entries({
          frontLeft: 'FRONT_LEFT_STATUS',
          frontCenter: 'FRONT_MIDDLE_STATUS',
          frontRight: 'FRONT_RIGHT_STATUS',
          rearLeft: 'REAR_LEFT_STATUS',
          rearCenter: 'REAR_MIDDLE_STATUS',
          rearRight: 'REAR_RIGHT_STATUS'
        })
        .forEach(([key, name]) => radar.inputs[key] = source('225:' + name));
    put(radar, 0, 0, 8, 5);
    continue;
  }
  if (fields.length > 16) {
    original.forEach(i => visualWidgets.push(i));
    continue;
  }
  const n = fields.length, cols = n <= 4 ? 2 : 4, rows = Math.ceil(n / cols),
        heights = rows === 1 ? [5] :
      rows === 2             ? [3, 2] :
      rows === 3             ? [2, 2, 1] :
                               [2, 1, 1, 1];
  fields.forEach((s, index) => {
    const row = Math.floor(index / cols), column = index % cols, count = Math.min(cols, n - row * cols),
          cell = Math.floor(8 / count), extra = 8 - count * cell;
    put(instrument(s, page.id + '-instrument-' + index), column * cell + Math.min(column, extra),
        heights.slice(0, row).reduce((a, b) => a + b, 0), cell + (column < extra ? 1 : 0), heights[row]);
  });
}
// Compact one-measure overlays can use the same visual instruments without losing rules.
for (let n = 0; n < overlays.length; n++) {
  const item = overlays[n], fields = Object.entries(item.inputs).filter(([key]) => key !== 'trigger');
  if (['vehicle-o21', 'vehicle-o22', 'vehicle-o23', 'vehicle-o24'].includes(item.id) && fields.length === 1) {
    const next = instrument(fields[0][1], item.id);
    Object.assign(next, {
      title: item.title,
      trigger: item.trigger,
      condition: item.condition || '',
      hysteresis: item.hysteresis || 0,
      priority: item.priority,
      position: item.position,
      seconds: item.seconds,
      w: 3,
      h: 2
    });
    if (item.inputs.trigger) next.inputs.trigger = item.inputs.trigger;
    overlays[n] = next;
  }
}
const output = {
  format: 'CANorama.dashboard',
  version: 3,
  columns: 8,
  rows: 5,
  name: 'Tableau de bord véhicule',
  description:
      '38 pages et 24 overlays au choix. Associations candidates selon équipement, à vérifier sur le véhicule. Aucune valeur de démonstration ; sources et conversions modifiables par instance.',
  vehicle: {car: 'B5', version: 'c4', bus: 'LS.CONF', revision: '67f7581e7622410efdbb29c7eda3b86982b9b450'},
  dbc: {sha256: hash, label: 'B5/c4 · AEE2004.full'},
  pages,
  selectedPage: pages[0].id,
  widgets: visualWidgets,
  overlays,
  overlayPositions: {}
};
if (pages.length !== 38 || overlays.length !== 24)
  throw Error('Incomplete model ' + pages.length + '/' + overlays.length);
await fs.writeFile(
    path.join(root, 'android/app/assets/dashboard-presets/vehicle-dashboard.json'),
    JSON.stringify(output, null, 2) + '\n');
console.log(
    'Generated ' + pages.length + ' pages, ' + visualWidgets.length + ' widgets, ' + overlays.length + ' overlays');
