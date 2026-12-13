package com.fensoft.c4;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
/** Native settings rows: typography and separators, no nested cards or dialog chrome. */
final class CanSettingsWidgets {
 static void text(TextView view,String value){if(!TextUtils.equals(view.getText(),value))view.setText(value);}
 static void enabled(View view,boolean enabled){view.setEnabled(enabled);view.setAlpha(enabled?1f:0.5f);}
 static TextView value(Activity a,String tag,int lines,int size){TextView v=SettingsUi.label(a,"",size,ThemeUi.current(a).muted);v.setTag(tag);v.setLines(lines);v.setEllipsize(TextUtils.TruncateAt.END);v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(false);return v;}
 static TextView button(Activity a,String tag,String label,Runnable task){TextView v=value(a,tag,1,16);v.setText(label);v.setContentDescription(label);v.setTextColor(ThemeUi.current(a).accent);v.setGravity(Gravity.CENTER);v.setPadding(SettingsUi.dp(a,12),0,SettingsUi.dp(a,12),0);v.setMinHeight(SettingsUi.dp(a,48));v.setBackground(new RippleDrawable(ColorStateList.valueOf(ThemeUi.alpha(ThemeUi.current(a).accent,55)),SettingsUi.surface(a,ThemeUi.current(a).raised,7),SettingsUi.surface(a,0xffffffff,7)));v.setFocusable(true);v.setOnClickListener(ignored->{if(v.isEnabled())task.run();});role(v);return v;}
 static void choice(Activity a,View v,boolean selected){v.setSelected(selected);GradientDrawable bg=SettingsUi.surface(a,selected?ThemeUi.alpha(ThemeUi.current(a).accent,28):0x00000000,6);if(selected)bg.setStroke(SettingsUi.dp(a,1),ThemeUi.current(a).accent);v.setBackground(new RippleDrawable(ColorStateList.valueOf(ThemeUi.alpha(ThemeUi.current(a).accent,55)),bg,SettingsUi.surface(a,0xffffffff,6)));}
 static void role(View view){view.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo node){super.onInitializeAccessibilityNodeInfo(host,node);node.setClassName("android.widget.Button");}});}
 static final class Row extends LinearLayout {
  final TextView subtitle,status;
  Row(Activity a,String tag,String title,Runnable action,int height){super(a);setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);setTag(tag);int pad=SettingsUi.dp(a,12);setPadding(pad,0,pad,0);
   LinearLayout labels=new LinearLayout(a);labels.setOrientation(VERTICAL);addView(labels,new LayoutParams(0,-2,1));TextView heading=value(a,null,1,19);heading.setText(title);heading.setTextColor(ThemeUi.current(a).text);heading.setTypeface(null,Typeface.BOLD);int headingHeight=Math.max(SettingsUi.dp(a,28),heading.getLineHeight()+SettingsUi.dp(a,2));labels.addView(heading,new LayoutParams(-1,headingHeight));
   subtitle=value(a,null,1,14);int subHeight=Math.max(SettingsUi.dp(a,22),subtitle.getLineHeight()+SettingsUi.dp(a,2));labels.addView(subtitle,new LayoutParams(-1,subHeight));status=value(a,null,1,14);int statusHeight=Math.max(SettingsUi.dp(a,22),status.getLineHeight()+SettingsUi.dp(a,2));labels.addView(status,new LayoutParams(-1,statusHeight));if(height<88)status.setVisibility(GONE);TextView arrow=value(a,null,1,26);arrow.setText("\u203a");arrow.setTextColor(ThemeUi.current(a).accent);addView(arrow,new LayoutParams(SettingsUi.dp(a,24),-1));
   setMinimumHeight(Math.max(SettingsUi.dp(a,height),headingHeight+subHeight+(height>=88?statusHeight:0)+SettingsUi.dp(a,12)));setFocusable(true);setContentDescription(title);choice(a,this,false);setOnClickListener(v->{if(isEnabled())action.run();});role(this);
  }
 }
 private CanSettingsWidgets(){}
}
