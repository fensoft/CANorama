package com.fensoft.c4;
public class SyncAddressTest {
 public static void main(String[] args) {
  check(SyncAddress.endpoint("https://ha.example/", "trips").equals("https://ha.example/api/c4_vts/trips"));
  check(SyncAddress.endpoint("https://ha.example/base", "pairing/requests").equals("https://ha.example/base/api/c4_vts/pairing/requests"));
  check(SyncAddress.endpoint("https://ha.example/api/c4_vts/trips", "pairing/status").equals("https://ha.example/api/c4_vts/pairing/status"));
  try {SyncAddress.endpoint("https://ha.example", "access");throw new AssertionError();}catch(IllegalArgumentException expected){}
  check(SyncAddress.endpoint("https://ha.example/base", "dbcs").equals("https://ha.example/base/api/c4_vts/dbcs"));
  check(SyncAddress.endpoint("https://ha.example/api/c4_vts/trips", "captures").equals("https://ha.example/api/c4_vts/captures"));
  check(SyncAddress.endpoint("https://ha.example/base/api/c4_vts/dbcs/", "trips").equals("https://ha.example/base/api/c4_vts/trips"));
  check(SyncAddress.serverAddress(" https://ha.example/api/c4_vts/trips/ ").equals("https://ha.example"));
  check(SyncAddress.serverAddress("https://ha.example:8443/base/api/c4_vts/captures").equals("https://ha.example:8443/base"));
  check(SyncAddress.serverAddress("https://ha.example/base/api/c4_vts").equals("https://ha.example/base"));
  check(SyncAddress.serverAddress("https://ha.example/base/").equals("https://ha.example/base"));
  check(SyncAddress.serverAddress("").equals(""));
  check(SyncAddress.endpoint("https://ha.example/api/c4_vts", "dbcs").equals("https://ha.example/api/c4_vts/dbcs"));
  try {SyncAddress.endpoint("", "trips");throw new AssertionError();}catch(IllegalArgumentException expected){}
  try {SyncAddress.endpoint("https://ha.example/?q=1", "trips");throw new AssertionError();}catch(IllegalArgumentException expected){}
  try {SyncAddress.endpoint("http://ha.example", "trips");throw new AssertionError();}catch(IllegalArgumentException expected){}
  check(SyncAddress.endpoint("https://ha.example/base", "dashboard-backups").equals("https://ha.example/base/api/c4_vts/dashboard-backups"));
  try {SyncAddress.endpoint("https://ha.example", "dashboard-backups/../../access");throw new AssertionError();}catch(IllegalArgumentException expected){}
  System.out.println("SyncAddress OK");
 }
 static void check(boolean value){if(!value)throw new AssertionError();}
}
