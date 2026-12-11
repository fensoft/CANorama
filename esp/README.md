# Passerelle CAN ESP32-C5 / Windows

Le même cœur C++ pilote deux sources : un CAN simulé et le CAN physique TWAI
de l'ESP32-C5. **L'ESP démarre en physique**, sans repli simulé en cas d'erreur.
Windows conserve le simulateur par défaut, sans interface matérielle locale.
Android reçoit les trames brutes par TCP sous Windows, ou par USB Serial/JTAG sur
l'ESP32-C5. Le navigateur compose les trames à partir de la DBC.

Le sens RX/TX est celui de l’autoradio : en simulation, les modèles de la
bibliothèque et le générateur produisent des **RX** (voiture simulée), tandis que
les plugins répondent en **TX**. Les envois réels sur CAN matériel restent TX.
Les quatre modèles [Contact ON/OFF et Radio ON/OFF](examples/cdcemu-vehicle-inputs.json)
permettent de tester CDCEmu : lectures fixes, variation 0 %, période 500 ms pour
les états ON, sans lancement automatique.
La commande `0x131` du modèle utilise 6 octets (`80 00 01 00 01 00`), conformément
à la DBC active `AUDIO_SOURCE_COMMAND`, sans ajouter deux octets de remplissage.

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
  Dans « Contrôles → Simulation », **Start / Stop** génère du trafic même sans
  client Android. Le compteur affiche les trames de simulation depuis le dernier
  Start (hors bibliothèque et envois manuels), et reste figé après Stop.
  La période règle un cycle complet de tous les signaux DBC simulables, sans
  troncature à 256 messages. La **dérive X %** fait évoluer chaque signal depuis
  sa valeur précédente de ±X % au maximum de sa plage DBC, sans dépasser les
  bornes : au moins un pas représentable si X > 0, aucune variation à 0 %.
  Les énumérations changent vers un autre état DBC valide à chaque cycle.
  « Appliquer les réglages » ajuste période/dérive en cours sans réinitialiser
  valeurs ni compteur. Les branches multiplexées sont toutes émises ; les
  définitions incompatibles sont listées. Sans DBC, démonstration brute.

Options : `--web 8888 --tcp 29500 --bind 0.0.0.0 --data dossier --capacity 65536`.
Le nombre de trames en mémoire est configurable ; il ne dépend pas de la RAM du PC.
Un seul client Android TCP est accepté à la fois. Les deux ports sont distincts.
Le serveur écoute sur les interfaces locales ; autoriser l'application dans le
pare-feu Windows si Android doit y accéder depuis le réseau local.

## Interface web et DBC

L'interface propose : signaux DBC et valeurs énumérées/physiques, aperçu des octets,
édition brute, moniteur RX/TX filtrable, bibliothèque nommée, duplication,
import/export JSON, rejeu unique/périodique avec arrêt global et masque KEY 0–15.
Les lectures et pauses de la bibliothèque sont restaurées au redémarrage de la
source, avec leurs intervalles et variations. La génération simulée reste arrêtée.
Les paramètres de lecture sont repliés par défaut ; « Tout arrêter » reste visible.

Le bouton **Log / Dernières valeurs** bascule entre les 300 dernières trames et
la dernière trame de chaque couple bus/ID/type CAN observé depuis l’ouverture
de la page, le changement de démarrage de la source ou le dernier effacement.
Le mode sans doublons conserve aussi les ID peu fréquents sortis du log.
Le moniteur propose une recherche instantanée dans le mode choisi :
ID hexadécimal/décimal, octets avec ou sans espaces, bus, direction, type CAN
et noms de messages/signaux DBC. Les mots sont combinés, sans distinction de
casse ni d’accents, et la recherche se cumule avec les filtres bus/ID/direction.
Sans DBC, les critères bruts restent disponibles.

