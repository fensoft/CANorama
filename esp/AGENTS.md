# Instructions pour les prochaines sessions — passerelle CAN

Ces instructions s'appliquent au projet ESP/Windows dans ce dossier. Le cœur est
commun aux deux plateformes ; le client Android se trouve dans le dossier voisin.
Conserver ce fichier à jour lorsque l'architecture ou les commandes changent.

## Avant de modifier

1. Lire [README.md](README.md) pour le fonctionnement et la mise en route.
2. Lire [PROTOCOL.md](PROTOCOL.md) avant toute modification d'API ou de transport.
3. Vérifier le code et l'état réel du matériel/processus : ne pas considérer une
   ancienne compilation ou un numéro de port COM comme une preuve actuelle.
4. Les décisions utilisateur récapitulées ici remplacent les propositions
   historiques des documents de conception, notamment les anciennes partitions.

Cibler les recherches sur les sources utiles. Les dossiers de compilation,
`managed_components/` et les SDK voisins sont volumineux ; éviter de les parcourir
récursivement pour une simple recherche de code applicatif. Ne pas modifier les
fichiers générés pour corriger un problème de source.

## Architecture à préserver

| Partie | Sources de référence |
|---|---|
| Trames brutes, tampon, sources CAN, commandes, API HTTP | [core/bridge.hpp](core/bridge.hpp), [core/bridge.cpp](core/bridge.cpp) |
| JSON commun | [core/json.hpp](core/json.hpp) |
| Persistance, archives gzip et activation atomique | [core/storage.cpp](core/storage.cpp), [core/sha256.cpp](core/sha256.cpp) |
| Adaptateur ESP : USB, Wi-Fi, HTTP, LittleFS, GPIO et mémoire | [main/main.cpp](main/main.cpp) |
| Serveur Windows : Winsock et boucle non bloquante | [native/main.cpp](native/main.cpp) |
| Interface web et codec DBC dans le navigateur | [web/app.js](web/app.js), [web/dbc.js](web/dbc.js), [web/index.html](web/index.html), [web/style.css](web/style.css) |
| Transport Android, reprise et compression DBC | [CanBridge.java](../android/app/src/com/fensoft/c4/CanBridge.java), [CanWire.java](../android/app/src/com/fensoft/c4/CanWire.java) |

- Deux implémentations de la même abstraction : CAN simulé fonctionnel et CAN
  matériel **désactivé**. Ne pas activer un pilote ou une émission matérielle sans
  demande explicite ; ne pas masquer une indisponibilité par un basculement simulé.
- Deux libellés de bus : `Confort` et `Chargeur CD`. CAN classique, DLC 0–8,
  identifiants standard/étendus ; le drapeau étendu reste distinct même pour un
  identifiant numérique inférieur à `0x800`. Pas de CAN FD dans ce périmètre.
- La passerelle transporte du CAN **brut**, sans DBC requise pour lire/écrire.
  L'interprétation DBC appartient au navigateur et, indépendamment, à Android.
  L'ESP valide une archive mais ne conserve pas de copie décompressée en stockage.
- Garder les règles communes dans le cœur C++, les accès système dans les
  adaptateurs. Les mutations du cœur sont sérialisées ; un client lent ne doit
  pas bloquer indéfiniment la capture ou l'interface Android.

## Contrats de transport, tampon et dates

- Windows : serveur TCP Android `29500`, HTTP web `8888`. ESP : Android par
  USB Serial/JTAG natif, HTTP sur Wi-Fi. Une session Android à la fois.
- Protocole v1 : JSON UTF-8 délimité par LF, 2048 octets maximum par ligne,
  blocs DBC de 768 octets. Les compteurs/horodatages 64 bits sont des chaînes
  décimales. Voir le contrat complet dans [PROTOCOL.md](PROTOCOL.md).
- Aucun log applicatif dans le flux USB. Les logs vont à l'UART. Android tolère
  les bannières ROM avant le handshake et retente hello sans rouvrir sans cesse
  le port : son ouverture peut redémarrer la carte.
- Continuer à enregistrer les trames sans client. Sur ESP, **après** initialisation
  des services, pilotes, files et piles permanentes, allouer **50 % de la SPIRAM
  encore libre**, arrondis à un nombre entier de `Frame`. Utiliser `sizeof(Frame)`,
  pas une taille codée en dur. Le repli actuel est de 256 trames en RAM interne,
  avec diagnostic explicite. La version Windows a une capacité configurable.
