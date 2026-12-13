package com.fensoft.c4.plugintest;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import java.lang.reflect.*;
import java.util.*;

/** Real Android JSON/preferences, isolated from the user's actual catalogue. */
public final class EspPluginsInstrumentation extends Instrumentation {
 private int checks;
 private void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 private Object invoke(Class<?> owner,String method,Class<?>[] types,Object... args)throws Exception {
  Method m=owner.getDeclaredMethod(method,types);m.setAccessible(true);
  try{return m.invoke(null,args);}catch(InvocationTargetException e){throw new Exception(e.getCause());}
 }
 private String field(Object o,String name)throws Exception {Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return (String)f.get(o);}
 @Override public void onCreate(Bundle args){super.onCreate(args);start();}
 @Override public void onStart(){Bundle result=new Bundle();Context target=getTargetContext();final String prefix="plugin-test-"+System.nanoTime()+"-";
  Context isolated=new ContextWrapper(target){@Override public SharedPreferences getSharedPreferences(String name,int mode){return target.getSharedPreferences(prefix+name,mode);}};
  try {
   ClassLoader loader=target.getClassLoader();Class<?> store=loader.loadClass("com.fensoft.c4.EspPluginStore"),entry=loader.loadClass("com.fensoft.c4.EspPluginCatalogue$Entry");
   String legacy="{\"name\":\"Tampered\"}";
   isolated.getSharedPreferences("esp_plugins",0).edit().putString("CDCEmu",legacy).putString("catalogue_v2","[]").commit();
   Class<?>[] context={Context.class};
   List<?> entries=(List<?>)invoke(store,"snapshot",context,isolated);
   check(!entries.isEmpty(),"packaged catalogue ignores old editable empty preferences");
   check(field(entries.get(0),"id").equals("default")&&field(entries.get(0),"name").equals("CDCEmu"),"CDC is first packaged plugin");
   String source=field(entries.get(0),"json");check(!source.equals(legacy)&&source.contains("transmit"),"definition comes from Android assets, not edited preference");
   isolated.getSharedPreferences("esp_plugins",0).edit().putString("catalogue_v2","broken JSON").commit();
   List<?> again=(List<?>)invoke(store,"snapshot",context,isolated);
   check(field(again.get(0),"json").equals(source),"old edits cannot override packaged source of truth");
   byte[] normalized=(byte[])invoke(store,"normalize",new Class<?>[]{String.class},source);
   check(normalized.length>0&&normalized.length<=32768,"packaged JSON can be synchronized");
   check(isolated.getSharedPreferences("esp_plugins",0).getString("catalogue_v2","").equals("broken JSON"),"legacy preferences preserved as archive, never used or overwritten");
   boolean immutable=false;try{entries.clear();}catch(UnsupportedOperationException e){immutable=true;}
   check(immutable,"catalogue snapshot cannot be edited by callers");
   Class<?> lifecycle=loader.loadClass("com.fensoft.c4.EspPluginLifecycle"),removals=loader.loadClass("com.fensoft.c4.EspPluginLifecycle$Removals"),ticket=loader.loadClass("com.fensoft.c4.EspPluginLifecycle$Ticket"),peer=loader.loadClass("com.fensoft.c4.EspPluginTransfer$Peer"),info=loader.loadClass("com.fensoft.c4.EspPluginTransfer$Info"),definition=loader.loadClass("com.fensoft.c4.EspPluginTransfer$Definition");
   Object one=invoke(store,"removals",context,isolated),two=invoke(store,"removals",context,isolated);
   Object start=invoke(lifecycle,"prepareStart",new Class<?>[]{removals,String.class},one,"default");
   invoke(lifecycle,"prepareRemove",new Class<?>[]{removals,String.class},two,"other");
   Method read=removals.getDeclaredMethod("read");read.setAccessible(true);
   @SuppressWarnings("unchecked") Set<String> selected=(Set<String>)read.invoke(one);
   check(selected.contains("default")&&selected.contains("other"),"distinct preference wrappers preserve both atomic intents");
   Object stop=invoke(lifecycle,"prepareRemove",new Class<?>[]{removals,String.class},two,"default");
   check(Boolean.FALSE.equals(invoke(lifecycle,"confirmed",new Class<?>[]{removals,String.class},one,"default")),"removal remains unconfirmed before gateway ACK");
   final boolean[] denyDelete={true};final int[] calls={0};Constructor<?> infoCtor=info.getDeclaredConstructor(String.class,int.class,boolean.class,boolean.class,String.class,String.class);infoCtor.setAccessible(true);
   Object fakePeer=Proxy.newProxyInstance(loader,new Class<?>[]{peer},(proxy,method,args)->{
    switch(method.getName()){
     case "forPlugin":return proxy;
     case "delete":calls[0]++;if(denyDelete[0])throw new java.io.IOException("simulated cleanup failure");return null;
     case "info":return infoCtor.newInstance("",0,false,false,"simulated","");
     default:throw new AssertionError("Unexpected operation in removal test: "+method.getName());
    }
   });
   Object packaged=invoke(store,"definition",new Class<?>[]{entry},again.get(0));boolean superseded=false;
   try{invoke(lifecycle,"start",new Class<?>[]{peer,definition,removals,ticket},fakePeer,packaged,one,start);}catch(Exception expected){superseded=true;}
   check(superseded&&calls[0]==0,"new Stop supersedes queued Start before any peer mutation");
   boolean cleanupFailed=false;try{invoke(lifecycle,"remove",new Class<?>[]{peer,removals,ticket},fakePeer,one,stop);}catch(Exception expected){cleanupFailed=true;}
   check(cleanupFailed&&Boolean.FALSE.equals(invoke(lifecycle,"confirmed",new Class<?>[]{removals,String.class},two,"default")),"failed cleanup cannot confirm a missing runtime as file removal");
   denyDelete[0]=false;invoke(lifecycle,"remove",new Class<?>[]{peer,removals,ticket},fakePeer,one,stop);
   check(Boolean.TRUE.equals(invoke(lifecycle,"confirmed",new Class<?>[]{removals,String.class},two,"default")),"gateway ACK and absence durably confirm current removal");
   Object newer=invoke(lifecycle,"prepareRemove",new Class<?>[]{removals,String.class},two,"default");int beforeCalls=calls[0];
   invoke(lifecycle,"remove",new Class<?>[]{peer,removals,ticket},fakePeer,one,stop);
   check(calls[0]==beforeCalls&&Boolean.FALSE.equals(invoke(lifecycle,"confirmed",new Class<?>[]{removals,String.class},two,"default")),"stale completion cannot confirm a newer removal intent");
   invoke(lifecycle,"remove",new Class<?>[]{peer,removals,ticket},fakePeer,two,newer);
   Object reopened=invoke(store,"removals",context,isolated);
   check(((Set<?>)read.invoke(reopened)).contains("other")&&Boolean.TRUE.equals(invoke(lifecycle,"confirmed",new Class<?>[]{removals,String.class},reopened,"default")),"removal and confirmation survive preference wrapper recreation");
   result.putString("stream","PASS "+checks+" Android packaged plugin checks; actual preferences unchanged\n");finish(Activity.RESULT_OK,result);
  }catch(Throwable e){result.putString("stream","FAIL "+e+"\n");finish(Activity.RESULT_CANCELED,result);}
  finally{target.deleteSharedPreferences(prefix+"esp_plugins");}
 }
}