La disposition compacte regroupe les réglages sur une ligne. Les actions des
modèles sont de petites icônes en haut à droite, avec libellés accessibles et
infobulles : ▶ devient ⏸ pendant la lecture. Le détail « Trame brute » des modèles
est retiré ; l'édition des octets reste disponible via Modifier.
Toutes les sections et les modèles sont repliables ; leurs boutons restent
accessibles dans les en-têtes. Sur mobile, la bibliothèque passe avant la
composition. Les liens de navigation ouvrent leur panneau ; Modifier ouvre la
composition et sélectionner une trame ouvre automatiquement son décodage.
Les modèles de la bibliothèque sont repliés par défaut. Leur dernière valeur
RX/TX reste visible : signal décodé avec unité/libellé si la DBC correspond,
sinon octets bruts. « — » signifie qu'aucune trame correspondante n'est connue.
Les mises à jour ne referment pas un détail ouvert manuellement.
Le bouton ↺ remet réellement le signal CAN à **0**, l'émet immédiatement et met
son rejeu en pause. Les autres signaux de la trame sont conservés et continuent
leur rejeu. Le zéro reste dans les trames communes même si le signal était déjà
en pause. La DBC correspondante est nécessaire pour encoder le zéro physique ;
un modèle brut remet toute la trame à zéro. Les modèles enregistrés restent inchangés.
Cette commande nécessite une source mise à jour (`replay_reset` dans le statut).
Un ancien serveur/firmware sans statut Lecture/Pause est signalé explicitement :
le mettre à jour et le redémarrer avant d'utiliser ces boutons. Servir les nouveaux
fichiers web avec un ancien exécutable Windows ne met pas à jour le cœur CAN.

Le bouton ☾ / ☀ de l'en-tête bascule entre thème clair et sombre. Sans choix
enregistré, le thème suit celui du système, y compris ses changements en direct.
Le choix explicite est mémorisé dans ce navigateur et appliqué avant le chargement
des styles. Si le stockage local est bloqué, le bouton reste utilisable pour la
session sans empêcher les fonctions CAN.

Chaque modèle possède un bouton **▶ Lecture / ⏸ Pause**. Démarrez plusieurs
modèles pour envoyer plusieurs ID en parallèle ; ceux du même ID sont fusionnés.
Le bouton reflète l'état réel de la source, y compris après rechargement de la page.
Pause fige uniquement ce signal à sa dernière valeur pendant que les autres
continuent. Si tous les modèles d'un ID sont en pause, cet ID cesse d'émettre.
Lecture reprend les réglages et le rythme conservés, sans rattrapage des périodes
manquées. L'arrêt global efface aussi les configurations en pause ; le prochain
démarrage utilise l'intervalle et la variation choisis dans le formulaire.
Modifier ou supprimer un modèle retire uniquement son rejeu ; les modèles
inchangés conservent leur état, même si leurs indices changent.
La bibliothèque et les lectures sont sauvegardées ensemble dans `presets.json`
(version 1, champ optionnel `replay_state`), à chaque commande, pas à chaque trame.
Les octets figés sont ceux de la dernière commande sauvegardée ; les variations
reprennent sans rattrapage des périodes écoulées. Un ancien fichier reste lisible.
Un échec de sauvegarde est signalé et conserve les configurations actives.

**▶ Lecture** applique par défaut une variation aléatoire de **±5 % de l'étendue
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
Les modèles périodiques du même **bus + ID + type standard/étendu** sont
fusionnés : **une seule trame par période**, avec toutes leurs variations
indépendantes. Le dernier intervalle choisi s'applique au groupe ; réactiver le
même signal remplace son réglage sans doublon. Les bits non sélectionnés restent
ceux du premier modèle, même si les modèles suivants ont d'autres octets de fond.
À 0 %, le signal reste fixe et participe toujours à la fusion si sa DBC est chargée.
Des ID, bus ou types différents fonctionnent en parallèle (128 groupes maximum).
L'arrêt global coupe tous les groupes. Les DLC, empreintes DBC, signaux superposés
ou sélecteurs multiplexés incompatibles sont refusés sans modifier les envois actifs.
Sans DBC correspondante, le rejeu brut à 0 % remplace toute la trame de son groupe,
sans arrêter les autres groupes. Un rejeu brut variable doit être arrêté avant
d'y ajouter des signaux ciblés.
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

