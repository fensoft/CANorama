# Speech recognition test report — C4 / K706

**Date:** December 6, 2026.
**User decision: discontinue the local recognition approach for the remainder of this project.**

This document records what was actually tested so the same investigations are
not repeated. The local experiments are no longer a recommendation for
integration into CANorama. The retained approach is the default Google engine,
whose French recognition was confirmed during testing.

## 1. Hardware and methodology

- Actual **K706 / Unisoc UIS7862S** head unit, ARM64, approximately **4 GB RAM**.
- Android API **29**: ADB reports Android 10, while some Java APIs display
  Android 15. Do not assume Android 15 APIs are available.
- Separate diagnostic application: **Banc autoradio**,
  `com.fensoft.hardwareprobe`, versions 0.1.0 through 0.2.2.
- Mono PCM16 audio, 16 kHz. Local CPU processing; GPU/NPU not tested.
- Controlled measurements on a few synthetic French sentences, supplemented
  by manual tests. **No representative corpus or on-road testing.**
- Comparisons use the same audio. The 6 s clip contains a 4.94 s synthetic
  sentence padded with silence; it is not 6 s of continuous speech.

## 2. Summary of approaches tested

| Approach | Observed outcome and quality | Known latency |
|---|---|---|
| Google, default Android engine | Working French recognition, confirmed by the user and transcripts | First measurement in test app 0.3.0: **81 ms from detected end of speech to result**, **5,130 ms from button press**, including speech; neither an average nor CPU time |
| Google, offline mode requested | Repeated `12 / ERROR_LANGUAGE_NOT_SUPPORTED` failure for `fr-FR` in the requested mode | Not applicable: no successful offline transcription |
| Google, catalog experiment including French | Adding an official French descriptor did not make the language appear or eliminate error 12 | No improvement; this method did not download the French model |
| Vosk small FR, unrestricted vocabulary | Working; one simple reference correctly transcribed. Less convincing than Whisper according to user feedback | **3.65 s processing for 4.94 s audio**, approximately **0.9–1 s** loading |
| Vosk small FR, command vocabulary | Faster, but a closed vocabulary is unsuitable for unrestricted dictation; incorrect output observed outside this scope | **0.24–0.45 s processing** in manual **3–6 s** tests; not comparable to unrestricted-dictation benchmarks |
| Whisper Base multilingual Q5_1 | Preferred over Vosk by the user for quality; errors still present on some references | Standard: approximately **6.5–10 s** processing depending on thread count/test; fast: approximately **1.2–2.3 s** |
| Whisper Tiny multilingual Q5_1 | Faster; variable quality and greater degradation of the tested address. Not an equivalent replacement for Base | Standard, 4 threads: approximately **2.8–2.9 s**; fast, 4 threads: **0.61–0.77 s** on the three references |

### What can be said about accuracy

**No reliable general accuracy rate, WER, or CER was measured.** Do not
arbitrarily assign an engine an accuracy figure such as “90%” or “95%.”

- The observed Google score of `0.927` is **engine confidence**, not evidence
  of 92.7% accuracy.
- The agreement of “2 out of 3 identical sentences” between two Whisper
  profiles measured **output stability**, not 67% accuracy.
- The French reference “Ouvre la navigation. Affiche la consommation moyenne.”
  (“Open navigation. Show average consumption.”) was correctly transcribed by
  Base; fast Tiny notably produced the misspelling “Afiche.”
- For the address, Base wrote “Allion” instead of “à Lyon”; Tiny also
  degraded the beginning of “Navigue vers…” (“Navigate to…”).
- For brightness/pause, Tiny recovered “Augmente” (“Increase”) better in one
  test, but with other errors. These sentences therefore cannot establish an
  overall accuracy ranking.

## 3. Processing comparison on the 6-second clip

These figures were **measured on the head unit**, not estimated. They exclude
recording, waiting for capture completion, and model loading.

| Model / profile | Threads | Measured processing time |
|---|---:|---:|
| Whisper Base Standard | 2 | **9,163 ms** |
| Whisper Base Standard | 4 | **6,517 ms** |
| Whisper Base Fast | 2 | **2,257 ms** |
| Whisper Base Fast | 4 | **1,622–1,623 ms** |
| Whisper Tiny Standard | 4 | **2,810 ms** |
| Whisper Tiny Fast | 4 | **767 ms** |

