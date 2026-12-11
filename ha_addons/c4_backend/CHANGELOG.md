# 0.11.8

- Une connexion MCP peut accéder à plusieurs appareils explicitement autorisés.
- Ajout de list_accounts et de la sélection account_id sur les outils privés,
  sans fusion des données ni élargissement automatique des connexions existantes.
- Modification des appareils d’une connexion existante, y compris sa famille de
  renouvellement OAuth ; les accès révoqués restent révoqués.
- Un brouillon garde un destinataire unique et peut citer les preuves d’autres
  appareils autorisés avec leur provenance explicite.
- Prompt recentré sur les changements de dashboards justifiés par les données
  reçues, sans reconstruction ou correction de DBC.

# 0.11.7

- Prompt complet ajouté à Propositions IA avec copie automatique et repli manuel.
- Dépôt de brouillons inclus pour toutes les connexions authentifiées, existantes
  ou nouvelles ; suppression de la case et de la permission de dépôt séparées.
- Compatibilité conservée avec les anciens scopes OAuth. Authentification,
  isolation des comptes et validation humaine des propositions inchangées.

# 0.11.6

- Propositions IA utilise uniquement le compte courant, sans sélecteur.
- Suppression du mode de compte historique non attribué et de ses accès MCP.
- Nettoyage ciblé des anciennes données sans propriétaire et de leurs copies
  SQLite de migration, en conservant toutes les données attribuées et les DBC.
- Suppression des anciennes routes de réattribution globale. Les sessions
  appairées restent nécessaires pour consulter ou envoyer des données privées.

# 0.11.5

- Connexion OAuth mise en avant dans un onglet ouvert par défaut.
- Réseau, clés manuelles et outils techniques regroupés dans Avancé.
- Le retour à OAuth efface de l’interface toute clé nouvellement affichée.

# 0.11.4

- L'éditeur retrouve automatiquement la dernière DBC ouverte, par compte et
  navigateur, et recharge sa révision serveur courante sans remplacer un brouillon.
  Les réponses obsolètes, comptes changés et sélections manuelles restent prioritaires.
- Première étape MCP simplifiée ; adresse HA masquée dans des réglages réseau
  avancés fermés par défaut, reprise automatique des réglages HA conservée.
- Parcours OAuth mis en avant ; étapes Windows explicites après création d'une
  clé personnelle, commandes sans secret intégré et configuration par variable.

# 0.11.3

- Les rafraîchissements périodiques de l'onglet Assistant IA ne désactivent plus
  brièvement les contrôles. Les actions explicites et leur actualisation finale
  conservent leur verrou contre les doubles clics.
- Rafraîchissements automatiques coalescés et réponses obsolètes ignorées lorsqu'une
  action utilisateur a commencé, sans effacer les modifications de formulaire.

# 0.11.2

- Application et panneau renommés CANorama, identifiants techniques/routes/données
  conservés pour ne pas créer une nouvelle installation.
- Le partage et les propositions IA prennent par défaut le compte de la session
  authentifiée, sans déduire le compte depuis la liste ni persister un ancien choix.
- Adresse externe préremplie depuis le réglage `external_url` courant de HA,
  sans prendre le Host ou l'origine de navigation comme source de confiance.
- Aucun accès IA activé ni aucune autorisation existante réattribuée automatiquement.

# 0.11.1

- Correction du chargement réel dans Home Assistant : laisser HA enregistrer
  automatiquement OPTIONS/CORS pour les vues OAuth, sans doubler leur route.
- Test de démarrage des vues avec le vrai routeur aiohttp et ajout automatique
  des preflights pour reproduire et prévenir ce conflit.
- Même stockage et mêmes droits que 0.11.0 ; redémarrer HA après la mise à jour.

# 0.11.0

- Propositions IA persistantes privées au compte, preuves vérifiées, référence
  DBC figée, validation/aperçu et comparaison avant/après bornée.
- Dépôt MCP idempotent avec UUID ; consultation du statut et du reçu de décision.
- Acceptation/refus explicites depuis HA seulement : nouvelle sauvegarde de
  dashboard ou copie DBC, sans modifier la base de départ ni le dashboard Android.
  Création de la copie et reçu de décision dans une même transaction.
- Droit optionnel `canorama.proposals`, séparé de la lecture seule. Les anciennes
  clés/consentements restent en lecture seule ; pas d'élévation par refresh OAuth.
- Rapport de couverture DBC complet sur captures sélectionnées : messages/signaux,
  inconnus, DLC incompatibles, candidats, multiplexage inactif et erreurs distincts.
  Listes paginées, preuves bornées et empreintes de snapshots pour détecter les
  changements pendant la consultation.
