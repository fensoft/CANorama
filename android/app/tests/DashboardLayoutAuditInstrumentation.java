package com.fensoft.c4.layoutaudittest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Bundle;
import android.view.View;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Pixel-space text-ink audit: actual production Canvas calls, no duplicate layout algorithm. */
public final class DashboardLayoutAuditInstrumentation extends Instrumentation {
    private static final float TOLERANCE=1.1f;
    private static final int MAX_ERRORS=1000;
    private final JSONArray errors=new JSONArray(), cases=new JSONArray();
    private long violations; private int count, expectedCount, failureImages;
    private File directory; private Class<?> layout,itemClass,valuesClass,tileClass;
    private Constructor<?> tileConstructor,valuesConstructor; private Method create,example,update;
    private String mode="all";
    private static Field field(Object object,String key)throws Exception {Class<?> c=object instanceof Class?(Class<?>)object:object.getClass();Field f=c.getDeclaredField(key);f.setAccessible(true);return f;}
    private static Object get(Object object,String key)throws Exception{return field(object,key).get(object instanceof Class?null:object);}
    private static void set(Object object,String key,Object value)throws Exception{field(object,key).set(object,value);}
    private static JSONObject box(RectF b)throws JSONException{return new JSONObject().put("left",b.left).put("top",b.top).put("right",b.right).put("bottom",b.bottom);}
    private static final class Ink {final String text;final RectF bounds,clip;Ink(String t,RectF b,RectF c){text=t;bounds=b;clip=c;}}
    private static final class RecordingCanvas extends Canvas {
        final ArrayList<Ink> inks=new ArrayList<>();
        RecordingCanvas(Bitmap b,int w,int h){super(b);clipRect(0,0,w,h);}
        @Override public void drawText(String text,float x,float y,Paint p){
            if(text!=null&&!text.trim().isEmpty()&&Color.alpha(p.getColor())>0){
                Rect bounds=new Rect();p.getTextBounds(text,0,text.length(),bounds);
                float shift=p.getTextAlign()==Paint.Align.CENTER?-p.measureText(text)/2:p.getTextAlign()==Paint.Align.RIGHT?-p.measureText(text):0;
                RectF ink=new RectF(bounds);ink.offset(x+shift,y);Matrix matrix=new Matrix();getMatrix(matrix);matrix.mapRect(ink);
                Rect clip=new Rect();getClipBounds(clip);RectF deviceClip=new RectF(clip);matrix.mapRect(deviceClip);
                if(!ink.isEmpty())inks.add(new Ink(text,ink,deviceClip));
            }
            super.drawText(text,x,y,p);
        }
    }
    @Override public void onCreate(Bundle args){super.onCreate(args);if(args!=null)mode=args.getString("mode","all");start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        directory=new File(getTargetContext().getExternalFilesDir(null),"layout-audit");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot create "+directory);File[] previous=directory.listFiles((dir,name)->name.startsWith("failure-")&&name.endsWith(".png"));if(previous!=null)for(File file:previous)if(!file.delete())throw new IOException("Cannot remove prior audit failure image");
        ClassLoader loader=getTargetContext().getClassLoader();layout=loader.loadClass("com.fensoft.c4.DashboardLayout");itemClass=loader.loadClass("com.fensoft.c4.DashboardLayout$Item");valuesClass=loader.loadClass("com.fensoft.c4.DashboardValues");tileClass=loader.loadClass("com.fensoft.c4.DashboardTile");
        create=layout.getDeclaredMethod("create",String.class);create.setAccessible(true);example=valuesClass.getDeclaredMethod("example",valuesClass,itemClass);example.setAccessible(true);update=tileClass.getDeclaredMethod("update",valuesClass);update.setAccessible(true);
        tileConstructor=tileClass.getDeclaredConstructor(Context.class,itemClass);tileConstructor.setAccessible(true);valuesConstructor=valuesClass.getDeclaredConstructor(Context.class);valuesConstructor.setAccessible(true);
        final AtomicReference<Throwable> failure=new AtomicReference<>();runOnMainSync(()->{try{audit();}catch(Throwable e){failure.set(e);}});
        JSONObject report=new JSONObject().put("mode",mode).put("caseCount",count).put("expectedCaseCount",expectedCount).put("violationCount",violations).put("recordedErrorCount",errors.length()).put("tolerancePixels",TOLERANCE).put("cases",cases).put("errors",errors);
        if(failure.get()!=null)report.put("harnessFailure",failure.get().toString());
        try(FileOutputStream out=new FileOutputStream(new File(directory,"report.json"))){out.write(report.toString(2).getBytes("UTF-8"));}
        if(failure.get()!=null)throw new AssertionError("Audit harness failed",failure.get());
        if(count!=expectedCount||count==0)throw new AssertionError("Incomplete matrix: "+count+" / "+expectedCount);
        if(violations!=0)throw new AssertionError(violations+" text collisions/clipping in "+count+" cases; report: "+directory+"/report.json; first: "+(errors.length()>0?errors.get(0):""));
        result.putString("stream","PASS layout audit: "+count+" cases, zero text collisions/clipping; "+directory+"/report.json\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable failure){result.putString("stream","FAIL layout audit: "+failure+"\n");finish(Activity.RESULT_CANCELED,result);}}
    @SuppressWarnings("unchecked") private void audit()throws Exception{
        Object[] types=(Object[])get(layout,"TYPES");
        int[][] contexts=mode.equals("baseline")?new int[][]{{1024,448,160,100}}:new int[][]{{1024,448,160,100},{640,260,160,130},{360,560,240,130}};
        expectedCount=types.length*contexts.length*42*3;
        for(int[] spec:contexts){
            Configuration configuration=new Configuration(getTargetContext().getResources().getConfiguration());configuration.densityDpi=spec[2];configuration.fontScale=spec[3]/100f;
            Context context=getTargetContext().createConfigurationContext(configuration);Object live=valuesConstructor.newInstance(context);((Map<?,?>)get(live,"state")).clear();
            String contextName=spec[0]+"x"+spec[1]+"-density"+spec[2]+"-font"+spec[3];
            Bitmap bitmap=Bitmap.createBitmap(spec[0],spec[1],Bitmap.Config.ARGB_8888);
            Bitmap catalogue=Bitmap.createBitmap(1920,((types.length+7)/8)*145,Bitmap.Config.ARGB_8888);catalogue.eraseColor(Color.rgb(25,27,32));Canvas catalogueCanvas=new Canvas(catalogue);int typeIndex=0;
            for(Object type:types){String id=(String)get(type,"id");Bitmap sheet=Bitmap.createBitmap(1280,550,Bitmap.Config.ARGB_8888);sheet.eraseColor(Color.rgb(25,27,32));Canvas contact=new Canvas(sheet);Paint label=new Paint(3);label.setTextSize(12);label.setColor(Color.WHITE);
                for(int rows=1;rows<=5;rows++)for(int cols=1;cols<=8;cols++){
                    int inset=Math.round(4*context.getResources().getDisplayMetrics().density)*2;int width=Math.max(1,spec[0]*cols/8-inset),height=Math.max(1,spec[1]*rows/5-inset);
                    for(String scenario:new String[]{"demo","unavailable","stress"}){
                        render(context,live,id,cols,rows,width,height,scenario,false,contextName,bitmap);
                        if(scenario.equals("demo")){int left=(cols-1)*160,top=(rows-1)*110;float zoom=Math.min(158f/width,90f/height),x=left+(158-width*zoom)/2,y=top+18+(90-height*zoom)/2;contact.drawBitmap(bitmap,new Rect(0,0,width,height),new RectF(x,y,x+width*zoom,y+height*zoom),null);contact.drawText(cols+"x"+rows+" ("+width+"x"+height+")",left+3,top+13,label);}
                    }
                }
                save(sheet,id+"-"+contextName+"-40-sizes.png");sheet.recycle();
                int catalogueLeft=(typeIndex%8)*240,catalogueTop=(typeIndex/8)*145;catalogueCanvas.drawText(id+" / 54dp / 70dp",catalogueLeft+3,catalogueTop+15,label);
                for(int dp:new int[]{54,70}){int pixels=Math.round(dp*spec[2]/160f);for(String scenario:new String[]{"demo","unavailable","stress"}){render(context,live,id,0,0,pixels,pixels,scenario,true,contextName,bitmap);if(scenario.equals("demo")){int left=catalogueLeft+(dp==54?3:113);catalogueCanvas.drawBitmap(bitmap,new Rect(0,0,pixels,pixels),new Rect(left,catalogueTop+25,left+pixels,catalogueTop+25+pixels),null);}}}typeIndex++;
            }
            save(catalogue,"catalogue-"+contextName+"-54dp-70dp.png");catalogue.recycle();
            bitmap.recycle();
        }
    }
    @SuppressWarnings("unchecked") private void render(Context context,Object live,String id,int columns,int rows,int width,int height,String scenario,boolean thumbnail,String contextName,Bitmap bitmap)throws Exception{
        Object item=create.invoke(null,id);set(item,"w",Math.max(1,columns));set(item,"h",Math.max(1,rows));
        if(thumbnail)set(item,"title","");
        if(scenario.equals("stress")){if(!thumbnail)set(item,"title","Temperature moteur et informations du vehicule tres detaillees");set(item,"decimals",6);set(item,"onText","ALERTE CONDITION ACTIVE TRES DETAILLEE");set(item,"offText","CONDITION INACTIVE TRES DETAILLEE");if(!get(item,"renderer").equals("vehicle_panel"))set(item,"unit","L/100 kilometres par heure");}
        Object values;
        if(scenario.equals("unavailable")){set(get(item,"source"),"key","");for(Object source:((Map<?,?>)get(item,"inputs")).values())set(source,"key","");values=live;}
        else{values=example.invoke(null,live,item);if(scenario.equals("stress")&&!get(item,"renderer").equals("vehicle_panel")){Object sample=get(values,"example");((Map<Object,Double>)get(sample,"sources")).put(get(item,"source"),1234567.890123);}}
        View tile=(View)tileConstructor.newInstance(context,item);
        if(thumbnail){try{Method preview=tileClass.getDeclaredMethod("thumbnail",boolean.class);preview.setAccessible(true);preview.invoke(tile,true);}catch(NoSuchMethodException absent){/* Pre-fix builds have no explicit thumbnail mode. */}}
        update.invoke(tile,values);tile.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));tile.layout(0,0,width,height);
        bitmap.eraseColor(Color.TRANSPARENT);RecordingCanvas canvas=new RecordingCanvas(bitmap,width,height);tile.draw(canvas);
        JSONObject test=new JSONObject().put("type",id).put("context",contextName).put("scenario",scenario).put("thumbnail",thumbnail).put("columns",columns).put("rows",rows).put("width",width).put("height",height).put("textDraws",canvas.inks.size());count++;long before=violations;
        for(int a=0;a<canvas.inks.size();a++){Ink ink=canvas.inks.get(a);RectF b=ink.bounds,c=ink.clip;
            if(b.left<c.left-TOLERANCE||b.top<c.top-TOLERANCE||b.right>c.right+TOLERANCE||b.bottom>c.bottom+TOLERANCE)violation(test,"clipped",ink,null);
            for(int j=0;j<a;j++){Ink other=canvas.inks.get(j);float overlapWidth=Math.min(b.right,other.bounds.right)-Math.max(b.left,other.bounds.left),overlapHeight=Math.min(b.bottom,other.bounds.bottom)-Math.max(b.top,other.bounds.top);if(overlapWidth>TOLERANCE&&overlapHeight>TOLERANCE)violation(test,"overlap",ink,other);}
        }
        test.put("violations",violations-before);cases.put(test);
        if(violations>before&&failureImages<10){Bitmap failure=Bitmap.createBitmap(bitmap,0,0,width,height);save(failure,"failure-"+(++failureImages)+"-"+id+"-"+columns+"x"+rows+"-"+scenario+".png");failure.recycle();}
    }
    private void violation(JSONObject test,String kind,Ink ink,Ink other)throws Exception{violations++;if(errors.length()>=MAX_ERRORS)return;JSONObject error=new JSONObject(test.toString()).put("kind",kind).put("text",ink.text).put("bounds",box(ink.bounds)).put("clip",box(ink.clip));if(other!=null)error.put("otherText",other.text).put("otherBounds",box(other.bounds));errors.put(error);}
    private void save(Bitmap bitmap,String name)throws IOException{try(FileOutputStream out=new FileOutputStream(new File(directory,name))){if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG encoding failed: "+name);}}
}
