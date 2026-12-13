package com.fensoft.c4;

import android.content.Context;

/** Complete updater UI vocabulary, independent of user-supplied network error text. */
final class ApkUpdateTexts {
    private static final String[] KEYS={"checking","current","failed","ready","install_prompt","later","install","permission","permission_body","settings","automatic"};
    private static final String[][] TEXT={
        {"Checking for updates…","CANorama is up to date.","Update unavailable. Please try again later.","Update ready","The verified update is downloaded. Android will ask you to confirm installation.","Later","Install","Allow installation","Allow CANorama in Android settings, then return to resume installation.","Open settings","Download updates automatically"},
        {"Recherche de mises à jour…","CANorama est à jour.","Mise à jour indisponible. Réessayez plus tard.","Mise à jour prête","La mise à jour vérifiée est téléchargée. Android demandera votre confirmation pour l’installer.","Plus tard","Installer","Autoriser l’installation","Autorisez CANorama dans les paramètres Android, puis revenez pour reprendre l’installation.","Ouvrir les paramètres","Télécharger automatiquement les mises à jour"},
        {"Suche nach Updates…","CANorama ist aktuell.","Update nicht verfügbar. Bitte später erneut versuchen.","Update bereit","Das geprüfte Update wurde heruntergeladen. Android bittet Sie, die Installation zu bestätigen.","Später","Installieren","Installation zulassen","Erlauben Sie CANorama in den Android-Einstellungen und kehren Sie zurück, um die Installation fortzusetzen.","Einstellungen öffnen","Updates automatisch herunterladen"},
        {"Buscando actualizaciones…","CANorama está actualizado.","Actualización no disponible. Inténtalo más tarde.","Actualización lista","La actualización verificada se ha descargado. Android pedirá que confirmes la instalación.","Más tarde","Instalar","Permitir instalación","Autoriza CANorama en los ajustes de Android y vuelve para continuar la instalación.","Abrir ajustes","Descargar actualizaciones automáticamente"},
        {"Ricerca aggiornamenti…","CANorama è aggiornato.","Aggiornamento non disponibile. Riprova più tardi.","Aggiornamento pronto","L’aggiornamento verificato è stato scaricato. Android chiederà di confermare l’installazione.","Più tardi","Installa","Consenti installazione","Autorizza CANorama nelle impostazioni Android, poi torna per riprendere l’installazione.","Apri impostazioni","Scarica automaticamente gli aggiornamenti"}
    };
    static String get(Context c,String key){
        String language=I18n.language(c);int row="fr".equals(language)?1:"de".equals(language)?2:"es".equals(language)?3:"it".equals(language)?4:0;
        for(int i=0;i<KEYS.length;i++)if(KEYS[i].equals(key))return TEXT[row][i];
        throw new IllegalArgumentException("Unknown updater text");
    }
}
