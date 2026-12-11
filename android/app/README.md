# CANorama Android

## Collection de plugins ESP

**Réglages → Plugin** affiche les plugins fournis par Android, dont **CDCEmu**
en première entrée. Chaque plugin propose seulement **Lancer** (qui devient
**Arrêter** lorsqu’il est actif) et **Voir le log**, sans ligne de statut séparée.
Aucun ajout, édition JSON, import, suppression ou synchronisation
manuelle dans l’interface. Les définitions sont répertoriées dans
[assets/plugins/index.json](assets/plugins/index.json) ; le profil CDC est dans
[assets/plugins/CDCEmu.jsonc](assets/plugins/CDCEmu.jsonc).

À chaque connexion compatible et avant lancement, le catalogue Android fait foi :
les ID distants hors catalogue sont retirés, les JSON différents sont remplacés
par les définitions de l’application via SHA-256 et transfert par blocs. Les
anciennes préférences éditables restent conservées mais ne sont plus utilisées.
Une mise à jour validée est sauvegardée sur LittleFS et reste arrêtée jusqu’au
lancement demandé. Un contenu
identique conserve l’état d’exécution. Plusieurs plugins peuvent fonctionner sans
Android. Une panne TX
indéterminée suspend toutefois tous les plugins du même backend avant nouvel essai.
La collection est limitée à 16 plugins, 32 Kio de JSON par entrée et 128 Kio au total.
Le log est limité aux événements du plugin : chargement, synchronisation,
lancement/arrêt, changements de conditions, trames réellement émises et erreurs.
Il est lu en direct tant que la fenêtre reste ouverte. Les redémarrages et pertes
de lignes sont signalés ; les temps sont ceux de l’ESP, pas des dates inventées.
Journal volatil : 64 entrées par plugin sur l’ESP, 200 lignes dans la visionneuse,
sans écriture flash à chaque événement.

Le moteur ne connaît pas le CDC : il répète des octets sous conditions RX
masquées/fraîches. Il ne simule ni changement de piste ni temps de lecture.
Les bus (0 Confort, 1 Chargeur CD) et les délais du profil fourni sont à vérifier
sur la voiture. La carte ESP32-C5 v0.1 actuelle reste en écoute seule et sa voie
CDC est désactivée tant que son câblage n’est pas défini : le démarrage TX est
refusé explicitement, même si stockage et synchronisation sont disponibles.

Contrat : [protocole ESP](../../esp/PROTOCOL.md). Vérifications :
`tests/run-esp-plugin-tests.ps1`, `tests/run-can-bridge-tests.ps1`, test Android isolé
`tests/run-esp-plugins-device-tests.ps1 -Device <cible>`, compilation
`build.ps1 -BuildOnly`, tests natifs et TCP de la passerelle. Aucun flash,
formatage LittleFS ou déploiement sur l’autoradio réel n’est implicite.

## Changement rapide de page

Un double appui sur l’icône voiture de la barre de menu ouvre les pages du
dashboard sur trois colonnes. La page active est surlignée ; toucher une page
l’active et ferme le sélecteur. Le clic simple ouvre toujours le dashboard et
l’appui long conserve le mode Disposition.

Les widgets des pages déjà visitées conservent leur historique et leurs extrema
lors des changements de page. Une modification de configuration recharge les
widgets pour appliquer les nouvelles sources et dimensions.

## Radar de recul : affichage sans commande dédiée

Pour un overlay **Radar de recul** déclenché par **Marche arrière**, si aucune
source **Marche arrière** ni **Affichage radar** n'est configurée, un niveau
connu non nul sur n'importe lequel des six capteurs peut déclencher l'affichage.
Les sources et conversions propres à chaque capteur sont prises en compte.
Les niveaux inconnus, invalides ou indisponibles (`-1`) ne déclenchent rien.

Le filtre **Si valeur non nulle**, sans source de déclencheur dédiée, surveille
lui aussi l'ensemble des six capteurs, pas la source principale du widget.
L'overlay reste visible tant qu'au moins un capteur valide est non nul : la durée
« Sur changement » ne limite pas cet affichage. Une source de déclencheur dédiée,
si elle est choisie, conserve son rôle habituel.

Une source de commande configurée garde la priorité, même si sa valeur est
inactive ou indisponible : ce repli ne la remplace pas. Les conditions de
l'overlay, son activation, la liaison CAN, les commandes explicites de masquage
et le délai existant lorsque tous les niveaux sont nuls restent applicables.

Vérifications : `tests/run-dashboard-tests.ps1` et
`tests/run-portable-runtime-tests.ps1` sur l'émulateur avec l'APK mis à jour.
Le diagnostic optionnel `adb -s emulator-5554 shell am instrument -w -e liveRadar true com.fensoft.c4.portableruntime/.PortableRuntimeInstrumentation`
observe pendant sept secondes la liaison, les niveaux et la présence réelle de
l'overlay, sans modifier les réglages. Il nécessite le paquet de tests installé.

## Commandes vocales à la demande

La touche associée à **Assistant vocal** ouvre une petite carte temporaire, sans
affichage ni écoute au repos. Reconnaissance Google en français, actions locales
et expressions modifiables dans **Réglages → Vocal** ; Google TTS facultatif.
Pas de wake-word, contrôle du volume ou moteur de reconnaissance local ajouté.
Voir le [guide vocal](VOICE.md) pour les commandes, autorisations, sources DBC des
réponses, destinations GPS et validations matérielles.

## Volume et luminosité : Direct / Pourcentage

Dans l’éditeur d’un widget ou overlay **Volume** ou **Luminosité**, ouvrir
**Valeurs → Affichage du niveau** :

- **Direct** conserve la valeur décodée et ses décimales, sans la limiter à 100.
- **Pourcentage** convertit les bornes physiques DBC en 0–100 % : par exemple
  `16` sur une plage `0–32` devient `50 %`. L’unité et la jauge suivent ce mode.
  Les conversions facteur/décalage sont prises en compte ; une référence DBC
  absente ou une plage constante ne produit pas de pourcentage inventé.

Le choix est propre à chaque widget/overlay et conservé dans les sauvegardes.
Les sources internes déjà en % ne sont pas normalisées une seconde fois.
Ce réglage concerne l’affichage uniquement : il ne règle pas l’audio et ne
modifie pas la commande de luminosité Android. Les configurations sans ce champ
restent en mode Direct. Vérifications : tests de plages de jauges (JVM et UI),
widgets et sauvegardes de disposition.

## Pages libres, modèles et retrait du Centre véhicule

Le **Centre véhicule** et ses fenêtres/onglets ont été retirés : aucun bandeau,
menu, carte de catalogue ou ancien raccourci ne les rouvre. Les pages libres,
les widgets configurables et les overlays individuels restent indépendants.
**Historique**, **Entretien**, **Sources / intégrations** et **Apparence → DARK /
écran noir** ne dépendent pas d’un contrôleur de Centre.

Avant la migration locale, l’application conserve une archive brute distincte de
**Annuler la dernière restauration**. Les anciennes cartes/raccourcis supprimés ne
sont pas remplacés par un autre écran global. Les autres widgets gardent leur
position ; une page personnelle devenue vide est conservée. Les associations
apprises visant une action supprimée sont signalées comme **Action à réaffecter**.
Captures, trajets, favoris, DBC, pleins et rappels existants ne sont pas effacés.
La conservation des anciens carnets ne promet pas une nouvelle interface dédiée.
Une ancienne sauvegarde contenant ces cartes annonce leur retrait dans le
récapitulatif d’import, avant confirmation.

Les modèles prêts à copier se trouvent uniquement dans **Réglages → Sauvegarde /
restauration → Restaurer → Modèles**. Le modèle **Tableau de bord véhicule** réunit
**38 pages** et **24 overlays**, tous facultatifs et disponibles hors connexion.
Aucun élément n’est coché ou installé automatiquement ; **Essentielles** sélectionne
les quatre synthèses **Conduite**, **Économie**, **Alertes**, **Confort et stationnement**.
Les pages selon équipement sont identifiées sans présumer leur présence réelle.
La capacité active est de **64 pages** et **64 overlays** ; un dépassement bloque
l’opération entière, sans import partiel ni troncature d’un état ancien récupéré.

Les modèles utilisent **197 widgets graphiques** : cadrans, arcs, courbes,
voyants, silhouettes d’ouvrants et d’éclairage, boucles de ceinture, climatisation
et pression des pneus autour d’une vue de dessus. Les informations regroupées
utilisent des cartes compactes plutôt que des listes de texte. Les boucles
**Ouverte / Bouclée** restent distinctes des rappels de ceinture du véhicule.
Les modèles mis à jour se recopient par la restauration habituelle ; l’application
ne remplace pas automatiquement les pages déjà personnalisées.

