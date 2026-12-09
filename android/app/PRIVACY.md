# Confidentialité de CANorama 0.1.1

État du code au 9 décembre 2026. Cette notice décrit le fonctionnement actuel,
y compris ses limites ; elle ne décrit pas des protections seulement prévues.

## Données traitées

CANorama reçoit les trames du serveur CAN USB ou TCP configuré par l'utilisateur.
Le décodage DBC et les associations permettent d'afficher les mesures et de
déclencher les actions configurées. Le stockage privé Android conserve notamment :

- les réglages, adresses réseau, associations, DBC et préférences d'affichage ;
- les horaires de début/fin, distances et consommation des trajets ;
- les trames enregistrées et leurs horodatages, bus et marqueurs saisis librement ;
- les copies préparées pour synchronisation, y compris les DBC générées ;
- le jeton du serveur HTTPS et un identifiant client aléatoire créé pour l'envoi.

Les bases SQLite, fichiers internes et préférences restent dans l'espace privé
de l'application. Le jeton n'a pas de chiffrement applicatif spécifique. Les
sauvegardes Android Auto Backup sont désactivées ; le comportement de transfert
entre appareils peut néanmoins dépendre du constructeur.

L'application ne demande pas l'accès au GPS, aux contacts ou aux SMS. Le microphone
est demandé pour l'assistant vocal déclenché volontairement, décrit ci-dessous.
Cela n'exclut pas la présence d'informations identifiantes dans des trames
CAN brutes : selon le véhicule, elles peuvent contenir un VIN ou des informations
multimédia. Les marqueurs et DBC peuvent aussi contenir du texte personnel.

## Assistant vocal volontaire

Le microphone reste fermé au repos. Un appui explicite ouvre une carte d'écoute ;
annuler ou fermer la carte coupe la session. Pas d'écoute continue ni de wake-word.
La reconnaissance est confiée au service Google installé, qui peut transmettre
l'audio pour son traitement. La politique de ce fournisseur s'applique à ce traitement.
CANorama n'enregistre pas de fichier audio ni d'historique de transcription sur disque.
Les canaux vocaux Android existants peuvent exposer en mémoire le dernier état/résultat
pendant leur courte durée de validité, pour les affichages configurés par l'utilisateur.

