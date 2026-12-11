package com.fensoft.c4;
import java.util.*;

/** Local command grammars. IDs, app packages and navigation protocols never change with locale. */
final class VoiceLanguages {
    static String language(String value){return Arrays.asList("fr","de","es","it").contains(value)?value:"en";}
    static Locale locale(String value){switch(language(value)){case "fr":return Locale.FRANCE;case "de":return Locale.GERMANY;case "es":return new Locale("es","ES");case "it":return Locale.ITALY;default:return Locale.UK;}}
    private static final Map<String,List<VoiceCommands.Action>> CACHE=new HashMap<>();
    private static String join(String[] values){StringBuilder text=new StringBuilder();for(String value:values){if(text.length()>0)text.append(';');text.append(value);}return text.toString();}
    static synchronized List<VoiceCommands.Action> catalog(String language){
        String lang=language(language);if(lang.equals("fr"))return VoiceCommands.catalog();
        if(CACHE.containsKey(lang))return CACHE.get(lang);
        String[] rows=lang.equals("de")?DE:lang.equals("es")?ES:lang.equals("it")?IT:EN;
        List<VoiceCommands.Action> actions=new ArrayList<>();
        for(String row:rows){String[] columns=row.split("\\|",3);String id=columns[0];List<String> expressions=new ArrayList<>(Arrays.asList(columns[2].split(";")));
            // Templates and their fixed home/work variants share the same native grammar.
            if(id.equals("nav.home")||id.equals("nav.work")){
                String[] targets=id.equals("nav.home")?home(lang):work(lang);
                for(String template:templates(lang))for(String target:targets)expressions.add(template.replace("{destination}",target));
            }
            String group=id.substring(0,id.indexOf('.')<0?id.length():id.indexOf('.'));
            actions.add(new VoiceCommands.Action(id,columns[1],group(lang,group),expressions.toArray(new String[0])));
        }
        List<VoiceCommands.Action> immutable=Collections.unmodifiableList(actions);CACHE.put(lang,immutable);return immutable;
    }
    private static String group(String l,String id){
        String[] ids={"media","app","page","camera","parking","info","nav","cancel"};
        String[] names=l.equals("de")?new String[]{"Musik","Anwendungen","CANorama","Anzeige","Anzeige","Informationen","Navigation","Assistent"}:l.equals("es")?new String[]{"Música","Aplicaciones","CANorama","Pantalla","Pantalla","Información","Navegación","Asistente"}:l.equals("it")?new String[]{"Musica","Applicazioni","CANorama","Visualizzazione","Visualizzazione","Informazioni","Navigazione","Assistente"}:new String[]{"Music","Applications","CANorama","Display","Display","Information","Navigation","Assistant"};
        return names[Arrays.asList(ids).indexOf(id)];
    }
    private static String[] home(String l){return l.equals("de")?new String[]{"Hause","meinem Zuhause","nach Hause"}:l.equals("es")?new String[]{"casa","mi casa"}:l.equals("it")?new String[]{"casa","a casa","mia casa"}:new String[]{"home","my home"};}
    private static String[] work(String l){return l.equals("de")?new String[]{"Arbeit","meiner Arbeit","meinem Büro"}:l.equals("es")?new String[]{"trabajo","mi trabajo","la oficina"}:l.equals("it")?new String[]{"lavoro","al lavoro","ufficio","al mio ufficio"}:new String[]{"work","my work","the office"};}
    static String[] templates(String l){return l.equals("de")?new String[]{"navigiere zu {destination}","navigieren zu {destination}","fahre zu {destination}","fahren zu {destination}","bring mich zu {destination}","Route nach {destination}","Route zu {destination}","Navigation nach {destination}"}:l.equals("es")?new String[]{"navegar a {destination}","navega a {destination}","ir a {destination}","ve a {destination}","llévame a {destination}","llevarme a {destination}","ruta a {destination}","dirección a {destination}"}:l.equals("it")?new String[]{"navigare a {destination}","naviga a {destination}","navigare al {destination}","naviga al {destination}","vai a {destination}","andare a {destination}","portami a {destination}","percorso per {destination}"}:new String[]{"navigate to {destination}","go to {destination}","take me to {destination}","drive to {destination}","drive me to {destination}","directions to {destination}","route to {destination}","start navigation to {destination}"};}
    private static final String[] EN={
        "media.play|Play|play music;play the music;resume music;resume playback;start music;play",
        "media.pause|Pause|pause music;pause the music;pause playback;stop music;pause",
        "media.toggle|Play / pause|play pause;toggle playback;toggle play pause",
        "media.next|Next track|next track;next song;skip track;skip this song;skip to the next track",
        "media.previous|Previous track|previous track;previous song;go back one track;play the previous song",
        "app.navigation|Open navigation|open navigation;start navigation;open GPS;launch navigation;navigation",
        "app.waze|Open Waze|open Waze;launch Waze;start Waze;Waze",
        "app.maps|Open Google Maps|open Maps;open Google Maps;launch Google Maps;start Google Maps;Google Maps",
        "app.here|Open HERE|open Here;open Here WeGo;launch Here WeGo;start Here WeGo",
        "app.spotify|Open Spotify|open Spotify;launch Spotify;start Spotify;Spotify",
        "app.radio|Open radio|open radio;open the radio;start radio;play the radio;radio",
        "app.bluetooth|Open Bluetooth phone|open Bluetooth;open the phone;open Bluetooth phone;start Bluetooth;Bluetooth phone",
        "app.zlink|Open ZLink / CarPlay / Android Auto|open ZLink;launch Z Link;start ZLink;open CarPlay;start CarPlay;connect CarPlay;open Android Auto;start Android Auto;connect Android Auto;ZLink;CarPlay;Android Auto;open Apple CarPlay",
        "page.home|CANorama home|show home;open home;go to the dashboard;show dashboard;open CANorama;return to CANorama;CANorama home",
        "page.trips|Trip history|show trips;open trips;show trip history;open trip history;trip history",
        "page.measures|Vehicle information|show vehicle information;open vehicle information;show measurements;vehicle information;show car data",
        "page.can|CAN log|show CAN log;open CAN log;show CAN logger;CAN logger",
        "page.settings|CANorama settings|open settings;show settings;open CANorama settings;settings",
        "camera.show|Show camera|show camera;show the camera;open camera;open the camera;show rear camera;show reversing camera",
        "camera.hide|Hide camera|hide camera;hide the camera;close camera;close the camera;hide rear camera",
        "parking.show|Show parking sensors|show parking sensors;show the parking sensors;open parking radar;show parking assistance",
        "parking.hide|Hide parking sensors|hide parking sensors;hide the parking sensors;close parking radar;hide parking assistance",
        "info.range|Remaining range|remaining range;what is the remaining range;how far can I drive;how much range is left",
        "info.fuel|Remaining fuel|remaining fuel;fuel level;how much fuel is left;what is the fuel level",
        "info.average|Average consumption|average consumption;average fuel consumption;what is the average consumption",
        "info.outside|Outside temperature|outside temperature;what is the outside temperature;how cold is it outside",
        "info.distance|Trip distance|trip distance;distance travelled;how far have we driven;how far have I driven",
        "info.duration|Trip duration|trip duration;driving time;how long have we been driving;how long have I been driving",
        "nav.home|Go home|go home;navigate home;take me home;drive home;return home",
        "nav.work|Go to work|go to work;navigate to work;take me to work;drive to work",
        "nav.destination|Go to a destination|"+join(templates("en")),
        "cancel|Cancel|cancel;never mind;forget it;close assistant;stop assistant;stop"};
    private static final String[] DE={
        "media.play|Wiedergabe|Musik abspielen;spiele Musik;Musik starten;Musik fortsetzen;Wiedergabe fortsetzen;abspielen",
        "media.pause|Pause|Musik pausieren;pausiere die Musik;Musik stoppen;Wiedergabe anhalten;Pause",
        "media.toggle|Wiedergabe / Pause|Wiedergabe Pause;Wiedergabe umschalten;Abspielen Pause",
        "media.next|Nächster Titel|nächster Titel;nächstes Lied;nächster Song;zum nächsten Titel;überspringe dieses Lied",
        "media.previous|Vorheriger Titel|vorheriger Titel;vorheriges Lied;vorheriger Song;zum vorherigen Titel;ein Lied zurück",
        "app.navigation|Navigation öffnen|Navigation öffnen;öffne die Navigation;GPS öffnen;öffne GPS;Navigation starten",
        "app.waze|Waze öffnen|Waze öffnen;öffne Waze;Waze starten;starte Waze;Waze",
        "app.maps|Google Maps öffnen|Maps öffnen;öffne Maps;Google Maps öffnen;öffne Google Maps;Google Maps starten",
        "app.here|HERE öffnen|Here öffnen;öffne Here;Here WeGo öffnen;starte Here WeGo;Here WeGo starten",
        "app.spotify|Spotify öffnen|Spotify öffnen;öffne Spotify;Spotify starten;starte Spotify;Spotify",
        "app.radio|Radio öffnen|Radio öffnen;öffne das Radio;Radio einschalten;schalte das Radio ein;Radio hören;Radio",
        "app.bluetooth|Bluetooth-Telefon öffnen|Bluetooth öffnen;öffne Bluetooth;Telefon öffnen;öffne das Telefon;Bluetooth Telefon öffnen",
        "app.zlink|ZLink / CarPlay / Android Auto öffnen|ZLink öffnen;öffne Z Link;starte ZLink;CarPlay öffnen;öffne CarPlay;CarPlay starten;Android Auto öffnen;öffne Android Auto;Android Auto starten;CarPlay verbinden;Android Auto verbinden;ZLink;CarPlay;Android Auto",
        "page.home|CANorama Startseite|Startseite anzeigen;zeige die Startseite;Dashboard anzeigen;zeige das Dashboard;CANorama öffnen;zurück zu CANorama",
        "page.trips|Fahrtenverlauf|Fahrten anzeigen;zeige die Fahrten;Fahrtenverlauf öffnen;zeige den Fahrtenverlauf;Fahrtenverlauf",
        "page.measures|Fahrzeuginformationen|Fahrzeuginformationen anzeigen;zeige Fahrzeuginformationen;Messwerte anzeigen;zeige die Fahrzeugdaten;Fahrzeuginformationen",
        "page.can|CAN-Protokoll|CAN Protokoll öffnen;zeige das CAN Protokoll;CAN Logger öffnen;CAN Logger anzeigen",
        "page.settings|CANorama Einstellungen|Einstellungen öffnen;öffne die Einstellungen;zeige die Einstellungen;CANorama Einstellungen öffnen;Einstellungen",
        "camera.show|Kamera anzeigen|Kamera anzeigen;zeige die Kamera;Kamera öffnen;öffne die Kamera;Rückfahrkamera anzeigen;zeige die Rückfahrkamera",
        "camera.hide|Kamera ausblenden|Kamera ausblenden;blende die Kamera aus;Kamera schließen;schließe die Kamera;Rückfahrkamera ausblenden",
        "parking.show|Parksensoren anzeigen|Parksensoren anzeigen;zeige die Parksensoren;Parkradar anzeigen;Einparkhilfe anzeigen;zeige die Einparkhilfe",
        "parking.hide|Parksensoren ausblenden|Parksensoren ausblenden;blende die Parksensoren aus;Parkradar ausblenden;Einparkhilfe ausblenden;schließe die Einparkhilfe",
        "info.range|Restreichweite|Restreichweite;verbleibende Reichweite;wie weit kann ich noch fahren;wie viel Reichweite habe ich noch",
        "info.fuel|Restkraftstoff|Restkraftstoff;Tankfüllstand;wie viel Kraftstoff ist noch im Tank;wie voll ist der Tank",
        "info.average|Durchschnittsverbrauch|Durchschnittsverbrauch;wie hoch ist der Durchschnittsverbrauch;wie viel verbraucht das Auto",
        "info.outside|Außentemperatur|Außentemperatur;wie warm ist es draußen;wie kalt ist es draußen;Temperatur draußen",
        "info.distance|Fahrtstrecke|Fahrtstrecke;gefahrene Strecke;wie weit sind wir gefahren;wie viele Kilometer sind wir gefahren",
        "info.duration|Fahrtdauer|Fahrtdauer;Fahrzeit;wie lange fahren wir schon;wie lange bin ich schon unterwegs",
        "nav.home|Nach Hause fahren|nach Hause navigieren;navigiere nach Hause;fahre nach Hause;nach Hause fahren;bring mich nach Hause;zurück nach Hause",
        "nav.work|Zur Arbeit fahren|zur Arbeit navigieren;navigiere zur Arbeit;fahre zur Arbeit;zur Arbeit fahren;bring mich zur Arbeit;zum Büro fahren",
        "nav.destination|Zu einem Ziel fahren|"+join(templates("de")),
        "cancel|Abbrechen|abbrechen;Abbruch;vergiss es;Assistent schließen;schließe den Assistenten;Stopp"};
    private static final String[] ES={
        "media.play|Reproducir|reproducir música;reproduce música;pon música;poner música;reanudar música;reanuda la música",
        "media.pause|Pausa|pausar música;pausa la música;detener música;detén la música;poner en pausa;pausa",
        "media.toggle|Reproducir / pausa|reproducir pausa;alternar reproducción;alternar reproducir pausa",
        "media.next|Pista siguiente|pista siguiente;siguiente canción;siguiente pista;pasar a la siguiente canción;salta esta canción",
        "media.previous|Pista anterior|pista anterior;canción anterior;anterior canción;volver a la canción anterior;pon la canción anterior",
        "app.navigation|Abrir navegación|abrir navegación;abre la navegación;abrir GPS;abre el GPS;iniciar navegación",
        "app.waze|Abrir Waze|abrir Waze;abre Waze;iniciar Waze;inicia Waze;Waze",
        "app.maps|Abrir Google Maps|abrir Maps;abre Maps;abrir Google Maps;abre Google Maps;iniciar Google Maps",
        "app.here|Abrir HERE|abrir Here;abre Here;abrir Here WeGo;iniciar Here WeGo;abre Here WeGo",
        "app.spotify|Abrir Spotify|abrir Spotify;abre Spotify;iniciar Spotify;inicia Spotify;Spotify",
        "app.radio|Abrir radio|abrir radio;abre la radio;encender la radio;enciende la radio;escuchar la radio;radio",
        "app.bluetooth|Abrir teléfono Bluetooth|abrir Bluetooth;abre Bluetooth;abrir teléfono;abre el teléfono;abrir teléfono Bluetooth",
        "app.zlink|Abrir ZLink / CarPlay / Android Auto|abrir ZLink;abre Z Link;iniciar ZLink;abrir CarPlay;abre CarPlay;iniciar CarPlay;abrir Android Auto;abre Android Auto;iniciar Android Auto;conectar CarPlay;conectar Android Auto;ZLink;CarPlay;Android Auto",
        "page.home|Inicio CANorama|mostrar inicio;muestra el inicio;abrir inicio;mostrar panel;abrir CANorama;volver a CANorama",
        "page.trips|Historial de viajes|mostrar viajes;muestra los viajes;abrir historial de viajes;muestra el historial de viajes;historial de viajes",
        "page.measures|Información del vehículo|mostrar información del vehículo;muestra la información del vehículo;mostrar medidas;mostrar datos del coche;información del vehículo",
        "page.can|Registro CAN|abrir registro CAN;abre el registro CAN;mostrar registro CAN;muestra el registro CAN;CAN logger",
        "page.settings|Ajustes CANorama|abrir ajustes;abre los ajustes;mostrar ajustes;abrir configuración;ajustes",
        "camera.show|Mostrar cámara|mostrar cámara;muestra la cámara;abrir cámara;abre la cámara;mostrar cámara trasera;muestra la cámara trasera",
        "camera.hide|Ocultar cámara|ocultar cámara;oculta la cámara;cerrar cámara;cierra la cámara;ocultar cámara trasera",
        "parking.show|Mostrar sensores de aparcamiento|mostrar sensores de aparcamiento;muestra los sensores de aparcamiento;mostrar radar de aparcamiento;mostrar ayuda de aparcamiento",
        "parking.hide|Ocultar sensores de aparcamiento|ocultar sensores de aparcamiento;oculta los sensores de aparcamiento;cerrar radar de aparcamiento;ocultar ayuda de aparcamiento",
        "info.range|Autonomía restante|autonomía restante;cuánta autonomía queda;qué autonomía queda;cuántos kilómetros puedo recorrer",
        "info.fuel|Combustible restante|combustible restante;nivel de combustible;cuánto combustible queda;cuánta gasolina queda",
        "info.average|Consumo medio|consumo medio;consumo promedio;cuál es el consumo medio;cuánto consume el coche",
        "info.outside|Temperatura exterior|temperatura exterior;qué temperatura hace fuera;cuántos grados hace fuera",
        "info.distance|Distancia del viaje|distancia del viaje;distancia recorrida;cuántos kilómetros hemos recorrido;qué distancia hemos recorrido",
        "info.duration|Duración del viaje|duración del viaje;tiempo de conducción;cuánto tiempo llevamos conduciendo;cuánto tiempo llevo conduciendo",
        "nav.home|Ir a casa|navegar a casa;ir a casa;ve a casa;llévame a casa;volver a casa;regresar a casa",
        "nav.work|Ir al trabajo|navegar al trabajo;ir al trabajo;ve al trabajo;llévame al trabajo;volver al trabajo",
        "nav.destination|Ir a un destino|"+join(templates("es")),
        "cancel|Cancelar|cancelar;cancela;olvídalo;cerrar asistente;cierra el asistente;parar"};
    private static final String[] IT={
        "media.play|Riproduci|riprodurre musica;riproduci musica;metti la musica;mettere la musica;riprendi la musica;avvia la musica",
        "media.pause|Pausa|mettere in pausa;metti in pausa;pausa la musica;fermare la musica;ferma la musica;pausa",
        "media.toggle|Riproduci / pausa|riproduci pausa;alternare riproduzione;alterna riproduzione",
        "media.next|Brano successivo|brano successivo;canzone successiva;prossima canzone;passare al brano successivo;salta questa canzone",
        "media.previous|Brano precedente|brano precedente;canzone precedente;torna al brano precedente;tornare al brano precedente",
        "app.navigation|Apri navigazione|aprire navigazione;apri la navigazione;aprire GPS;apri il GPS;avviare navigazione",
        "app.waze|Apri Waze|aprire Waze;apri Waze;avviare Waze;avvia Waze;Waze",
        "app.maps|Apri Google Maps|aprire Maps;apri Maps;aprire Google Maps;apri Google Maps;avviare Google Maps",
        "app.here|Apri HERE|aprire Here;apri Here;aprire Here WeGo;apri Here WeGo;avviare Here WeGo",
        "app.spotify|Apri Spotify|aprire Spotify;apri Spotify;avviare Spotify;avvia Spotify;Spotify",
        "app.radio|Apri radio|aprire radio;apri la radio;accendere la radio;accendi la radio;ascoltare la radio;radio",
        "app.bluetooth|Apri telefono Bluetooth|aprire Bluetooth;apri Bluetooth;aprire telefono;apri il telefono;aprire telefono Bluetooth",
        "app.zlink|Apri ZLink / CarPlay / Android Auto|aprire ZLink;apri Z Link;avviare ZLink;aprire CarPlay;apri CarPlay;avviare CarPlay;aprire Android Auto;apri Android Auto;avviare Android Auto;collegare CarPlay;collegare Android Auto;ZLink;CarPlay;Android Auto",
        "page.home|Home CANorama|mostrare home;mostra la home;aprire home;mostrare cruscotto;apri CANorama;tornare a CANorama",
        "page.trips|Cronologia viaggi|mostrare viaggi;mostra i viaggi;aprire cronologia viaggi;mostra la cronologia viaggi;cronologia viaggi",
        "page.measures|Informazioni veicolo|mostrare informazioni veicolo;mostra le informazioni del veicolo;mostrare misure;mostra i dati del veicolo;informazioni veicolo",
        "page.can|Registro CAN|aprire registro CAN;apri il registro CAN;mostrare registro CAN;mostra il registro CAN;CAN logger",
        "page.settings|Impostazioni CANorama|aprire impostazioni;apri le impostazioni;mostrare impostazioni;apri impostazioni CANorama;impostazioni",
        "camera.show|Mostra telecamera|mostrare telecamera;mostra la telecamera;aprire telecamera;apri la telecamera;mostrare telecamera posteriore;mostra la telecamera posteriore",
        "camera.hide|Nascondi telecamera|nascondere telecamera;nascondi la telecamera;chiudere telecamera;chiudi la telecamera;nascondere telecamera posteriore",
        "parking.show|Mostra sensori di parcheggio|mostrare sensori di parcheggio;mostra i sensori di parcheggio;mostrare radar parcheggio;mostra assistenza parcheggio",
        "parking.hide|Nascondi sensori di parcheggio|nascondere sensori di parcheggio;nascondi i sensori di parcheggio;chiudere radar parcheggio;nascondi assistenza parcheggio",
        "info.range|Autonomia residua|autonomia residua;quanta autonomia rimane;quanti chilometri posso ancora percorrere",
        "info.fuel|Carburante residuo|carburante residuo;livello carburante;quanto carburante rimane;quanta benzina rimane",
        "info.average|Consumo medio|consumo medio;qual è il consumo medio;quanto consuma la macchina",
        "info.outside|Temperatura esterna|temperatura esterna;che temperatura fa fuori;quanti gradi ci sono fuori",
        "info.distance|Distanza del viaggio|distanza del viaggio;distanza percorsa;quanti chilometri abbiamo percorso;quanta strada abbiamo fatto",
        "info.duration|Durata del viaggio|durata del viaggio;tempo di guida;da quanto tempo guidiamo;da quanto tempo sto guidando",
        "nav.home|Vai a casa|navigare a casa;vai a casa;andare a casa;portami a casa;tornare a casa;torna a casa",
        "nav.work|Vai al lavoro|navigare al lavoro;vai al lavoro;andare al lavoro;portami al lavoro;tornare al lavoro",
        "nav.destination|Vai a una destinazione|"+join(templates("it")),
        "cancel|Annulla|annullare;annulla;lascia perdere;dimentica;chiudere assistente;chiudi l'assistente;stop"};
}
