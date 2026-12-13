# Explicit C5 maintenance through Android

`-Mode cache -BundleDirectory <complete-verified-local-bundle>` provisions the
private local cache without opening USB or claiming a firmware deployment. It
requires the selected target version and pins the transferred index SHA. Use it
after a separately verified PC installation too. ROM Inspect/Flash/Verify below
remain **legacy-layout only**; new C5BL1 devices use the normal recovery client.

This is an operator tool, **not a regression test**. It reaches the ESP USB host
port of the selected physical Android head unit over ADB. It does not use a PC
COM port, a RAM stub, erase-all, repartitioning, NVS writes or LittleFS formatting.
Only run Flash after the owner explicitly requests that hardware update.

## Procedure

1. Build both profiles with the matching Android version using `esp/build-esp.ps1`
   (`-Profile c5-v0.1` and `c5-v1.x`, `-AppOnly -Version X.Y.Z`). Use the pinned SDK
   for each profile. Combine/verify with `esp/package-firmware.py`.
2. Build/install the current development APK using its existing development key.
3. Run `run-c5-maintenance.ps1 -Device <ADB-target> -Mode probe` for raw read-only
   application protocol evidence, or `-Mode inspect` for ROM identity/layout/data
   digests. Both restore normal CAN ownership after completion.
4. Review the saved inspection under `../build/c5-maintenance/inspect-result.json`.
   Flash requires exact device ID, revision, current version, ELF and partition
   SHA-256 pins from that inspection, plus the complete verified local bundle.
5. Run Flash with those pins, `-BundleDirectory <bundle>` and `-TargetVersion X.Y.Z`.
   `-ReplaceDevelopmentFirmware` is a separate explicit operator opt-in, used only
   when the owner requested replacing the installed development build. Normal
   automatic alignment still never overwrites development firmware.

Flash preflight requires the selected app target to equal the local target, and
rejects a divergent embedded APK bundle. The PC pins the complete index SHA-256;
Android validates both images before pausing normal CAN. The foreground service
stays alive; an exclusive reader lease joins/closes the old USB owner and blocks
mutating UI/USB auto-restarts. No connection preference is toggled.

ROM inspection repeats every device/layout/version/hash/security pin. Geometry is
configured in the ROM flashchip RAM descriptor **before** MD5, following esptool.
Only the factory application range at 0x10000 is erased/written; its digest is
verified. NVS (0x9000, 0x6000) and 14 MiB LittleFS (0x200000, 0xE00000) digests are
compared before/after. New boot hello must match version, ELF and device identity.
Only then is the verified bundle cached privately with Local provenance. The
normal updater is invalidated and reloaded before normal CAN resumes. A saved USB
path is refreshed after reenumeration only for the same positively identified
serial and unchanged originally selected path.

Operation reports are local generated files; do not treat a partial/FAIL report as
success or blindly repeat writes. Read-only inspection is safe to repeat after
investigating a failure. No GitHub publication occurs. A dev APK still embeds no
firmware; this explicitly provisioned local cache is separate from GitHub releases.

## Verify after an upload reached 100 percent

Do not repeat a write just because a verification deadline was reached. First use
Probe to read the boot version/ELF. `-Mode verify` uses the same local bundle and
**new installed target** version/ELF pins, reads the installed application MD5 and
current data digests without erase/write, verifies its boot hello, then provisions
the local Android cache. `-Mode health -TargetVersion X.Y.Z` reads normal CAN state
for 30 seconds; it does not pause USB or change preferences.

ROM command success is determined by the first of four status bytes, matching
Espressif's loader. The last two bytes are reserved and can contain nonzero padding
on real C5 v0.1 hardware (observed success 00 00 37 31). Strict packet direction,
opcode/length, security flags and pinned metadata checks remain. MD5 read phases
have independent size-proportional bounds (Espressif uses 8 seconds/MiB); write
and verification phases have separate deadlines.

## Physical BOOT entry if software ROM reset no longer responds

Keep the ESP on the head unit. Hold BOOT, tap RESET/EN, wait a second, then release
BOOT. Wait for the owner's confirmation and run the pinned Flash command with
`-NoReset`: the tool leaves CDC reset lines untouched before synchronization.
It can request Android USB access after reenumeration. A stale saved USB path is
updated only for a positively pinned target and unchanged selected preference,
never overwriting a currently present different C5 selection. No erase occurs if
SYNC/identity verification fails.