**Réglages → Overlay** garde uniquement le catalogue générique commun, les instances
ajoutées et la permission Android de superposition. Les panneaux génériques couvrent
ouvrants, climatisation, multivaleurs, alertes, trajet, média, appel, navigation,
pneumatiques et liaison. Chaque instance peut recevoir des sources CAN/DBC, Android
ou locales, avec libellés, unités, conversions et conditions propres. Les sources et
interprétations préremplies d’un modèle restent éditables par instance ; les sources
Android optionnelles ne remplacent pas implicitement les signaux OEM.

Le modèle ne fournit aucune valeur opérationnelle de démonstration ni commande CAN.
La présence d’une définition dans une DBC ne garantit ni l’équipement ni l’émission
du signal. Une valeur absente, périmée ou invalide reste inconnue, distincte de zéro.
Les alertes sur changement prennent une référence initiale sans toutes apparaître
au démarrage ; répéter une valeur identique ne prolonge pas leur fenêtre. Les
conditions persistantes et les sources inconnues restent distinctes. Les copies
d’un overlay ont leurs propres durée, priorité, taille et position ; la priorité
départage les instances qui se recouvrent, sans regroupement RT3 automatique.

Les jauges d’overlay DBC respectent les bornes physiques et les conversions
facteur/décalage, y compris les facteurs négatifs. Une référence absente ou une
plage constante n’invente pas d’échelle 0–100. Les petites tuiles privilégient les
titres lisibles sur deux lignes et conservent leur texte complet accessible.

Vérifications : `tests/run-vehicle-dashboard-model-tests.ps1`,
`tests/run-dashboard-backup-tests.ps1`, `../../tests/run-dashboard-backup-selection-tests.ps1`,
`tests/run-portable-panels-tests.ps1`, `tests/run-portable-runtime-tests.ps1`,
`tests/run-overlay-policy-tests.ps1` et `tests/run-overlay-relocation-ui-tests.ps1`.
Les tests UI restent réservés à l’émulateur ; la validation sur véhicule est distincte.

## ADB au démarrage

L'accès aux notifications se règle dans **Réglages → Autorisations**. Les
observations Android restent toujours activées côté CANorama, sans interrupteur
supplémentaire ; elles ne lisent aucune notification tant que l'accès Android
n'est pas accordé. Les préférences de navigation restent dans Sources / intégrations.

Dans **Réglages → Autorisations**, **ADB on au démarrage** réactive le débogage
au démarrage Android et à l’ouverture de CANorama. L’option est désactivée par
défaut. La décocher supprime uniquement la réactivation automatique : une session
ADB déjà ouverte n’est pas coupée. L’application ne change ni le rôle USB, ni le
port TCP, ni l’authentification ADB du firmware.

Une configuration initiale est nécessaire après installation : déclarée par
l’APK, la permission système doit être accordée depuis une connexion ADB déjà
autorisée (ou root selon le firmware) :

```text
adb -s <appareil> shell pm grant com.fensoft.c4 android.permission.WRITE_SECURE_SETTINGS
```

Cette autorisation survit normalement aux redémarrages et mises à jour conservant
les données, pas à une désinstallation. Sans elle, l’activation est refusée avec
un message explicite. L’application ne s’accorde pas elle-même les droits root.
Sur le K706 examiné, le port réseau persistant est déjà configuré sur 9876 ; le
réglage restaure `adb_enabled`, il ne configure pas à lui seul un nouveau serveur
ADB réseau. Un firmware qui écrase le réglage après `BOOT_COMPLETED` ou un port
USB exclusivement hôte peut nécessiter une configuration propre au poste.

Tests émulateur : `tests/run-adb-startup-tests.ps1` (permission absente/accordée,
récepteur de démarrage, lancement de l’activité, commutateur et conservation du
choix, sans couper ADB). Un redémarrage physique complet reste à valider.

Application Android native de tableau de bord et d'associations de signaux CAN.
Android 6 minimum déclaré ; version expérimentale 0.1. Voir le
[bilan de préparation](RELEASE_0.1_REVIEW.md) pour les données manipulées, les
contrôles exécutés et les essais matériels explicitement écartés.