Android gzippe sa DBC avant publication. À chaque connexion, le SHA-256 du
**contenu décompressé** est comparé : si la référence source est absente ou
différente, Android lui envoie automatiquement sa DBC sélectionnée. Si les hashes
sont identiques, aucun transfert n’est effectué. Android ne télécharge plus
automatiquement une référence différente à la connexion, et le bouton manuel
de publication Android est retiré. Une importation web reste possible, mais une
future connexion Android la remplacera si elle diffère de sa sélection locale.
Aucune compression n'est effectuée par l'ESP.

Limites : archive gzip 1 Mio, contenu 2 Mio, 128 modèles, noms de 96 octets UTF-8,
blocs protocole de 768 octets et lignes JSON de 2048 octets. Le firmware vérifie
gzip/CRC, taille et hash avant activation. Les archives sont adressées par leur
contenu compressé ; un changement de référence passe par un manifeste atomique
versionné. Une interruption ou un échec d'écriture conserve la précédente DBC.
Le navigateur doit prendre en charge `DecompressionStream` (Edge/Chromium récents).

## Construire pour ESP32-C5

### CAN physique (mode par défaut de l'ESP)

Le pilote `esp_driver_twai` utilise les deux contrôleurs du C5.
Un transceiver externe adapté au bus est nécessaire ; le firmware configure
les GPIO logiques TX/RX, pas directement CAN-H/CAN-L.

| Voie logique | TX | RX | Débit par défaut | Au démarrage |
|---|---:|---:|---:|---|
| Confort | GPIO4 | GPIO5 | 125000 bit/s | Activée |
| Chargeur CD | -1 | -1 | 125000 bit/s | Désactivée, câblage non défini |

Réglages : `menuconfig` → **CAN bridge** → GPIO/débit de chaque voie et
**Physical CAN listen-only**. Une paire `-1/-1` désactive une voie. Broches
mémoire, USB, UART, boot, doublons et collisions CAN/KEY sont refusés avant
toute configuration de GPIO. Les valeurs par défaut reprennent la première
voie prévue dans la fiche de câblage du projet ; elles doivent correspondre
au montage réel. Les deux libellés de bus ne prouvent pas deux réseaux distincts
sur le véhicule : ne pas raccorder deux voies au même bus par défaut.

Sur la carte **v0.1**, le pilote reste en **écoute seule** : réception réelle,
sans émission ni acquittement CAN. Le dernier SDK compatible ne distingue pas
un succès TX d'une fin de tentative/erreur dans son API publique : les émissions
ne sont donc pas annoncées comme réussies ni activées sur cette carte. Avec une
carte v1.x et son SDK explicite, désactiver l'écoute seule à la compilation
autorise les commandes `send` et les rejeux explicites. Le pilote accepte CAN classique
standard/étendu, DLC 0–8 ; les trames FD et RTR ne sont pas publiées.

Les réceptions passent par une file ISR de 512 trames, vidée sans blocage dans
le ring commun et le journal gzip autonome. Les horodatages sont pris dans
l'interruption, avant la file. Les callbacks et leurs données restent en
IRAM/DRAM interne pendant les écritures flash. Les ressources permanentes du
pilote sont allouées avant le calcul des 50 % de SPIRAM disponibles pour le ring.

En mode normal, une émission n'est confirmée qu'après le retour matériel,
avec attente bornée à 20 ms et sans retry matériel automatique. Une expiration
est explicitement indéterminée : ne pas renvoyer automatiquement la commande.
Le buffer est conservé jusqu'à la fin matérielle ; une confirmation tardive est
journalisée sans produire un faux accusé initial. Une erreur de rejeu le met
en pause ; un changement de source arrête les rejeux et la simulation, et les
anciens rejeux restaurés ne sont jamais lancés automatiquement sur le physique.

