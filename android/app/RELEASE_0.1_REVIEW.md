# Bilan Android avant diffusion 0.1

Ce bilan décrit la préparation locale de 0.1.0. La version suivante **0.1.1 (2)**
ajoute l'updater et la publication GitHub Actions : voir ses
[notes de version](RELEASE_NOTES_0.1.1.md) et la [procédure CI](GITHUB_RELEASES.md).

Date : 4 décembre 2026. **Les corrections et la préparation demandées sont réalisées
pour une distribution APK expérimentale 0.1.0 (1).** Aucun code ni APK n'a été publié
sur GitHub dans cette passe. Les essais physiques ont été explicitement écartés ;
les validations JVM/émulateur ne constituent pas une validation sur véhicule.

## Comportement retenu

- [x] Envoi automatique conservé après configuration du serveur HTTPS et du jeton,
  avec explication dans le dialogue de synchronisation. Les trajets terminés,
  captures arrêtées/enregistrées et références DBC sont concernés ; aucune
  confirmation par lot n'est ajoutée. Le bouton indique « Arrêter et envoyer ».
- [x] « Gérer les captures et leurs envois → Tout supprimer » arrête la capture,
  efface trames, marqueurs, sessions et copies de captures de la file SQLite.
  Les trajets et références DBC sont préservés.
- [x] « Annuler les envois » retire les lots CAN en attente, en conservant les trames
  locales et le watermark pour ne pas remettre les anciens lots en file. Les
  nouveaux enregistrements continuent à être envoyés automatiquement.
- [x] Un verrou partagé bloque les nouveaux transferts pendant ces opérations,
  invalide le transfert en cours, déconnecte HTTP et attend sa sortie avant de
  confirmer. Une copie déjà reçue sur le serveur ne peut pas être rappelée.
- [x] La purge SQLite est transactionnelle ; un callback CAN tardif ne peut pas
  recréer une session supprimée. L'état occupé survit à la recréation de l'activité.
- [x] Les événements de fermeture/changement d'état caméra exigent une permission
  d'émetteur de niveau signature. Une autre application non autorisée est refusée.

## Confidentialité, sources et ressources

- [x] Ancien serveur personnel retiré des valeurs par défaut Android et remplacé
  par des exemples `example.org` dans la documentation backend. Aucune valeur
  serveur/jeton n'est préconfigurée sur une installation neuve.
- [x] Auto Backup explicitement désactivé. Les préférences et bases restent privées
  à l'application ; le jeton n'a pas de chiffrement applicatif spécifique. Les
  transferts entre appareils restent à vérifier selon le constructeur.
- [x] Règles Git pour exclure outils locaux, compilations, données, clés, profils
  navigateur/émulateur, notes privées, décompilations et prototypes hors projet.
  Elles n'effacent pas d'éventuels secrets déjà présents dans un historique distant.
- [x] Ancienne interface web et référence d'image inutilisées exclues de l'APK ;
  l'ancienne référence du véhicule est aussi exclue du futur dépôt.
- [x] Voiture grise trois portes/toit panoramique ImageGen intégrée au radar.
  Sa provenance de génération est documentée ; celle de la référence antérieure
  n'est pas attestée et la génération n'est pas une certification de droits tiers.
- [x] Code original sous [MIT](../../LICENSE), copie embarquée et attributions
  Apache-2.0/Lucide-Feather conservées. Voir [LICENSING](LICENSING.md).
