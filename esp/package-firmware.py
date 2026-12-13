"""Validate and package app-only ESP32-C5 firmware. Never flashes hardware."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import struct
import zipfile

PROFILES = {'c5-v0.1': (1, 99, [1]), 'c5-v1.x': (100, 199, [100, 102])}
APP_OFFSET, APP_SIZE, FLASH_SIZE = 0x10000, 0x1f0000, 0x1000000
# Canonical existing table sector: four entries, IDF MD5 record, then erased padding.
# This is layout identity, not a separately shipped/flashable partition image.
PARTITIONS = [(1, 2, 0x9000, 0x6000, 'nvs', 0), (1, 1, 0xf000, 0x1000, 'phy_init', 0),
              (0, 0, APP_OFFSET, APP_SIZE, 'factory', 0), (1, 0x83, 0x200000, 0xe00000, 'storage', 0)]
RECOVERY_PARTITIONS = [(1, 2, 0x11000, 0x6000, 'nvs', 0), (1, 1, 0x17000, 0x1000, 'phy_init', 0),
                       (0, 0, 0x20000, 0x1e0000, 'factory', 0), PARTITIONS[3]]

def layout_for(offset, size):
    if (offset,size)==(APP_OFFSET,APP_SIZE): return 'legacy'
    if (offset,size)==(0x20000,0x1e0000): return 'recovery'
    raise ValueError('Unsupported layout')

def canonical_table(layout='legacy'):
    require(layout in ('legacy','recovery'), 'Unsupported layout')
    entries = b''.join(struct.pack('<HBBII16sI', 0x50aa, typ, sub, offset, size, label.encode('ascii'), flags)
                       for typ, sub, offset, size, label, flags in (PARTITIONS if layout=='legacy' else RECOVERY_PARTITIONS))
    return (entries + b'\xeb\xeb' + b'\xff' * 14 + hashlib.md5(entries).digest()).ljust(4096, b'\xff')

def require(condition, message):
    if not condition:
        raise ValueError(message)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def text(data):
    return data.split(b'\0', 1)[0].decode('utf-8')

def prepare_output(output, allowed):
    output = Path(output)
    if output.exists():
        require(all(p.is_file() and p.name in allowed for p in output.iterdir()),
                'Output contains unexpected/stale assets; use a dedicated app-only bundle directory')
    output.mkdir(parents=True, exist_ok=True)
    return output

def validate_esp_image(image, profile, maximum_bytes=APP_SIZE):
    minimum, maximum, revisions = PROFILES[profile]
    require(288 <= len(image) <= maximum_bytes, 'ESP image size outside partition')
    require(image[0] == 0xe9 and 1 <= image[1] <= 16, 'Invalid ESP image header')
    require(image[3] >> 4 == 4, 'Image must target 16 MiB flash')
    require(struct.unpack_from('<H', image, 12)[0] == 23, 'Image is not ESP32-C5')
    require(struct.unpack_from('<HH', image, 15) == (minimum, maximum), 'Image revision range does not match profile')
    require(image[23] in (0, 1), 'Invalid image hash flag')
    cursor, checksum = 24, 0xef
    for _ in range(image[1]):
        require(cursor + 8 <= len(image), 'Truncated segment header')
        address, size = struct.unpack_from('<II', image, cursor)
        cursor += 8
        require(size <= APP_SIZE and cursor + size <= len(image), 'Truncated segment')
        for value in image[cursor:cursor + size]:
            checksum ^= value
        cursor += size
    checksum_at = cursor | 15
    require(checksum_at < len(image) and image[checksum_at] == checksum, 'Image checksum mismatch')
    end = checksum_at + 1
    if image[23]:
        require(image[end:end + 32] == hashlib.sha256(image[:end]).digest(), 'Image appended SHA256 mismatch')
        end += 32
    require(end == len(image), 'Unexpected bytes after app image (signed images unsupported)')

def inspect_image(image, profile):
    validate_esp_image(image,profile)
    require(struct.unpack_from('<I', image, 32)[0] == 0xabcd5432, 'Missing app descriptor')
    version, project = text(image[48:80]), text(image[80:112])
    require(project == 'RT3_CAN_bridge' and version, 'Unexpected application descriptor')
    elf_sha = image[176:208].hex()
    require(any(image[176:208]), 'Missing app descriptor ELF digest')
    return version, elf_sha

def describe(build, profile):
    build = Path(build)
    minimum, maximum, revisions = PROFILES[profile]
    image = (build / 'RT3_CAN_bridge.bin').read_bytes()
    version, elf_sha = inspect_image(image, profile)
    description = json.loads((build / 'project_description.json').read_text())
    require(description['target'] == 'esp32c5' and description['project_version'] == version,
            'Project metadata differs from app descriptor')
    require((int(description['min_rev']), int(description['max_rev'])) == (minimum, maximum),
            'Project revision metadata differs')
    config = (build / 'sdkconfig').read_text()
    settings=set(config.splitlines())
    passive='CONFIG_CAN_LISTEN_ONLY=y' in settings
    if not passive:
        require('CONFIG_CAN_LISTEN_ONLY=n' in settings or '# CONFIG_CAN_LISTEN_ONLY is not set' in settings,
                'Explicit CAN operating mode required')
        require('CONFIG_CAN_TX_CONFIRMATION=y' in settings and 'CONFIG_TWAI_ISR_CACHE_SAFE=y' in settings,
                'Transmitting CAN profile requires confirmed cache-safe TX')
        if profile=='c5-v0.1':
            require('CONFIG_RT3_TWAI_CONFIRMED_TX=y' in settings, 'Legacy TX requires the pinned result backport')
    for setting in ('CONFIG_CAN_CD_TX_GPIO=-1', 'CONFIG_CAN_CD_RX_GPIO=-1'):
        require(setting in settings, 'Shipping single-bus profile must keep the second controller disabled')
    files = json.loads((build / 'flasher_args.json').read_text())['flash_files']
    recovery=files.get('0x20000')=='RT3_CAN_bridge.bin'
    app_offset,app_size,table_offset,expected = (0x20000,0x1e0000,0x10000,RECOVERY_PARTITIONS) if recovery else (APP_OFFSET,APP_SIZE,0x8000,PARTITIONS)
    require(files.get(hex(app_offset)) == 'RT3_CAN_bridge.bin' and files.get(hex(table_offset)) == 'partition_table/partition-table.bin',
            'Unexpected flash offsets')
    table = (build / 'partition_table/partition-table.bin').read_bytes()
    require(len(table) <= 4096, 'Oversized partition table')
    partitions = []
    for at in range(0, len(table) - 31, 32):
        magic, typ, sub, offset, size, label, flags = struct.unpack_from('<HBBII16sI', table, at)
        if magic != 0x50aa:
            break
        partitions.append((typ, sub, offset, size, text(label), flags))
    require(partitions == expected, 'Unsupported partition layout')
    require(len(image)<=app_size, 'Image exceeds selected application partition')
    require(table.ljust(4096, b'\xff') == canonical_table('recovery' if recovery else 'legacy'), 'Noncanonical partition-table sector')
    return {'id': profile, 'version': version, 'chip_family': 'esp32c5', 'supported_revisions': revisions,
            'flash_bytes': FLASH_SIZE, 'app_offset': app_offset, 'app_partition_size': app_size,
            'partition_table_sha256': sha(table.ljust(4096, b'\xff')), 'image_size': len(image),
            'image_sha256': sha(image), 'app_elf_sha256': elf_sha, 'asset': profile + '.bin'}

def bundle(builds, output):
    require(set(builds) == set(PROFILES), 'Both firmware profiles are required; no legacy-only fallback')
    entries = [describe(builds[profile], profile) for profile in PROFILES]
    require(len({v['version'] for v in entries}) == 1, 'Profiles must share the same version')
    output = prepare_output(output, {'index.json'} | {p + '.bin' for p in PROFILES})
    for entry in entries:
        shutil.copyfile(Path(builds[entry['id']]) / 'RT3_CAN_bridge.bin', output / entry['asset'])
    (output / 'index.json').write_text(json.dumps({'schema': 1, 'profiles': entries}, indent=2) + '\n', encoding='utf-8')
    return entries

def validate_entry(entry, image):
    profile = entry['id']
    require(profile in PROFILES, 'Unknown profile')
    require(entry['asset'] == profile + '.bin', 'Unsafe asset filename')
    require(isinstance(entry['supported_revisions'], list) and
            all(type(revision) is int for revision in entry['supported_revisions']), 'Revision IDs must be integers')
    require(all(type(entry[field]) is int for field in ('flash_bytes', 'app_offset', 'app_partition_size', 'image_size')),
            'Firmware sizes and offsets must be integers')
    version, elf_sha = inspect_image(image, profile)
    require(entry['version'] == version and entry['app_elf_sha256'] == elf_sha, 'Descriptor differs from image')
    require(entry['image_sha256'] == sha(image) and entry['image_size'] == len(image), 'Artifact image digest differs')
    require(entry['chip_family'] == 'esp32c5' and entry['supported_revisions'] == PROFILES[profile][2], 'Unsupported chip/revisions')
    require(entry['flash_bytes']==FLASH_SIZE, 'Unsupported flash size')
    layout=layout_for(entry['app_offset'],entry['app_partition_size'])
    require(len(image)<=entry['app_partition_size'], 'Image exceeds application partition')
    digest = entry['partition_table_sha256']
    require(len(digest) == 64 and all(c in '0123456789abcdef' for c in digest), 'Invalid partition table digest')
    require(digest == sha(canonical_table(layout)), 'Descriptor partition digest is not the supported layout')

def combine(artifacts, output):
    entries, sources = {}, {}
    for artifact in artifacts:
        artifact = Path(artifact)
        entry = json.loads((artifact / 'descriptor.json').read_text(encoding='utf-8'))
        profile = entry['id']
        require(profile in PROFILES and profile not in entries, 'Unknown or duplicate profile')
        require(entry['asset'] == profile + '.bin', 'Unsafe asset filename')
        image = (artifact / 'app.bin').read_bytes()
        validate_entry(entry, image)
        entries[profile], sources[profile] = entry, image
    require(set(entries) == set(PROFILES), 'Both firmware profiles are required')
    require(len({v['version'] for v in entries.values()}) == 1, 'Mixed firmware versions')
    require(len({v['partition_table_sha256'] for v in entries.values()}) == 1, 'Mixed partition layouts')
    output = prepare_output(output, {'index.json'} | {p + '.bin' for p in PROFILES})
    for profile, entry in entries.items():
        (output / entry['asset']).write_bytes(sources[profile])
    (output / 'index.json').write_text(json.dumps({'schema': 1, 'profiles': list(entries.values())}, indent=2) + '\n', encoding='utf-8')

def verify_bundle(directory, expected_version=None):
    directory = Path(directory)
    index = json.loads((directory / 'index.json').read_text(encoding='utf-8'))
    require(type(index.get('schema')) is int and index['schema'] == 1, 'Unsupported firmware schema')
    entries = index.get('profiles')
    require(isinstance(entries, list) and len(entries) == 2, 'Both firmware profiles are required')
    profiles = set()
    for entry in entries:
        require(isinstance(entry, dict) and entry.get('id') in PROFILES, 'Unknown firmware profile')
        require(entry['id'] not in profiles, 'Duplicate firmware profile')
        profiles.add(entry['id'])
        require(entry.get('asset') == entry['id'] + '.bin', 'Unsafe asset filename')
        validate_entry(entry, (directory / entry['asset']).read_bytes())
    require(profiles == set(PROFILES), 'Both firmware profiles are required')
    require(len({v['version'] for v in entries}) == 1, 'Mixed firmware versions')
    if expected_version is not None:
        require(all(v['version'] == expected_version for v in entries), 'Firmware version must match Android version')
    expected = {'index.json'} | {p + '.bin' for p in PROFILES}
    require({p.name for p in directory.iterdir()} == expected and all(p.is_file() for p in directory.iterdir()), 'Unexpected firmware assets')
    return index

def verify_apk(apk, directory, expected_version=None):
    verify_bundle(directory, expected_version)
    directory = Path(directory)
    with zipfile.ZipFile(apk) as archive:
        actual = [name for name in archive.namelist() if name.startswith('assets/firmware/')]
        expected = ['assets/firmware/' + p.name for p in directory.iterdir()]
        require(len(actual) == len(expected) and set(actual) == set(expected), 'APK firmware asset list differs')
        for name in expected:
            require(archive.read(name) == (directory / name.rsplit('/', 1)[1]).read_bytes(), 'APK firmware bytes differ')

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--build-v01', type=Path)
    parser.add_argument('--build-v1', type=Path)
    parser.add_argument('--profile', choices=PROFILES)
    parser.add_argument('--build-dir', type=Path)
    parser.add_argument('--combine', type=Path, nargs=2, metavar=('V01_ARTIFACT', 'V1_ARTIFACT'))
    parser.add_argument('--output', type=Path)
    parser.add_argument('--expected-version')
    parser.add_argument('--verify-bundle', type=Path)
    parser.add_argument('--verify-apk', type=Path)
    parser.add_argument('--bundle-dir', type=Path)
    args = parser.parse_args()
    if args.verify_bundle:
        verify_bundle(args.verify_bundle, args.expected_version)
        print('Verified complete app-only firmware bundle')
        return
    if args.verify_apk:
        require(args.bundle_dir is not None, '--bundle-dir required with --verify-apk')
        verify_apk(args.verify_apk, args.bundle_dir, args.expected_version)
        print('Verified exact APK firmware assets')
        return
    require(args.output is not None, '--output is required for packaging')
    if args.profile:
        require(args.build_dir is not None, '--build-dir is required with --profile')
        entry = describe(args.build_dir, args.profile)
        prepare_output(args.output, {'descriptor.json', 'app.bin'})
        shutil.copyfile(args.build_dir / 'RT3_CAN_bridge.bin', args.output / 'app.bin')
        (args.output / 'descriptor.json').write_text(json.dumps(entry, indent=2) + '\n', encoding='utf-8')
        print(json.dumps(entry, indent=2))
    elif args.combine:
        combine(args.combine, args.output)
    else:
        require(args.build_v01 is not None and args.build_v1 is not None, 'Both build directories are required')
        print(json.dumps(bundle({'c5-v0.1': args.build_v01, 'c5-v1.x': args.build_v1}, args.output), indent=2))

if __name__ == '__main__':
    main()