- Tampon circulaire volatil : écraser les plus anciennes trames à saturation,
  compter/annoncer les pertes et reprendre avec `boot` + séquence. Un simple
  envoi au socket n'est pas un accusé de consommation. Le tampon reste disponible
  jusqu'à écrasement, y compris après accusé, pour permettre une reconnexion.
- Dates estimées côté Android, depuis une ancre échantillonnée avant le transfert :
  `date_trame_ms = date_ancre_ms - (horloge_source_us - timestamp_trame_us) / 1000`.
  Soustraire l'âge, pas directement le temps depuis le démarrage. L'horloge source
  conserve le délai écoulé même si le bus est silencieux depuis sa dernière trame.
- Les trames historiques peuvent être décodées/journalisées, mais ne doivent
  rejouer ni actions de boutons, ni KEY, ni apprentissage, ni superpositions.
- Ne jamais réémettre automatiquement une commande `send`/`keys` sans accusé.
  Android lie chaque opération et chaque transaction DBC à une génération de
  connexion ; une ancienne commande ne doit pas migrer sur la suivante.
  Ne pas tenir le verrou d'état pendant une écriture bloquante : la fermeture
  doit pouvoir interrompre le transport. Le délai d'écriture actuel est de 5 s.
- Le test KEY Android est flottant : délai local de 3 s puis unique `keys_pulse`
  de 500 ms. Préserver la capacité `key_pulse:true`, l’échéance monotone côté
  source, l’annulation par zéro/déconnexion et le refus de chevauchement/maintien
  préalable. Aucun repli vers des KEY maintenues sur un ancien firmware. Ne pas
  persister/rejouer une impulsion ; en cas d’échec GPIO au relâchement, conserver
  l’état confirmé et retenter zéro aux ticks.
- Ne pas réintroduire la génération CAN locale Android qui masquerait une panne
  de liaison. Le simulateur CAN Windows/ESP fonctionne indépendamment du logger.
- Simulation web : Start/Stop et compteur `simulation_sent` dédié (chaîne 64 bits),
  remis à zéro au Start. `simulation_drift:true` annonce le nouveau moteur.
  `drift_percent` est un pas maximal ±X % de la plage DBC depuis la valeur
  précédente, pas une probabilité ni une variation autour d'une graine fixe.
  À X > 0, au moins un pas représentable et une nouvelle valeur chaque cycle ;
  à 0 %, valeurs fixes. Les énumérations passent à un autre état valide.
  Le codec web compile les bornes exactes, signes, bits et variantes multiplexées
  dans `definitions` ; le cœur ne parse pas de DBC et émet chaque définition
  une fois par cycle. Ne pas rétablir les quatre ID tirés au hasard, les ID inconnus
  supplémentaires ou la troncature silencieuse à 256. Stop ne dépend ni de la DBC
  ni de champs de réglages valides. Une source ancienne est signalée explicitement.

## DBC et données persistantes

- **Android produit le gzip.** Windows/ESP stockent cette archive inchangée.
  SHA-256 compare les octets DBC UTF-8 **décompressés**, pas l'en-tête gzip.
  À chaque connexion, un serveur vide ou de hash différent reçoit automatiquement
  la DBC sélectionnée sur Android ; hash identique = aucun transfert. Android fait
  référence à la connexion : l’ancien téléchargement automatique sur divergence
  et le bouton Android de publication manuelle sont retirés. `dbc_get` reste
  disponible dans le protocole. Charger la sélection locale mémorisée avant
  comparaison/envoi et figer un instantané pour toute la transaction.
- Vérifier tailles, gzip/CRC et hash avant activation. Limites actuelles :
  1 Mio compressé / 2 Mio décompressés. Interruption ou erreur : garder la DBC
  précédente. Le CAN et les commandes de contrôle doivent rester utilisables.
- Les archives sont adressées aussi par leur contenu **compressé**, puis le
  manifeste versionné est remplacé atomiquement. Important : deux gzip de tailles
  différentes peuvent avoir le même hash DBC. Ne jamais écraser l'ancienne archive
  avant la réussite de sauvegarde du nouveau manifeste.
- Bibliothèque : instantanés bruts nommés, bus/ID/type/DLC/octets, rejouables sans
  DBC. Un échec de sauvegarde ne doit pas remplacer l'état actif ni annoncer un
  succès. Fichiers sur PC, LittleFS sur ESP. Ne pas écrire le journal en flash à
  chaque trame. À la demande utilisateur, les lectures et pauses sont désormais
  restaurées au redémarrage avec leurs réglages. `presets.json` version 1 inclut
  `replay_state` optionnel : bibliothèque et lectures sauvegardées atomiquement
  à chaque commande, jamais à chaque tick. Un ancien fichier sans ce champ
  démarre sans rejeu ; un état de lecture invalide ne doit lancer aucun groupe.
