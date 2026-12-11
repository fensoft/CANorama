package com.fensoft.canoramapoc;
public final class SecondaryStringsTest {
 public static void main(String[] args){
  if(!SecondaryStrings.language("auto","de-CH","fr").equals("de"))throw new AssertionError("system locale");
  if(!SecondaryStrings.language("it","de").equals("it"))throw new AssertionError("override");
  if(!SecondaryStrings.language("auto","pt","es-MX").equals("es"))throw new AssertionError("language list");
  if(!SecondaryStrings.language("auto","pt").equals("en"))throw new AssertionError("fallback");
  for(String language:new String[]{"en","fr","de","es","it"})for(String source:SecondaryStrings.sources())if(SecondaryStrings.t(language,source).trim().isEmpty())throw new AssertionError(language+source);
  if(!SecondaryStrings.t("en","Émettre").equals("Send"))throw new AssertionError("translation");
  if(!SecondaryStrings.t("de","Custom signal name").equals("Custom signal name"))throw new AssertionError("user content");
  System.out.println("PASS secondary native locale/catalog contracts");
 }
}
