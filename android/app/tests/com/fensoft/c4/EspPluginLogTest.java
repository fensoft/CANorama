package com.fensoft.c4;
import java.util.*;
public final class EspPluginLogTest {
 static int checks;
 static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 static EspPluginLog.Page page(String boot,long seq,String message){return new EspPluginLog.Page(boot,seq,seq,false,Collections.singletonList(new EspPluginLog.Entry(seq,1234000,"tx",message)));}
 public static void main(String[] args)throws Exception {
  EspPluginLog log=new EspPluginLog();log.accept(page("one",1,"TX own frame"));
  check(log.after==1&&log.text().contains("+1.234 s")&&log.text().contains("TX own frame"),"log shows source uptime and plugin event");
  String once=log.text();log.accept(page("one",1,"TX own frame"));check(log.text().equals(once),"repeated page is not duplicated");
  log.accept(page("two",1,"new boot"));check(log.boot.equals("two")&&log.after==1&&log.text().contains("new boot"),"new boot resets cursor without losing viewer history");
  log.accept(new EspPluginLog.Page("two",4,4,true,Collections.singletonList(new EspPluginLog.Entry(4,2000,"tx","after gap"))));
  check(log.text().contains("tampon ESP")&&log.after==4,"overwritten source entries are visible as a gap");
  for(int n=5;n<240;n++)log.accept(page("two",n,"event-"+n));
  check(!log.text().contains("TX own frame")&&log.text().contains("event-239"),"viewer history is bounded and keeps newest events");
  boolean failed=false;try{log.accept(new EspPluginLog.Page("two",1,1,false,Collections.emptyList()));}catch(java.io.IOException e){failed=true;}
  check(failed,"backward cursor cannot silently skip events");
  System.out.println("PASS "+checks+" plugin log checks");
 }
}
