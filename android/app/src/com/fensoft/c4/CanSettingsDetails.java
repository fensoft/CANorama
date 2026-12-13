package com.fensoft.c4;
import android.app.Activity;
import android.widget.*;
import android.view.Gravity;
/** Fixed read-only rows, exclusive to the diagnostics page. */
final class CanSettingsDetails extends LinearLayout {
 private final Activity activity;private TextView[] values=new TextView[0];
 CanSettingsDetails(Activity activity){super(activity);this.activity=activity;setOrientation(VERTICAL);}
 void update(String[][] rows){
  if(values.length!=rows.length){removeAllViews();values=new TextView[rows.length];for(int n=0;n<rows.length;n++){
   LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);TextView label=CanSettingsWidgets.value(activity,null,2,14);label.setText(rows[n][0]);row.addView(label,new LayoutParams(0,-1,0.38f));
   TextView value=CanSettingsWidgets.value(activity,null,2,15);value.setTextColor(ThemeUi.current(activity).text);value.setTextIsSelectable(true);values[n]=value;row.addView(value,new LayoutParams(0,-1,0.62f));addView(row,new LayoutParams(-1,Math.max(SettingsUi.dp(activity,52),value.getLineHeight()*2+SettingsUi.dp(activity,8))));
  }}
  for(int n=0;n<rows.length;n++){String value=rows[n][1];CanSettingsWidgets.text(values[n],value==null||value.isEmpty()?CanLinkTexts.get(activity,"none"):value);}
 }
}