Version préparée : **0.1.1**, code interne **2**. Consulter le
[guide d'installation et de compilation](INSTALL.md), la
[notice de confidentialité](PRIVACY.md) et les
[licences et provenances](LICENSING.md). Le code original est sous
[licence MIT](../../LICENSE) ; les composants tiers gardent leurs propres licences.

La synchronisation reste inactive tant qu'une adresse HTTPS et un jeton n'ont pas
été renseignés. Les valeurs déjà configurées lors d'une mise à jour sont conservées.
Les sauvegardes Android Auto Backup sont désactivées. Le script de compilation
propose un mode debug et un mode de diffusion signé séparément (`-Release`).
Les captures et leurs lots en attente peuvent être supprimés ou annulés depuis
le logger. L'envoi automatique après configuration du serveur est conservé.

## Recherche et dernières valeurs CAN

Dans **CAN logger**, le champ de recherche filtre les captures du bus sélectionné
par ID hexadécimal/décimal, octets avec ou sans espaces et noms de messages/signaux
DBC, sans distinction de casse ni d’accents. Plusieurs mots affinent la recherche.
Sans DBC, la recherche brute reste disponible.

Le bouton **Log / Dernières valeurs** bascule entre les 100 dernières entrées
et la dernière trame enregistrée par ID et type CAN (standard/étendu), sans
doublons, y compris les ID peu fréquents sortis du log. Les marqueurs restent
dans le log uniquement. Ce filtre ne modifie ni les captures ni leurs exports.
Recherche et changement de mode restent utilisables sur l’instantané en pause.
Les deux vues dépendent des trames enregistrées : démarrer une capture pour
les alimenter. La recherche et le mode sont conservés à la recréation de l’activité.

Vérifications : `tests/run-dbc-signals-tests.ps1` et, après compilation et
installation de l’APK courant sur l’émulateur, `tests/run-can-monitor-tests.ps1`.
Ce dernier utilise une base de données de test isolée.

## Réglages par catégorie (2026-12-04)

Les réglages utilisent une barre de catégories à gauche : Liaison CAN, Véhicule
et DBC, Apparence, Overlay, Synchronisation, Autorisations et Applications. Le contenu
défile indépendamment à droite ; chaque catégorie conserve sa position, y compris
après une action, un chargement DBC ou une recréation de l'activité. Les boutons
partagent le même style sombre, leur retour tactile et leurs libellés accessibles.
Les raccourcis du bas restent modifiables depuis cet écran.

Test sur l'émulateur connecté au CAN Windows :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-settings-ui-tests.ps1`.
Le test vérifie les catégories, le test KEY flottant sans retour en haut, les positions
par catégorie, l'ajout/suppression de raccourcis et la recréation de l'activité.

## Mesures par associations DBC

La génération automatique de vitesse, régime, température moteur, consommation
et climatisation est supprimée, ainsi que la démo radar. Au démarrage, les mesures
sont indisponibles et les jauges affichent un tiret jusqu'au premier signal associé.
Une déconnexion CAN ou un changement de référence DBC les invalide.

Dans **Association → Rechercher / Apprendre → Fonction cible**, choisir
**SET Vitesse (km/h)**, **SET Régime moteur (tr/min)**,
**SET Température moteur (°C)**, **SET Consommation (L/100 km)**,
**SET Consommation moyenne (L/100 km)** ou **SET Climatisation (°C)**.
Les valeurs physiques décodées sont transmises sans conversion d'unité implicite.
Les cibles **SET Contact**, **SET Marche arrière** et **SET Défaut moteur**
interprètent zéro comme faux et toute valeur non nulle comme vrai.
Les cibles volume, luminosité et les six niveaux radar en barres restent disponibles.

La consommation moyenne associée alimente directement sa jauge. À défaut,
elle est calculée à partir du trajet lorsque vitesse et consommation sont connues.
Un trajet démarre après réception du contact actif et d'un régime supérieur à
500 tr/min. Son intégration attend la vitesse et la consommation ; un contact
inconnu après déconnexion ne vaut pas une coupure de contact reçue.

## Liaison CAN externe (2026-12-03)

Dans Réglages → Liaison CAN ESP / Windows, choisir TCP (adresse IP Windows,
port 29500 par défaut) ou USB ESP32-C5 natif. Le sélecteur USB liste uniquement
les périphériques Espressif Serial/JTAG CDC-ACM (303A:1001), pas les adaptateurs
CH340/CP210x. Brancher en mode hôte USB/OTG et accepter la permission Android,
puis Connecter. La liaison appartient au service de premier plan et continue
quand l’activité se ferme. Déconnecter ferme la session ; une liaison souhaitée
se reconnecte avec délais de 1 à 30 secondes, ping toutes les 5 secondes et
détection de silence après 15 secondes. Le firmware remet les quatre sorties
KEY à zéro quand la liaison se ferme. **Tester les sorties KEY** ouvre un panneau
flottant déplaçable (autorisation de superposition Android requise). Cocher KEY 1
à 4 permet de tester une sortie ou une combinaison : **Tester** lance le compte
à rebours **3–2–1**, puis une impulsion de **0,5 seconde**. La passerelle assure
le relâchement, indépendamment du délai de son accusé Android. Le panneau reste
visible au-dessus des autres applications. Retoucher pendant le compte à rebours
l’annule ; fermer le panneau ou changer de liaison annule un test non envoyé.
**Libérer les KEY** demande explicitement le masque zéro. Les tâches annulées ou
expirées sont vérifiées dans le verrou d’écriture et ne peuvent pas repartir plus
tard ni sur une nouvelle session. Ce panneau temporaire n’est pas sauvegardé.

Le firmware ESP / serveur Windows doit annoncer **`key_pulse: true`**. Une ancienne
version est signalée sans repli vers des sorties maintenues : mettre à jour la
passerelle pour le test temporisé. Les commandes manuelles `keys` restent
disponibles pour les autres usages. Un masque déjà maintenu ou une impulsion en
cours doit être libéré avant un nouveau test.

La génération CAN locale Android est retirée. Avant le handshake seulement,
les bannières ROM USB sont ignorées ;
hello est retenté sans rouvrir le port pendant le démarrage (limite 15 secondes).
Les mesures véhicule proviennent des associations DBC. L'état ESP reflète le transport.
L'interface web Android et son serveur HTTP ont été retirés : aucun port 8888
n'est ouvert par l'application. La composition et l'envoi de trames depuis une
interface web sont gérés côté ESP / Windows. La liaison CAN USB/TCP et la
synchronisation HTTPS Android sont conservées.

Le curseur boot/séquence est persisté après consommation, avant l’accusé
received. Les reconnexions dédupliquent et rattrapent le tampon disponible ;
les lacunes sont signalées. Les dates proviennent de l’ancre source reçue avant
le rattrapage. Les historiques passent dans le logger (si capture active) et
le décodeur avec leur date d’origine estimée ; ils ne modifient pas les valeurs
de direct et ne déclenchent ni association ni apprentissage ni superposition.
Les commandes send/keys non acquittées ne sont jamais renvoyées automatiquement.
Chaque commande (y compris les clics KEY différés) et chaque transaction DBC
garde le jeton de sa session d’origine : une reconnexion les invalide.
Les écritures sont sérialisées par session et bornées à cinq secondes ;
Déconnecter ferme la liaison sans attendre le verrou d’écriture.

À chaque connexion USB/TCP, le handshake compare le SHA-256 du contenu DBC UTF-8
sélectionné sur Android avec celui annoncé par ESP / Windows. **Même empreinte :
aucun transfert. DBC absente ou différente sur la source : envoi automatique de la
DBC Android**, par blocs gzip de 768 octets. Android fait désormais référence à
la connexion : il ne télécharge plus automatiquement une DBC serveur différente.
Le bouton « Publier la DBC » est supprimé des réglages ; l’état de synchronisation
reste visible dans Liaison CAN. Pour envoyer une sélection changée pendant une
liaison déjà ouverte, la reconnecter.

La référence mémorisée est chargée même sans activité ouverte ; l’envoi attend ce
chargement et une sélection locale déjà acceptée. Une référence absente/corrompue
est signalée, jamais remplacée silencieusement par la DBC par défaut. Comparaison
et envoi utilisent le même instantané immuable. Le SHA porte sur les octets
décompressés, pas sur l’en-tête gzip. L’archive est limitée à 1 Mio, le contenu à
2 Mio ; CRC gzip, taille et hash sont vérifiés avant activation atomique côté
source. Une coupure conserve la référence précédente ; la reconnexion revérifie
le hash, y compris si un accusé de commit s’est perdu. Le CAN et les commandes
KEY continuent pendant le transfert, sans rejouer d’ancienne commande sur une
nouvelle session.

Construction sans installation :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly`.
Test JVM indépendant du matériel :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1`.

### Archives autonomes de l'ESP

Sur alimentation seule, le firmware mis à jour enregistre les trames en gzip
sur LittleFS par minute. La détection d'un hôte USB (PC/autoradio), même sans
lecteur actif, le ramène immédiatement au mode RAM/transfert normal.

Après connexion, l'appli récupère automatiquement les archives en arrière-plan,
vérifie taille/SHA-256/intégrité gzip et rend leur copie locale durable avant
d'autoriser leur suppression sur l'ESP. Une interruption conserve les archives
distantes ; une reconnexion réutilise les copies locales déjà vérifiées.
Le panneau du transport propose **Exporter les archives autonomes gzip (ZIP)**.
Ce ZIP conserve les gzip JSONL originaux : boot, séquences et timestamps source.
Il est distinct du CSV des sessions CAN ; aucune action n'est rejouée et les
dates civiles des démarrages antérieurs ne sont pas inventées.

Test sans appareil :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-capture-tests.ps1`.
Tests TCP isolés et démarrage sans activité, sans publication sur le vrai ESP :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-dbc-sync-tests.ps1`.
La compilation ne valide pas le câblage USB réel ni les GPIO de la carte.
## Arrière-plans et transparence

Dans **Réglages → Arrière-plan → Changer le fond**, toucher une miniature :
Le catalogue comporte **31 fonds** : les six initiaux (Carbone, Bleu nuit,
Lignes turquoise, Topographie, Métal brossé, Horizon), plus Obsidienne, Ardoise,
Nid d’abeille, Carbone rouge, Bleu électrique, Maillage cuivre, Graphite diagonal,
Circuit ambre, Vagues émeraude, Aurore boréale, Forêt brumeuse, Dunes noires,
Horizon pourpre, Océan abyssal et Nébuleuse, ainsi que dix variantes claires :
Perle satinée, Aluminium brossé, Marbre ivoire, Bleu glacier, Lin naturel,
Vagues champagne, Dunes blanches, Brume alpine, Lignes sauge et Porcelaine hexagonale.
La grille défile avec trois colonnes
en paysage et deux en portrait, y compris la dernière rangée incomplète.
Le choix s'applique immédiatement à tous les écrans de l'activité principale et
reste enregistré après fermeture. Bleu nuit est le choix initial.
Les cartes et boutons sont légèrement transparents (82 % d'opacité), les icônes
à 90 %, et la barre de raccourcis à 63 %. Les textes et les mesures restent opaques.
L'entrée vidéo CVBS conserve son affichage vidéo.

Les visuels sont générés individuellement avec ImageGen en HD (au moins 1600 px de large)
dans [les fonds HD](assets/backgrounds/), et ne sont plus agrandis depuis les
vignettes de [l'ancienne planche](assets/backgrounds/backgrounds-atlas.png).
Le rendu recadre au centre sans déformation, puis réduit par étapes filtrées
jusqu'à la taille réelle de la vue. Les miniatures sont décodées avec
sous-échantillonnage et chaque vue conserve uniquement son image redimensionnée.
La voiture du radar conserve sa source HD transparente (1402 × 1122 px) ;
son détourage et sa rotation sont préparés une fois, puis sa réduction est
recalculée seulement lorsque la taille du radar change. Le dessin final se fait
pixel pour pixel, sans nouvelle interpolation à chaque rafraîchissement.

## Signaux favoris et associations DBC

**Réglages → Signaux favoris** centralise les signaux réutilisables :
**Apprendre · exactement 5 réceptions** conserve la détection par cinq appuis ;
**Ajouter depuis la DBC** permet de rechercher par identifiant, message ou nom,
avec choix du bus. Chaque favori reçoit un nom personnalisé et peut être renommé
ou retiré en touchant sa ligne. Sa valeur courante est affichée si disponible.
Retirer un favori ne supprime aucune association ni aucun widget existant.
L'identité inclut la DBC, le bus et le signal, jamais sa dernière valeur reçue.
Les favoris d'une autre DBC sont conservés et signalés comme indisponibles.

Dans **Réglages → Association**, **＋ Association** ouvre la sélection des favoris.
Association n'est plus une destination du menu principal. Ses anciens liens
ouvrent cette rubrique des réglages ; les commandes existantes sont conservées.
La page Mesures instantanées est retirée, ainsi que ses anciens raccourcis.
Les mesures restent disponibles dans les widgets. L'analyseur CAN utilise une
police plus compacte (13 sp pour les trames), sans modifier son décodage.
Les anciens boutons **Rechercher** et **Apprendre** sont déplacés dans les réglages.
Le sélecteur commun aux associations, widgets, entrées composites et overlays
présente à droite du bus le sélecteur **Tous / Récents / Favoris**, réglé sur
**Favoris** par défaut, même sans réception CAN. **Tous** affiche toute la DBC ;
**Récents** affiche les signaux reçus dans la session CAN en cours sur le bus choisi.
La recherche et la sélection sont conservées en changeant de filtre ou de bus.
Les noms personnalisés sont aussi recherchables.
Le bouton de source ouvre directement la DBC, sans menu intermédiaire. Le bouton
**Aucune** en bas permet de retirer la source sans sélectionner de signal.
Le choix retourne directement à l'éditeur du widget / overlay ; l'onglet **Valeurs**
regroupe la précision, l'unité et les conversions (facteur, décalage et min/max du signal).
Ces réglages font partie du brouillon et sont
validés lors de l'enregistrement du widget, pas dans une autre fenêtre.
Les anciens raccourcis
véhicule/radar et la reprise d'association ne sont plus proposés comme sources.
Les sources déjà enregistrées continuent de fonctionner et restent configurables.
Après le nom de l'association, l'éditeur permet de choisir filtre et cible.
La liste utilise des **cases à cocher**, conservées entre recherches et changements
de bus. Cocher un signal permet de créer une association simple ; cocher un ou plusieurs signaux
permet de créer une **fonction toutes les entrées à zéro**, sans limite à six.
Dans cette fonction, configurer le nom, **X** si toutes les valeurs physiques valent
zéro, **Y** si au moins une est non nulle, et une cible SET. Les entrées inconnues
ne valent pas zéro : aucune sortie avant réception de tous les signaux.
Les dernières valeurs de chaque entrée sont conservées jusqu'à déconnexion ou
changement de DBC. Tous les signaux d'une trame sont mis à jour ensemble avant
l'évaluation, une fois par fonction et par trame pertinente. SET Volume reste
strictement en affichage uniquement. Les fonctions se déplient, se modifient
(nom, X, Y, cible) et se suppriment depuis Association ; pour changer leurs
signaux, recréer une fonction avec la sélection souhaitée.
Chaque ajout est indépendant : plusieurs associations peuvent utiliser le même
signal avec des filtres différents (par exemple afficher sur 1 et cacher sur 0).
Le bouton **Apprendre** dans les favoris conserve le parcours par observation.
Il ouvre un écran dédié à la DBC, au décodage et à l'observation, sans demander de
nom. L'écran principal garde uniquement les associations enregistrées.
Chaque association occupe une ligne compacte (nom et cible), avec les icônes
crayon et corbeille à droite. La description est masquée par défaut : toucher
la ligne la déplie juste en dessous sur toute la largeur ; toucher à nouveau
la replie. Plusieurs associations peuvent rester ouvertes. La suppression
conserve sa confirmation et les icônes restent indépendantes du dépliage.
Presser cinq fois le bouton à reconnaître : les candidats sont analysés et
actualisés **automatiquement toutes les deux secondes**. Rechercher et cocher
les signaux à garder, toucher **Ajouter aux favoris (N)**, puis nommer chaque signal.
Aucune action n'est créée et aucune cible n'est demandée à ce stade. Le bouton **DBC et décodage**
ouvre les détails complets. L'ancien **SET · marqueur simulé** reste compatible ;
les nouvelles fonctions **SET Volume** et **SET Luminosité** transmettent la valeur
décodée au réglage choisi.

L'écran Apprendre propose un filtre numérique séparé de la recherche : toutes
les valeurs, =, ≠, <, ≤, >, ≥ ou intervalle inclusif. Il compare la valeur physique
après facteur et décalage DBC, sans arrondi de comparaison, y compris sur 64 bits.
Ce filtre change uniquement l'affichage, sans effacer les coches ni le comptage.

Le crayon d'une association et l'import ouvrent le même éditeur : filtre de
valeur décodée et fonction cible. Passer à **SET Volume** ou **SET Luminosité**
sélectionne par défaut toutes les valeurs ; il reste possible d'ajouter un seuil
ou une plage. Chaque nouvelle valeur du même signal et de la même DBC qui passe
ce filtre est transmise directement en pourcentage, arrondie puis bornée à 0–100.
Il n'y a pas de conversion automatique de l'échelle DBC : un signal allant de
0 à 30 envoie directement 0 à 30 %.
**Le volume audio du poste doit rester à 100 % : il est géré par l'amplificateur
de la voiture. SET Volume mémorise et affiche uniquement la valeur décodée.**
L'application n'appelle aucun réglage audio Android ni commande de volume MCU.
La permission MODIFY_AUDIO_SETTINGS n'est plus demandée. Les commandes VOL +/−
restent elles aussi des mises à jour de la valeur affichée.
SET Luminosité utilise le réglage système avec son autorisation habituelle.

Les cibles **Parking · afficher** et **Parking · cacher** pilotent le radar de
stationnement existant. Cacher est prioritaire sur marche arrière et démo ;
Afficher permet de l'ouvrir sans marche arrière. Le forçage reste en mémoire
pendant la vie du service. L'autorisation de superposition et les états de
connexion restent nécessaires.
Les six cibles **SET Parking avant/arrière gauche/centre/droite** utilisent les
**barres**, pas des centimètres. Les bornes min/max du signal DBC associé déclarent
son échelle : minimum = zéro barre, maximum = toutes les barres. Exemple 0…7 :
valeur 3 = **trois segments sur sept**, valeur 7 = sept segments allumés. Chaque
capteur conserve sa propre capacité ; les segments non allumés restent visibles
en gris. Le radar n'affiche aucun libellé ni compteur : les segments espacés
suivent les coins arrondis des pare-chocs, avec des rangées alignées entre les
secteurs gauche, centre et droit. Les couleurs passent du vert au
jaune puis au rouge selon le remplissage, sans seuil de distance fixe.
Les valeurs hors plage/non entières et les bornes invalides restent indisponibles
(tiret). Une échelle doit comporter 1 à 64 barres entières pour être exploitable
sur la superposition. Un changement de DBC ou une déconnexion invalide les
anciennes valeurs et leurs échelles. Les identifiants des associations existantes
ne changent pas. Une fonction multi-entrées destinée au radar déduit sa plage de
ses deux sorties configurées, plutôt que d'une entrée choisie arbitrairement.

Le radar se déplace au doigt. Au relâchement, il s'aligne sur les axes du centre
s'il en est proche (jusqu'à environ 24 dp, réduit sur les petits écrans).
Sa position relative est conservée après fermeture/réapparition du popup et
redémarrage du service, et réadaptée à un changement de taille/orientation.
Le déplacement reste dans les limites de l'écran ; les touches hors du radar
continuent d'atteindre l'application sous-jacente. Une annulation du geste ne
remplace pas la position enregistrée. Le masquage automatique des six valeurs à
zéro attend la fin de l'interaction avant de reprendre son délai.

Les candidats sont les couples signal / valeur brute reçus exactement cinq fois
pendant l'observation, avec la DBC de début de session. Les autres octets peuvent
changer sans empêcher la reconnaissance. Quatre ou six réceptions sont exclues.
Ce comptage porte sur les réceptions, pas sur les changements d'état ni sur des
appuis détectés : des valeurs périodiques ou constantes peuvent aussi être candidates.
Le comptage reste cumulatif pendant la session ; l'analyse périodique ne le remet
pas à zéro. Les coches et la recherche restent stables. Un signal coché conserve
son instantané même si une sixième réception le retire des candidats courants.
Ajouter aux favoris arrête l'observation. Chaque favori est enregistré après
validation de son nom ; une annulation conserve les autres sélections non importées.
Plusieurs valeurs sélectionnées d'un même signal sur le même bus ne créent qu'un favori.
L'association mémorise le bus, la référence DBC, le signal, le filtre et sa cible.
Une ancienne association garde son déclenchement par valeur brute exacte tant
qu'elle n'est pas reconfigurée ; les nouvelles règles suivent les valeurs décodées
autorisées par leur filtre, indépendamment de l'échantillon utilisé pour apprendre.
Une autre référence DBC ne déclenche pas cette association. Les anciennes associations
sur trames brutes sont conservées.

Les actions sont suspendues pendant l'apprentissage. Annuler, changer d'écran ou
quitter l'activité annule l'observation. Plus de 16 384 couples distincts invalident
la session plutôt que de proposer des résultats partiels.

Le décodage DBC, l'apprentissage et les associations utilisent les trames reçues
par la liaison CAN ESP / Windows. L'apprentissage fonctionne sans capture du logger.

Vérification :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1`.
Les filtres et fonctions SET sont aussi vérifiés par
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-association-rules-tests.ps1`.
Les fonctions à nombre variable (1, 2, 5, 6, 9) et sorties booléennes sont vérifiées par
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-six-input-tests.ps1`.

## Choix du véhicule et génération DBC hors ligne

Dans **Réglages → Véhicule et DBC → Choisir mon véhicule**, rechercher le modèle
et sélectionner sa version. Pour la C4 I 2004–2011, choisir **citroen C4 I · c4**
(fiche PSA-RE B5). La DBC du bus `LS.CONF` est générée en Java dans l'application,
mise en cache et conservée après redémarrage. Le bouton **Utiliser la DBC confort
embarquée** revient à la référence confort préparée précédemment. **Exporter la
DBC sélectionnée** enregistre le fichier avec le sélecteur de documents Android.

Le [dépôt PSA-RE complet](assets/psa-re.zip) est embarqué comme archive source ZIP,
sans historique Git, à la révision `67f7581e7622410efdbb29c7eda3b86982b9b450`.
Le [manifeste](assets/psa-re-provenance.json) conserve les empreintes des assets
et de SnakeYAML 2.7 (licence Apache 2.0 dans [libs](libs/)). Aucune connexion
réseau n'est nécessaire pour lister les véhicules ou générer leur DBC.

Le catalogue propose les 77 versions disposant de `LS.CONF` dans cette révision.

Chaque DBC de véhicule générée (ou reprise du cache) est aussi mise dans une
file SQLite persistante puis envoyée automatiquement au backend, avec reprise
après coupure réseau ou redémarrage. L'adresse HTTPS et le jeton des trajets
sont réutilisés ; le chemin de réception est `/api/c4_vts/dbcs`. L'état d'envoi
figure sous le véhicule dans les réglages, avec un bouton de nouvelle tentative.
Le backend 0.5.0 et l'intégration HA 0.4.0 sont nécessaires ; voir les
[instructions de mise à jour](../../ha_addons/c4_backend/DOCS.md).
Le viewer propose les DBC reçues pour les dumps du même bus, sans doublons ni
écrasement des modifications faites dans l'éditeur web.

Le [convertisseur](src/com/fensoft/c4/PsaDbcConverter.java) résout l'architecture,
son héritage et les fichiers de trames du bus. Il conserve les positions
Motorola/Intel, le signe, les facteurs, les valeurs énumérées et les périodes.
Les identifiants ambigus sont exclus avec un avertissement visible dans
**Détails de la référence**. B5/c4 produit 298 trames et 2 745 signaux.
Les trames ISO-TP restent des transports bruts ; les variantes YAML non
représentables en DBC restent dans l'archive.

Le logger décode les valeurs, unités et libellés de signaux de la référence
sélectionnée sur les deux points de capture. Les trames inconnues restent brutes.
Les libellés historiques Confort et Chargeur CD désignent
deux points d'accès au même réseau logique CAN confort ; ils ne correspondent pas
à deux réseaux indépendants.
Une source ESP / Windows peut encore fournir des trames synthétiques : une
correspondance d'ID ne valide pas leur sens sur un véhicule réel.
La DBC n'active aucune émission CAN.

Vérification locale :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-tests.ps1 -AllVehicles
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Après la génération de tous les véhicules, `python android/app/tests/verify-dbc-exports.py`
vérifie indépendamment les sorties avec cantools 45.3.0 et compare chaque signal
B5 à la référence Python figée.

`-BuildOnly` compile et signe l'APK sans déploiement. Sans ce paramètre, le script
installe et lance l'application dans l'émulateur `emulator-5554` par défaut.
La variable `C4_DEVICE` permet de choisir explicitement une autre cible.

## Backend HAOS — mise à jour du 2 décembre 2026

Le service Android dispose désormais d'une file SQLite de trajets terminés et
d'un envoi HTTPS avec jeton Bearer et clé d'idempotence. Le backend correspondant
est dans [ha_addons/c4_backend](../../ha_addons/c4_backend/README.md) ; consulter
[sa configuration Android](../../ha_addons/c4_backend/DOCS.md#réglage-android).
Le bouton disquette du logger sauvegarde maintenant les nouvelles entrées et
déclenche leur envoi HTTPS vers `/api/c4_vts/captures`. La capture peut continuer ;
la file SQLite reprend les lots en attente et ne les acquitte qu'après confirmation
du serveur. Le backend les liste directement dans Dumps CAN et applique la DBC
enregistrée active pour leur bus. L'export CSV reste facultatif et séparé.
Les mesures Android suivent les associations DBC ; leur origine réelle ou
simulée dépend de la source CAN ESP / Windows connectée.

L'interface de l'autoradio utilise des composants Android natifs. L'application
n'héberge plus de page web ni de serveur HTTP local. Les fichiers de l'ancien
simulateur web et l'image de référence sont conservés dans les sources, mais
exclus de l'APK. Les trajets et captures sont persistés dans SQLite ; la liaison
CAN et les superpositions appartiennent au service de premier plan.

La cible **SET Parking affichage** est booléenne : sorties **Faux · masquer** et **Vrai · afficher**. Les signaux DBC booléens sont proposés avec les autres signaux. Six capteurs radar à zéro barre pendant deux secondes masquent automatiquement le popup.

## Vingt thèmes visuels (2026-12-05)

Dans **Réglages → Apparence → Choisir un thème**, les vingt vignettes présentent
les palettes sur un widget identique : OEM Ambre, Carbone Sport, Bleu Nuit,
OLED Minimal, GT Rouge, Rallye, Endurance, Cockpit Aviation, Électrique Cyan,
Émeraude, Métal Brossé, Titane Premium, Ivoire Classique, LCD Rétro,
Synthwave, Cyberpunk, Topographie, Horizon, Plein Jour et Nuit Rouge.

Le choix applique immédiatement le fond, les cartes, les textes, les commandes,
les raccourcis et les couleurs des jauges, puis reste enregistré après fermeture.
Le type et la présentation se choisissent désormais **pour chaque widget**
depuis l’accueil. Les anciens réglages globaux sont conservés pour compatibilité,
mais ne remplacent pas la configuration individuelle. Choisir un autre thème
conserve la disposition et les widgets.
Les mesures inconnues restent indisponibles, sans aiguille ni progression fictive.
Les alertes et la vidéo CVBS gardent leur fonctionnement.

**Style d’origine** restaure la présentation antérieure. Les installations existantes
conservent cette présentation tant qu’aucun thème n’est choisi. **Changer le fond**
permet toujours de choisir l’un des six fonds HD indépendamment de la palette ;
choisir ensuite un thème rétablit son propre fond. Les fenêtres système Android
et les boîtes de dialogue standard conservent leur style Android.

Validation du catalogue et du contraste :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-tests.ps1`.
Parcours des vingt vignettes et persistance sur l’émulateur :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-ui-tests.ps1`.
Ce dernier nécessite l’APK courant déjà installé avec la clé debug du projet et
un émulateur réservé au test ; il restaure les préférences de thème initiales.

Validation des échelles et formats des widgets :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-widget-tests.ps1`.
L’ancien parcours de choix global est remplacé par le test du tableau de bord
modulaire ci-dessous.

## Accueil 8 × 5 et overlays individuels (2026-12-05)

L’accueil utilise exactement **8 colonnes et 5 lignes** dans l’espace disponible
au-dessus des raccourcis, sans bandeau de titre. Activer **Réglages → Apparence →
Mode Disposition**, ou maintenir la barre de menu (un appui long sur une de ses
icônes active aussi ce mode). Le bouton **＋** apparaît alors dans la barre du bas
et propose **Ajouter une icône** ou **Ajouter un widget**. Ce dernier ouvre un
catalogue de **36 modèles**. Hors mode Disposition, le bouton ＋ reste masqué.
En mode Disposition uniquement, toucher un widget ouvre sa configuration ; glisser directement le widget au doigt le déplace dans
la grille lorsque le mode Disposition est actif. Ce mode révèle les cases ; largeur, hauteur, colonne et ligne
se règlent aussi dans l’éditeur. Les chevauchements et sorties de grille sont
refusés sans perdre la configuration précédente. Aucun appui long préalable
n’est nécessaire : le widget suit le doigt, surligne les cases visées selon leur disponibilité,
puis s’aligne sur la grille au relâchement. Un emplacement occupé ou un geste
annulé restaure la position initiale. Le mode reste actif lors de la
navigation et d’une recréation de l’activité. Pour le quitter, utiliser les
paramètres, maintenir le fond de la barre de menu ou maintenir le bouton ＋.
Hors de ce mode, les mesures restent en lecture seule : ni configuration,
ajout, suppression ni déplacement. Les widgets raccourcis continuent à ouvrir
leur écran normalement.

Les modèles comprennent chiffres, cadran, arc, segments, barres horizontale et
verticale, historique cinq minutes, voyant, texte conditionnel, min/max, vitesse,
régime, température, consommations, climatisation, contact, marche arrière,
défaut moteur, radar, volume, luminosité, horloge, date, informations de trajet,
liaison et bus CAN, alertes et raccourcis logger/réglages/caméra/historique.
Chaque instance possède son titre, son unité, son style, sa couleur, son échelle,
ses décimales et son seuil. Min/max et historique sont propres à la vue courante.

L’éditeur de widget dispose d’un **aperçu en direct** et de quatre onglets :
**Signaux** (choix des sources), **Valeurs** (précision, unité et conversions),
**Apparence** (présentation, couleurs, échelle de jauge et textes), **Disposition**
(page, taille et grille interactive). Le titre et l'activation restent dans l'en-tête.
Dans Disposition, les sections suivent l'ordre **Tailles prédéfinies**, **Taille du
widget** (largeur/hauteur personnalisées), **Page du widget**, puis **Emplacement
sur la grille**. Les presets 1×1, 2×1, 2×2, 4×2, 2×3 et 8×5 ne modifient que les
dimensions ; la page et la position restent inchangées. Le preset correspondant
aux dimensions actuelles est surligné, sans empêcher les dimensions intermédiaires.
En paysage, l’aperçu reste à gauche ; en portrait, il est placé au-dessus des
réglages et s’efface lorsque le clavier prend de la place. **Position précise**
affiche les coordonnées numériques si nécessaire. **Annuler**, **Enregistrer**
et la suppression restent accessibles dans le pied de fenêtre ; aucune
modification du brouillon n’est persistée avant Enregistrer. Les erreurs sont
affichées dans la fenêtre sans la fermer. Les couleurs explicites s’appliquent
aussi aux grands chiffres et à l’horloge, indépendamment du thème.

**Source de la valeur** permet de choisir directement un signal dans la DBC,
son bus, son facteur et son décalage, ou de réutiliser une mesure interne / une
association existante. Une source DBC appartient à sa référence : elle devient
indisponible après changement de DBC ou déconnexion. Les widgets véhicule
spécialisés (vitesse, régime, contact, consommation…) alimentent également les
mesures internes et les trajets. Si plusieurs instances visent une même mesure
interne, la première instance activée avec une source DBC en est propriétaire ;
leurs affichages individuels restent indépendants. Les changements de titre,
couleur ou disposition n’invalident pas les mesures du trajet.

**Réglages → Overlay → Ajouter un overlay** propose **32 modèles**, dans l’ordre
radar de recul, volume, luminosité, puis instruments, alertes et informations.
Chaque overlay se configure, s’active et se supprime indépendamment : signal,
style, neuf positions d’ancrage, taille 50–200 %, déclenchement permanent, sur
changement, non nul, supérieur/inférieur au seuil, ou marche arrière. Sur
changement, la durée est réglable entre 1 et 120 secondes. Une source de
déclenchement séparée est facultative. Les fenêtres sont déplaçables et leur
position est mémorisée ; **Aperçu 5 s** utilise les valeurs disponibles, sans démo
de signaux. Android doit autoriser les superpositions.

L’ajout utilise un **catalogue de cartes avec miniatures** et une recherche sans
distinction d’accents. Radar, volume et luminosité restent présentés en tête.
Le catalogue des widgets utilise la même présentation. L’éditeur d’overlay reprend
l’aperçu en direct et le pied de fenêtre fixe des widgets, avec les onglets
**Signaux**, **Valeurs**, **Apparence**, **Disposition**, **Déclenchement**.
Disposition regroupe les neuf ancrages et la taille 50–200 %. Déclenchement regroupe
la condition, sa durée, le seuil et sa source optionnelle ; la conversion de cette
source se règle dans Valeurs. Les champs
inutiles au déclencheur choisi sont masqués sans effacer leur configuration.
Aucune fenêtre flottante n’est créée par le catalogue ou par l’aperçu de l’éditeur,
et **Annuler** ne modifie pas les overlays enregistrés.
Les overlays sont présentés **un par ligne**, quelle que soit l’orientation,
dans le catalogue et dans la liste des overlays configurés. Cette dernière utilise
des lignes compactes : interrupteur d’activation, nom/déclencheur et bouton
d’aperçu ; toucher la ligne ouvre la configuration. Le catalogue des widgets garde
sa grille de cartes.

Le radar conserve les six capteurs, leurs échelles DBC et le masquage après
deux secondes lorsque les six capteurs connus sont à zéro ; un glissement en
cours suspend ce délai. Ses capteurs, la marche arrière et le signal d’affichage
se configurent dans son éditeur. Volume reste strictement en affichage ; une
source luminosité peut piloter Android avec l’autorisation correspondante.

À la première ouverture avec une DBC chargée, les associations d’affichage
simples **sans filtre** de cette référence sont transférées dans les widgets ou
overlays correspondants, si la place le permet et sans écraser une source déjà
personnalisée. Elles disparaissent de la liste des commandes et ne s’exécutent
plus comme règles globales ; leurs originaux restent archivés dans les
préférences pour préserver les données. Les fonctions multi-entrées, filtres et
commandes restent dans **Association**. Une nouvelle installation commence vide ;
une installation existante conserve un tableau de bord initial et les trois
overlays historiques.

Vérifications :

- `tests/run-dashboard-tests.ps1` : placement/collisions, transformations,
  références DBC, priorité des sources et déclencheurs temporisés.
- `tests/run-dashboard-ui-tests.ps1` : émulateur réservé au test avec autorisation
  de superposition et APK courant installé ; choix réel d’un signal DBC,
  ajout/modification/annulation/suppression, persistance après recréation,
  migration isolée, attachement/retrait de vraies fenêtres Android et rendu des
  36 modèles. Restaure les préférences initiales du tableau de bord. Captures
  dans le dossier externe de l’application `dashboard-previews/`.

## Sauvegardes, restauration et modèles

Dans **Réglages → Sauvegarde / restauration**, **Sauvegarder** demande les sections
à inclure : pages avec leurs widgets, overlays, signaux favoris. Le document est
figé avant le choix de destination **Fichier local**, **Cloud** ou **Cloud et fichier
local**, y compris si Android recrée l’activité pendant le sélecteur système.

**Restaurer → Fichier local / Cloud / Modèles** emprunte un parcours commun :

1. Choisir individuellement les pages et overlays, et éventuellement les favoris.
   Rien n’est présélectionné, même pour un fichier d’une seule page. La recherche
   conserve les sélections masquées ; les familles et **Essentielles** sont des
   raccourcis explicites. Une page est copiée avec tous ses widgets.
2. Choisir **Tout remplacer** ou **Ajouter (append)**, sans mode proposé par défaut.
   Le même mode s’applique aux pages, overlays et favoris effectivement choisis.
3. Vérifier le récapitulatif : source, pages/widgets, éléments conservés ou retirés,
   doublons renommés, anciennes cartes obsolètes, compatibilité DBC et totaux finaux.
4. Confirmer **Restaurer**. Annuler à une étape ne modifie ni disposition ni DBC.

Le **mode Disposition** protège la restauration et son annulation. Le bouton
**Activer le mode Disposition** dans cette catégorie le déverrouille sans restaurer
quoi que ce soit. La sauvegarde reste possible hors édition.

En remplacement, toutes les pages actuelles sont remplacées seulement si des pages
ont été choisies ; la première importée est ouverte. Overlays et favoris non choisis
restent strictement conservés. Une section explicitement vide ne peut effacer les
overlays actuels qu’après sélection et récapitulatif explicite de cet effet.

En ajout, les pages choisies suivent les pages actuelles, sans fusion par nom. Elles
reçoivent de nouveaux identifiants ; les doublons prennent les suffixes **(2)**,
**(3)**… annoncés avant confirmation. Les overlays choisis sont ajoutés comme copies
indépendantes ; les favoris sont fusionnés par référence/bus/signal, en gardant les
noms locaux. La page actuelle reste ouverte ; **Ouvrir les pages ajoutées** est proposé
après réussite. Ajouter deux fois le même modèle conserve deux copies indépendantes.

Le format `CANorama.dashboard` **version 3** importe aussi les versions 1 et 2.
Il conserve la grille **8 × 5**, les sources/conversions/interprétations, les réglages
par instance et les positions flottantes normalisées. Les identifiants, références
de pages, collisions, nombres et limites sont validés avant toute écriture :
**64 pages actives**, **40 widgets par page**, **64 overlays**, **32 Mio UTF-8**.
Une configuration locale récupérée au-delà de la capacité n’est pas tronquée ; son
état précédent peut être récupéré par **Annuler la dernière restauration**, y compris
la page sélectionnée. L’enregistrement est atomique ; un échec ne laisse pas une
demi-restauration et conserve l’état précédent.

Cette restauration porte uniquement sur l’affichage. Elle ne modifie ni associations
CAN/KEY, ni DBC active, jetons, intégrations, captures, trajets, carnets, thème ou
fond global. Les sections étrangères d’un fichier global ne sont pas appliquées.
Les références nécessaires sont calculées sur la sélection effective. Une DBC
incompatible n’est jamais sélectionnée ni réassociée automatiquement : les pages
peuvent être préparées hors ligne avec leurs sources indisponibles.

### Catalogue embarqué

[Tableau de bord véhicule](assets/dashboard-presets/vehicle-dashboard.json) propose
38 pages d’usage courant et 24 overlays facultatifs, sans catalogue technique caché.
Les quatre synthèses et les variantes selon équipement appartiennent à cette même
bibliothèque. Les anciens fichiers restent lisibles pour compatibilité ; aucun
bouton séparé Profils C4 I / Profils RT3 ne contourne la sélection commune.

La référence technique est **Citroën C4 I, B5/c4, AEE2004.full, bus LS.CONF**, issue
de PSA-RE embarqué à la révision `67f7581e7622410efdbb29c7eda3b86982b9b450` (pas
B5/picasso), SHA-256
`8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf`.
Les associations attendues sont versionnées dans la
[définition des modèles](../scripts/vehicle-model-definition.json). Les conversions,
gardes et déclencheurs sont construits par le
[générateur](../scripts/generate-vehicle-model.mjs), sans dépendance aux notes locales.
Après génération de la DBC canonique par `tests/run-c4-dashboard-presets-tests.ps1`,
exécuter depuis la racine `node android/scripts/generate-vehicle-model.mjs` pour
reproduire l’asset embarqué ; un autre chemin DBC peut être passé en argument.
Les consignes de climatisation, pressions de pneus et distances de navigation sont
interprétées, pas affichées comme codes bruts. Une définition candidate n’est pas
une validation sur le véhicule ; aucune émission ou commande n’est ajoutée.

Vérifications : `tests/run-dashboard-backup-tests.ps1` (SAF, sélection, modèles,
annulation, undo et positions réelles), `../../tests/run-dashboard-backup-selection-tests.ps1`
(sélection fine, références, identifiants, capacité et aller-retour de 64 pages
complètes dépassant 2 Mio), `tests/run-dashboard-cloud-ui-tests.ps1` et
`tests/run-vehicle-dashboard-model-tests.ps1` (DBC exacte, 38 pages, 24 overlays,
conversions et déclencheurs). Ce sont des contrôles logiciels/émulateur, pas une
recette sur véhicule.

# Appairage HA sans copie de token

Dans **Réglages → Synchronisation · HA → Configurer la connexion Home Assistant**, renseigner
le serveur et le nom de l’appareil, puis **Générer un token et demander l’accès**.
Garder la fenêtre ouverte et accepter la demande dans l’application C4 de HA.
Le token est généré avec SecureRandom et n’est enregistré sur Android qu’après
confirmation de l’acceptation. Le compte HA accepté reste sur disque ; seules
les dix dernières demandes sont en RAM (expiration après dix minutes).
La configuration manuelle par token existant reste disponible. Cette fonction
nécessite le backend 0.6.0 et un redémarrage HA après installation de son relais.

Le menu **Synchronisation · HA** regroupe la connexion à l’intégration C4 VTS de
Home Assistant et l’état des envois CAN et DBC. **Réessayer** apparaît seulement
après une tentative laissant des envois en échec ; il disparaît pendant la nouvelle
tentative et après réussite. Les reprises automatiques restent actives toutes les
30 secondes. **Options avancées** contient l’annulation des envois CAN en attente.
L’annulation conserve les captures locales ; les prochains
enregistrements restent envoyés automatiquement. Le logger conserve les actions
de capture et de suppression locale, sans réglages d’envoi HA.

### Pages du dashboard

L’accueil peut contenir jusqu’à **64 pages**, chacune avec sa grille indépendante
**8 × 5**. Les onglets en bas permettent de choisir une page ; hors mode
Disposition, un balayage horizontal dans la grille passe à la page voisine.
La dernière page ouverte est conservée au redémarrage. Aucun header n’est ajouté.

En **mode Disposition** :

- **+ → Ajouter une page** crée une page vide et la sélectionne.
- **•••** près des onglets permet d’ajouter, renommer, réordonner ou supprimer
  la page courante. Une suppression demande confirmation et retire ses widgets ;
  la dernière page ne peut pas être supprimée.
- **Configurer le widget → Disposition → Page du widget** déplace le widget vers
  une autre page. Les collisions sont vérifiées uniquement sur la destination.
- **Réglages → Apparence → Gérer les pages du dashboard** active ce mode et ouvre
  la gestion. Les gestes de déplacement des widgets restent prioritaires en édition.

Seule la page affichée crée et actualise ses vues ; restaurer un catalogue ne
crée pas toutes ses pages en arrière-plan. Les overlays restent globaux et explicites.
La sauvegarde JSON **version 3** inclut toutes les pages, leur ordre, leurs noms,
la page ouverte, tous les widgets et les overlays avec leurs positions. Une restauration
ouvre la première page remplacée ou conserve la page actuelle en ajout ; son annulation
rétablit l’état précédent. Les fichiers version 1 sans pages restent importables
sous la forme d’une page « Accueil » ; les anciennes versions multipages gardent leur structure.
### Récupération des pages manquantes

Si un ancien état local référence une page absente de la liste des pages,
l’application récupère cette page au chargement, en conservant son identifiant et
les widgets à leur position d’origine. Sources DBC, conversions et overlays ne
sont pas réécrits. Une sélection de page devenue invalide revient à la première page.
Cette récupération permet aussi de sauvegarder l’état précédent avant une
restauration et de l’annuler ensuite, même lorsque cet état était incohérent.
La création reste limitée à 64 pages ; des pages récupérées supplémentaires sont
conservées plutôt que supprimées. Les imports restent validés : aucune référence
de page inconnue n’est ignorée et aucun widget n’est supprimé silencieusement.
### Animation des pages

Les changements par balayage et par onglet utilisent une transition horizontale
de 240 ms, dans le sens de navigation. Le fond et les menus restent fixes.
Les instruments et leurs historiques sont conservés ; la capture temporaire est
libérée en fin de transition, lors d’un nouveau geste, d’un changement de taille
ou de la fermeture de l’écran. La désactivation des animations Android est respectée.
### Unités automatiques et lisibilité

Dans Valeurs, la case **Unité automatique (DBC)** remplace le texte auto : cochée,
elle masque le champ manuel ; décochée, elle permet de personnaliser l'unité.
Le texte personnalisé est conservé quand on coche/décoche dans le brouillon.
Les nouveaux widgets et overlays utilisent ce mode automatique. Avec une
source DBC, l’unité vient du signal exact de la DBC sélectionnée ; une référence
DBC différente ou un signal sans unité n’affiche aucune unité. Les mesures internes
reprennent leur unité native. Une unité saisie manuellement reste prioritaire ;
un champ vide masque l’unité. Les anciennes configurations conservent leurs unités
explicites, notamment les profils avec conversion personnalisée.

Titres, valeurs et unités sont agrandis, avec répartition adaptée pour les cadrans,
courbes, barres et petits widgets. Les textes longs restent ajustés à la largeur.
### Section unique et restauration sélective

**Réglages → Sauvegarde / restauration** regroupe désormais sauvegarde JSON,
restauration Fichier local / Cloud / Modèles et annulation. Les liens doublons dans
Apparence et Overlay ont été retirés. Les exports DBC et CSV CAN sont également
rangés dans cette catégorie, sous **Exports de données**, au lieu du véhicule/logger.

À l’export, choisissez les sections **Pages et widgets**, **Overlays** et/ou
**Signaux favoris**, y compris les favoris seuls. À la restauration, les pages et
overlays sont sélectionnés individuellement, les favoris en section indépendante.
Un fichier partiel indique ses sections ; une section absente n’est pas proposée
à l’import et ne supprime jamais les données actuelles.
Pour toutes les sections choisies, un mode explicite et commun est requis :

- **Tout remplacer** remplace les pages et widgets actuels. Les overlays ne sont
  remplacés que s’ils sont cochés.
- **Ajouter aux pages existantes** ajoute les pages après les pages actuelles,
  sans changer la page ouverte. Si les overlays sont cochés, ils sont eux aussi
  ajoutés, sans retirer les actuels.

L’ajout attribue de nouveaux identifiants aux pages/widgets/overlays importés et
réassocie leurs positions : le même fichier peut être ajouté plusieurs fois.
Les sources DBC et leurs conversions restent inchangées. Les limites sont validées
avant écriture ; aucun ajout partiel en cas de dépassement. L’annulation conserve
un état complet précédent et le commit reste atomique. Les overlays existants ne
sont pas réinitialisés lors d’un ajout ou d’une restauration des seules pages.
Les fichiers version 1/2 sans sélection explicite restent compatibles (deux sections).
Les nouveaux exports version 3 ajoutent `favorites` dans `sections` et le tableau
`favoriteSignals` (champs `dbc`, `bus`, `signal`, `name`, 2048 entrées maximum).
En ajout, les favoris choisis sont fusionnés et les noms locaux sont prioritaires
en cas de doublon. En remplacement, seuls les favoris explicitement choisis sont
remplacés, y compris par une liste vide confirmée. Une ancienne sauvegarde ou un
modèle sans favoris ne touche jamais aux favoris locaux. L’annulation restaure aussi les favoris.
Les anciens marqueurs `pages` et `overlays` restent compatibles.
La DBC elle-même et les captures CSV restent des exports
séparés, pas des données modifiées par la restauration JSON du dashboard.

### Sauvegardes cloud (serveur Home Assistant)

Après le choix Pages et widgets / Overlays / Signaux favoris, **Sauvegarder** propose **Fichier local**,
**Cloud** ou **Cloud et fichier local**. Le cloud utilise le serveur HTTPS, le token
accepté et l’identifiant d’appareil de **Réglages → Synchronisation**. Chaque
sauvegarde est nommée et horodatée. Le document ne contient pas les identifiants
ou jetons de connexion.

**Restaurer → Cloud** affiche les sauvegardes de cet appareil. Le téléchargement
vérifie l’identité, l’empreinte SHA-256 et le document avant de proposer le même
parcours que pour un fichier : choix individuels sans présélection, **Tout remplacer**
ou **Ajouter (append)** sans mode par défaut, puis récapitulatif. Il n’applique rien sans confirmation et requiert
le mode Disposition. L’annulation de la dernière restauration reste disponible.

Une sauvegarde cloud n’est annoncée réussie qu’après accusé vérifié du serveur.
Réessayer conserve le même identifiant et document pour éviter les doublons en cas
de réponse perdue. En mode cloud + fichier, le fichier est proposé après confirmation
cloud, avec exactement le même instantané ; si le cloud échoue, un enregistrement
local seul reste proposé explicitement. Les requêtes sont hors du thread UI,
bornées et liées au cycle de vie de l’écran ; TLS est validé normalement et les
redirections sont refusées.

Nécessite le backend et l’intégration HA **0.7.0** (reconstruire l’add-on et recharger
l’intégration/redémarrer HA). Un HTTP404 signale notamment un serveur encore ancien.
La fonctionnalité est développée/testée localement ; la génération d’un paquet ne
signifie pas qu’il a été installé sur une instance HA.

### Précision numérique des widgets

Dans **Configurer le widget → Valeurs → Précision**, **Auto (DBC)** est activé
lorsqu'un signal est sélectionné. Il déduit les décimales du pas et de l'offset DBC,
en incluant le facteur et le décalage du widget, sans attendre de réception CAN.
Un pas de 1 donne zéro décimale, 0,1 en donne une, 0,125 en donne trois. Le calcul
décimal évite les artefacts binaires et peut afficher jusqu'à 18 décimales en auto.
Les panneaux composites calculent la précision par source directement associée.
Sans DBC compatible, la précision manuelle mémorisée sert de repli.

Il est toujours possible de choisir manuellement un exposant de
**−6 à +6** par rapport à l’unité 1,0 : 0 arrondit à l’unité, 1 au dixième,
−1 à la dizaine, −2 à la centaine. Exemples : 12,34 donne 12 avec0, 12,3 avec1,
10 avec−1. Les valeurs à mi-chemin sont arrondies en s’éloignant de zéro.
Ce réglage est commun aux valeurs numériques et aux min/max, ainsi qu’aux overlays.
Les dates, horloges et durées conservent leur format dédié.

L’affichage seul est arrondi : la source, les conversions, les déclencheurs et
les commandes ne sont pas modifiés. Les fractions de volume/luminosité restent
accessibles à l’affichage tandis que leur logique de déclenchement reste inchangée.
Le champ historique `decimals` conserve son nom dans les JSON et accepte
les valeurs manuelles −6..6 ; `autoPrecision` mémorise le mode automatique.
Son absence conserve la précision manuelle des anciens widgets. Les configurations
antérieures et sauvegardes locales/cloud restent
lisibles ; les nouvelles précisions sont conservées dans les exports/restaurations.
### Aperçus représentatifs des modèles

Le catalogue des widgets et overlays présente des **exemples visuels** : vitesse,
régime, jauges remplies, historique non plat, min/max, voyants et radar à six
capteurs. Ces échantillons sont privés aux vignettes et ne configurent aucun
signal ni association lors de la sélection d’un modèle.

Dans l’éditeur, les données disponibles restent affichées en direct. En leur
absence, le titre **EXEMPLE VISUEL** signale un rendu de démonstration ; dès qu’une
vraie mesure arrive, l’aperçu revient au direct et efface les points/min/max de
démonstration. Après enregistrement, le widget réel reste lié à sa source et ne
reçoit jamais de valeur d’exemple. La configuration, les sauvegardes et les
commandes CAN/KEY ne contiennent ni n’utilisent ces échantillons.

### Instruments véhicule spécialisés

Le catalogue propose désormais : **Ouvrants**, **Eclairage**,
**Climatisation bi-zone**, **Régulateur / limiteur**, **Pression des pneus**,
**Échéance d’entretien**, **Températures eau / huile**, **Réservoir et autonomie**,
**Ceintures**, **Rapport et mode de boîte**, **Tension calculateur frein**,
et **Diagnostic climatisation**. Ils utilisent des vues dédiées, pas seulement
une valeur numérique générique. Les sources Confort sont préconfigurées pour la
DBC B5/c4 auditée ; aucun changement automatique de référence DBC n’est effectué.
Les valeurs non reçues, sentinelles ou liées à une autre DBC restent indisponibles.

Chaque entrée est réaffectable dans Données. Ouvrants propose une
carrosserie **3 ou 5 portes**. Couleur, précision et disposition restent réglables,
et les entrées/carrosserie sont conservées dans les sauvegardes locales/cloud.
Les courbes eau/huile et tension gardent jusqu’à cinq minutes d’échantillons bornés,
sans transporter les points d’exemple dans les courbes en direct.

Le décodage composite respecte les énumérations : clim centrée + décalages et LO/HI,
niveaux de pulseur, polarité du compresseur, rapports non linéaires, signes des
échéances d’entretien. Les ceintures montrent des **alertes**, sans déduire une
occupation ou un bouclage à partir de l’absence d’alerte. L’alerte pneus issue du
journal est identifiée comme une alerte au démarrage ; aucune pression recommandée
n’est inventée. La tension affichée est celle du calculateur de frein, pas un état
de charge de batterie. Tous ces instruments sont uniquement en lecture.

Les valeurs et unités sont regroupées sur une ligne quand l’espace le permet,
avec une unité plus petite. Les widgets numériques étroits conservent le repli
sur deux lignes pour ne pas réduire excessivement la valeur principale.
### Vérification exhaustive des dimensions

Le rendu réserve désormais des zones indépendantes au titre, à la mesure, à l’unité,
aux graphiques et aux informations secondaires. La mesure et la petite unité sont
regroupées si elles tiennent ; sinon elles disposent de deux zones séparées.
Les textes sont mesurés à leur taille finale (y compris les contours réels des
lettres), pas seulement avant la réduction de police.

Les panneaux C4 passent à un résumé utile quand le format est trop petit pour un
schéma complet. Leurs comptes d’alertes et de données inconnues restent exacts,
indépendamment de la précision choisie pour les mesures. Les vignettes du catalogue
ont un mode dédié sans titre interne doublonnant le nom de la carte.

Le contrôle `tests/run-dashboard-layout-audit-tests.ps1 -Mode all` dans le dossier
Android couvre les48modèles, les40tailles1×1..8×5, les vignettes54/70dp,
trois jeux de données (exemples, indisponibles, textes/unités longs et précision6)
et trois contextes d’affichage, dont portrait et police agrandie. Il vérifie les
rectangles d’encre des textes après transformation du Canvas et échoue sur une
collision, un débordement ou une matrice incomplète. Les planches PNG complètent
cette vérification géométrique par un contrôle visuel des schémas et de la lisibilité.
