package com.fensoft.c4;
import java.nio.file.Files;
import java.nio.file.Paths;
/** Read-only smoke validation of real profile images; args are path/revision pairs. */
public final class C5FlashProfileTest {
 public static void main(String[] args)throws Exception {
  if(args.length==0||(args.length&1)!=0)throw new IllegalArgumentException("Expected image/revision pairs");
  for(int i=0;i<args.length;i+=2){byte[] image=Files.readAllBytes(Paths.get(args[i]));int revision=Integer.parseInt(args[i+1]);C5RomFlasher.validateImage(image,C5RomFlasher.digest("SHA-256",image),"RT3_CAN_bridge",revision);System.out.println("C5 image validated: "+args[i]+" revision "+revision);}
 }
}
