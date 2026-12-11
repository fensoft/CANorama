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
Ces accès sont regroupés dans **Réglages → Autorisations**, pas dans Vocal.

Un raccourci micro **facultatif** peut être ajouté/retiré depuis **Réglages → Vocal**,
ou choisi dans les raccourcis internes de la barre du bas en mode Disposition.
Il n'est jamais ajouté automatiquement à une installation neuve. Il ouvre la même
carte que la touche CAN et utilise le même second appui pour annuler.

## Réglages → Vocal

- Activer/désactiver le module ; la désactivation coupe aussi une écoute en cours.
- Essayer l'assistant avec le microphone.
- Le test d'expression saisi a été retiré de ce menu ; le résolveur reste testé
  automatiquement par les tests JVM.
- Activer les réponses Google TTS et, séparément, les confirmations d'action.
- Choisir une voix Google annoncée locale ou réseau parmi le catalogue installé.
- Choisir Waze ou Google Maps pour les destinations. Avec Waze, Maison et Travail
  utilisent directement les favoris natifs Waze, sans recopier leurs adresses.
  Avec Maps, renseigner les adresses maison/travail dans CANorama.
- **Adresses favorites · Home Assistant** : afficher, ajouter, modifier, désactiver
  ou supprimer les adresses du compte C4 appairé. Un appui sur une adresse activée
  l'envoie au GPS choisi, sans microphone. Exemple vocal : nom « garage », puis
  « va à mon favori garage ». Les anciennes préférences locales Waze ne sont pas
  effacées ; elles servent seulement sans configuration Home Assistant. Les favoris
  personnels Waze ne sont pas importés automatiquement.
- Pour chaque action, activer/désactiver et modifier les formulations (une par ligne).
  Restaurer les valeurs d'origine n'efface pas les autres actions.
- Pour les applications, sélectionner la véritable application cible installée.
  L'action **Ouvrir ZLink / CarPlay / Android Auto** cible ZLink par défaut ; son
  bouton **Application cible** permet de choisir une autre application de projection.
  Elle ouvre cette application, sans garantir la connexion effective du téléphone.
- Pour les questions physiques (autonomie, carburant, consommation moyenne,
  température extérieure), choisir si nécessaire **le signal véhicule de cette
  réponse**. Le sélecteur DBC est celui de CANorama. La référence DBC, le bus, le
  signal et son unité sont enregistrés ; aucune mise à l'échelle implicite.
- Un badge rouge **KO** signale dans la liste les sources non associées, invalides
  ou incompatibles avec la DBC actuelle. Les questions de trajet vérifient aussi
  leurs dépendances (contact/régime, et vitesse/consommation pour la distance).
  Une configuration correcte simplement en attente de trame n'est pas marquée KO.

## Adresses favorites et synchronisation bidirectionnelle

Android et le panneau C4 Home Assistant utilisent la même liste de noms/adresses
postales ou lieux textuels : pas de liens exécutables. Les lignes désactivées
restent modifiables, mais ne sont pas proposées au GPS ni au vocal.

Chaque changement Android est enregistré d'abord dans une file privée persistante,
dans l'ordre de saisie (FIFO). Le serveur, l'appareil et l'empreinte du jeton isolent
la file et le cache : ils ne sont pas envoyés ou réutilisés sous un autre compte.
Le cache représente exclusivement la dernière liste **confirmée par HA**. Les
changements en attente sont superposés à ce cache pour la liste Android **et les
noms vocaux**, avec un compteur et un marquage « en attente ». Une liste HA vide
confirmée reste autoritaire : elle ne réactive pas les anciens favoris locaux.

La synchronisation démarre à l'ouverture/reprise de l'écran, après une modification,
au bouton **Synchroniser / réessayer**, puis environ toutes les **20 secondes**
tant que l'écran est visible. Le cycle de synchronisation existant du service
CANorama, lorsqu'il fonctionne déjà, réessaie aussi environ toutes les **30 secondes**,
après ses autres envois et avec **une seule mutation favorite par passage**. Aucun
nouveau service permanent n'est créé. Sans ce service ni écran ouvert, la file est
conservée jusqu'à la prochaine reprise.

Seule la tête de file est envoyée ; son UUID et son corps restent identiques après
une coupure ou un redémarrage. La réception serveur est dédupliquée et le retrait
local exige un accusé de réception valide. Toute erreur réseau, d'appairage, de
réponse ou de conflit bloque cette tête et conserve les changements suivants.
Les erreurs apparaissent dans l'écran ; **réessayer** ne supprime rien. Une édition
d'adresse supprimée depuis HA n'est pas recréée silencieusement. La file est bornée
à 500 changements et 1 Mio ; lorsqu'elle est pleine, une nouvelle saisie est refusée
explicitement sans retirer les précédentes.

**Abandonner la file en attente…** exige une confirmation, retire les changements
locaux non confirmés et recharge HA. Cela n'annule pas une mutation déjà reçue par
le serveur, même si sa réponse s'est perdue. Entre HA et des appareils déconnectés,
l'ordre final est celui des arrivées au serveur, pas une horloge globale FIFO.