These figures come from several measurement series, not one simultaneous
experiment. Temperature, CPU frequency, and concurrent applications may
influence them.

## 4. Processing time and perceived latency are different

The test app recorded a **fixed 3, 6, or 10 seconds**, then loaded the model
and transcribed the recording. It did not transcribe incrementally during speech.

**Indicative estimate from button press:**

`capture duration + any preparation + model loading + processing`

With a 6 s capture and approximately 0.1–0.2 s of Whisper loading:

- Fast Base, 4 threads: approximately **7.7–7.8 s from button press**.
- Fast Tiny, 4 threads: approximately **6.9–7.0 s from button press**.

These sums are **estimates**, not new end-to-end measurements. The delay after
speech ends also depends on when the user finishes within the fixed recording
window. First use may add model preparation. The “Comparer” (Compare) modes
run engines sequentially, so the final result also waits for earlier processing.

## 5. Optimizations and experiments performed

- Bundled local models with verified hashes, without silent network fallback.
- Whisper initially used the standard **30 s** context even for short clips:
  profiling showed approximately **8.7 s encoder time** out of **9.2 s** total
  processing time.
- ARM compilation with FP16, then **DOTPROD**, after checking capabilities.
- Comparison of **2 and 4 threads**, without changing CPU governor/frequency.
- Fast profile adapting the context to the entire input plus a margin, without
  removing samples. **This experimental setting can change the output text.**
- Tiny tested while retaining Base, using separate files and caches.
- Native cancellation fixed and checked: approximately **28–48 ms** observed
  across tests. This is stopping time, **not** recognition time.
- Test app UID network counters: RX/TX unchanged during local self-tests.
- Temporary Google catalog/settings changes were reverted, and restoration
  of the original state was checked. No CAN injection was performed.

## 6. What was not tested

French Sherpa/Zipformer, other streaming engines, GPU/NPU acceleration,
local recognition with a model kept warm and decoding during speech,
accuracy in road noise, and a large annotated corpus: **not tested**.
Do not attribute head-unit accuracy or latency measurements to these approaches.

## 7. Conclusion to retain

**Do not pursue or integrate local recognition within the current scope.**
The tests demonstrated a speed/quality trade-off the user found
unsatisfactory. The measured improvements do not justify presenting local
recognition as the selected approach or restarting optimization without a
new request.

Start from the **default Google engine**, without confusing it with the
unsuccessful offline mode. A first latency measurement is available from test
app 0.3.0, but a representative campaign and annotated sentences are still
needed to estimate typical latency and accuracy. This report does not imply
that local recognition is impossible on all hardware.

### Completed follow-up: Google test app 0.3.0

The test app was rebuilt without an ASR model, native library, or offline
option in its APK. It distinguishes “Parler” (Speak), “Terminer” (Finish),
“Annuler” (Cancel), displays partial/final results, and times Android events.
The first measurement includes 88 ms preparation, 3,435 ms detected speech,
81 ms between detected end of speech and result, and 5,130 ms total from
button press. These durations do not all add up: they do not describe every
intermediate interval in the session. The operator's exact sentence is not
reproduced here, and its accuracy was not assessed because the reference is unknown.

## Detailed session sources

- [Initial Android / Google tests](../android/hardware-probe/HARDWARE_RESULTS.md).
- [Investigation of Google's offline French recognition](../android/hardware-probe/OFFLINE_FR_INVESTIGATION.md)
  and [catalog experiment and restoration](../android/hardware-probe/CATALOGUE_FR_TEST.md).
- [Initial Vosk / Whisper measurements](../android/hardware-probe/LOCAL_RESULTS.md).
- [Whisper Base optimization](../android/hardware-probe/WHISPER_PERFORMANCE.md).
- [Tiny / Base comparison](../android/hardware-probe/TINY_COMPARISON.md).

The APKs, test app sources, and models already present were not deleted as
part of this report request. They remain historical test material, not a
choice to continue this architecture.
