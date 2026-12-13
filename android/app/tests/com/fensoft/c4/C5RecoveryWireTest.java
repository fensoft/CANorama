package com.fensoft.c4;
public final class C5RecoveryWireTest {
 static void check(boolean v){if(!v)throw new AssertionError();}
 static void reject(Runnable r){try{r.run();}catch(IllegalArgumentException good){return;}throw new AssertionError("Expected rejection");}
 public static void main(String[] args){
  check(C5RecoveryWire.startupNoiseAllowed(true,0,180));
  check(!C5RecoveryWire.startupNoiseAllowed(false,0,180));
  check(!C5RecoveryWire.startupNoiseAllowed(true,8190,3));
  check(!C5RecoveryWire.startupNoiseAllowed(true,Integer.MAX_VALUE,100));
  check(C5RecoveryWire.command(1,"BOOT").equals("C5BL1 1 BOOT\n"));
  reject(()->C5RecoveryWire.command(1,"BOOT\nC5BL1 2 BEGIN"));
  reject(()->C5RecoveryWire.read(1,16777215,2));
  reject(()->C5RecoveryWire.read(1,-1,1));
  check(C5RecoveryWire.read(2,0,256).equals("C5BL1 2 READ 0 256\n"));
  check(C5RecoveryWire.data(3,0,new byte[]{1,2,3,4}).equals("C5BL1 3 DATA 0 01020304\n"));
  reject(()->C5RecoveryWire.data(3,0,new byte[257]));
  reject(()->C5RecoveryWire.data(3,0,new byte[3]));
  reject(()->C5RecoveryWire.data(3,0x1e0000,new byte[4]));
  System.out.println("PASS C5 recovery wire injection, read overflow and application-write bounds");
 }
}