`/api/status` expose `backend`, `backend_ready`, `backend_writable`,
`backend_error` et `can_hardware` : configuration/état de chaque voie,
`rx_dropped`, `rx_rejected`, erreurs RX/TX et état bus-off. Un bus-off reste
visible, sans simulateur de secours. Resélectionner **CAN matériel** réinitialise
le pilote et abandonne les anciennes transactions, sans les réémettre.

La compilation ne constitue pas un test électrique. Le flash sur COM6 et le
handshake USB ont été effectués le 2026-12-10 ; la réception sur les transceivers
et le bus réel du montage reste à valider.

Matériel interrogé : **ESP32-C5NR4 v0.1, PSRAM 4 Mo, flash 16 Mo, USB COM6**.
L'ancienne configuration de l'éditeur (`.vscode/settings.json`) pointait vers
ESP-IDF 5.4.0 et le compilateur `esp-14.2.0_20241119` dans le profil utilisateur.
Ces anciens dossiers peuvent ne plus être présents sur une nouvelle machine.

**Ne pas utiliser ESP-IDF 5.5.2 pour cette carte v0.1** : cette version n'accepte
que les puces v1.x. Le snapshot
[`d930a386dae78cfab75f313af3df67921e748fc4`](https://github.com/espressif/esp-idf/commit/d930a386dae78cfab75f313af3df67921e748fc4)
(5.5-dev, 2025-04-16) est le dernier SDK recommandé pour v0.1 dans le
[suivi officiel Espressif](https://github.com/espressif/esp-idf/issues/14021).
Il contient aussi le nouveau pilote TWAI, absent du tag 5.4 d'origine.

Restaurer cet environnement isolé avec :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/setup-sdk-v01.ps1
```

Le SDK va dans `../tools/esp-idf-c5-v01/`, les outils et Python dans
`../tools/espressif-c5-v01/`. Le script de compilation choisit ce SDK par défaut,
avec les réglages C5 v0.1 et un dossier **`build-idf-v01/` distinct**. Les outils
v5.5.2 existants restent intacts. Les contraintes Python locales conservent
`esptool==4.8.1`, compatible avec cette révision. Ne pas utiliser `--force` pour
contourner un refus de révision. `-SdkPath` reste disponible pour un autre matériel.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File esp/build-esp.ps1
```

En présence de verrous Windows sur les fichiers `.obj.d`, ajouter
`-KeepDependencyFiles` pour utiliser Ninja avec `-d keepdepfile`.

Pour compiler uniquement le firmware applicatif, sans préparer une nouvelle image
LittleFS, utiliser `-AppOnly`. Cela suffit pour une mise à jour d’application qui
conserve le stockage existant. Si `ccache` reste bloqué avant le lancement de GCC,
une relance avec `$env:CCACHE_DISABLE='1'` permet de compiler sans ce cache.
Le choix ne flashe rien et n’efface aucune donnée.

Sous Windows, le script réutilise/crée un lecteur `R:` via `subst` lorsque le SDK
est dans le long chemin du projet. Cela évite les erreurs d'en-têtes/librairies
du compilateur GCC. Choisir `-ShortDrive S:` si R: est occupé ; le mapping reste
disponible pour les commandes IDF/debug et peut être retiré avec `subst R: /D`.
Le script ne flashe rien. Les anciens `sdkconfig` Zigbee sont laissés en référence ;
le nouveau build utilise `sdkconfig.defaults` et son propre `build-idf-v01/sdkconfig`.

Sorties : `build-idf-v01/RT3_CAN_bridge.bin`, `bootloader/bootloader.bin`,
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
idf.py -B build-idf-v01 -p COM6 flash
# Première initialisation uniquement : cette commande écrase les données LittleFS.
idf.py -B build-idf-v01 -p COM6 storage-flash
```

L'image LittleFS est générée séparément et **n'est pas incluse** dans `idf.py flash`.
Le firmware ne formate jamais automatiquement un stockage absent ou corrompu.
Après la toute première initialisation, ne plus lancer `storage-flash` pour une
simple mise à jour de firmware. Les offsets de l'ancien projet étant différents,
le nouveau découpage nécessite cette initialisation explicite.

Le Wi-Fi ESP démarre en point d'accès **RT3-CAN**, mot de passe **rt3-can-setup**,
web http://192.168.4.1/ . Le mode station n'est pas implémenté dans cette version.
Les paramètres se règlent avec `idf.py -B build-idf-v01 menuconfig` → CAN bridge.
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
tampon RAM. Les historiques sont décodés/journalisés sans rejouer les actions.

### Capture autonome sur alimentation seule

Sans hôte USB réel et avec la **source physique** active, l'ESP enregistre les trames dans des fichiers
**gzip sur LittleFS**, clôturés chaque minute. La compression est en flux et les
écritures sont regroupées par blocs. Une minute très chargée peut produire
plusieurs fichiers, limités chacun à 1 Mio de JSON décompressé.

**Dès qu'un PC ou autoradio est détecté comme hôte USB**, même sans application
qui lit la queue, la tranche partielle est clôturée et le firmware revient au
fonctionnement RAM/transfert normal. Une alimentation USB seule ne déclenche
pas ce retour. Débrancher l'hôte réactive la capture autonome.

Les archives terminées survivent aux coupures ; seule la tranche en cours peut
être perdue. Au redémarrage, seuls les fichiers temporaires de capture inachevés
sont nettoyés. Aucun formatage automatique. Quota : **10 Mio**, sans effacement
des anciennes captures non récupérées. Si le stockage est plein ou indisponible,
la capture flash s'arrête explicitement (`capture_error` dans `/api/status`) et
la queue RAM continue. La DBC et les modèles ne sont pas supprimés.

L'appli Android mise à jour récupère automatiquement les gzip après connexion,
vérifie taille/SHA-256/intégrité gzip et les sauvegarde localement avant de les
supprimer de l'ESP. Une interruption laisse les fichiers récupérables sur l'ESP.
Dans les réglages du transport CAN, **Exporter les archives autonomes gzip (ZIP)**
exporte les gzip originaux pour analyse. Ce sont des historiques bruts, sans
exécution d'actions ni date civile inventée pour les démarrages antérieurs.
Le CSV des sessions CAN habituelles reste indépendant.

**Les trames simulées ne sont jamais archivées sur LittleFS** : simulation
automatique, envois manuels et rejeux sur le backend simulé restent uniquement
dans le tampon RAM et le flux direct. Passer du physique au simulateur clôture
la tranche physique en cours avant le changement ; aucun fichier de capture
simulé, même temporaire, n'est créé. Les archives physiques déjà présentes
restent récupérables et ne sont pas effacées lors du changement de source.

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

Le test flottant Android utilise **`keys_pulse`** : délai local de trois secondes,
puis impulsion de 500 ms temporisée côté ESP/Windows, indépendante de l’accusé.
La capacité `key_pulse:true` est annoncée dans hello/statut ; une ancienne
passerelle doit être mise à jour. Les impulsions ne se chevauchent pas et ne
remplacent pas un masque manuel déjà maintenu. `keys:0` libère et annule ; une
commande manuelle valide peut remplacer une impulsion. Un échec GPIO à la
libération est signalé sans faux zéro et la libération est retentée aux ticks
suivants. Aucun appui n’est persisté ou rejoué.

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
exécutées, APK signé. Firmware v0.1 flashé sur COM6, empreintes vérifiées,
handshake USB et accès LittleFS contrôlés ; environ 60 120 trames en PSRAM.
La liaison USB avec l'autoradio Android, le Wi-Fi, les GPIO et la réception CAN
électrique sur le véhicule restent à vérifier. Aucune installation APK implicite.
