# Passerelle CAN ESP32-C5 / Windows

Le même cœur C++ pilote deux sources : un CAN simulé fonctionnel et un adaptateur
CAN matériel volontairement indisponible. Aucun pilote CAN réel n'est initialisé.
Android reçoit les trames brutes par TCP sous Windows, ou par USB Serial/JTAG sur
l'ESP32-C5. Le navigateur compose les trames à partir de la DBC.

## Démarrer sous Windows

Depuis la racine du projet :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File esp/run-windows.ps1
```

Le script utilise le compilateur portable présent dans `../tools/zig/` ou un
`g++` disponible dans PATH (`-Compiler chemin` permet de choisir). L'exécutable
est `build-native/can-bridge.exe`, sans runtime externe à installer. Conserver
le dossier `web/` à côté de `build-native/`, ou passer `--web-root chemin`.

- Interface : http://localhost:8888/ ; depuis un autre appareil, utiliser l'IP du PC.
- Android : Réglages → Liaison CAN ESP / Windows → TCP, IP du PC et port **29500**.
- Données : `can-data/` (bibliothèque et archive DBC).
- Pour commencer sans Android, l'onglet trame brute fonctionne immédiatement.
  Activer « Simulation » pour générer du trafic même sans client Android.

Options : `--web 8888 --tcp 29500 --bind 0.0.0.0 --data dossier --capacity 65536`.
Le nombre de trames en mémoire est configurable ; il ne dépend pas de la RAM du PC.
Un seul client Android TCP est accepté à la fois. Les deux ports sont distincts.
Le serveur écoute sur les interfaces locales ; autoriser l'application dans le
pare-feu Windows si Android doit y accéder depuis le réseau local.

## Interface web et DBC

L'interface propose : signaux DBC et valeurs énumérées/physiques, aperçu des octets,
édition brute, moniteur RX/TX filtrable, bibliothèque nommée, duplication,
import/export JSON, rejeu unique/périodique avec arrêt global et masque KEY 0–15.
Les envois périodiques et la génération simulée ne redémarrent pas automatiquement.

**Périodique** applique par défaut une variation aléatoire de **±5 % de l'étendue
DBC**, centrée sur la valeur enregistrée du **seul signal sélectionné** et bornée
à son range. Tous les autres bits de la trame sont conservés à l'identique.
Le pourcentage est réglable (0 % conserve les octets à l'identique).
Le tirage est effectué dans la source à chaque période, sans dérive du centre,
et continue après fermeture du navigateur. Les signaux d'état de 1 à 4 bits
utilisent leurs valeurs DBC possibles : 1 bit garde son état pendant 2 à 10
émissions (tirage renouvelé à chaque basculement), 2 bits pendant 3 émissions,
3 bits pendant 4 et 4 bits pendant 5. À chaque transition, la valeur change
réellement. Les signaux énumérés utilisent seulement leurs états DBC nommés,
avec la même règle de durée selon leur nombre de bits. Le multiplexeur et ses
branches inactives restent fixes. Les mesures plus larges conservent la fenêtre
en pourcentage et leur résolution DBC. La DBC correspondante doit être chargée pour une variation
non nulle. Un envoi unique conserve toujours les octets enregistrés.
Le modèle mémorise le nom du signal et l'empreinte DBC lors de son ajout depuis
**Message > Signal** ; duplication, import/export et modification brute du même
message conservent ce choix. Un ancien modèle brut sans signal mémorisé doit
être réenregistré après sélection explicite du signal, ou rejoué à 0 %.

La composition DBC utilise une liste unique **ID · Message > Signal**.
La recherche filtre chaque couple par message, signal ou ID CAN décimal/hexadécimal ;
plusieurs termes se combinent, par exemple `FAST_BSI_DATA > RPM` ou `0xB6 RPM`.
La sélection et la valeur saisie sont conservées tant que le signal reste dans les résultats.
Un clic sur le signal remplit le nom du modèle avec **Message > Signal**, dans
la limite existante de 96 octets. Un nom personnalisé reste modifiable.

Un clic sur une ligne du moniteur (ou Entrée/Espace au clavier) ouvre la section
**Décodage de la trame sélectionnée**. Elle affiche un instantané de cette trame :
signaux actifs, valeurs physiques exactes, unités, libellés DBC et valeurs brutes.
Le trafic suivant ne remplace pas cet instantané. Une DBC absente, un ID inconnu
ou un DLC incompatible sont signalés explicitement.

La DBC est parsée, encodée et décodée dans le navigateur : Intel/Motorola, signe,
facteur/décalage, énumérations, multiplexage simple et entiers 64 bits exacts.
Les valeurs non représentables et constructions non prises en charge sont
signalées. Modifier un signal préserve les autres bits du dernier message du
même bus, ID et type standard/étendu. Les modèles sauvegardent des **octets** et
restent rejouables si la DBC change.

Android gzippe sa DBC avant publication. Au premier branchement, un serveur sans
DBC reçoit automatiquement celle d'Android. Ensuite, le SHA-256 du **contenu
décompressé** annoncé par le serveur détermine si Android doit télécharger une
nouvelle référence. Le bouton Android « Publier la DBC sélectionnée » permet de
remplacer explicitement la référence serveur. L'interface web peut aussi importer
une archive `.dbc.gz` existante. Aucune compression n'est effectuée par l'ESP.

Limites : archive gzip 1 Mio, contenu 2 Mio, 128 modèles, noms de 96 octets UTF-8,
blocs protocole de 768 octets et lignes JSON de 2048 octets. Le firmware vérifie
gzip/CRC, taille et hash avant activation. Les archives sont adressées par leur
contenu compressé ; un changement de référence passe par un manifeste atomique
versionné. Une interruption ou un échec d'écriture conserve la précédente DBC.
Le navigateur doit prendre en charge `DecompressionStream` (Edge/Chromium récents).

## Construire pour ESP32-C5

Matériel interrogé : **ESP32-C5NR4 v0.1, PSRAM 4 Mo, flash 16 Mo, USB COM6**.
ESP-IDF **5.5.2** et les outils sont présents dans `../tools/esp-idf/` et
`../tools/espressif/`. Pour une autre installation, définir `IDF_PATH` et
`IDF_TOOLS_PATH`, ou fournir `-SdkPath`.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1
```

