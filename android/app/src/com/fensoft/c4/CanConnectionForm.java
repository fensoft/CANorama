package com.fensoft.c4;
import android.app.Activity;
import android.content.Context;
import android.hardware.usb.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

final class CanConnectionForm extends LinearLayout {
 private final Activity activity;private final CanSettingsState state;private final UsbManager manager;
 private final LinearLayout usbPanel,tcpPanel;private final RadioGroup devices;private final TextView usbTab,tcpTab,usbHint,hostError,portError;
 private final EditText address,port;private boolean busy;
 CanConnectionForm(Activity activity,CanSettingsState state){
  super(activity);this.activity=activity;this.state=state;manager=(UsbManager)activity.getSystemService(Context.USB_SERVICE);setOrientation(VERTICAL);
  LinearLayout tabs=new LinearLayout(activity);addView(tabs,new LayoutParams(-1,dp(48)));
  usbTab=CanSettingsWidgets.button(activity,"can-config-usb","USB",()->select("usb"));tcpTab=CanSettingsWidgets.button(activity,"can-config-tcp","TCP / IP",()->select("tcp"));tabs.addView(usbTab,new LayoutParams(0,-1,1));LayoutParams tab=new LayoutParams(0,-1,1);tab.leftMargin=dp(8);tabs.addView(tcpTab,tab);
  LinearLayout region=new LinearLayout(activity);region.setOrientation(VERTICAL);region.setMinimumHeight(dp(190));addView(region,new LayoutParams(-1,-2));
  usbPanel=new LinearLayout(activity);usbPanel.setOrientation(VERTICAL);usbPanel.setTag("can-config-usb-fields");tcpPanel=new LinearLayout(activity);tcpPanel.setOrientation(VERTICAL);tcpPanel.setTag("can-config-tcp-fields");region.addView(usbPanel);region.addView(tcpPanel);
  usbHint=SettingsUi.label(activity,"",14,ThemeUi.current(activity).muted);usbHint.setLines(2);usbHint.setEllipsize(android.text.TextUtils.TruncateAt.END);usbPanel.addView(usbHint,new LayoutParams(-1,dp(40)));devices=new RadioGroup(activity);devices.setTag("can-config-devices");usbPanel.addView(devices);
  usbPanel.addView(CanSettingsWidgets.button(activity,"can-usb-refresh",CanLinkTexts.get(activity,"refresh"),this::scan),new LayoutParams(-1,dp(44)));
  tcpPanel.addView(SettingsUi.label(activity,CanLinkTexts.get(activity,"host"),14,ThemeUi.current(activity).muted));
  address=new EditText(activity);address.setTag("can-config-host");address.setSingleLine();address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);address.setTextColor(ThemeUi.current(activity).text);address.setText(state.host);address.setSelection(Math.min(state.hostCursor,address.length()));tcpPanel.addView(address);
  hostError=error();tcpPanel.addView(hostError,new LayoutParams(-1,dp(20)));
  tcpPanel.addView(SettingsUi.label(activity,CanLinkTexts.get(activity,"port"),14,ThemeUi.current(activity).muted));
  port=new EditText(activity);port.setTag("can-config-port");port.setSingleLine();port.setInputType(InputType.TYPE_CLASS_NUMBER);port.setTextColor(ThemeUi.current(activity).text);port.setText(state.port);port.setSelection(Math.min(state.portCursor,port.length()));tcpPanel.addView(port);portError=error();tcpPanel.addView(portError,new LayoutParams(-1,dp(20)));
  address.addTextChangedListener(watch(()->{state.host=address.getText().toString();hostError.setText("");state.feedback="";}));port.addTextChangedListener(watch(()->{state.port=port.getText().toString();portError.setText("");state.feedback="";}));
  scan();select(state.mode);
 }
 private int dp(int n){return SettingsUi.dp(activity,n);}
 private TextView error(){TextView value=CanSettingsWidgets.value(activity,null,1,13);value.setTextColor(0xffff9a8b);return value;}
 private TextWatcher watch(Runnable action){return new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){}public void afterTextChanged(Editable text){action.run();}};}
 private void select(String mode){if(busy)return;state.mode=mode;boolean usb="usb".equals(mode);usbPanel.setVisibility(usb?VISIBLE:GONE);tcpPanel.setVisibility(usb?GONE:VISIBLE);CanSettingsWidgets.choice(activity,usbTab,usb);CanSettingsWidgets.choice(activity,tcpTab,!usb);}
 private void scan(){
  if(busy)return;List<UsbDevice> found=new ArrayList<>();for(UsbDevice d:manager.getDeviceList().values())if(CanBridge.compatible(d))found.add(d);Collections.sort(found,(a,b)->a.getDeviceName().compareTo(b.getDeviceName()));
  devices.setOnCheckedChangeListener(null);devices.removeAllViews();RadioButton automatic=radio(1,"",CanLinkTexts.get(activity,"usb_auto"));devices.addView(automatic);int choice=state.usb.isEmpty()?1:-1;
  for(int n=0;n<found.size();n++){UsbDevice device=found.get(n);String product=CanConnectionOptions.displayName(device.getProductName());String label=product.isEmpty()?"ESP32-C5":product;if(found.size()>1)label+=" #"+(n+1);RadioButton row=radio(n+2,device.getDeviceName(),label);devices.addView(row);if(device.getDeviceName().equals(state.usb))choice=n+2;}
  devices.check(choice);devices.setOnCheckedChangeListener((group,id)->{View row=group.findViewById(id);if(row!=null&&!busy){state.usb=(String)row.getTag();state.feedback="";}});usbHint.setText(CanLinkTexts.get(activity,found.isEmpty()?"usb_none":"usb_hint"));
 }
 private RadioButton radio(int id,String tag,String text){RadioButton row=new RadioButton(activity);row.setId(id);row.setTag(tag);row.setText(text);row.setTextSize(15);row.setTextColor(ThemeUi.current(activity).text);row.setMinHeight(dp(48));return row;}
 void saveDraft(){state.hostCursor=Math.max(0,address.getSelectionStart());state.portCursor=Math.max(0,port.getSelectionStart());}
 CanConnectionOptions validate(){
  saveDraft();try{CanConnectionOptions options=CanConnectionOptions.create(state.mode,state.host,state.port,state.baseHost,state.basePort,state.usb);
   if("usb".equals(options.mode)&&!options.usb.isEmpty()){UsbDevice current=manager.getDeviceList().get(options.usb);if(current==null||!CanBridge.compatible(current)){usbHint.setText(CanLinkTexts.get(activity,"usb_missing"));return null;}}
   return options;
  }catch(IllegalArgumentException error){if("host".equals(error.getMessage()))hostError.setText(CanLinkTexts.get(activity,"host_error"));else portError.setText(CanLinkTexts.get(activity,"port_error"));return null;}
 }
 void update(boolean updating){busy=updating;enableTree(this,!updating);}
 private void enableTree(View view,boolean enabled){view.setEnabled(enabled);if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int n=0;n<group.getChildCount();n++)enableTree(group.getChildAt(n),enabled);}}
}
