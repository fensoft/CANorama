# Commandes vocales CANorama

## Utiliser

Rien n'est affiché et aucun microphone n'est ouvert au repos. Dans les associations
CAN, choisir **Assistant vocal** comme action de la touche voulue. Un appui ouvre
une petite carte au-dessus de l'application courante ; attendre **J'écoute…**, puis
parler. La fin de phrase Google déclenche la compréhension. **Terminer** peut la
demander plus tôt ; un deuxième appui ou **Annuler** ferme la carte et coupe l'écoute.

Les accès microphone et superposition sont nécessaires et proposés lors du premier
usage si absents. Aucune écoute automatique au démarrage. Pas de wake-word ni de
commande de volume dans l'application de base ; le banc de test reste indépendant.

## Réglages → Vocal

- Activer/désactiver le module ; la désactivation coupe aussi une écoute en cours.
- Essayer l'assistant avec le microphone.
- **Tester une expression · sans exécution** : compréhension locale d'un texte saisi,
  sans micro, appel réseau ni lancement d'application.
- Activer les réponses Google TTS et, séparément, les confirmations d'action.
- Choisir une voix Google annoncée locale ou réseau parmi le catalogue installé.
- Choisir Waze ou Google Maps pour les destinations ; renseigner maison et travail.
- Pour chaque action, activer/désactiver et modifier les formulations (une par ligne).
  Restaurer les valeurs d'origine n'efface pas les autres actions.
- Pour les applications, sélectionner la véritable application cible installée.
- Pour les questions physiques (autonomie, carburant, consommation moyenne,
  température extérieure), choisir si nécessaire **le signal véhicule de cette
  réponse**. Le sélecteur DBC est celui de CANorama. La référence DBC, le bus, le
  signal et son unité sont enregistrés ; aucune mise à l'échelle implicite.

## Actions et exemples

Le [catalogue](src/com/fensoft/c4/VoiceCommands.java) définit les valeurs d'origine.

- Lecture/pause/suivant/précédent : « lance la musique », « mets en pause »,
  « change de morceau », « reviens au morceau précédent ».
- Applications : « ouvre Waze », « affiche le GPS », « lance Spotify »,
  « ouvre la radio », « ouvre le téléphone » (ouvre le Bluetooth, ne passe aucun appel).
- Pages : « retourne à l'accueil » (tableau de bord Trajet), « affiche les trajets »
  (Historique), « affiche les données de la voiture » (tableau de bord),
  « ouvre le journal CAN », « ouvre les paramètres ».
- Affichage seulement : « affiche la caméra », « ferme la caméra »,
  « affiche le radar de recul », « masque le radar de recul ».
- Questions : « quelle autonomie reste-t-il », « quel est le niveau de carburant »,
  « quelle est la consommation moyenne », « température extérieure »,
  « quelle distance a-t-on parcourue », « depuis combien de temps je roule ».
- Destinations : « rentre à la maison », « emmène-moi au travail »,
  « navigue vers {destination} », « va à {destination} ».
- Annulation : « annule », « laisse tomber », « ferme l'assistant ».

La reconnaissance est française. Les accents, la casse et la ponctuation sont
normalisés ; pas de correspondance floue ni de LLM. Les expressions complètes sont
prioritaires sur les destinations libres. Aucune action sur un résultat provisoire,
une phrase inconnue ou une ambiguïté. Une réponse finale ne peut s'exécuter qu'une fois.

## Informations et limites

Les réponses physiques utilisent des valeurs reçues récemment (fraîcheur de cinq
secondes), la DBC actuelle et les unités attendues : km, %, L/100 km ou °C. Une valeur
absente, périmée ou issue d'une autre DBC reste indisponible. Sans source particulière,
la consommation moyenne peut utiliser la mesure déjà fournie au tableau de bord.
La distance exige un trajet complet ; la durée vient de son horodatage de début.

Ouvrir Spotify ne lance pas automatiquement la lecture. Une navigation transmet
une destination à l'application GPS choisie ; son succès et son trajet ne sont pas
confirmés par CANorama. Les liens utilisés suivent les interfaces officielles
[Waze](https://developers.google.com/waze/deeplinks) et
[Google Maps Android](https://developer.android.com/guide/components/google-maps-intents).

Le test de diagnostic dans **Sources / intégrations** reste une transcription seule,
sans commande automatique. Il est distinct de l'assistant configurable ci-dessus.

## Architecture et validation

Module vocal isolé, possédé par le service CANorama déjà au premier plan. La carte et
le recognizer n'existent que pendant une demande ; Google TTS peut rester initialisé
entre deux réponses pour éviter une nouvelle connexion systématique. Arrêt du service :
libération complète. Les callbacks tardifs et répétitions d'énoncés sont invalidés.

La touche CAN brute est filtrée par intervalle silencieux ; les signaux décodés et
fonctions utilisent des fronts pour éviter les répétitions d'une touche maintenue.

Tests JVM :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-voice-tests.ps1 `
  -JdkPath 'C:/chemin/du/jdk-17'
```

Validation du 9 décembre 2026 : compilation/signature réussies, mise à jour du vrai
poste sans désinstallation, réglages visibles, test texte « ouvre Spotify » correct
sans exécution, carte Google **J'écoute…** observée puis fermée par deuxième appui.
Tests des commandes/session, filtres CAN, fonctions six entrées et apprentissage
réussis. Reconnaissance d'une vraie commande parlée, touche physique choisie, appels,
veille/réveil et différentes sources musicales restent à confirmer par l'opérateur.
