package com.fensoft.c4;
import android.os.Bundle;
import java.util.*;
/** Route and unsaved draft belong to the activity, not a transient settings view. */
final class CanSettingsState {
 String route="overview",mode="usb",host="",port="",usb="",baseHost="",feedback="",selectionError="";int basePort=29500,hostCursor,portCursor;boolean initialized;
 List<C5ReleaseCatalog.Choice> catalogue;long catalogueTime;boolean loading,error;
 void restore(Bundle saved){if(saved==null)return;route=saved.getString("can.route","overview");if(!Arrays.asList("overview","connection","firmware","versions","diagnostics","info").contains(route))route="overview";initialized=saved.getBoolean("can.draft",false);mode=saved.getString("can.mode","usb");if(!mode.equals("usb")&&!mode.equals("tcp"))mode="usb";host=saved.getString("can.host","");port=saved.getString("can.port","");usb=saved.getString("can.usb","");baseHost=saved.getString("can.baseHost","");basePort=saved.getInt("can.basePort",29500);hostCursor=saved.getInt("can.hostCursor",0);portCursor=saved.getInt("can.portCursor",0);}
 void save(Bundle out){out.putString("can.route",route);out.putBoolean("can.draft",initialized);out.putString("can.mode",mode);out.putString("can.host",host);out.putString("can.port",port);out.putString("can.usb",usb);out.putString("can.baseHost",baseHost);out.putInt("can.basePort",basePort);out.putInt("can.hostCursor",hostCursor);out.putInt("can.portCursor",portCursor);}
 void initialize(CanConnectionOptions options){if(initialized)return;initialized=true;mode=options.mode;host=options.host;port=Integer.toString(options.port);usb=options.usb;baseHost=options.host;basePort=options.port;}
}