- Relais MCP 0.11.0 : conserve le challenge OAuth de scope sur HTTP 403 ; redémarrer
  HA après mise à jour pour charger ce relais.

# 0.10.0

- Statistiques et séries temporelles par signal décodé ou octet/bit brut,
  comparaisons avant/après marqueur, corrélations temporelles sans croisement de
  sessions et hypothèses étayées de compteurs, valeurs figées et valeurs atypiques.
- Consultation complète des backups locaux de l'add-on par compte, pagination
  exacte et checksum ; import explicite des exports JSON Android depuis Ingress.
- Validation renforcée d'après les contrats Android (recettes, dépendances,
  panneaux, types/rendus, bornes, conditions) et aperçu SVG représentatif borné.
- Onglet Assistant IA : réglages, choix du compte, clés affichées une fois,
  révocation, approbation des clients OAuth et test HTTPS public réel.
- OAuth code + PKCE S256, découverte, DCR, consentement HA explicite, scope et
  audience lecture seule, expiration et refresh rotatif avec détection du rejeu.
- Clés et autorisations persistantes, empreintes des secrets seulement. Aucun
  accès MCP en écriture ou émission CAN ; jeton manuel V1 conservé.
- Redémarrer HA après mise à jour pour les relais OAuth de l'intégration 0.10.0.

# 0.9.0

- MCP Streamable HTTP stateless, réponses JSON, pour clients natifs acceptant un
  Bearer dédié (Codex notamment). Aucun abonnement ou fournisseur d'IA imposé.
- Consultation complète et paginée des DBC, révisions et empreintes exactes ;
  accès isolé aux dumps consentis du compte choisi, marqueurs et annotations.
- Décodage avec DBC/révision explicites, filtres temporels et CAN, statistiques
  de périodes/DLC/bits variables et comparaison des signatures entre captures.
- Catalogue exporté des sources Android et validation non persistante des
  propositions de dashboards ; les hypothèses restent à vérifier sur véhicule.
- Jeton distinct, désactivé par défaut, sans écriture ni émission CAN. Relais
  HTTPS `/api/c4_vts/mcp` borné. Redémarrer HA pour charger l'intégration 0.9.0.

# 0.8.1

- Adresses favorites modifiables depuis Android et HA : ajout, modification,
  activation et suppression, avec synchronisation dans les deux sens.
- File Android persistante FIFO par compte ; accusés idempotents pour éviter les
  doublons après une coupure réseau. Une opération refusée bloque les suivantes.
- Ordre commun défini par les transactions reçues par HA, et non par les horloges
  des appareils hors ligne. Une modification ne recrée pas une adresse supprimée.
- Actualisation automatique de la liste HA sans effacer le formulaire en cours.
- Relais HTTPS dédié aux mutations de la seule liste de l'appareil appairé.
  Redémarrer HA après la mise à jour de l'intégration 0.8.1.

# 0.8.0

- Onglet Adresses favorites : saisie, modification, activation et suppression par
  compte appairé, sans données personnelles préremplies.
- Stockage SQLite durable et isolé ; noms normalisés pour les commandes vocales.
- Relais HTTPS GET borné pour lire la seule liste de l'appareil Android appairé,
  sans ouvrir d'autres lectures ou écritures aux tokens appareils.
- Cache Android privé lié au serveur/appareil/token et choix de destination GPS.
- Intégration HA 0.8.0 : redémarrer HA après la mise à jour pour la nouvelle route.

- Connexion web uniquement par sélection de compte : aucun champ de jeton,
  aucun formulaire de secours, même hors Ingress ou après expiration de session.

# 0.7.0

- Section Appairage dédiée et bandeau affiché uniquement pour les demandes en attente.
- Trajets, captures et dumps privés au compte sélectionné, y compris les exports,
  téléchargements, annotations, décodages et suppressions ; DBC communes conservées.
- Migration transactionnelle de l’existant vers le compte choisi, avec sauvegarde
  SQLite et reprises Android idempotentes, y compris les captures en plusieurs blocs.
- Noms d’appareil retirés des fenêtres de données et des noms de téléchargement.
- Sauvegardes cloud immuables et nommées du tableau de bord, stockées dans SQLite.
- Création idempotente, liste des 100 dernières sauvegardes, téléchargement exact
  et SHA-256 vérifié, sans supprimer/remplacer les versions précédentes.
- Token C4 accepté et HTTPS HA existants ; lectures limitées au propre appareil.
- Intégration HA 0.7.0 : relais dédié borné pour les sauvegardes. Redémarrer Home
  Assistant après mise à jour ; les autres routes et limites sont conservées.
