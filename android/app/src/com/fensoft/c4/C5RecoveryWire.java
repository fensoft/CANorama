package com.fensoft.c4;
/** Fixed-version recovery commands. No arbitrary flash write/erase operation exists. */
final class C5RecoveryWire {
 static boolean startupNoiseAllowed(boolean synchronizing,int discarded,int incoming){return synchronizing&&discarded>=0&&discarded<=8192&&incoming>=0&&incoming<=8192-discarded;}
 static String command(int rid,String operation){
  if(rid<=0||operation==null||!operation.matches("[A-Z]+(?: [0-9a-f]+)*")||operation.length()>600)throw new IllegalArgumentException("Invalid recovery command");
  return "C5BL1 "+rid+" "+operation+"\n";
 }
 static String read(int rid,int offset,int size){if(offset<0||size<=0||size>256||offset>0x1000000-size)throw new IllegalArgumentException("Recovery read outside flash");return command(rid,"READ "+offset+" "+size);}
 static String data(int rid,int offset,byte[] bytes){if(bytes==null||bytes.length==0||bytes.length>256||(bytes.length&3)!=0||offset<0||(offset&3)!=0||offset>0x1e0000-bytes.length)throw new IllegalArgumentException("Recovery write outside application");return command(rid,"DATA "+offset+" "+hex(bytes));}
 static String hex(byte[] bytes){char[] d="0123456789abcdef".toCharArray(),out=new char[bytes.length*2];for(int i=0;i<bytes.length;i++){out[i*2]=d[(bytes[i]>>>4)&15];out[i*2+1]=d[bytes[i]&15];}return new String(out);}
}
