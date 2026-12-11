package com.fensoft.canoramapoc;

import android.content.Intent;
import android.graphics.*;
import android.os.*;
import android.view.Surface;
import androidx.car.app.*;
import androidx.car.app.model.*;
import androidx.car.app.navigation.model.NavigationTemplate;
import androidx.car.app.validation.HostValidator;
import androidx.lifecycle.*;

/** Experimental surface carrier, NOT a real navigation application. */
public final class AutoService extends CarAppService {
    @Override public HostValidator createHostValidator() { return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR; }
    @Override public Session onCreateSession() {
        return new Session() {
            @Override public Screen onCreateScreen(Intent intent) { return new RemoteScreen(getCarContext()); }
        };
    }
    static final class RemoteScreen extends Screen implements SurfaceCallback, DefaultLifecycleObserver {
        private Surface surface;
        private Rect visible;
        private Rect lastViewport=new Rect();
        private int width,height;
        private final Handler main=new Handler(Looper.getMainLooper());
        private boolean active;
        private boolean surfaceErrorLogged;
        // A reinstalled app can be rebound without receiving a fresh surface callback.
        // Force one template transition on session creation to evict the host's old image.
        private boolean recovering=true, recoveryAttempted=true;
        private String actionsShown="";
        private final Runnable tick=new Runnable() { public void run() { if(active) {
            Engine e=Engine.INSTANCE; String signature=e.stale()?"":e.scene.actionsSignature;
            if(!signature.equals(actionsShown)) { actionsShown=signature; invalidate(); }
            render(); main.postDelayed(this,100);
        } } };
        RemoteScreen(CarContext context) {
            super(context); SecondaryI18n.init(context); getLifecycle().addObserver(this);
            context.getCarService(AppManager.class).setSurfaceCallback(this);
        }
        @Override public Template onGetTemplate() {
            if(recovering) {
                // Changing template tears down the host's stale SurfaceView after an APK update.
                main.postDelayed(()->{recovering=false;invalidate();},1800);
                return new MessageTemplate.Builder(SecondaryI18n.t("Renouvellement de la surface graphique…")).setTitle("CANorama POC").build();
            }
            ActionStrip.Builder strip=new ActionStrip.Builder().addAction(Action.APP_ICON);
            Engine e=Engine.INSTANCE;
            if(!e.stale())for(Scene.RemoteAction a:e.scene.actions)strip.addAction(new Action.Builder().setTitle(a.title).setOnClickListener(()->e.action(a.id,"toolbar")).build());
            NavigationTemplate.Builder template=new NavigationTemplate.Builder().setActionStrip(strip.build());
            // Required by the host to deliver SurfaceCallback interaction events.
            if(getCarContext().getCarAppApiLevel()>=2)template.setMapActionStrip(new ActionStrip.Builder().addAction(Action.PAN).build());
            return template.build();
        }
        private void reportViewport() {
            if(!active)return;
            Rect viewport=AutoViewport.content(width,height,visible);
            Engine.INSTANCE.viewport("auto",viewport.width(),viewport.height());
        }
        @Override public void onStart(LifecycleOwner owner) { active=true; reportViewport(); main.post(tick); }
        @Override public void onStop(LifecycleOwner owner) { active=false; main.removeCallbacks(tick); Engine.INSTANCE.clearAutoViewport(); }
        private void releaseSurface() { Surface old=surface; surface=null; lastViewport.setEmpty(); if(old!=null)old.release(); }
        @Override public void onDestroy(LifecycleOwner owner) { active=false; main.removeCallbacks(tick); releaseSurface(); }
        @Override public void onSurfaceAvailable(SurfaceContainer container) {
            Surface next=container.getSurface(); if(surface!=next)releaseSurface();
            surface=next; surfaceErrorLogged=false; width=container.getWidth(); height=container.getHeight(); visible=null; reportViewport(); render();
            android.util.Log.i("CANoramaPOC","Surface disponible "+width+"x"+height+" / objets="+Engine.INSTANCE.scene.items.size());
        }
        @Override public void onVisibleAreaChanged(Rect area) {
            visible=new Rect(area);
            reportViewport();
            android.util.Log.i("CANoramaPOC","Zone visible "+area+" / surface="+width+"x"+height);
            render();
        }
        @Override public void onStableAreaChanged(Rect area) {
            android.util.Log.i("CANoramaPOC","Zone stable "+area+" / surface="+width+"x"+height);
        }
        @Override public void onSurfaceDestroyed(SurfaceContainer container) { releaseSurface(); }
        @Override public void onClick(float x,float y) {
            Engine e=Engine.INSTANCE;
            e.action(e.scene.hitTest(x,y,lastViewport,true),"surface");
        }
        private void render() {
            Surface current=surface;
            if(current==null||!current.isValid())return;
            Canvas canvas=null;
            try {
                canvas=current.lockCanvas(null);
                // A host can resize its buffer before (or without) a new SurfaceContainer callback.
                if(width!=canvas.getWidth()||height!=canvas.getHeight()) {
                    width=canvas.getWidth();height=canvas.getHeight();
                    android.util.Log.i("CANoramaPOC","Canvas redimensionné "+width+"x"+height);
                }
                Engine e=Engine.INSTANCE;
                Rect viewport=AutoViewport.content(width,height,visible);
                if(active) e.viewport("auto",viewport.width(),viewport.height());
                e.scene.draw(canvas,viewport,e.summary(),e.stale());
                if(!viewport.equals(lastViewport))android.util.Log.i("CANoramaPOC","Rendu recalé "+viewport+" / canvas="+width+"x"+height);
                lastViewport=viewport;
            } catch(RuntimeException e) {
                if(!surfaceErrorLogged){surfaceErrorLogged=true;android.util.Log.w("CANoramaPOC","Surface indisponible : renouvellement de l'écran",e);}
                if(!recoveryAttempted){recoveryAttempted=true;recovering=true;main.post(()->invalidate());}
            }
            finally { if(canvas!=null) try { current.unlockCanvasAndPost(canvas); } catch(RuntimeException ignored) {} }
        }
    }
}
