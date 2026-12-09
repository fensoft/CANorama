# Bilan des essais de reconnaissance vocale — C4 / K706

**Date :** 6 décembre 2026.
**Décision utilisateur : abandonner la piste de reconnaissance locale pour la suite du projet.**

Ce document conserve ce qui a réellement été testé afin de ne pas recommencer
les mêmes recherches. Les essais locaux ne constituent plus une recommandation
d'intégration dans CANorama. La voie conservée est le moteur Google par défaut,
dont le fonctionnement français a été confirmé pendant les essais.

## 1. Matériel et méthode

- Autoradio réel **K706 / Unisoc UIS7862S**, ARM64, environ **4 Go de RAM**.
- API Android **29** : ADB annonce Android 10, tandis que certaines API Java
  affichent Android 15. Ne pas supposer que les API Android 15 sont disponibles.
- Application de diagnostic distincte : **Banc autoradio**,
  `com.fensoft.hardwareprobe`, versions 0.1.0 à 0.2.2.
- Audio mono PCM16, 16 kHz. Calcul local CPU ; GPU/NPU non testés.
- Mesures contrôlées sur quelques phrases synthétiques françaises, complétées
  par des essais manuels. **Pas de corpus représentatif ni d'essais routiers.**
- Les comparaisons utilisent le même audio. Le clip de 6 s contient une phrase
  synthétique de 4,94 s, complétée par du silence ; ce n'est pas 6 s de parole continue.

## 2. Synthèse des voies testées

| Voie | Résultat et qualité observée | Latence connue |
|---|---|---|
| Google, moteur Android par défaut | Reconnaissance française fonctionnelle, confirmée par l'utilisateur et les transcriptions | Premier point dans le banc 0.3.0 : **81 ms de fin de parole détectée à résultat**, **5 130 ms depuis l'appui**, parole incluse ; pas une moyenne ni un temps CPU |
| Google, hors ligne demandé | Échec répété `12 / ERROR_LANGUAGE_NOT_SUPPORTED` pour `fr-FR` dans le mode demandé | Non applicable : pas de transcription hors ligne réussie |
| Google, essai de catalogue avec français | L'ajout d'un descripteur officiel français n'a pas fait apparaître la langue ni supprimé l'erreur 12 | Aucun gain obtenu ; modèle français non téléchargé par cette méthode |
| Vosk small FR, vocabulaire libre | Fonctionnel ; une référence simple correctement transcrite. Moins convaincant que Whisper selon le retour utilisateur | **3,65 s de calcul pour 4,94 s d'audio**, chargement environ **0,9–1 s** |
| Vosk small FR, vocabulaire commandes | Plus rapide, mais un vocabulaire fermé ne convient pas à la dictée libre ; sorties incorrectes observées hors de ce périmètre | **0,24–0,45 s de calcul** sur des essais manuels de **3–6 s**, non comparables à un benchmark de dictée libre |
| Whisper Base multilingue Q5_1 | Modèle préféré à Vosk par l'utilisateur pour la qualité ; erreurs néanmoins présentes sur certaines références | Standard : environ **6,5–10 s** de calcul selon threads/essai ; rapide : environ **1,2–2,3 s** |
| Whisper Tiny multilingue Q5_1 | Plus rapide ; qualité variable et adresse testée davantage dégradée. Pas un remplacement équivalent de Base | Standard 4 threads : environ **2,8–2,9 s** ; rapide 4 threads : **0,61–0,77 s** sur les trois références |

### Ce qu'on peut dire de la précision

**Aucun taux de précision général, WER ou CER fiable n'a été mesuré.** Il ne faut
donc pas attribuer arbitrairement « 90 % » ou « 95 % » à un moteur.

- Le score Google `0,927` observé est une **confiance du moteur**, pas une preuve
  de précision de 92,7 %.
- La concordance « 2 phrases sur 3 identiques » entre deux profils Whisper
  mesurait la **stabilité des sorties**, pas une précision de 67 %.
- « Ouvre la navigation. Affiche la consommation moyenne. » : correctement
  transcrit par Base ; Tiny rapide a notamment écrit « Afiche ».
- Sur l'adresse, Base a écrit « Allion » pour « à Lyon » ; Tiny a également
  dégradé le début « Navigue vers… ».
- Sur luminosité/pause, Tiny a mieux retrouvé « Augmente » dans un essai, mais
  avec d'autres erreurs. Il n'est donc pas possible de classer globalement les
  précisions à partir de ces seules phrases.

## 3. Comparaison de calcul sur le clip de 6 secondes

Ces valeurs sont **mesurées sur le poste**, et non estimées. Elles excluent
l'enregistrement, l'attente de fin de capture et le chargement du modèle.

| Modèle / profil | Threads | Calcul mesuré |
|---|---:|---:|
| Whisper Base Standard | 2 | **9 163 ms** |
| Whisper Base Standard | 4 | **6 517 ms** |
| Whisper Base Rapide | 2 | **2 257 ms** |
| Whisper Base Rapide | 4 | **1 622–1 623 ms** |
| Whisper Tiny Standard | 4 | **2 810 ms** |
| Whisper Tiny Rapide | 4 | **767 ms** |