Sous Windows, le script réutilise/crée un lecteur `R:` via `subst` lorsque le SDK
est dans le long chemin du projet. Cela évite les erreurs d'en-têtes/librairies
du compilateur GCC. Choisir `-ShortDrive S:` si R: est occupé ; le mapping reste
disponible pour les commandes IDF/debug et peut être retiré avec `subst R: /D`.
Le script ne flashe rien. Les anciens `sdkconfig` Zigbee sont laissés en référence ;
le nouveau build utilise `sdkconfig.defaults` et son propre `build-idf/sdkconfig`.

Sorties : `build-idf/RT3_CAN_bridge.bin`, `bootloader/bootloader.bin`,
`partition_table/partition-table.bin` et `storage.bin`.

| Partition | Offset | Taille |
|---|---:|---:|
| NVS | `0x9000` | `0x6000` (24 Kio) |
| PHY | `0xF000` | `0x1000` (4 Kio) |
| Application factory | `0x10000` | `0x1F0000` (1,9375 Mio) |
| LittleFS `storage` | `0x200000` | **`0xE00000` (14 Mio exactement)** |

Bootloader à `0x2000`, table à `0x8000`, fin de flash à `0x1000000`. Pas d'OTA.
La compilation vérifie que le firmware tient dans la partition application.

### Premier flash et conservation des données

Dans un terminal ESP-IDF configuré, depuis `esp/` :

```powershell
idf.py -B build-idf -p COM6 flash
# Première initialisation uniquement : cette commande écrase les données LittleFS.
idf.py -B build-idf -p COM6 storage-flash
```