- [x] [Notice de confidentialité](PRIVACY.md) et [guide d'installation](INSTALL.md)
  décrivent les données, destinations, déclenchements, purge et limites actuelles.

Le scan des fichiers destinés à publication utilise un index Git temporaire, sans
créer de dépôt à la racine ni envoyer de code. Il vérifie des motifs sensibles,
pas l'absence de tout secret imaginable. Le contact public d'un mainteneur dans
miniz est conservé. Les archives tierces/binaires ne sont pas déclarées intégralement
auditées. Le paquet `com.fensoft.c4` est une identité technique publique conservée
pour la continuité des données et des mises à jour.

## Version et signature

- [x] `versionName=0.1.0`, `versionCode=1`, évolution monotone documentée.
- [x] Clé durable RSA3072, certificat CN=CANorama, créée hors dépôt/Dropbox dans
  `%LOCALAPPDATA%/CANorama/signing`. Mot de passe aléatoire protégé par DPAPI et
  dossier limité au compte Windows et SYSTEM. Les secrets ne sont pas en arguments.
- [x] Mode `-Release` séparé du debug, prévalidation de la clé avant compilation,
  signature v1/v2/v3, vérification et génération du SHA-256. Aucun déploiement
  automatique, même sans `-BuildOnly`.
- [x] Tests de signature confinés à leurs artefacts de fixture, sans écrasement du
  livrable principal ni utilisation de la clé durable.
- [x] APK `build/canorama-0.1.0.apk`, fichier `.sha256` et
  [notes de version](RELEASE_NOTES_0.1.0.md) préparés.
- [ ] **Sauvegarde hors PC de la clé et de son mot de passe à effectuer par le
  propriétaire**, selon le guide. Le fichier DPAPI seul n'est pas portable.

La nouvelle signature empêche une mise à jour directe d'un ancien APK debug sous
une autre clé. Préserver les données utiles avant toute décision de désinstallation.
Une installation de release n'a pas été imposée à l'émulateur ni à l'autoradio.

## Vérifications

- [x] Tests SQLite : sauvegarde/arrêt automatique, annulation, purge des copies,
  rollback transactionnel en cas d'échec, callback tardif, réouverture et maintien
  des identités stables ; les trajets ne sont pas supprimés avec les captures.
- [x] Tests du verrou de transfert : déconnexion, invalidation de lease, ordre de
  purge, absence d'ancien envoi après suppression, reprise après erreur.
- [x] Vraie méthode `SimulationService.syncCaptures` avec HTTPS simulé sans réseau :
  premier lot bloqué, annulation par disconnect avant timeout, deux lots purgés,
  pas de second envoi puis nouvelle capture envoyée et acquittée avec le bon ID.
- [x] Instrumentation caméra : RED avant correction puis quatre cas GREEN, deux
  événements externes refusés et deux événements internes autorisés.
- [x] Vraie recréation d'activité pendant purge : RED avant correction puis GREEN,
  vrai clic de nouvelle capture refusé et suppression de la base isolée terminée.
- [x] Tests de signature : refus d'absence/mauvaise clé avant compilation, DPAPI,
  ACL, refus d'écrasement, signatures, checksum, identité distincte du debug et
  absence de déploiement automatique. Le test ne remplace pas l'APK principal.
- [x] Compilation depuis clone Git local propre avec SDK/JDK externes, espace et
  accent dans le chemin et vérification des hashes figés. Entrées D8 en UTF-8.
- [x] Contrôles précédents toujours applicables aux composants inchangés :
  associations/mesures, pont CAN, apprentissage, décodage DBC, file DBC, six entrées,
  interface de réglages et 77 conversions DBC ; comparaison cantools 45.3.0 B5
  (298 trames, 2 745 signaux). Backend local : 146 tests passés.
- [x] SHA-256 de SnakeYAML et PSA-RE conformes à la provenance ; requête OSV pour
  25 versions Java/Vue/Python épinglées sans avis retourné au moment du contrôle.
  Cette recherche n'est pas un audit exhaustif de sécurité ou du firmware.
- [ ] Essais autoradio/ESP physiques : **écartés à la demande du propriétaire**.
- [ ] Backend Home Assistant déployé, transfert entre appareils et historique
  GitHub distant : non validés dans cette passe.

## Limites de la 0.1

TCP CAN sans authentification/TLS, à réserver à USB ou un réseau de confiance ;
CAN classique et références embarquées principalement PSA, sans compatibilité
universelle validée ; vidéo CVBS spécifique à l'autoradio QF 7862. La durée de
conservation n'est pas limitée automatiquement. Les captures déclarent encore
`source=simulation` côté backend, même si une source CAN réelle est connectée.

La cible API 28/compilation API 29 prépare un APK GitHub, pas une soumission Google
Play actuelle : les [exigences Google Play](https://support.google.com/googleplay/android-developer/answer/11926878)
nécessitent un chantier SDK et permissions distinct. Les permissions spéciales
HOME, superposition et réglages système doivent être validées sur le matériel cible.
