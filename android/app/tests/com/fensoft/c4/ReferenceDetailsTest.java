package com.fensoft.c4;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class ReferenceDetailsTest {
    public static void main(String[] args) {
        cachedMetadataKeepsValues();
        legacyEmbeddedNotes();
        dynamicWarningKeepsIdentifier();
        unknownTextIsNotTranslated();
        languageChangesAtDisplayTime();
        System.out.println("ReferenceDetailsTest passed");
    }

    // Missing label formatting leaves cached French visible after a language switch.
    private static void cachedMetadataKeepsValues() {
        String source="PSA-RE 67f7581e\nV\u00e9hicule c4 / Phase Fran\u00e7aise 2.0\nArchitecture AEE2004.full\nBus LS.CONF\nLes transports ISO-TP restent bruts dans la DBC.";
        equal("PSA-RE 67f7581e\nVehicle c4 / Phase Fran\u00e7aise 2.0\nArchitecture AEE2004.full\nBus LS.CONF\nISO-TP transports remain raw in the DBC.",
                ReferenceDetails.format(source, english()));
    }

    // Old embedded caches have a distinct fixed note and an ambiguity warning.
    private static void legacyEmbeddedNotes() {
        equal("Previous embedded comfort DBC\r\nPSA-RE abc123\r\nBus LS.CONF\r\n0x4A8: two ambiguous variants excluded.\r\n",
                ReferenceDetails.format("DBC confort embarqu\u00e9e pr\u00e9c\u00e9dente\r\nPSA-RE abc123\r\nBus LS.CONF\r\n0x4A8 : deux variantes exclues car ambigu\u00ebs.\r\n",english()));
    }

    // Dynamic hex IDs are data, not a catalog lookup or a fixed 0x4A8 string.
    private static void dynamicWarningKeepsIdentifier() {
        equal("0xABC: competing definitions excluded\n0x00a: competing definitions excluded\n0x18DAF110: competing definitions excluded",
                ReferenceDetails.format("0xABC : d\u00e9finitions concurrentes exclues\n0x00a : d\u00e9finitions concurrentes exclues\n0x18DAF110 : d\u00e9finitions concurrentes exclues",english()));
    }

    // Broad I18n.message-style translation corrupts custom content matching catalog text.
    private static void unknownTextIsNotTranslated() {
        String source="Fermer\nNote personnelle : V\u00e9hicule c4\n0xZZZ : d\u00e9finitions concurrentes exclues\nV\u00e9hicule c4 / Fermer\nBus personnel\n\n";
        equal("Fermer\nNote personnelle : V\u00e9hicule c4\n0xZZZ : d\u00e9finitions concurrentes exclues\nVehicle c4 / Fermer\nBus personnel\n\n",ReferenceDetails.format(source,english()));
        equal("",ReferenceDetails.format("",english()));
        equal(null,ReferenceDetails.format(null,english()));
    }

    // Formatting must resolve current language on every view, not cache translated notes.
    private static void languageChangesAtDisplayTime() {
        String source="V\u00e9hicule c4 / Bus\nArchitecture CAN2004\nBus LS.CONF";
        Map<String,String> german=new HashMap<>();
        german.put("V\u00e9hicule %s","Fahrzeug %s");
        german.put("Architecture %s","Architektur %s");
        german.put("Bus %s","Datenbus %s");
        equal("Fahrzeug c4 / Bus\nArchitektur CAN2004\nDatenbus LS.CONF",ReferenceDetails.format(source,translator(german)));
        equal("Vehicle c4 / Bus\nArchitecture CAN2004\nBus LS.CONF",ReferenceDetails.format(source,english()));
        equal("V\u00e9hicule c4 / Bus\nArchitecture CAN2004\nBus LS.CONF",source);
    }

    private static ReferenceDetails.Translator english() {
        Map<String,String> values=new HashMap<>();
        values.put("V\u00e9hicule %s","Vehicle %s");
        values.put("Architecture %s","Architecture %s");
        values.put("Bus %s","Bus %s");
        values.put("DBC confort embarqu\u00e9e pr\u00e9c\u00e9dente","Previous embedded comfort DBC");
        values.put("%s : d\u00e9finitions concurrentes exclues","%s: competing definitions excluded");
        values.put("%s : deux variantes exclues car ambigu\u00ebs.","%s: two ambiguous variants excluded.");
        values.put("Les transports ISO-TP restent bruts dans la DBC.","ISO-TP transports remain raw in the DBC.");
        values.put("Fermer","Close");
        return translator(values);
    }

    private static ReferenceDetails.Translator translator(Map<String,String> values) {
        return (source,args)->String.format(Locale.ROOT,values.containsKey(source)?values.get(source):source,args);
    }

    private static void equal(String expected,String actual) {
        if(expected==null?actual!=null:!expected.equals(actual))throw new AssertionError("Expected <"+expected+"> but got <"+actual+">");
    }
}
