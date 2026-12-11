package com.fensoft.c4;
import java.util.*;
public final class EspPluginCatalogueTest {
 static int checks;
 static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception {
  EspPluginCatalogue c=new EspPluginCatalogue();
  c.put(new EspPluginCatalogue.Entry("default","esp","CDCEmu","{first}"));
  c.put(new EspPluginCatalogue.Entry("other","esp","Another","{second}"));
  check(c.entries().size()==2,"multiple plugins, not a hardcoded CDC screen");
  check(c.entries().get(0).name.equals("CDCEmu"),"CDC is initially first");
  c.put(new EspPluginCatalogue.Entry("other","esp","Renamed","{changed}"));
  check(c.entries().size()==2&&c.get("other").json.equals("{changed}"),"edit replaces only selected stable id");
  check(c.get("default").json.equals("{first}"),"editing second preserves first JSON");
  c.remove("default");check(c.entries().size()==1&&c.get("other")!=null,"CDC can be deleted without deleting other plugins");
  c.remove("other");check(c.entries().isEmpty(),"empty catalogue stays empty");
  boolean failed=false;try{c.put(new EspPluginCatalogue.Entry("../bad","esp","bad","{}"));}catch(IllegalArgumentException e){failed=true;}
  check(failed,"unsafe ids rejected");
  for(int n=0;n<16;n++)c.put(new EspPluginCatalogue.Entry("p"+n,"esp","P"+n,"{}"));
  failed=false;try{c.put(new EspPluginCatalogue.Entry("p16","esp","overflow","{}"));}catch(IllegalArgumentException e){failed=true;}
  check(failed&&c.entries().size()==16,"catalogue size bounded without dropping old entries");
  System.out.println("PASS "+checks+" plugin catalogue checks");
 }
}
