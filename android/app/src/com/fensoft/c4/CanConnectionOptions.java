package com.fensoft.c4;
/** Validates only the selected transport; inactive transport settings are preserved. */
final class CanConnectionOptions {
 final String mode,host,usb;final int port;
 CanConnectionOptions(String mode,String host,int port,String usb){this.mode=mode;this.host=host;this.port=port;this.usb=usb;}
 static String displayName(String raw){return raw==null?"":raw.replaceAll("[\\p{Cntrl}]","").trim();}
 static CanConnectionOptions create(String mode,String host,String port,String previousHost,int previousPort,String usb){
  if("usb".equals(mode))return new CanConnectionOptions(mode,previousHost,previousPort,usb);
  if(!"tcp".equals(mode))throw new IllegalArgumentException("mode");
  String address=host.trim();if(address.isEmpty()||address.length()>253||java.util.regex.Pattern.compile("[\\s/@?#]").matcher(address).find())throw new IllegalArgumentException("host");
  int number;try{if(!port.matches("[0-9]{1,5}"))throw new NumberFormatException();number=Integer.parseInt(port);if(number<1||number>65535)throw new NumberFormatException();}catch(NumberFormatException e){throw new IllegalArgumentException("port");}
  return new CanConnectionOptions(mode,address,number,usb);
 }
}
