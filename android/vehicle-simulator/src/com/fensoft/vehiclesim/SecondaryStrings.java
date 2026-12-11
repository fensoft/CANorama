package com.fensoft.vehiclesim;
import java.util.*;

/** Fixed presentation strings only: remote scene text and signal names are never translated. */
final class SecondaryStrings {
 static String language(String selected,String... system){if(Arrays.asList("en","fr","de","es","it").contains(selected))return selected;for(String tag:system){String base=tag.toLowerCase(Locale.ROOT).split("[-_]")[0];if(Arrays.asList("en","fr","de","es","it").contains(base))return base;}return "en";}
 private static final Map<String,String[]> TEXT=new LinkedHashMap<>();
 static {
  String[] rows={
   "Language|Language|Langue|Sprache|Idioma|Lingua",
   "Automatic (system)|Automatic (system)|Automatique (système)|Automatisch (System)|Automático (sistema)|Automatico (sistema)",
   "Cancel|Cancel|Annuler|Abbrechen|Cancelar|Annulla",
   "CANorama POC · 4 primitives · données simulées|CANorama POC · 4 primitives · simulated data|CANorama POC · 4 primitives · données simulées|CANorama POC · 4 Primitive · simulierte Daten|CANorama POC · 4 primitivas · datos simulados|CANorama POC · 4 primitive · dati simulati",
   "Démo locale|Local demo|Démo locale|Lokale Demo|Demo local|Demo locale",
   "Émettre|Send|Émettre|Senden|Emitir|Trasmetti",
   "Arrêter|Stop|Arrêter|Stoppen|Detener|Ferma",
   "Recevoir|Receive|Recevoir|Empfangen|Recibir|Ricevi",
   "IP de l’autoradio|Head unit IP|IP de l’autoradio|IP des Autoradios|IP del autorradio|IP dell'autoradio",
   "Saisir l’IP de l’émetteur|Enter the sender IP|Saisir l’IP de l’émetteur|Sender-IP eingeben|Introduce la IP del emisor|Inserisci l'IP del trasmettitore",
   " · IP locales : | · Local IPs: | · IP locales : | · Lokale IPs: | · IP locales: | · IP locali: ",
   " / PERIME| / STALE| / PÉRIMÉ| / VERALTET| / OBSOLETO| / OBSOLETO",
   " / ACTIF| / ACTIVE| / ACTIF| / AKTIV| / ACTIVO| / ATTIVO",
   "Choisir Démo, Émettre ou Recevoir sur le téléphone|Choose Demo, Send or Receive on the phone|Choisir Démo, Émettre ou Recevoir sur le téléphone|Demo, Senden oder Empfangen am Telefon wählen|Elige Demo, Emitir o Recibir en el teléfono|Scegli Demo, Trasmetti o Ricevi sul telefono",
   "Choisir un bouton|Choose a button|Choisir un bouton|Eine Taste wählen|Elige un botón|Scegli un pulsante",
   "Arrêté|Stopped|Arrêté|Gestoppt|Detenido|Fermato",
   " (nouvelle UI en attente)| (waiting for new UI)| (nouvelle UI en attente)| (neue Oberfläche ausstehend)| (esperando nueva interfaz)| (in attesa di nuova interfaccia)",
   " paquets / | packets / | paquets / | Pakete / | paquetes / | pacchetti / ",
   " octets| bytes| octets| Bytes| bytes| byte",
   "DEMO LOCALE (sans réseau)|LOCAL DEMO (no network)|DÉMO LOCALE (sans réseau)|LOKALE DEMO (ohne Netzwerk)|DEMO LOCAL (sin red)|DEMO LOCALE (senza rete)",
   "Connexion à |Connecting to |Connexion à |Verbindung zu |Conectando a |Connessione a ",
   "Démarrage émetteur TCP |Starting TCP sender |Démarrage émetteur TCP |TCP-Sender wird gestartet |Iniciando emisor TCP |Avvio trasmettitore TCP ",
   "EMETTEUR TCP :|TCP SENDER :|ÉMETTEUR TCP :|TCP-SENDER :|EMISOR TCP :|TRASMETTITORE TCP :",
   " (données simulées)| (simulated data)| (données simulées)| (simulierte Daten)| (datos simulados)| (dati simulati)",
   "Dessin|Drawing|Dessin|Zeichenfläche|Dibujo|Disegno",
   "Barre|Toolbar|Barre|Leiste|Barra|Barra",
   "Liaison : |Connection: |Liaison : |Verbindung: |Conexión: |Connessione: ",
   "Reprendre|Resume|Reprendre|Fortsetzen|Reanudar|Riprendi",
   "Reprise|Resume|Reprise|Fortsetzen|Reanudar|Riprendi",
   "Pause|Pause|Pause|Pause|Pausa|Pausa",
   "Reset|Reset|Réinitialiser|Zurücksetzen|Reiniciar|Reimposta",
   "Retirer Reset|Remove Reset|Retirer Reset|Reset entfernen|Quitar Reiniciar|Rimuovi Reimposta",
   "Ajouter Reset|Add Reset|Ajouter Reset|Reset hinzufügen|Añadir Reiniciar|Aggiungi Reimposta",
   "- Reset|− Reset|− Réinit.|− Reset|− Reiniciar|− Reimposta",
   "+ Reset|+ Reset|+ Réinit.|+ Reset|+ Reiniciar|+ Reimposta",
   "DONNEES SIMULEES|SIMULATED DATA|DONNÉES SIMULÉES|SIMULIERTE DATEN|DATOS SIMULADOS|DATI SIMULATI",
   "PAUSE / |PAUSED / |PAUSE / |PAUSE / |PAUSA / |PAUSA / ",
   "PERIME / |STALE / |PÉRIMÉ / |VERALTET / |OBSOLETO / |OBSOLETO / ",
   "Renouvellement de la surface graphique…|Refreshing graphics surface…|Renouvellement de la surface graphique…|Grafikfläche wird erneuert…|Renovando la superficie gráfica…|Rinnovo superficie grafica…",
   "CANorama POC actif|CANorama POC active|CANorama POC actif|CANorama POC aktiv|CANorama POC activo|CANorama POC attivo",
   "Primitives graphiques / données simulées|Graphics primitives / simulated data|Primitives graphiques / données simulées|Grafikprimitive / simulierte Daten|Primitivas gráficas / datos simulados|Primitive grafiche / dati simulati",
   "SIMULE · liaison absente/périmée|SIMULATED · connection missing/stale|SIMULÉ · liaison absente/périmée|SIMULIERT · Verbindung fehlt/veraltet|SIMULADO · conexión ausente/obsoleta|SIMULATO · connessione assente/obsoleta",
   "SIMULE · |SIMULATED · |SIMULÉ · |SIMULIERT · |SIMULADO · |SIMULATO · ",
   "Connecté|Connected|Connecté|Verbunden|Conectado|Connesso",
   "Dimensions de réponse incorrectes|Incorrect response dimensions|Dimensions de réponse incorrectes|Falsche Antwortabmessungen|Dimensiones de respuesta incorrectas|Dimensioni risposta errate",
   "Émetteur déconnecté|Sender disconnected|Émetteur déconnecté|Sender getrennt|Emisor desconectado|Trasmettitore disconnesso",
   "Version d'événement inconnue|Unknown event version|Version d'événement inconnue|Unbekannte Ereignisversion|Versión de evento desconocida|Versione evento sconosciuta",
   "ID de viewport réutilisé|Viewport ID reused|ID de viewport réutilisé|Viewport-ID wiederverwendet|ID de área reutilizado|ID viewport riutilizzato",
   "Paquet >16 K caractères|Packet exceeds 16K characters|Paquet >16 K caractères|Paket über 16K Zeichen|Paquete de más de 16K caracteres|Pacchetto oltre 16K caratteri",
   "Paquet incomplet|Incomplete packet|Paquet incomplet|Unvollständiges Paket|Paquete incompleto|Pacchetto incompleto",
   "Vehicle Simulator|Vehicle Simulator|Simulateur véhicule|Fahrzeugsimulator|Simulador de vehículo|Simulatore veicolo",
   "\n\nOpen on the same Wi-Fi:\nhttp://|\n\nOpen on the same Wi-Fi:\nhttp://|\n\nOuvrir sur le même Wi-Fi :\nhttp://|\n\nIm selben WLAN öffnen:\nhttp://|\n\nAbrir en la misma red Wi-Fi:\nhttp://|\n\nAprire sulla stessa rete Wi-Fi:\nhttp://",
   "\n\nRadar broadcasts are sent to QF Vehicle.\nKeep this screen open.|\n\nRadar broadcasts are sent to QF Vehicle.\nKeep this screen open.|\n\nLes messages radar sont envoyés à QF Vehicle.\nGardez cet écran ouvert.|\n\nRadarmeldungen werden an QF Vehicle gesendet.\nDiesen Bildschirm offen lassen.|\n\nLos mensajes radar se envían a QF Vehicle.\nMantén esta pantalla abierta.|\n\nI messaggi radar vengono inviati a QF Vehicle.\nMantieni aperta questa schermata.",
   "Received events: none yet|Received events: none yet|Événements reçus : aucun|Empfangene Ereignisse: noch keine|Eventos recibidos: ninguno|Eventi ricevuti: nessuno",
   "Received simulated events:\n|Received simulated events:\n|Événements simulés reçus :\n|Empfangene simulierte Ereignisse:\n|Eventos simulados recibidos:\n|Eventi simulati ricevuti:\n"
  };for(String row:rows){String[] columns=row.split("\\|",-1);if(columns.length!=6)throw new IllegalStateException(row);TEXT.put(columns[0],columns);}
 }
 static Set<String> sources(){return Collections.unmodifiableSet(TEXT.keySet());}
 static String t(String language,String source){String[] row=TEXT.get(source);if(row==null)return source;String lang=language(language);return row[lang.equals("fr")?2:lang.equals("de")?3:lang.equals("es")?4:lang.equals("it")?5:1];}
}