- Rejeu périodique : regrouper par bus/ID/type CAN et n'émettre qu'une trame par
  période. `signal_bits` fusionne le signal même à 0 %, `context_bits` verrouille
  le multiplexeur. Préserver les autres états/variations ; le dernier intervalle
  choisi vaut pour tout le groupe. Sans masque, remplacer seulement ce groupe.
  Toute incompatibilité doit laisser les envois actifs inchangés.
  Chaque modèle dispose de Lecture/Pause : `replays` expose index/pause dans le
  statut. Pause conserve sa dernière valeur et son compteur discret ; le groupe
  n'émet plus si tous sont en pause. Les autres ID continuent. Réindexer les
  modèles inchangés après sauvegarde ; retirer seulement les modèles modifiés.
- Codec navigateur : Intel/Motorola, signe, facteur/décalage, énumérations,
  multiplexage simple ; préserver les bits non modifiés du même bus/ID/type.
  Garder les entiers 64 bits exacts avec BigInt et refuser les valeurs impossibles
  plutôt que les arrondir silencieusement. La recherche doit porter sur chaque
  couple `ID · Message > Signal` de la liste de composition.

## Carte, partitions et sorties KEY

Carte interrogée le 2026-12-03 : **ESP32-C5NR4 v0.1, PSRAM 4 Mo, flash 16 Mo**,
USB Serial/JTAG `303A:1001`, alors sur **COM6**. Réénumérer avant utilisation.
Configuration dans [sdkconfig.defaults](sdkconfig.defaults),
[partitions.csv](partitions.csv) et [Kconfig.projbuild](main/Kconfig.projbuild).

| Partition | Offset | Taille |
|---|---:|---:|
| NVS | `0x9000` | `0x6000` |
| PHY | `0xF000` | `0x1000` |
| Application factory | `0x10000` | `0x1F0000` |
| LittleFS `storage` | `0x200000` | **`0xE00000` — exactement 14 Mio** |

Bootloader à `0x2000`, table à `0x8000`, fin de flash à `0x1000000`, pas d'OTA.
Vérifier la taille de l'application au build ; ne pas rétablir les anciennes
propositions « 4 Mio application / 12 Mio LittleFS ».

- Aucun formatage automatique de LittleFS. `storage-flash` initialise/écrase
  explicitement les données ; il n'est pas inclus dans le flash normal. Ne pas
  l'exécuter à chaque mise à jour. Voir la procédure du [README](README.md).
- `keys` reçoit un entier **0–15**, un bit par sortie. Quatre GPIO configurables,
  désactivés par défaut (`-1`), zéro au démarrage/à la déconnexion. Pas de durée
  d'impulsion implicite ; Windows mémorise le masque simulé.
- Vérifier les collisions **avant** tout appel GPIO. Réserver mémoire MSPI15–22,
  USB13/14, boot27/28, UART console11/12 et futur CAN4/5. Ne pas se contenter du
  masque « GPIO valide » du SoC : les broches flash/PSRAM y figurent aussi.
- Wi-Fi actuel : point d'accès configurable, pas de mode station implémenté.
  Les paramètres de démonstration sont décrits dans le [README](README.md).

## Construire, tester et livrer