Les expressions personnalisées, actions activées, applications cibles, choix TTS,
sources DBC, destinations maison/travail et favoris nommés (adresse ou lien partagé
Waze saisi par l'utilisateur) sont conservés en préférences privées.
Les voix Google TTS annoncées réseau peuvent transmettre le texte d'une réponse
(notamment une information véhicule). Les destinations demandées sont transmises à
l'application GPS choisie. Les favoris personnels de Waze ne sont pas lus ni
importés automatiquement ; ses favoris Maison et Travail sont appelés par lien
officiel. Aucun compte de facturation ni clé d'API Cloud ajouté.

L'autorisation caméra sert à afficher l'entrée vidéo de l'autoradio compatible.
Le code actuel ne sauvegarde ni n'envoie les images de cette prévisualisation.
Les raccourcis affichent les applications accessibles par le lanceur Android.

## Adresses favorites Home Assistant

Après configuration de Home Assistant, la liste du compte C4 appairé est lue par
HTTPS avec le jeton et l'identifiant déjà configurés. Ajouter, modifier, activer,
désactiver ou supprimer depuis Android prépare aussi un envoi vers ce même compte.
Les routes sont `GET /api/c4_vts/favorite-addresses?device_id=…` et
`POST /api/c4_vts/favorite-addresses/sync`. Les requêtes contiennent l'identifiant
d'appareil, les UUID d'adresse/opération et, pour les ajouts/éditions, le nom,
l'adresse et l'état d'activation. Aucun nouveau compte ni secret n'est créé.

Le stockage privé garde la liste HA confirmée et une file FIFO persistante des
modifications Android, sans copie du jeton dans la file. Cache et file sont liés
au serveur normalisé, à l'appareil et à une empreinte du jeton. Les changements en
attente sont visibles comme aperçu local et utilisables pour les noms vocaux ;
ils ne sont pas présentés comme déjà confirmés par HA. Les noms/adresses et le
jeton ne sont pas écrits par ce module dans les journaux techniques.

Les échanges ont lieu à l'ouverture/reprise de l'écran, après les modifications,
sur demande et environ toutes les 20 secondes pendant son affichage. Si le service
CANorama fonctionne déjà, son cycle existant réessaie aussi environ toutes les
30 secondes, après ses autres envois, au plus une mutation favorite par passage.
Il n'y a pas de nouveau service permanent. Une erreur conserve la tête et bloque
les mutations suivantes ; les réessais gardent les mêmes UUID/corps pour éviter
une double application après perte d'accusé de réception.

L'abandon de la file exige une confirmation dans l'écran des favoris. Il retire
les changements locaux encore en attente, mais n'annule pas ce que HA a déjà
reçu. Changer de compte ne transfère ni ne supprime automatiquement l'ancienne
file privée. Les anciennes préférences Waze sont conservées et servent seulement
lorsque HA n'est pas configuré ; les favoris personnels Waze ne sont pas lus.
Un appui sur une adresse activée transmet cette destination au GPS choisi, sans
ouvrir le microphone. La désinstallation/effacement des données Android supprime
le cache et les files locales, pas les copies déjà reçues par HA.

## Destinations et déclenchement des échanges

Aucun serveur HTTPS ni jeton n'est préconfiguré sur une installation neuve.
Sans les deux valeurs, la synchronisation reste inactive. Une mise à jour conserve
les réglages antérieurs ; elle ne retire pas un serveur déjà choisi.

Après configuration, l'application envoie au serveur choisi, par HTTPS avec jeton
Bearer et identifiant client, les trajets terminés, captures préparées et DBC en
attente. Les envois sont repris automatiquement en cas d'échec. Les routes utilisées
sont `/api/c4_vts/trips`, `/api/c4_vts/captures` et `/api/c4_vts/dbcs`.
Le serveur reçoit également les informations normales d'une connexion réseau,
comme l'adresse IP d'origine ; son stockage dépend de l'exploitant de ce serveur.

Le choix du projet est l'envoi automatique après configuration du serveur et du
jeton. Le dialogue de synchronisation l'explique ; le logger propose « Arrêter et
envoyer la capture » et « Enregistrer et envoyer au serveur ». Le choix d'un
véhicule peut aussi préparer et envoyer sa DBC. Il n'y a pas de confirmation à
chaque lot ni de réglage séparé par catégorie. Le champ technique `raw_consent=true`
décrit le mode d'envoi des captures ; il n'est pas une preuve indépendante d'accord.

La liaison CAN TCP communique directement avec le serveur choisi, sans TLS ni
authentification applicative ; la réserver à un réseau de confiance. USB n'utilise
pas le réseau IP. La liaison échange des trames, commandes et références DBC.
Les références PSA-RE embarquées peuvent être utilisées hors ligne.

## Vérification des mises à jour GitHub

Au lancement, CANorama vérifie au plus une fois par 24 heures si une version plus
récente est disponible sur les releases publiques de `fensoft/CANorama`. Cette
requête HTTPS existe même sans serveur de synchronisation configuré. Le bouton
Réglages → Applications → Rechercher une mise à jour permet une vérification manuelle.
GitHub et ses serveurs d'assets reçoivent les informations normales d'une connexion
réseau, notamment l'adresse IP et le User-Agent `CANorama-updater`. Aucun jeton de
synchronisation, identifiant client, trajet ou capture n'est joint à ces requêtes.

Le téléchargement commence après sélection de « Télécharger ». L'application
vérifie l'origine, la taille et le SHA-256, puis le paquet, sa version, sa version
Android minimale et sa signature par rapport à CANorama installé. Le fichier reste
dans le cache privé et n'est partagé qu'en lecture avec l'installateur Android.
L'installation exige toujours une confirmation Android ; à partir d'Android 8,
une autorisation pour installer depuis CANorama peut aussi être demandée.

Les préférences de vérification/report et les métadonnées du dernier APK vérifié
sont stockées localement. Un nouveau téléchargement remplace l'ancien fichier
vérifié. Le cache peut être effacé depuis les réglages Android. « Plus tard »
reporte la version proposée ; la recherche manuelle reste disponible.

Les exports CSV et DBC écrivent vers l'emplacement choisi dans le sélecteur Android.
Un fournisseur cloud sélectionné à cet endroit peut recevoir l'export selon ses
propres règles. Les exports ne sont pas effacés en désinstallant CANorama.

## Conservation, arrêt et suppression

Le code n'applique pas encore de durée maximale automatique de conservation.
Les données synchronisées peuvent rester sur le téléphone. Les bases de l'application
et les copies sur le serveur ont des cycles de vie distincts.

- Pour arrêter la synchronisation, vider l'adresse du serveur et le jeton dans
  Réglages → Synchronisation. Le cycle de synchronisation déjà commencé peut
  toutefois poursuivre plusieurs lots en attente avec l'ancienne configuration.
- Dans le logger, « Gérer les captures et leurs envois → Tout supprimer » arrête la
  capture et supprime les trames, marqueurs, sessions et copies de captures préparées,
  y compris les copies locales déjà envoyées. Les trajets et références DBC ne sont
  pas supprimés par cette action.
- « Annuler les envois » retire seulement les lots CAN encore en attente et conserve
  les trames locales. Ces lots annulés ne sont pas automatiquement remis en file ;
  les nouveaux enregistrements continuent à être envoyés selon la configuration.
- Ces deux actions bloquent les nouveaux envois de captures pendant l'opération et
  interrompent la connexion de capture active, puis attendent sa sortie avant de
  confirmer. Une requête déjà reçue par le serveur peut néanmoins y avoir laissé
  une copie. Une erreur de suppression est signalée, sans annoncer la réussite.
- Pour supprimer toutes les données locales de l'application, utiliser les réglages
  Android → Applications → CANorama → Stockage → Effacer les données, ou désinstaller
  l'application. Les paramètres et associations seront aussi perdus.
- Les données déjà reçues par un serveur et les exports doivent être supprimés
  séparément sur ces destinations. Désinstaller CANorama ne les retire pas.

## Incidents et contact

Pour signaler un problème, utiliser les issues du [projet CANorama](https://github.com/fensoft/CANorama).
Ne pas y joindre de jetons, bases personnelles, captures non anonymisées, VIN,
adresses de serveurs privés ou copies d'écran contenant des informations personnelles.