# 0.6.0

- Sélection des comptes/appareils acceptés depuis Ingress, sans recopier de token.
- Android génère un token aléatoire et propose un appairage avec nom, fabricant,
  modèle, identifiant, version Android et version de l’application.
- Boîte de réception HA : accepter/refuser, rafraîchissement automatique,
  dix dernières demandes en RAM seulement, expiration après dix minutes.
- Comptes acceptés persistants dans SQLite ; empreinte du token uniquement.
- Intégration HA 0.5.0 : relais HTTPS limité aux demandes et à leur statut.
  Redémarrer Home Assistant après mise à jour pour charger ces deux routes.

# 0.5.3

- Afficher les noms longs des messages et signaux sur plusieurs lignes dans
  la navigation DBC, sans les tronquer.

# 0.5.2

- Navigation compacte des messages DBC : panneau avec défilement indépendant,
  recherche par nom de message, ID CAN ou nom de signal, compteurs et accès
  direct au signal trouvé. Présentation adaptée aux petites largeurs.

# 0.5.1

- Confirmer immédiatement les renvois strictement identiques d'une DBC déjà
  enregistrée, sans refaire l'analyse complète. Cela permet de récupérer un
  accusé perdu lorsque l'import initial a dépassé le délai du relais HTTPS.

# 0.5.0

- Réception automatique des DBC générées sur Android via `/api/v1/dbcs`, avec
  empreinte SHA-256, accusé vérifiable, import sans doublon et conservation des
  modifications apportées dans l'éditeur web.
- Références reçues disponibles dans les sélecteurs DBC du viewer de dumps.
  Les canaux Confort, Chargeur CD et LS.CONF partagent le même bus logique.
- Intégration HA 0.4.0 : nouveau relais HTTPS `/api/c4_vts/dbcs` ; redémarrer
  Home Assistant après mise à jour des fichiers de l'intégration.

# 0.4.2

- Présenter les dumps reçus dans un tableau avec état de réception et bouton Ouvrir.

# 0.4.1

- Dumps CAN : liste et import manuel à l'ouverture, détail séparé avec retour à la liste.
- Retirer les captures CAN de l'onglet Trajets et leur chargement inutile.

# 0.4.0

- Les Save Android apparaissent directement dans Dumps CAN, avec progression
  des blocs reçus, reprise après interruption et rejeu sans doublon.
- Décodage automatique avec la DBC enregistrée active par bus et sa dernière
  révision, indépendamment du brouillon de l’éditeur. Erreurs/ID inconnus visibles.
- Suppression du dump et de ses captures sources ; les retries ne le recréent pas.
- Relais HA inchangé ; redémarrage de l’app uniquement.

# 0.3.0

- Éditeur DBC Vue 3 embarqué : signaux, grille de bits, multiplexage,
  énumérations, source/confiance, versions et export DBC/JSON.
- Imports CSV Android/candump, statistiques par canal/ID, marqueurs,
  aperçu de décodage du brouillon et courbes. Captures synchronisées réutilisables.
- Token demandé au début et mémorisé jusqu’à déconnexion ; rechargement des données.
- Stockage durable, révisions avec contrôle de concurrence et suppression récupérable.
- Relais HTTPS des captures Android `/api/c4_vts/captures`, intégré avec leur
  synchronisation Android ; redémarrage HA nécessaire pour charger cette route.

# 0.2.1

- Annoncer l'adresse IP interne attribuée par Supervisor pour la liaison depuis
  Home Assistant Core ; ne plus dépendre de sa résolution des noms de conteneurs.
- Restreindre l'adresse découverte au réseau interne du Supervisor.

# 0.2.0

- Intégration HA embarquée et installation gérée au démarrage de l'app.
- Route HTTPS native HA POST `/api/c4_vts/trips`, sans nouveau port ni NPM.
- Découverte Supervisor et configuration automatique, avec parcours manuel de secours.
- Relais borné, sans redirection ; aucun accusé de succès avant enregistrement.
- Sauvegarde des fichiers d'intégration et refus d'écraser des modifications locales.

# 0.1.1

- Autoriser explicitement le jeton `test` à la demande du propriétaire pour les essais.
- Garder l'authentification obligatoire et la longueur minimale de 32 caractères
  pour tous les autres jetons. Aucun changement de jeton par défaut.

# 0.1.0

- Première application HAOS du backend personnel C4 VTS.
- Trajets idempotents, captures statistiques et annotations ; export et suppression.
- Interface Ingress et capteurs MQTT Discovery du dernier trajet.
- Identification des données simulées, contrôle du consentement pour les payloads CAN.
