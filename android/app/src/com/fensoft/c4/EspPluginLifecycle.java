package com.fensoft.c4;

import java.io.IOException;
import java.util.*;

/** Durable user intent; all peer operations are serialized by the caller's connection. */
final class EspPluginLifecycle {
 static final Object INTENT_LOCK=new Object();
 interface Removals {
  Set<String> read()throws Exception;void write(Set<String> ids)throws Exception;
  long generation(String id)throws Exception;
  void writeIntent(Set<String> ids,String id,long generation)throws Exception;
  long confirmedGeneration(String id)throws Exception;
  void confirm(String id,long generation)throws Exception;
 }
 enum Action {INSTALL,START,REMOVE}
 static final class Ticket {
  final String id;final long generation;final Action action;
  private Ticket(String id,long generation,Action action){this.id=id;this.generation=generation;this.action=action;}
 }
 static Set<String> copy(Set<String> source)throws IOException {
  Set<String> result=new HashSet<>();
  if(source!=null)for(String id:source){if(id==null||!id.matches("[a-z0-9_-]{1,48}"))throw new IOException("Identifiant plugin invalide");result.add(id);}
  return result;
 }
 private static Ticket prepare(Removals store,String id,Action action)throws Exception {
  if(id==null||!id.matches("[a-z0-9_-]{1,48}"))throw new IOException("Identifiant plugin invalide");
  synchronized(INTENT_LOCK){
   long previous=store.generation(id);if(previous<0||previous==Long.MAX_VALUE)throw new IOException("Identifiant plugin invalide");
   Set<String> ids=copy(store.read());ids.add(id);long next=previous+1;
   store.writeIntent(ids,id,next);return new Ticket(id,next,action);
  }
 }
 static Ticket prepareInstall(Removals store,String id)throws Exception {return prepare(store,id,Action.INSTALL);}
 static Ticket prepareStart(Removals store,String id)throws Exception {return prepare(store,id,Action.START);}
 static Ticket prepareRemove(Removals store,String id)throws Exception {return prepare(store,id,Action.REMOVE);}
 private static boolean current(Removals store,Ticket ticket)throws Exception {synchronized(INTENT_LOCK){return store.generation(ticket.id)==ticket.generation;}}
 private static void requireCurrent(Removals store,Ticket ticket)throws Exception {if(!current(store,ticket))throw new IOException("Op\u00e9ration de plugin remplac\u00e9e par une demande plus r\u00e9cente");}
 private static void completePresence(Removals store,Ticket ticket)throws Exception {
  synchronized(INTENT_LOCK){requireCurrent(store,ticket);Set<String> ids=copy(store.read());ids.remove(ticket.id);store.writeIntent(ids,ticket.id,ticket.generation);}
 }
 static boolean confirmed(Removals store,String id)throws Exception {
  synchronized(INTENT_LOCK){return store.read().contains(id)&&store.confirmedGeneration(id)==store.generation(id);}
 }
 private static void completeRemoval(Removals store,Ticket ticket)throws Exception {
  synchronized(INTENT_LOCK){if(current(store,ticket)&&store.read().contains(ticket.id))store.confirm(ticket.id,ticket.generation);}
 }
 static void remove(EspPluginTransfer.Peer peer,String id,Removals store)throws Exception {
  remove(peer,store,prepareRemove(store,id));
 }
 static void remove(EspPluginTransfer.Peer peer,Removals store,Ticket ticket)throws Exception {
  if(ticket.action!=Action.REMOVE)throw new IOException("Identifiant plugin invalide");
  if(current(store,ticket)){delete(peer.forPlugin(ticket.id));completeRemoval(store,ticket);}
 }
 private static void delete(EspPluginTransfer.Peer scoped)throws Exception {
  scoped.delete();EspPluginTransfer.Info info=scoped.info();EspPluginTransfer.validateInfo(info);
  if(info.size!=0||info.enabled)throw new IOException("Suppression du plugin non confirm\u00e9e");
 }
 static int reconcile(EspPluginTransfer.Peer peer,List<EspPluginTransfer.Definition> all,Removals store)throws Exception {
  Set<String> removed=copy(store.read());List<EspPluginTransfer.Definition> selected=new ArrayList<>();
  for(String id:removed){
   final Ticket ticket;synchronized(INTENT_LOCK){ticket=new Ticket(id,store.generation(id),Action.REMOVE);}
   delete(peer.forPlugin(id));completeRemoval(store,ticket);
  }
  for(EspPluginTransfer.Definition d:all)if(!removed.contains(d.id))selected.add(d);
  return EspPluginTransfer.syncAll(peer,selected);
 }
 static EspPluginTransfer.Info start(EspPluginTransfer.Peer peer,EspPluginTransfer.Definition definition,Removals store)throws Exception {
  return start(peer,definition,store,prepareStart(store,definition.id));
 }
 static EspPluginTransfer.Info start(EspPluginTransfer.Peer peer,EspPluginTransfer.Definition definition,Removals store,Ticket ticket)throws Exception {
  if(ticket.action!=Action.START||!definition.id.equals(ticket.id))throw new IOException("Identifiant plugin invalide");
  requireCurrent(store,ticket);EspPluginTransfer.Peer scoped=peer.forPlugin(definition.id);boolean touched=false;
  try{
   EspPluginTransfer.Info before=scoped.info();EspPluginTransfer.validateInfo(before);
   if(Boolean.FALSE.equals(before.canWrite))throw new IOException("CAN non inscriptible : execution refusee");
   requireCurrent(store,ticket);touched=true;
   EspPluginTransfer.sync(scoped,definition.raw);
   EspPluginTransfer.Info current=scoped.info();EspPluginTransfer.validateInfo(current);
   if(Boolean.FALSE.equals(current.canWrite))throw new IOException("CAN non inscriptible : execution refusee");
   requireCurrent(store,ticket);
   EspPluginTransfer.Info ack=scoped.run(true);EspPluginTransfer.validateInfo(ack);
   if(!ack.enabled||ack.suspended||ack.size!=definition.raw.length||!EspPluginTransfer.hash(definition.raw).equals(ack.hash))throw new IOException("Accus\u00e9 ex\u00e9cution plugin incoh\u00e9rent");
   completePresence(store,ticket);return ack;
  }catch(Exception cause){if(touched)try{delete(scoped);completeRemoval(store,ticket);}catch(Exception cleanup){cause.addSuppressed(cleanup);}throw cause;}
 }
 /** Install/load only. Backend writability applies to Run, never definition transfer. */
 static EspPluginTransfer.Info install(EspPluginTransfer.Peer peer,EspPluginTransfer.Definition definition,Removals store)throws Exception {
  return install(peer,definition,store,prepareInstall(store,definition.id));
 }
 static EspPluginTransfer.Info install(EspPluginTransfer.Peer peer,EspPluginTransfer.Definition definition,Removals store,Ticket ticket)throws Exception {
  if(ticket.action!=Action.INSTALL||!definition.id.equals(ticket.id))throw new IOException("Identifiant plugin invalide");
  requireCurrent(store,ticket);EspPluginTransfer.Peer scoped=peer.forPlugin(definition.id);boolean touched=false;
  try{
   EspPluginTransfer.Info before=scoped.info();EspPluginTransfer.validateInfo(before);
   requireCurrent(store,ticket);touched=true;
   boolean changed=EspPluginTransfer.sync(scoped,definition.raw);
   EspPluginTransfer.Info installed=scoped.info();EspPluginTransfer.validateInfo(installed);
   if(installed.size!=definition.raw.length||!EspPluginTransfer.hash(definition.raw).equals(installed.hash)||(changed&&installed.enabled))throw new IOException("Accusé installation plugin incohérent");
   completePresence(store,ticket);return installed;
  }catch(Exception cause){if(touched)try{delete(scoped);completeRemoval(store,ticket);}catch(Exception cleanup){cause.addSuppressed(cleanup);}throw cause;}
 }
 static String reason(String error){
  String value=error==null?"":error.trim();String prefix="invalid_or_unavailable";
  if(value.startsWith(prefix+":")||value.startsWith(prefix+" :")){String detail=value.substring(prefix.length()).trim();if(detail.startsWith(":"))detail=detail.substring(1).trim();if(!detail.isEmpty())return detail;}
  return value;
 }
 private EspPluginLifecycle(){}
}
