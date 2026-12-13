package com.fensoft.c4;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Display-only formatting of generated reference metadata; source notes remain unchanged. */
final class ReferenceDetails {
    interface Translator { String translate(String source, Object... args); }
    private static final Pattern WARNING=Pattern.compile("(0x[0-9A-Fa-f]+) : (d\u00e9finitions concurrentes exclues|deux variantes exclues car ambigu\u00ebs\\.)");

    static String format(String notes, Translator translator) {
        if(notes==null)return null;
        String[] lines=notes.split("\n",-1);
        StringBuilder result=new StringBuilder();
        for(int n=0;n<lines.length;n++) {
            if(n>0)result.append('\n');
            String line=lines[n];
            boolean carriageReturn=line.endsWith("\r");
            if(carriageReturn)line=line.substring(0,line.length()-1);
            result.append(formatLine(line,translator));
            if(carriageReturn)result.append('\r');
        }
        return result.toString();
    }

    private static String formatLine(String line,Translator translator) {
        // Only generated labels are interpreted; their values never enter a translator.
        String[] labels={"V\u00e9hicule ","Architecture ","Bus "};
        for(String label:labels)if(line.startsWith(label)&&line.length()>label.length())
            return translator.translate(label+"%s",line.substring(label.length()));
        if(line.equals("DBC confort embarqu\u00e9e pr\u00e9c\u00e9dente")||line.equals("Les transports ISO-TP restent bruts dans la DBC."))
            return translator.translate(line);
        Matcher warning=WARNING.matcher(line);
        if(warning.matches())return translator.translate("%s : "+warning.group(2),warning.group(1));
        return line;
    }

    private ReferenceDetails() {}
}