L'image LittleFS est générée séparément et **n'est pas incluse** dans `idf.py flash`.
Le firmware ne formate jamais automatiquement un stockage absent ou corrompu.
Après la toute première initialisation, ne plus lancer `storage-flash` pour une
simple mise à jour de firmware. Les offsets de l'ancien projet étant différents,
le nouveau découpage nécessite cette initialisation explicite.

Le Wi-Fi ESP démarre en point d'accès **RT3-CAN**, mot de passe **rt3-can-setup**,
web http://192.168.4.1/ . Le mode station n'est pas implémenté dans cette version.
Les paramètres se règlent avec `idf.py -B build-idf menuconfig` → CAN bridge.
Android peut utiliser l'USB sans se connecter au Wi-Fi.

### USB, mémoire et KEY1/KEY2

Android utilise le mode hôte/OTG et doit autoriser le périphérique USB. Le pilote
cible le CDC-ACM natif Espressif **303A:1001**, pas CH340/CP210x. Le flux USB est
réservé au protocole ; les logs applicatifs vont à l'UART, sans mélange JSON/logs.

Après NVS, LittleFS, Wi-Fi, serveur HTTP, pilote USB, files et piles des tâches,
le firmware mesure la SPIRAM libre. Il réserve **50 % de ce qui reste**, arrondi
à un nombre entier de trames brutes (32 octets par enregistrement sur cette cible).
En cas d'indisponibilité/fragmentation, un repli explicite à 256 trames de RAM
interne est annoncé. `/api/status` expose la mesure, la capacité et les octets.

Le tampon circulaire continue sans client. Une saturation écrase les plus anciennes
trames et compte les pertes ; le lecteur rattrape les séquences encore présentes.
Les trames sont conservées jusqu'à écrasement, même après accusé, ce qui permet
une reprise avec le dernier curseur Android. Une coupure d'alimentation perd le
tampon. Les historiques sont décodés/journalisés sans rejouer les actions.

Android estime les dates via une ancre avant le transfert :
`date_trame = date_réception_ancre − (horloge_source − timestamp_trame)`.
Les timestamps sont en microsecondes monotones ; pas besoin d'horloge civile ESP.
Un nouveau démarrage remet le curseur à zéro. Les dates restent des estimations
affectées par la latence USB/TCP.

La commande `keys` reçoit un entier 0–15. Le bit 0 pilote GPIO0 **configuré**, le
bit 1 GPIO1 **configuré**, etc. Ces noms désignent les quatre entrées de configuration,
pas les numéros physiques imposés. Les broches sont désactivées par défaut (`-1`).
Configurer quatre sorties distinctes dans menuconfig. Le firmware refuse les
broches mémoire, USB, boot, UART console et les GPIO4/5 réservés au futur CAN.
Les masques restent maintenus jusqu'au prochain ordre ; démarrage et déconnexion
ramènent à zéro. Windows simule ce même masque. Aucune commande en attente n'est
rejouée après reconnexion.

## Vérification

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-windows.ps1 -Test
py -3.10 esp/tests/integration.py
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Suites web : `node esp/tests/web_codec.test.cjs` et `node esp/tests/web_app.test.cjs`.
Les deux tests navigateur `web_browser.test.cjs` / `web_native.test.cjs` utilisent
`playwright-core` et Chromium/Edge via `PLAYWRIGHT_CORE_PATH` et `BROWSER_PATH`.
Ils vérifient notamment une vraie DBC de 767296 octets contre l'exécutable Windows.

Le protocole et toutes les routes HTTP sont décrits dans [PROTOCOL.md](PROTOCOL.md).
Les licences sont dans [third_party/](third_party/README.md).

État de validation : builds Windows et ESP effectués, suites natives/web/Android
exécutées, APK signé. Aucun flash ESP ni installation APK automatiques. La liaison
USB Android physique, l'allocation réelle après démarrage, le Wi-Fi et les GPIO
restent à vérifier sur la carte avec le nouveau firmware.