Depuis la racine `RT3_to_android`, dans PowerShell :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1 -Test
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1
py -3.10 esp/tests/integration.py
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1
```

- [build-windows.ps1](build-windows.ps1) utilise le Zig portable de `../tools/zig/`
  ou g++. Sorties dans `build-native/`. Arrêter uniquement l'instance concernée
  si Windows verrouille son exécutable pendant la reconstruction.
  Pour conserver l'instance en cours, utiliser `-BuildDirectory` avec un dossier
  de sortie distinct ; les tests réseau/navigateur acceptent `CAN_BRIDGE_EXE`.
  `-Test` exécute les tests dans un dossier temporaire vierge hors Dropbox pour
  ne pas restaurer l’état de rejeu d’un ancien test ni subir les verrous de synchronisation.
- [build-esp.ps1](build-esp.ps1) utilise ESP-IDF 5.5.2 et les outils locaux voisins,
  ou `IDF_PATH`/`IDF_TOOLS_PATH`. Il gère `subst R:` pour les chemins GCC longs
  (`-ShortDrive S:` si occupé) et l'expansion de `%PATH%` exporté par IDF.
  Garder Python/SDK/outils sur des chemins cohérents dans un même build.
  Sorties dans `build-idf/` ; les vieux `sdkconfig` Zigbee ne sont pas la nouvelle
  configuration active. Ne pas modifier le SDK pour contourner ce problème.
  En environnement restreint, placer `CCACHE_DIR` sous `build-idf/` : le cache
  externe par défaut peut bloquer la compilation faute d'accès en écriture.
- Web : `node esp/tests/web_codec.test.cjs` et `node esp/tests/web_app.test.cjs`.
  La disposition compacte replie les contrôles et les outils d'import/export :
  ouvrir via le lien de navigation ou le résumé avant une action de test.
  Le décodage s'ouvre automatiquement à la sélection d'une trame. Préserver les
  noms accessibles des actions, y compris les boutons à icône sur mobile.
  Tous les panneaux et modèles sont désormais repliables. Les actions compactes
  et la dernière valeur restent visibles avec les modèles repliés par défaut.
  Le polling met à jour les valeurs sans reconstruire ni refermer les cartes.
  Le bouton ↺ remet réellement le signal CAN à zéro, l'émet et met ce seul rejeu
  en pause, sans effacer seulement son affichage. Vérifier `replay_reset` dans le
  statut et tester les trames communes : les autres signaux doivent rester intacts.
  Les actions
  restent en haut à droite hors du contenu replié. Un statut sans `replays` indique
  une ancienne source incompatible : ne pas inventer d'état Lecture/Pause local.
  Vérifier la version du processus Windows lancé : les fichiers web peuvent être
  récents alors que son exécutable est ancien. Pour le remplacer, relever ses
  paramètres et conserver les mêmes ports, dossier de données et racine web.
  Thème : initialisation avant la feuille de style dans index.html ; préférence
  locale `atelier-can-theme` (clair/sombre), sinon suivi du système. Le bouton
  reste utilisable si localStorage est bloqué. Couvrir les surfaces via les
  variables de couleur, sans modifier la logique CAN pour un changement visuel.
  Tests navigateur supplémentaires : [web_browser.test.cjs](tests/web_browser.test.cjs)
  et [web_native.test.cjs](tests/web_native.test.cjs), avec Playwright/Edge selon
  le [README](README.md). À défaut de Node, `Code.exe` peut servir de runtime avec
  `ELECTRON_RUN_AS_NODE=1` ; en PowerShell, utiliser un pipeline `| Out-Host` pour
  attendre réellement la fin du processus GUI et vérifier son code de retour.
- [package-windows.py](package-windows.py) produit l'archive autonome dans `dist/`.
  Inclure les fichiers web et licences, pas uniquement l'exécutable.
- Exécuter les vérifications liées aux changements et lire leurs résultats.
  Les anciennes preuves de tests ne remplacent pas une validation du code actuel.
  Distinguer compilation, simulation et validation matérielle. Au dernier travail
  documenté ici, aucun flash du nouveau firmware ni test USB Android physique
  n'avait été effectué ; ne pas annoncer un succès matériel sur cette seule base.

## Intégration Android et pièges appris

Voir aussi le [guide Android](../android/app/README.md).

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

- **Toujours `-BuildOnly` pour simplement compiler Android.** Sans ce paramètre,
  le script existant installe sur l'autoradio réel. Pour un déploiement demandé
  dans l'émulateur, cibler explicitement `adb -s emulator-5554` et vérifier qu'il
  s'agit toujours du bon appareil. Ne pas effacer l'AVD ou les données utilisateur.
- L'émulateur utilise l'AVD `C4_Autoradio` du dossier `../tools/android-avd/` et
  atteint Windows via `10.0.2.2:29500`. Le port web Windows8888 est distinct du
  web Android8888. Les commandes de démarrage détaillées restent dans les guides.
- Les réglages Android utilisent [SettingsPanel.java](../android/app/src/com/fensoft/c4/SettingsPanel.java)
  et [SettingsUi.java](../android/app/src/com/fensoft/c4/SettingsUi.java). Conserver
  le panneau et son ScrollView, les offsets par catégorie et la catégorie active.
  Ne pas réintroduire `setContentView` pour une action locale ou un callback DBC.
  La barre de raccourcis du bas se met à jour séparément si sa liste change.
- Le test [run-settings-ui-tests.ps1](../android/app/tests/run-settings-ui-tests.ps1)
  exerce ce comportement sur l'émulateur connecté au CAN Windows, avec une commande
  KEY0, des changements de catégorie, des raccourcis et une recréation d'activité.
  Il installe un APK de test dans l'émulateur et peut redémarrer l'application.
