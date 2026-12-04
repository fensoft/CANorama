# CANorama Android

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

## Réglages par catégorie (2026-12-04)

Les réglages utilisent une barre de catégories à gauche : Liaison CAN, Véhicule
et DBC, Apparence, Synchronisation, Autorisations et Applications. Le contenu
défile indépendamment à droite ; chaque catégorie conserve sa position, y compris
après une action, un chargement DBC ou une recréation de l'activité. Les boutons
partagent le même style sombre, leur retour tactile et leurs libellés accessibles.
Les raccourcis du bas restent modifiables depuis cet écran.

Test sur l'émulateur connecté au CAN Windows :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-settings-ui-tests.ps1`.
Le test vérifie les catégories, une commande KEY sans retour en haut, les positions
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
Les cibles volume, luminosité et les six distances radar restent disponibles.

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
KEY à zéro quand la liaison se ferme. Le bouton de test permet les 16 masques.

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

Le handshake compare le SHA-256 du contenu DBC UTF-8. Un serveur vide reçoit
l’archive gzip produite par Android ; un hash différent provoque un téléchargement
par blocs de 768 octets. L’archive est limitée à 1 Mio, le contenu à 2 Mio ;
CRC gzip, taille et hash sont vérifiés avant installation atomique. La sélection
distante est restaurée au prochain lancement. Un échec conserve la référence
précédente. Le bouton Publier remplace explicitement la DBC serveur avec la
sélection Android. Un téléchargement ne provoque aucune publication inverse.
Le traitement des commandes KEY et du CAN continue pendant les transferts.

Construction sans installation :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly`.
Test JVM indépendant du matériel :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1`.
La compilation ne valide pas le câblage USB réel ni les GPIO de la carte.
## Arrière-plans et transparence

Dans **Réglages → Arrière-plan → Changer le fond**, toucher une miniature :
Carbone, Bleu nuit, Lignes turquoise, Topographie, Métal brossé ou Horizon.
Le choix s'applique immédiatement à tous les écrans de l'activité principale et
reste enregistré après fermeture. Bleu nuit est le choix initial.
Les cartes et boutons sont légèrement transparents (82 % d'opacité), les icônes
à 90 %, et la barre de raccourcis à 63 %. Les textes et les mesures restent opaques.
L'entrée vidéo CVBS conserve son affichage vidéo.

Les six visuels proviennent de la planche créée avec l'outil intégré ImageGen,
conservée dans [l'atlas](assets/backgrounds/backgrounds-atlas.png). Le rendu
sélectionne uniquement chaque fond, sans les légendes, et respecte ses proportions.

## Associations de signaux DBC par cinq appuis

Dans **Association**, les boutons **＋ Rechercher** et **＋ Apprendre** sont en haut
à droite. Les anciens raccourcis Apprentissage sont migrés automatiquement.
**Rechercher** permet de choisir directement un signal dans la DBC active,
par identifiant, message ou nom, avec sélection du bus. Après le nom du bouton,
l'éditeur permet de choisir filtre et cible, sans cinq appuis préalables.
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
Le bouton **Apprendre** conserve le parcours par observation.
Il ouvre un écran dédié à la DBC, au décodage et à l'observation, sans demander de
nom. L'écran principal garde uniquement les associations enregistrées.
Chaque association occupe une ligne compacte (nom et cible), avec les icônes
crayon et corbeille à droite. La description est masquée par défaut : toucher
la ligne la déplie juste en dessous sur toute la largeur ; toucher à nouveau
la replie. Plusieurs associations peuvent rester ouvertes. La suppression
conserve sa confirmation et les icônes restent indépendantes du dépliage.
Presser cinq fois le bouton à reconnaître : les candidats sont analysés et
actualisés **automatiquement toutes les deux secondes**. Rechercher et cocher
les signaux à garder, toucher **Importer (N)**, puis nommer et choisir la cible
de chaque signal : **VOL +**, **VOL −**, **SET**, etc. Le bouton **DBC et décodage**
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
Les six cibles **SET Parking avant/arrière gauche/centre/droite** transmettent
la distance décodée en **cm**, arrondie et limitée à **−1…500**, avec −1 pour
indisponible. Elles désactivent la démo pour utiliser les distances reçues.
Il n'y a pas de conversion d'unité implicite ; les seuils visuels du radar restent
ceux existants.

Les candidats sont les couples signal / valeur brute reçus exactement cinq fois
pendant l'observation, avec la DBC de début de session. Les autres octets peuvent
changer sans empêcher la reconnaissance. Quatre ou six réceptions sont exclues.
Ce comptage porte sur les réceptions, pas sur les changements d'état ni sur des
appuis détectés : des valeurs périodiques ou constantes peuvent aussi être candidates.
Le comptage reste cumulatif pendant la session ; l'analyse périodique ne le remet
pas à zéro. Les coches et la recherche restent stables. Un signal coché conserve
son instantané même si une sixième réception le retire des candidats courants.
Importer arrête l'observation. Chaque association est enregistrée seulement après
validation de sa cible ; une annulation conserve les autres sélections non importées.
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

La cible **SET Parking affichage** est booléenne : sorties **Faux · masquer** et **Vrai · afficher**. Les signaux DBC booléens sont proposés avec les autres signaux. Six distances radar à zéro pendant une seconde masquent automatiquement le popup.
