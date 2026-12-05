# Licences et provenance

Le code original de CANorama est placé sous [licence MIT](../../LICENSE), selon
le choix du propriétaire du projet. Les licences et attributions préexistantes
des composants tiers restent applicables à ces composants.

| Composant | Origine et état | Licence ou vérification restante |
| --- | --- | --- |
| Code original Android et icône Panorama en XML | Sources du projet ; icône dérivée de la piste choisie dans une planche générée par ImageGen | MIT pour le code original |
| Références et DBC PSA-RE | Archive communautaire figée et DBC dérivées ; [provenance et hashes](assets/psa-re-provenance.json) | Apache-2.0 ; licence originale dans l'archive |
| SnakeYAML 2.7 | JAR Maven inchangé ; SHA-256 vérifié | Apache-2.0 ; [texte embarqué](assets/licenses/snakeyaml-Apache-2.0.txt) |
| Lucide et Feather | SVG sélectionnés et adaptations en VectorDrawable | [ISC et attribution Feather](assets/lucide/LICENSE), conservées |
| Fonds d'écran | 31 fonds HD générés individuellement avec ImageGen, décrits dans le README ; planche initiale conservée comme référence | Provenance documentée ; aucune licence tierce identifiée dans les sources examinées |
| Image radar `car-transparent.png` | Variante ImageGen validée : carrosserie grise, trois portes, toit panoramique ; [copie source](../artwork/car-grey-3door-panorama.png) et [prompt](../artwork/car-grey-3door-panorama.prompt.txt) conservés | Provenance de génération documentée ; la référence antérieure utilisée pour l'adaptation n'a pas d'origine amont attestée |

La licence MIT du code n'est pas une preuve de droits sur les images et ne
remplace pas les autorisations relatives à d'éventuels contenus tiers utilisés
comme références. Les autres composants du dépôt (backend et passerelle) conservent
aussi leurs avis de licence tiers ; leur inclusion ne permet pas de supprimer ces avis.

L'ancien simulateur web et l'image `car-reference.png` ne sont pas embarqués dans
l'APK. L'image de référence antérieure reste seulement dans la copie de travail
locale et est exclue de Git. La génération d'une adaptation ne constitue pas à
elle seule une attestation des droits sur cette référence.

Les avis destinés à l'APK sont regroupés dans
[THIRD_PARTY_NOTICES](assets/THIRD_PARTY_NOTICES.txt). La copie de la licence originale
du projet est également embarquée sous `assets/licenses/CANorama-MIT.txt`.
