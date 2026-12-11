# Licenses and provenance

CANorama's original code is released under the [MIT license](../../LICENSE), as
chosen by the project owner. Existing third-party licenses and attributions
continue to apply to their respective components.

| Component | Origin and status | License or outstanding verification |
| --- | --- | --- |
| Original Android code and Panorama XML icon | Project sources; icon derived from the selected option in an ImageGen-generated contact sheet | MIT for original code |
| PSA-RE references and DBCs | Pinned community archive and derived DBCs; [provenance and hashes](assets/psa-re-provenance.json) | Apache-2.0; original license in the archive |
| SnakeYAML 2.7 | Unchanged Maven JAR; SHA-256 verified | Apache-2.0; [bundled text](assets/licenses/snakeyaml-Apache-2.0.txt) |
| Lucide and Feather | Selected SVGs and VectorDrawable adaptations | [ISC and Feather attribution](assets/lucide/LICENSE), preserved |
| Wallpapers | 31 HD backgrounds generated individually with ImageGen, described in the README; initial contact sheet retained as a reference | Documented provenance; no third-party license identified in the sources reviewed |
| Radar image `car-transparent.png` | Approved ImageGen variant: grey body, three doors, panoramic roof; [source copy](../artwork/car-grey-3door-panorama.png) and [prompt](../artwork/car-grey-3door-panorama.prompt.txt) retained | Generation provenance documented; the earlier reference used for adaptation has no attested upstream origin |

The code's MIT license is not evidence of image rights and does not replace
permissions for any third-party content used as references. Other repository
components (backend and gateway) also retain their third-party license notices;
including them does not permit those notices to be removed.

The old web simulator and `car-reference.png` image are not bundled in the APK.
The earlier reference image remains only in the local working copy and is
excluded from Git. Generating an adaptation does not, by itself, establish rights
to that reference.

APK notices are collected in
[THIRD_PARTY_NOTICES](assets/THIRD_PARTY_NOTICES.txt). A copy of the project's
original license is also bundled as `assets/licenses/CANorama-MIT.txt`.
