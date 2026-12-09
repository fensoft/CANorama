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
