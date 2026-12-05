package com.fensoft.c4;
public class DbcDecodeTest {
 public static void main(String[] args) {
  String dbc="BO_ 416 TEST: 4 ECU\n SG_ speed : 0|8@1+ (0.5,1) [0|128] \"km/h\" ECU\n SG_ signed : 15|8@0- (1,0) [-128|127] \"\" ECU\n SG_ mode M : 16|8@1+ (1,0) [0|255] \"\" ECU\n SG_ variant m1 : 24|8@1+ (1,0) [0|255] \"\" ECU\n";
  DbcCatalogue d=new DbcCatalogue(dbc);
  if(!d.signalUnit("416:speed").equals("km/h")||!d.signalUnit("416:signed").isEmpty()||!d.signalUnit("999:speed").isEmpty()||!d.signalUnit("bad:speed").isEmpty())throw new AssertionError("Signal unit lookup must use exact message/signal identity");
  String line="12:00 · Confort · 0x1A0 · 4 · 0A FE 01 07";
  for(String query:new String[]{"", "0x1a0", "416", "0AFE0107", "0a fe", "TEST SPEED", "confort standard"})
   if(!DbcCatalogue.matchesLog(line,query,d))throw new AssertionError("Search missed "+query);
  for(String query:new String[]{"missing", "speed missing", "étendu"})
   if(DbcCatalogue.matchesLog(line,query,d))throw new AssertionError("Unexpected match "+query);
  if(!DbcCatalogue.matchesLog(line,"0AFE",null)||DbcCatalogue.matchesLog(line,"speed",null))throw new AssertionError("Raw fallback");
  if(DbcCatalogue.matchesLog(line.replace("0x1A0","0x000001A0"),"speed",d))throw new AssertionError("Extended ID confusion");
  if(!DbcCatalogue.matchesLog(line.replace("0x1A0","0x000001A0"),"ETENDU",null))throw new AssertionError("Accent normalization");
  if(!DbcCatalogue.matchesLog("12:00 · Confort · 0x042 · 1 · AA","0x42",null))throw new AssertionError("Unpadded hexadecimal ID");
  java.util.List<String> generated=d.simulatedFrames(new java.util.Random(42),1,1);if(generated.size()!=2||!generated.get(0).startsWith("0x1A0 · 4 · ")||generated.get(1).startsWith("0x1A0 ·"))throw new AssertionError(generated);
  String x=d.decorate("12:00 · Confort · 0x1A0 · 4 · 0A FE 01 07");
  String formatted=d.formatLog("12:00 · Confort · 0x1A0 · 4 · 0A FE 01 07");if(!formatted.contains("0x1A0 - 12:00 - speed - 6 km/h")||!formatted.contains("0x1A0 - 12:00 - signed - -2"))throw new AssertionError(formatted);
  String raw=d.formatLog("12:00 · Chargeur CD · 0x1A0 · 4 · 0A FE 01 07");if(!raw.contains("speed - 6 km/h")||!raw.contains("signed - -2"))throw new AssertionError(raw);
  if(!x.contains("speed=6 km/h")||!x.contains("signed=-2")||!x.contains("variant=7"))throw new AssertionError(x);
  String y=d.decorate("12:00 · Confort · 0x1A0 · 4 · 0A FE 00 07");if(y.contains("variant="))throw new AssertionError(y);
  String wrong=d.decorate("12:00 · Chargeur CD · 0x1A0 · 4 · 0A FE 01 07");if(!wrong.equals("12:00 · Chargeur CD · 0x1A0 · 4 · 0A FE 01 07"))throw new AssertionError(wrong);
  System.out.println("DBC decode OK");
 }
}
