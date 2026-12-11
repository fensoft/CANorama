"""Local, read-only proposal validation and representative dashboard previews."""
import copy
import hashlib
import html
import json
import re
from pathlib import Path

from .dashboard_backups import document_sections

CATALOGUE = json.loads(Path(__file__).with_name('dashboard_catalog.json').read_text(encoding='utf-8'))
TYPES = {item['id']: item for item in CATALOGUE['widgets']}
LIMITATIONS = ['No data saved. Representative preview is not actual Android rendering.',
    'Recipe syntax and dependencies are checked, not evaluated. Live availability, permissions, vehicle semantics, text metrics and Android migration behavior are not verified.',
    'Unknown runtime sources and obsolete widget types are rejected conservatively. Missing panel inputs remain unknown, not invented.']


def finite(value):
    return type(value) in (int, float) and -1.7976931348623157e308 <= value <= 1.7976931348623157e308


def require(value, message):
    if not value:
        raise ValueError(message)


def text_field(obj, key, limit, default=''):
    value = obj.get(key, default)
    require(isinstance(value, str) and len(value.encode('utf-16-le')) // 2 <= limit, 'invalid text: ' + key)
    return value


def number(obj, key, default=0):
    value = obj.get(key, default)
    require(finite(value), 'invalid finite number: ' + key)
    return value


def bounded_json(value, max_depth=48, max_nodes=100000):
    """Bound unknown fields too, before serialization or recursive validators."""
    pending = [(value, 0)]
    count = 0
    while pending:
        node, depth = pending.pop()
        count += 1
        require(depth <= max_depth and count <= max_nodes, 'JSON complexity limit exceeded')
        if isinstance(node, dict):
            require(all(isinstance(k, str) for k in node), 'JSON keys must be strings')
            pending.extend((v, depth + 1) for v in node.values())
        elif isinstance(node, list):
            pending.extend((v, depth + 1) for v in node)
        else:
            require(node is None or type(node) in (str, bool) or finite(node), 'invalid JSON value or non-finite number')


def strict_json(encoded):
    def pairs(items):
        result = {}
        for key, value in items:
            require(key not in result, 'duplicate JSON key')
            result[key] = value
        return result
    root = json.loads(encoded, object_pairs_hook=pairs)
    bounded_json(root, 32, 2048)
    require(isinstance(root, dict), 'expression must be an object')
    return root


def recipe(encoded, signals, dbc_source):
    if not encoded:
        return
    root = strict_json(encoded)
    count = 0
    def visit(node, depth):
        nonlocal count
        count += 1
        require(depth <= 24 and count <= 512, 'recipe complexity limit exceeded')
        if node is None or type(node) is bool or finite(node):
            return
        if isinstance(node, str):
            require(len(node.encode('utf-16-le')) // 2 <= 512, 'recipe text too long')
            return
        require(isinstance(node, dict), 'recipe expression must be an object or scalar')
        op = node.get('op')
        require(op in ('raw', 'input', 'map', 'add', 'mul', 'if', 'eq', 'in', 'range', 'format', 'join', 'ascii', 'signature'), 'unknown recipe operator')
        if op == 'raw':
            return
        if op == 'input':
            signal = node.get('signal')
            require(isinstance(signal, str) and re.fullmatch(r'[0-9]+:[A-Za-z0-9_]+', signal), 'invalid recipe dependency')
            require(dbc_source and signal in signals, 'unknown recipe dependency or missing DBC context')
            low, high = number(node, 'min', -1.7976931348623157e308), number(node, 'max', 1.7976931348623157e308)
            require(low <= high, 'inverted dependency bounds')
        elif op in ('add', 'mul', 'join', 'signature'):
            args = node.get('args')
            require(isinstance(args, list) and len(args) <= 32, 'invalid recipe args')
            for arg in args:
                visit(arg, depth + 1)
        elif op == 'if':
            require('test' in node and 'yes' in node, 'missing recipe branch')
            for key in ('test', 'yes', 'no'):
                visit(node.get(key), depth + 1)
        else:
            require('value' in node, 'missing recipe value')
            visit(node['value'], depth + 1)
            if op == 'map':
                values = node.get('values')
                require(isinstance(values, dict) and len(values) <= 256, 'invalid recipe map')
                for key, value in values.items():
                    require(finite(float(key)), 'invalid recipe map code')
                    visit(value, depth + 1)
            elif op == 'eq':
                require('expected' in node, 'missing recipe expected value')
                visit(node['expected'], depth + 1)
            elif op == 'in':
                values = node.get('values')
                require(isinstance(values, list) and len(values) <= 256, 'invalid recipe set')
                for value in values:
                    visit(value, depth + 1)
            elif op == 'range':
                require('min' in node and 'max' in node and number(node, 'min') <= number(node, 'max'), 'invalid recipe range')
            elif op == 'format':
                precision = number(node, 'decimals', 1)
                require(precision == int(precision) and 0 <= precision <= 6, 'invalid recipe precision')
        for key in ('separator', 'suffix'):
            if key in node:
                text_field(node, key, 512)
    visit(root, 0)


def source_check(source, reference, signals, bus, warnings, location, required=False):
    require(isinstance(source, dict), 'expected a source object')
    limits = {'key': 128, 'label': 512, 'unit': 128, 'signal': 256, 'guardSignal': 256,
              'dbc': 128, 'bus': 64, 'recipe': 8192}
    for key, limit in limits.items():
        text_field(source, key, limit)
    key = source.get('key', '')
    require(not required or key, 'explicit source required')
    for field in ('factor', 'offset', 'min', 'max', 'guardValue'):
        number(source, field, 1 if field == 'factor' else 7 if field == 'max' else 0)
    require('bounded' not in source or type(source['bounded']) is bool, 'bounded must be boolean')
    if source.get('bounded'):
        require(number(source, 'min') <= number(source, 'max', 7), 'inverted source bounds')
    guard = source.get('guardSignal', '')
    require(not guard or key == 'dbc', 'guard signal requires DBC source')
    if key == 'dbc':
        require(source.get('dbc') == reference['sha256'], 'fingerprint does not match the exact exported DBC')
        require(source.get('bus') in ('Confort', 'Chargeur CD') and source.get('bus') == bus,
                'bus mismatch or unsupported Android bus; no inferred mapping')
        require(source.get('signal', '') in signals, 'unknown signal')
        require(not guard or guard in signals, 'unknown guard signal')
    else:
        require(key in CATALOGUE['runtime_sources'], 'unknown runtime source')
        if key:
            warnings.append(location + ': runtime source availability is not verified')
    recipe(source.get('recipe', ''), signals, key == 'dbc')


def condition_check(encoded, check_source):
    if not encoded:
        return
    root = strict_json(encoded)
    def visit(node, depth):
        require(isinstance(node, dict) and depth <= 8, 'invalid condition node/depth')
        if 'any' in node or 'all' in node:
            children = node.get('any' if 'any' in node else 'all')
            require(len(node) == 1 and isinstance(children, list) and 1 <= len(children) <= 32, 'invalid condition group')
            for child in children:
                visit(child, depth + 1)
        else:
            op = node.get('op')
            require(op in ('known', 'in', 'eq', 'lt', 'gt'), 'invalid condition operator')
            if op != 'known':
                values = node.get('values')
                require(isinstance(values, list) and 1 <= len(values) <= 64 and
                        (op == 'in' or len(values) == 1) and all(finite(v) for v in values), 'invalid condition values')
            check_source(node.get('source'), True)
    visit(root, 0)


def validate_dashboard(editor, args):
    project, exported = editor.project(args.project_id, args.revision)
    definition = project['definition']
    reference = {key: project[key] for key in ('id', 'revision', 'created_at')} | {
        'sha256': hashlib.sha256(exported.encode('utf-8')).hexdigest(),
        **{key: definition[key] for key in ('title', 'bus', 'source', 'confidence')}}
    errors, warnings = [], list(LIMITATIONS)
    def result():
        return {'valid': not errors, 'errors': errors[:200], 'warnings': list(dict.fromkeys(warnings))[:200], 'dbc': reference}
    try:
        bounded_json(args.document)
        require(isinstance(args.document, dict), 'dashboard must be an object')
        document = copy.deepcopy(args.document)
        # Android decodes missing dimensions using catalogue defaults, not 1x1.
        for section in ('widgets', 'overlays'):
            for item in document.get(section, []) if isinstance(document.get(section), list) else []:
                if isinstance(item, dict) and isinstance(item.get('type'), str) and item['type'] in TYPES:
                    kind = TYPES[item['type']]
                    item.setdefault('w', kind['w']); item.setdefault('h', kind['h'])
        document_sections(json.dumps(document, allow_nan=False))
    except (ValueError, TypeError, UnicodeError, RecursionError, OverflowError):
        errors.append('Invalid dashboard layout, JSON complexity, or sections')
        return result()
    signals = {str(message['frame_id'] | (0x80000000 if message['extended'] else 0)) + ':' + signal['name']
               for message in definition['messages'] for signal in message['signals']}
    pages = document.get('pages', []) if document['version'] >= 2 else []
    if len(pages) > CATALOGUE['max_pages']:
        warnings.append('More than 64 pages: Android recovery import may work, but active page creation is capped at 64')
    for page in pages:
        try:
            require(text_field(page, 'title', 60).strip(), 'page title must not be blank')
            text_field(page, 'id', 128)
        except (ValueError, UnicodeError) as error:
            errors.append('pages: ' + str(error))
    for section in ('widgets', 'overlays'):
        for item in document[section]:
            location = section + '/' + item['id']
            try:
                kind = TYPES.get(item['type'])
                require(kind is not None, 'unsupported widget type')
                renderer = text_field(item, 'renderer', 64, kind['renderer'])
                require(renderer in {t['renderer'] for t in TYPES.values()}, 'unsupported renderer')
                for panel in ('vehicle_panel', 'portable_panel'):
                    require((kind['renderer'] == panel) == (renderer == panel), 'renderer incompatible with panel type')
                for key, limit in (('title', 512), ('unit', 128), ('onText', 512), ('offText', 512), ('page', 128)):
                    text_field(item, key, limit)
                for key, low, high in (('doors', 3, 5), ('decimals', -6, 6), ('seconds', 1, 120),
                        ('size', 50, 200), ('priority', 0, 100), ('color', -2147483648, 2147483647)):
                    if key in item:
                        value = number(item, key)
                        require(value == int(value) and low <= value <= high, 'out of range integer: ' + key)
                require(item.get('doors', 5) != 4, 'unsupported doors value')
                for key in ('enabled', 'autoPrecision'):
                    require(key not in item or type(item[key]) is bool, 'invalid boolean: ' + key)
                require(number(item, 'max', kind['max']) > number(item, 'min', kind['min']), 'invalid gauge range')
                number(item, 'threshold')
                require(number(item, 'hysteresis') >= 0, 'negative hysteresis')
                require(item.get('levelMode', 'direct') in ('direct', 'percent'), 'invalid level mode')
                require(item.get('trigger', 'always') in CATALOGUE['triggers'], 'invalid trigger')
                require(item.get('position', 'top_right') in CATALOGUE['positions'], 'invalid position')
                def check_source(source, required=False):
                    # Shortcut source keys are action labels, not measurements.
                    if renderer == 'shortcut' and source is item.get('source') and isinstance(source, dict) and source.get('key') == kind['key']:
                        source = source | {'key': ''}
                    source_check(source, reference, signals, definition['bus'], warnings, location, required)
                instrument = renderer in ('digital', 'dial', 'arc', 'segments', 'bar', 'vertical', 'history', 'led', 'condition', 'minmax')
                if 'source' in item:
                    check_source(item['source'], instrument)
                elif instrument and not kind['key']:
                    raise ValueError('explicit source required')
                elif kind['key'] and renderer != 'shortcut':
                    warnings.append(location + ': implicit runtime source availability is not verified')
                inputs = item.get('inputs', {})
                require(isinstance(inputs, dict) and len(inputs) <= 16, 'inputs must be an object with at most 16 entries')
                for key, source in inputs.items():
                    require(len(key.encode('utf-16-le')) // 2 <= 64, 'input key too long')
                    if 'input_keys' in kind:
                        require(key in kind['input_keys'] or (renderer == 'portable_panel' and key == 'trigger'), 'unknown panel input: ' + key)
                    check_source(source)
                if 'input_keys' in kind:
                    missing = [k for k in kind['input_keys'] if k not in inputs or not inputs[k].get('key')]
                    if missing:
                        warnings.append(location + ': missing panel inputs: ' + ', '.join(missing))
                    if 'inputs' not in item and renderer == 'vehicle_panel':
                        errors.append(location + ': explicit panel inputs required to avoid unverified built-in C4 DBC defaults')
                condition_check(text_field(item, 'condition', 16384), check_source)
            except (ValueError, TypeError, KeyError, UnicodeError, RecursionError, OverflowError) as error:
                errors.append(location + ': ' + str(error))
    for favorite in document.get('favoriteSignals', []):
        try:
            source_check(favorite | {'key': 'dbc'}, reference, signals, definition['bus'], warnings, 'favoriteSignals')
        except (ValueError, TypeError, UnicodeError) as error:
            errors.append('favoriteSignals: ' + str(error))
    return result()


def preview_dashboard(editor, args):
    width = getattr(args, 'width', 960)
    require(type(width) is int and 320 <= width <= 1600, 'preview width must be an integer from 320 to 1600')
    validation = validate_dashboard(editor, args)
    height = round(width * 5 / 8) + 60
    result = {'svg': None, 'mime_type': 'image/svg+xml', 'representative': True, 'width': width,
              'height': height, 'page_id': None, 'validation': validation, 'warnings': validation['warnings'],
              'overlay_summary': []}
    if not validation['valid']:
        return result
    document = args.document
    pages = [p['id'] for p in document.get('pages', [])] if document['version'] >= 2 else ['home']
    page_id = getattr(args, 'page_id', None) or document.get('selectedPage', 'home')
    if page_id not in pages:
        validation['valid'] = False
        validation['errors'].append('Unknown preview page_id')
        return result
    result['page_id'] = page_id
    parts = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
        '<title>Representative dashboard preview</title><desc>Representative preview, not actual Android rendering. No live values.</desc>',
        f'<rect width="{width}" height="{height}" fill="#0c1422"/>',
        '<text x="12" y="23" fill="#d5e6ff" font-size="14">Representative preview — not actual Android rendering</text>']
    unit = width / 8
    def label(value, limit=72):
        # XML 1.0 disallows control characters even when escaped.
        return html.escape(''.join(c for c in value[:limit] if c in '\t\n\r' or
            32 <= ord(c) <= 0xd7ff or 0xe000 <= ord(c) <= 0xfffd or 0x10000 <= ord(c) <= 0x10ffff), quote=True)
    for item in document['widgets']:
        if item.get('page', 'home') != page_id:
            continue
        kind = TYPES[item['type']]
        x, y = item.get('x', 0) * unit + 4, item.get('y', 0) * unit + 44
        w, h = item.get('w', kind['w']) * unit - 8, item.get('h', kind['h']) * unit - 8
        parts.append(f'<g><rect x="{x:g}" y="{y:g}" width="{w:g}" height="{h:g}" rx="9" fill="#19283e" stroke="#54718e"/>')
        title_limit = max(1, int((w - 16) / 8))
        parts.append(f'<text x="{x + 8:g}" y="{y + min(22, h - 4):g}" fill="#e2ecfa" font-size="12">{label(item.get("title", kind["name"]), title_limit)}</text>')
        if h >= 50:
            parts.append(f'<text x="{x + 8:g}" y="{y + 44:g}" fill="#81bdec" font-size="11">{label(item.get("renderer", kind["renderer"]), title_limit)} · —</text>')
        # Empty outlines communicate presentation without inventing sample values.
        renderer = item.get('renderer', kind['renderer'])
        stroke = f'data-schematic="{renderer}" fill="none" stroke="#6688aa" stroke-width="2"'
        left, top, right, bottom = x + 12, y + 56, x + w - 12, y + h - 12
        if bottom > top and right > left:
            mid = (left + right) / 2
            cy = (top + bottom) / 2
            radius = min(right - left, bottom - top) / 2.5
            if renderer in ('dial', 'led'):
                parts.append(f'<circle cx="{mid:g}" cy="{cy:g}" r="{radius:g}" {stroke}/>')
                if renderer == 'dial':
                    parts.append(f'<circle cx="{mid:g}" cy="{cy:g}" r="2" fill="#6688aa"/>')
            elif renderer == 'arc':
                parts.append(f'<path d="M {mid-radius:g} {cy:g} A {radius:g} {radius:g} 0 0 1 {mid+radius:g} {cy:g}" {stroke}/>')
            elif renderer in ('bar', 'vertical'):
                bw = right - left if renderer == 'bar' else min(24, right - left)
                bh = min(20, bottom - top) if renderer == 'bar' else bottom - top
                parts.append(f'<rect x="{mid-bw/2:g}" y="{cy-bh/2:g}" width="{bw:g}" height="{bh:g}" rx="4" {stroke}/>')
            elif renderer == 'segments':
                step = (right - left) / 8
                for segment in range(8):
                    parts.append(f'<rect x="{left+segment*step:g}" y="{cy-8:g}" width="{max(1,step-4):g}" height="16" {stroke}/>')
            elif renderer == 'history':
                parts.append(f'<path d="M {left:g} {top:g} V {bottom:g} H {right:g}" {stroke}/>')
            elif renderer in ('vehicle_panel', 'portable_panel'):
                for row in range(min(4, int((bottom-top)/22))):
                    yy = top + row * 22
                    parts.append(f'<line x1="{left:g}" y1="{yy:g}" x2="{right:g}" y2="{yy:g}" stroke="#344b65"/>')
                    keys = kind.get('input_keys', [])
                    if row < len(keys):
                        parts.append(f'<text x="{left:g}" y="{yy+16:g}" fill="#91a8bf" font-size="10">{label(keys[row], title_limit)}: —</text>')
        parts.append('</g>')
    if document['overlays']:
        result['warnings'] = [*result['warnings'], 'Floating overlays are summarized but not placed or trigger-evaluated in this grid preview. Gauge needles, fills, LED state and history traces are intentionally absent: no live values.']
        positions = document.get('overlayPositions', {})
        result['overlay_summary'] = [{'id': item['id'],
            'anchor': positions.get(item['id'], {}).get('anchor', item.get('position', 'top_right')),
            'x': positions.get(item['id'], {}).get('x', 0), 'y': positions.get(item['id'], {}).get('y', 0),
            'trigger': item.get('trigger', 'change' if item['type'] in ('volume', 'brightness') else 'reverse' if item['type'] == 'radar' else 'above' if item['type'] == 'alarm' else 'always'),
            'enabled': item.get('enabled', True), 'size_percent': item.get('size', 100)} for item in document['overlays']]
    parts.append('</svg>')
    result['svg'] = ''.join(parts)
    return result
