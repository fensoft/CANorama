package com.fensoft.c4;
public final class CanConnectionOptionsTest {
 public static void main(String[] args){
  CanConnectionOptions usb=CanConnectionOptions.create("usb","","nonsense","10.0.0.2",29500,"device");if(!usb.host.equals("10.0.0.2")||usb.port!=29500)throw new AssertionError("Hidden TCP fields blocked/overwritten by USB");
  CanConnectionOptions tcp=CanConnectionOptions.create("tcp","  ::1  ","29500","old",1,"device");if(!tcp.host.equals("::1")||tcp.port!=29500)throw new AssertionError("Valid TCP");
  for(String port:new String[]{"0","65536","","abc","1.2","+5"}){try{CanConnectionOptions.create("tcp","gateway",port,"old",1,"");throw new AssertionError("Bad port accepted");}catch(IllegalArgumentException expected){}}
  for(String host:new String[]{"","http://example.org","a b","a\nb","a\nb\nc","user@gateway"}){try{CanConnectionOptions.create("tcp",host,"29500","old",1,"");throw new AssertionError("Bad host accepted");}catch(IllegalArgumentException expected){}}
  if(!CanConnectionOptions.displayName("ESP"+(char)0+"32").equals("ESP32"))throw new AssertionError("USB descriptor control characters leak into accessibility");
  System.out.println("PASS USB/TCP: mode-specific validation and preservation of inactive fields");
 }
}
