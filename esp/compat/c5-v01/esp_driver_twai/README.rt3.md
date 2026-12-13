# Pinned legacy TWAI compatibility component

Project-owned copy of `tools/esp-idf-c5-v01/components/esp_driver_twai` from
ESP-IDF commit `d930a386dae78cfab75f313af3df67921e748fc4`, excluding `test_apps`.
Upstream Espressif copyright and Apache-2.0 SPDX notices are retained unchanged.
Only the legacy C5 profile should select this component; modern IDF uses its own
driver. No SDK source, silicon checks, queue policy, retries, interrupt clearing,
buffer mounting, callback order or frame ownership has been changed here.

## Minimal project delta

- `include/esp_twai_types.h`: public `RT3_TWAI_HAS_TX_SUCCESS_RESULT` is `1`;
  `bool is_tx_success` follows `done_tx_frame` in `twai_tx_done_event_data_t`.
- `Kconfig`: hidden, default-y `RT3_TWAI_CONFIRMED_TX` identifies this capability.
- `esp_twai_onchip.c`: include the pure helper and fill that Boolean from
  `twaifd_ll_get_tx_buffer_status(twai_ctx->hal.dev, 0)` in the existing TX_DONE
  callback initializer, before the existing queue-next block. Correct the old
  misleading comment that said TX_DONE excluded errors.
- `twai_tx_result.h`: always-inlined pure predicate; only exact `0x4` confirms TX.
- `linker.lf`: fix upstream's undefined `no_flash` scheme to the SDK's `noflash`
  for the four existing ISR/receive/start/parse mappings. The pinned ldgen silently
  treats an undefined scheme as empty; the original ELF put all four in flash
  despite the enabled IRAM configuration. No mapped function list is changed.
  This README is the provenance/change record; all other copied files are exact.

## Hardware evidence and limits

The pinned SDK's `components/soc/esp32c5/register/soc/twaifd_reg.h` documents
buffer-0 final status TOK=4, ERR=6, ABT=7, EMPTY=8. Its TXBHCI interrupt (mapped
to TX_DONE by `twaifd_ll.h`) covers TX OK, Error **or** Aborted. The independent
TX_SUCCESS interrupt is not used to infer the callback result: it may precede
TX_DONE, and the original ISR clears interrupt bits before callbacks.

The LL buffer-0 getter masks to the low nibble; the helper accepts that normalized
value and fails closed on any high bits rather than masking them itself. Thus
all 15 other nibble states, including ready/in-progress/abort-pending and unknown
states, are false. Reading the actual node's `hal.dev` avoids controller-ID
assumptions. Mounting is still buffer 0, and callback still precedes queue-next.

The upstream TX_SUCCESS/TX_DONE queue mechanics are intentionally preserved.
The application must keep its one-outstanding-frame/stable-buffer guard; this
small compatibility patch is not a redesign for multiple queued frames or a
claim of physical bus validation.

## Host verification

Run `powershell -NoProfile -ExecutionPolicy Bypass -File
esp/tests/run-twai-tx-result-tests.ps1` from the repository root. Tests exercise
all nibble states and reject unmasked `0x14`, `0x104`, `0x80000004`, `UINT32_MAX`.
RED was observed with the helper returning false (`status 4: expected success=1`)
before implementing exact-TOK classification; GREEN reports 20 checks passed.
Actual legacy/modern firmware integration builds are owned by the root task.

After a cache-safe legacy build, run `tests/check_iram.py firmware.elf objdump.exe`
with the pinned RISC-V objdump. This checks actual ELF function sections and direct
callees of the four mapped entry points, and requires the pure result helper to
be inlined or in IRAM. It was first observed failing against the legacy build
with the original mapping (all four entry points in `.flash.text`). Indirect
application callbacks and their data still require the application's cache-safe
registration/storage rules; this ELF check cannot resolve register-indirect calls.
It checks code placement/direct transfers, not every data reference. Upstream
invalid-API logging/assertion branches can still reference flash strings. The
application supplies valid node/header/receive callbacks, and the driver sets
`rx_isr` around that callback; the inspected normal receive/transmit paths have
no such flash-data dependency. This is not a cache-safety claim for invalid API
usage or assertion-failure diagnostics.

## Upstream file SHA-256 (before project edits)

```text
77b7fe19ae3690b632873aedb59d65c80abbf46bac5d964ae3c0bcf6e59890b5  CMakeLists.txt
18fed819424f7b3b36691f2de630b6b14bdcc2dbeead0709bf02fa1959e3e4a9  esp_twai.c
52c3f7596c84dd0b92d9161ce6d545b71d26a5c4dfeb93de80c51e9f0ba3b822  esp_twai_onchip.c
597c4d86792fb738c062b18cdead9d072e2dda5f5daca37ffe051378fc2b264e  Kconfig
759950461f6e9b4deb363c1e353a765b3d02521630b3df8dd4897082cd3da523  linker.lf
9ffac89b4cda850ec5aa958dc79775eb31f72b0665e1f1dc9809c5ea5d79b16b  twai_private.h
aa6c10b572f94f44f5a2e4567e7236182cf5ac04ba85481fdb9ee6f2aa5aa16f  include/esp_twai.h
8c7a2d8e72a69365ea997fe7dc0aa8cfdc77ca7058b5ce6648e176cfd66618a3  include/esp_twai_onchip.h
571910e1366a7b1f528e8320e95af2c86c94738b3f51e11f912cc97b2cb9e6bc  include/esp_twai_types.h
d2232bc33f490b9e85d7dd16e12461a5ba796add5e614ce43429ac62385005fd  include/esp_private/twai_interface.h
c0b04bd4ebf3a0b2775a0cc57812fcf2e5d67d712155ba3fee70d1eb250995f2  include/esp_private/twai_utils.h
```