Validation locale de cette évolution : **76 vérifications de transport/cache/file**,
**229 de commandes/cycle de vie** et **22 de destinations** réussies ; APK construit
et signature vérifiée. Ces tests n'ouvrent aucun itinéraire réel et ne prouvent pas
à eux seuls le déploiement HA ou l'installation de cet APK.

## Actions et exemples

Le [catalogue](src/com/fensoft/c4/VoiceCommands.java) définit les valeurs d'origine.

- Lecture/pause/suivant/précédent : « lance la musique », « mets en pause »,
  « change de morceau », « reviens au morceau précédent ».
- Applications : « ouvre Waze », « affiche le GPS », « lance Spotify »,
  « ouvre la radio », « ouvre le téléphone » (ouvre le Bluetooth, ne passe aucun appel).
- Projection téléphone : « ouvre ZLink », « ouvrir z link », « lance CarPlay »,
  « lancer car play », « mets Android Auto », « démarre Apple CarPlay »,
  « passe sur Android Auto », « connecte CarPlay » ou simplement « CarPlay ».
  Toutes ces formulations ouvrent la même application cible personnalisable.
- Pages : « retourne à l'accueil » (tableau de bord Trajet), « affiche les trajets »
  (Historique), « affiche les données de la voiture » (tableau de bord),
  « ouvre le journal CAN », « ouvre les paramètres ».
- Affichage seulement : « affiche la caméra », « ferme la caméra »,
  « affiche le radar de recul », « masque le radar de recul ».
- Questions : « quelle autonomie reste-t-il », « quel est le niveau de carburant »,
  « quelle est la consommation moyenne », « température extérieure »,
  « quelle distance a-t-on parcourue », « depuis combien de temps je roule ».
- Destinations : « rentre à la maison », « emmène-moi au travail »,
  « navigue vers {destination} », « va à {destination} », « va à mon favori garage ».
- Annulation : « annule », « laisse tomber », « ferme l'assistant ».

Les valeurs d'origine comprennent aussi les infinitifs et de nombreuses variantes :
« ouvrir Waze », « jouer de la musique », « afficher la caméra de recul »,
« naviguer vers maison », « naviguer vers la maison », « rentrer chez moi »,
« ramène-moi chez moi », « aller au travail », « conduis-moi au bureau »,
« itinéraire pour Paris », « direction Lyon ». La transcription « naviger vers »
est également acceptée. Maison et travail restent des destinations enregistrées,
pas des recherches d'adresses portant ces noms. « S'il te plaît » et
« s'il vous plaît » sont acceptés en début ou fin de commande.
Les formulations personnalisées remplacent toujours les valeurs d'origine de
l'action : utiliser **Valeurs d'origine** dans son édition pour récupérer les
nouveaux équivalents si cette action avait déjà été personnalisée.

Le catalogue accepte également les tournures courantes : « basculer sur Android
Auto », « démarrer ZLink », « ouvre zed link », « lance la projection du téléphone »,
« ramène-moi à mon domicile », « on rentre chez nous », « emmène-moi au boulot »,
« je veux aller à Paris », « itinéraire jusqu'à mon travail », « montre la caméra
arrière », « il reste combien dans le réservoir », « on a fait combien de
kilomètres », « ça fait combien de temps qu'on roule ». Applications et affichages
reconnaissent plusieurs verbes à l'impératif et à l'infinitif. Les actions acceptent
jusqu'à **512 formulations** chacune. Les valeurs d'origine sont pré-normalisées
pour que l'élargissement du catalogue ne ralentisse pas la recherche vocale.

La reconnaissance est française. Les accents, la casse et la ponctuation sont
normalisés ; pas de correspondance floue ni de LLM. Les expressions complètes sont
prioritaires sur les destinations libres. Aucune action sur un résultat provisoire,
une ambiguïté. Jusqu'à dix transcriptions finales sont demandées à Google (le
nombre réellement fourni dépend du moteur). Les propositions reçues sont essayées
dans leur ordre de classement : une transcription inconnue est ignorée au profit
de la suivante, et la première commande reconnue est retenue. Si cette commande
correspond à plusieurs actions, rien n'est exécuté ; les propositions suivantes
ne servent pas à contourner cette ambiguïté. La carte affiche la transcription
retenue. Si aucune proposition n'est comprise, aucune action n'est exécutée.
Une réponse finale ne peut s'exécuter qu'une fois.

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
La carte affiche des états préparation/écoute/analyse/résultat distincts, un micro,
une visualisation du niveau RMS Google et des commandes Terminer/Annuler. Aucune
animation ne maintient une écoute ou une fenêtre lorsque l'assistant est fermé.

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

Affinements du 9 décembre : badges KO et déplacement du microphone dans Autorisations
observés sur le poste ; ajout/retrait du raccourci bas et ouverture de la nouvelle
carte depuis cette icône vérifiés. **229 vérifications de commandes/cycle de vie**
et **17 vérifications de destinations/favoris Waze** réussies. Aucun itinéraire réel
n'a été démarré par les vérifications. Le raccourci ajouté pour l'essai a été retiré
ensuite, et aucune écoute n'est laissée active.