Ces chiffres proviennent de plusieurs séries, pas d'un unique essai simultané.
Température, fréquence CPU et applications concurrentes peuvent les faire varier.

## 4. Calcul et latence ressentie ne sont pas la même chose

Le banc enregistrait **3, 6 ou 10 secondes fixes**, puis chargeait le modèle et
calculait la transcription. Il ne transcrivait pas progressivement pendant la parole.

**Estimation indicative depuis l'appui :**

`durée de capture + préparation éventuelle + chargement du modèle + calcul`

Avec une capture de 6 s et un chargement Whisper de l'ordre de 0,1–0,2 s :

- Base rapide 4 threads : environ **7,7–7,8 s depuis l'appui**.
- Tiny rapide 4 threads : environ **6,9–7,0 s depuis l'appui**.

Ces sommes sont des **estimations**, pas de nouvelles mesures bout-en-bout.
Le délai après fin de parole dépend aussi du moment où l'utilisateur termine
sa phrase à l'intérieur de cette fenêtre fixe. Le premier usage peut ajouter
la préparation des modèles. Les modes « Comparer » enchaînent les moteurs :
le dernier résultat attend donc aussi les calculs précédents.

## 5. Optimisations et expériences réalisées

- Modèles locaux embarqués, empreintes vérifiées, sans repli réseau silencieux.
- Whisper initialement sur contexte standard **30 s**, même pour un clip court :
  profilage montrant environ **8,7 s d'encodeur** sur **9,2 s** de calcul total.
- Compilation ARM avec FP16 puis **DOTPROD**, après vérification des capacités.
- Comparaison de **2 et 4 threads**, sans changer le gouverneur/fréquence CPU.
- Profil rapide adaptant le contexte à l'entrée entière plus une marge, sans
  retirer d'échantillons. **Ce réglage expérimental peut modifier les textes.**
- Essai de Tiny en conservant Base, avec fichiers et caches séparés.
- Annulation native corrigée et contrôlée : environ **28–48 ms** observées selon
  les essais. Ce chiffre est le temps d'arrêt, **pas** le temps de reconnaissance.
- Compteurs réseau du UID du banc : RX/TX inchangés pendant les auto-tests locaux.
- Les modifications temporaires des catalogues/paramètres Google ont été annulées
  avec vérification du retour à l'état initial. Aucune injection CAN réalisée.

## 6. Ce qui n'a pas été testé

Sherpa/Zipformer français, autres moteurs streaming, accélération GPU/NPU,
reconnaissance locale avec un modèle maintenu chaud et décodage pendant la parole,
précision sur bruit routier et grand corpus annoté : **non testés**.
Ne pas leur attribuer de précision ou de latence mesurée sur ce poste.

## 7. Conclusion à conserver pour la suite

**Ne pas poursuivre ni intégrer la reconnaissance locale dans le périmètre actuel.**
Les essais ont montré un compromis vitesse/qualité jugé insatisfaisant par
l'utilisateur. Les gains mesurés ne justifient pas de présenter la piste locale
comme retenue, ni de relancer des optimisations sans nouvelle demande.

Repartir du **moteur Google par défaut**, sans le confondre avec son mode hors
ligne en échec. Un premier point de latence est disponible avec le banc 0.3.0,
mais une campagne représentative et des phrases annotées restent nécessaires
pour estimer latence habituelle et précision. Ce bilan n'implique pas que
la reconnaissance locale soit impossible sur tout matériel.

### Suite réalisée : banc Google 0.3.0

L'application de test a été refaite sans modèle ASR, bibliothèque native ni option
hors ligne dans son APK. Elle distingue Parler, Terminer et Annuler, affiche les
résultats provisoires/finals et chronomètre les événements Android.
Le premier point mesuré comprend 88 ms de préparation, 3 435 ms de parole détectée,
81 ms entre fin détectée et résultat, 5 130 ms au total depuis l'appui. Ces durées
ne s'additionnent pas toutes entre elles : elles ne décrivent pas chaque intervalle
intermédiaire de la session. Le contenu exact de la phrase de l'opérateur n'est
pas reproduit ici et sa précision n'est pas évaluée faute de référence connue.

## Sources détaillées de la session

- [Premiers essais Android / Google](../android/hardware-probe/HARDWARE_RESULTS.md).
- [Enquête sur le français hors ligne Google](../android/hardware-probe/OFFLINE_FR_INVESTIGATION.md)
  et [essai de catalogue puis restauration](../android/hardware-probe/CATALOGUE_FR_TEST.md).
- [Mesures Vosk / Whisper initiales](../android/hardware-probe/LOCAL_RESULTS.md).
- [Optimisation Whisper Base](../android/hardware-probe/WHISPER_PERFORMANCE.md).
- [Comparaison Tiny / Base](../android/hardware-probe/TINY_COMPARISON.md).

Les APK, sources du banc et modèles déjà présents n'ont pas été supprimés par
cette demande de synthèse. Ils restent des éléments historiques de test, pas
une décision de poursuivre cette architecture.
