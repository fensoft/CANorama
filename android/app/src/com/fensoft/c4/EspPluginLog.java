package com.fensoft.c4;
import java.io.IOException;
import java.util.*;

/** Volatile viewer history; device uptime is never invented as wall-clock time. */
final class EspPluginLog {
 static final class Entry {
  final long seq,time;final String event,message;
  Entry(long seq,long time,String event,String message){this.seq=seq;this.time=time;this.event=event;this.message=message;}
 }
 static final class Page {
  final String boot;final long next,latest;final boolean gap;final List<Entry> events;
  Page(String boot,long next,long latest,boolean gap,List<Entry> events){this.boot=boot;this.next=next;this.latest=latest;this.gap=gap;this.events=events;}
 }
 String boot="";long after;
 private final ArrayDeque<String> lines=new ArrayDeque<>();
 private void add(String line){if(lines.size()>=200)lines.removeFirst();lines.addLast(line);}
 void accept(Page page)throws IOException {
  if(page.boot==null||page.boot.isEmpty()||page.next<0||page.latest<page.next||page.events.size()>4)throw new IOException("Page de journal invalide");
  if(!page.boot.equals(boot)){if(!boot.isEmpty())add("— Redémarrage de l’ESP —");boot=page.boot;after=0;}
  if(page.gap)add("… événements plus anciens remplacés dans le tampon ESP …");
  long previous=0;
  for(Entry e:page.events){
   if(e.seq<=previous||e.seq>page.next||e.time<0)throw new IOException("Séquence de journal invalide");previous=e.seq;
   if(e.seq>after)add(String.format(Locale.ROOT,"+%.3f s  %s",e.time/1000000.0,e.message));
  }
  if(page.next<after)throw new IOException("Curseur de journal rétrograde");after=page.next;
 }
 String text(){if(lines.isEmpty())return "Aucun événement pour ce plugin.";StringBuilder out=new StringBuilder();for(String line:lines)out.append(line).append('\n');return out.toString();}
}
