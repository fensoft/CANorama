package com.fensoft.c4;

import android.app.Activity;
import android.app.AlertDialog;
import android.animation.*;
import org.json.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Exactly 8 × 5 cells using the available home viewport, not a scrolling fixed dashboard. */
final class DashboardGrid extends ViewGroup {
    interface Navigate {void open(String page);}
    private final Activity activity;private final Navigate navigate;private List<DashboardLayout.Item> items;
    private final Map<String,DashboardTile> tiles=new LinkedHashMap<>();private String currentPage;private final HorizontalScrollView pageBar;private float swipeX,swipeY;private boolean swiping,swipeValid;
    private boolean editing;private final Paint paint=new Paint(3);private int targetX=-1,targetY=-1;private DashboardLayout.Item moving;
    private DashboardTile touchTile;private int touchPointer=-1;private boolean touchMoving;
    private float downX,downY,startLeft,startTop;
    private ValueAnimator pageAnimator;private Bitmap pageSnapshot;private float pageProgress=1;private int pageDirection=1;
    DashboardGrid(Activity a,Navigate navigate){super(a);activity=a;this.navigate=navigate;pageBar=new HorizontalScrollView(a);pageBar.setHorizontalScrollBarEnabled(false);pageBar.setContentDescription(I18n.t("Pages du dashboard"));setWillNotDraw(false);setTag("dashboard-grid");setContentDescription(I18n.t("Grille de widgets, 8 colonnes et 5 lignes"));reload();
        setOnDragListener((v,e)->{
            if(!editing&&e.getAction()!=DragEvent.ACTION_DRAG_ENDED)return false;
            if(!(e.getLocalState() instanceof DashboardLayout.Item))return false;
            DashboardLayout.Item i=(DashboardLayout.Item)e.getLocalState();
            switch(e.getAction()){
                case DragEvent.ACTION_DRAG_STARTED:cancelTouchDrag();moving=i;return true;
                case DragEvent.ACTION_DRAG_LOCATION:targetX=cellX(e.getX());targetY=cellY(e.getY());invalidate();return true;
                case DragEvent.ACTION_DROP:{int x=cellX(e.getX()),y=cellY(e.getY());if(!DashboardLayout.fits(items,i.id,x,y,i.w,i.h)){Toast.makeText(a,I18n.t("Emplacement occupé ou hors de la grille"),Toast.LENGTH_SHORT).show();return false;}i.x=x;i.y=y;DashboardConfig.save(a,false,items);requestLayout();return true;}
                case DragEvent.ACTION_DRAG_ENDED:moving=null;targetX=targetY=-1;invalidate();return true;
                default:return true;
            }
        });
    }
    private void updateInteraction(DashboardTile tile){
        tile.editing(editing);boolean shortcut=tile.item.renderer.equals("shortcut");
        tile.setContentDescription(editing?I18n.t("Configurer ")+tile.item.title:shortcut?I18n.t("Ouvrir ")+tile.item.title:tile.item.title);
        tile.setClickable(editing||shortcut);tile.setLongClickable(editing);
    }
    void editing(boolean enabled){finishPageAnimation();if(!enabled)cancelTouchDrag();editing=enabled;renderPages();for(DashboardTile tile:tiles.values())updateInteraction(tile);invalidate();}
    boolean editing(){return editing;}
    View pageBar(){return pageBar;}
    void choosePage(){
        final int columns=3;
        JSONArray pages=DashboardPages.load(activity);
        DashboardThemes.Palette theme=ThemeUi.current(activity);
        int gap=SettingsUi.dp(activity,6);
        ScrollView scroll=new ScrollView(activity);
        GridLayout grid=new GridLayout(activity);
        grid.setColumnCount(columns);
        grid.setContentDescription(I18n.t("Choix des pages, 3 colonnes"));
        grid.setPadding(gap,gap,gap,gap);
        scroll.addView(grid,new ScrollView.LayoutParams(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(I18n.t("Choisir une page")).setView(scroll).setNegativeButton(I18n.t("Fermer"),null).create();
        for(int n=0;n<pages.length();n++){
            String id=DashboardPages.id(pages,n),name=DashboardPages.title(pages,n);
            boolean active=id.equals(currentPage);
            TextView cell=SettingsUi.label(activity,name,16,active?theme.accent:theme.text);
            cell.setGravity(Gravity.CENTER);
            cell.setMinHeight(SettingsUi.dp(activity,64));
            cell.setPadding(gap,gap,gap,gap);
            cell.setMaxLines(3);
            cell.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);
            GradientDrawable background=new GradientDrawable();
            background.setColor(active?ThemeUi.alpha(theme.accent,42):theme.raised);
            background.setCornerRadius(SettingsUi.dp(activity,8));
            if(active)background.setStroke(SettingsUi.dp(activity,2),theme.accent);
            cell.setBackground(background);
            cell.setContentDescription(I18n.t("Choisir la page ")+name);
            cell.setSelected(active);
            cell.setFocusable(true);
            cell.setOnClickListener(v->{selectPage(id);dialog.dismiss();});
            GridLayout.LayoutParams params=new GridLayout.LayoutParams(GridLayout.spec(n/columns),GridLayout.spec(n%columns,1f));
            params.width=0;params.height=-2;
            params.setMargins(gap,gap,gap,gap);
            grid.addView(cell,params);
        }
        DashboardEditor.show(activity,dialog,720);
    }
    private void selectPage(String id){
        if(id.equals(currentPage))return;JSONArray pages=DashboardPages.load(activity);int destination=DashboardPages.index(pages,id);if(destination<0)return;
        finishPageAnimation();cancelTouchDrag();pageDirection=destination>DashboardPages.index(pages,currentPage)?1:-1;
        boolean animations=android.os.Build.VERSION.SDK_INT>=26?ValueAnimator.areAnimatorsEnabled():android.provider.Settings.Global.getFloat(activity.getContentResolver(),android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,1)>0;
        if(animations&&isAttachedToWindow()&&!isLayoutRequested()&&getWidth()>0&&getHeight()>0){try{pageSnapshot=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);pageSnapshot.setDensity(Bitmap.DENSITY_NONE);super.draw(new Canvas(pageSnapshot));}catch(OutOfMemoryError ignored){if(pageSnapshot!=null){pageSnapshot.recycle();pageSnapshot=null;}}}
        DashboardConfig.prefs(activity).edit().putString("selected_page",id).apply();currentPage=id;showPage();renderPages();
        if(pageSnapshot!=null){pageProgress=0;pageAnimator=ValueAnimator.ofFloat(0,1);pageAnimator.setDuration(240);pageAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f));pageAnimator.addUpdateListener(value->{pageProgress=(float)value.getAnimatedValue();invalidate();});pageAnimator.addListener(new AnimatorListenerAdapter(){@Override public void onAnimationEnd(Animator animation){if(pageAnimator==animation)finishPageAnimation();}});pageAnimator.start();}
    }
    private void finishPageAnimation(){
        ValueAnimator old=pageAnimator;pageAnimator=null;if(old!=null){old.removeAllUpdateListeners();old.removeAllListeners();old.cancel();}
        if(pageSnapshot!=null){pageSnapshot.recycle();pageSnapshot=null;}pageProgress=1;invalidate();
    }
    @Override public void draw(Canvas canvas){
        if(pageSnapshot==null){super.draw(canvas);return;}
        int save=canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());canvas.translate(pageDirection*(1-pageProgress)*getWidth(),0);super.draw(canvas);canvas.restoreToCount(save);
        save=canvas.save();canvas.clipRect(0,0,getWidth(),getHeight());canvas.drawBitmap(pageSnapshot,-pageDirection*pageProgress*getWidth(),0,null);canvas.restoreToCount(save);
    }
    private void renderPages(){
        JSONArray pages=DashboardPages.load(activity);pageBar.removeAllViews();pageBar.setVisibility(pages.length()>1||editing?VISIBLE:GONE);
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);pageBar.addView(row);
        DashboardThemes.Palette theme=ThemeUi.current(activity);
        for(int n=0;n<pages.length();n++){
            String id=DashboardPages.id(pages,n),name=DashboardPages.title(pages,n);boolean active=id.equals(currentPage);
            TextView tab=SettingsUi.label(activity,name,14,active?theme.text:theme.muted);tab.setGravity(Gravity.CENTER);
            tab.setTypeface(null,active?Typeface.BOLD:Typeface.NORMAL);
            if(active){GradientDrawable pill=new GradientDrawable();pill.setColor(ThemeUi.alpha(theme.accent,42));pill.setCornerRadius(SettingsUi.dp(activity,16));pill.setStroke(SettingsUi.dp(activity,1),ThemeUi.alpha(theme.accent,150));tab.setBackground(new InsetDrawable(pill,SettingsUi.dp(activity,2),SettingsUi.dp(activity,4),SettingsUi.dp(activity,2),SettingsUi.dp(activity,4)));}
            tab.setPadding(SettingsUi.dp(activity,16),0,SettingsUi.dp(activity,16),0);
            tab.setContentDescription(I18n.t("Page ")+name);tab.setSelected(active);tab.setFocusable(true);tab.setOnClickListener(v->selectPage(id));
            row.addView(tab,new LinearLayout.LayoutParams(-2,SettingsUi.dp(activity,40)));
            if(active)tab.post(()->{if(tab.getParent()==row)pageBar.smoothScrollTo(Math.max(0,tab.getLeft()-pageBar.getWidth()/3),0);});
        }
        if(editing){TextView manage=SettingsUi.label(activity,"•••",18,theme.accent);manage.setGravity(Gravity.CENTER);manage.setContentDescription(I18n.t("Gérer les pages"));manage.setFocusable(true);manage.setOnClickListener(v->managePages());row.addView(manage,new LinearLayout.LayoutParams(SettingsUi.dp(activity,52),SettingsUi.dp(activity,40)));}
    }
    void addPage(){
        if(!editing)return;JSONArray pages=DashboardPages.load(activity);if(pages.length()>=DashboardLayout.MAX_PAGES){Toast.makeText(activity,I18n.t("64 pages maximum"),Toast.LENGTH_SHORT).show();return;}namePage(null,"Page "+(pages.length()+1));
    }
    void managePages(){
        if(!editing)return;JSONArray pages=DashboardPages.load(activity);int index=DashboardPages.index(pages,currentPage);
        new AlertDialog.Builder(activity).setTitle(I18n.t("Page · ")+DashboardPages.title(pages,index)).setItems(new String[]{I18n.t("Ajouter une page"),I18n.t("Renommer cette page"),I18n.t("Déplacer à gauche"),I18n.t("Déplacer à droite"),I18n.t("Supprimer cette page")},(d,which)->{
            if(!editing)return;
            if(which==0)addPage();else if(which==1)namePage(currentPage,DashboardPages.title(pages,index));
            else if(which==4)deletePage();else{int destination=index+(which==2?-1:1);if(destination<0||destination>=pages.length())return;JSONArray reordered=new JSONArray();for(int n=0;n<pages.length();n++)reordered.put(pages.optJSONObject(n==index?destination:n==destination?index:n));DashboardConfig.prefs(activity).edit().putString("pages",reordered.toString()).apply();renderPages();}
        }).setNegativeButton(I18n.t("Fermer"),null).show();
    }
    private void namePage(String id,String initial){
        EditText name=new EditText(activity);name.setSingleLine(true);name.setText(initial);name.setSelectAllOnFocus(true);name.setContentDescription(I18n.t("Nom de la page"));name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(60)});
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(id==null?I18n.t("Ajouter une page"):I18n.t("Renommer la page")).setView(name).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Enregistrer"),null).create();dialog.setOnShowListener(ignored->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!editing){dialog.dismiss();return;}String title=name.getText().toString().trim();if(title.isEmpty()){name.setError("Donnez un nom à la page");return;}JSONArray pages=DashboardPages.load(activity);String selected=id==null?UUID.randomUUID().toString():id;if(id==null){if(pages.length()>=DashboardLayout.MAX_PAGES)return;pages.put(DashboardPages.page(selected,title));}else{int index=DashboardPages.index(pages,id);if(index<0)return;try{pages.put(index,DashboardPages.page(id,title));}catch(JSONException e){throw new IllegalArgumentException(e);}}DashboardConfig.prefs(activity).edit().putString("pages",pages.toString()).putString("selected_page",selected).apply();dialog.dismiss();reload();
        }));dialog.show();
    }
    private void deletePage(){
        JSONArray pages=DashboardPages.load(activity);if(pages.length()==1){Toast.makeText(activity,I18n.t("Conservez au moins une page"),Toast.LENGTH_SHORT).show();return;}
        String deleting=currentPage;int count=0;for(DashboardLayout.Item i:items)if(i.page.equals(deleting))count++;
        new AlertDialog.Builder(activity).setTitle(I18n.t("Supprimer cette page ?")).setMessage(count+I18n.t(" widget(s) seront supprimés avec cette page. Les autres pages et les overlays sont conservés.")).setNegativeButton(I18n.t("Annuler"),null).setPositiveButton(I18n.t("Supprimer"),(d,w)->{if(!editing)return;JSONArray current=DashboardPages.load(activity),kept=new JSONArray();for(int n=0;n<current.length();n++)if(!DashboardPages.id(current,n).equals(deleting))kept.put(current.optJSONObject(n));if(kept.length()==0)return;List<DashboardLayout.Item> widgets=DashboardConfig.load(activity,false);for(Iterator<DashboardLayout.Item> it=widgets.iterator();it.hasNext();)if(it.next().page.equals(deleting))it.remove();DashboardConfig.prefs(activity).edit().putString("pages",kept.toString()).putString("selected_page",DashboardPages.id(kept,0)).putString(DashboardConfig.WIDGETS,DashboardConfig.encode(widgets)).apply();reload();}).show();
    }
    /** Intercept only deliberate horizontal swipes; edit-mode gestures remain widget drags. */
    @Override public boolean onInterceptTouchEvent(MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN)finishPageAnimation();
        if(editing)return false;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:swipeX=event.getX();swipeY=event.getY();swiping=false;swipeValid=true;break;
            case MotionEvent.ACTION_MOVE:if(swipeValid&&event.getPointerCount()==1&&Math.abs(event.getX()-swipeX)>SettingsUi.dp(activity,32)&&Math.abs(event.getX()-swipeX)>Math.abs(event.getY()-swipeY)*1.5f){swiping=true;return true;}break;
            case MotionEvent.ACTION_POINTER_DOWN:case MotionEvent.ACTION_CANCEL:case MotionEvent.ACTION_UP:swipeValid=false;break;
        }return false;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(editing)return true;
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){swipeX=event.getX();swipeY=event.getY();swiping=false;swipeValid=true;return true;}
        if(event.getActionMasked()==MotionEvent.ACTION_POINTER_DOWN||event.getActionMasked()==MotionEvent.ACTION_CANCEL){swipeValid=false;swiping=false;return true;}
        if(event.getActionMasked()==MotionEvent.ACTION_UP){float dx=event.getX()-swipeX;if(swipeValid&&Math.abs(dx)>SettingsUi.dp(activity,48)&&Math.abs(dx)>Math.abs(event.getY()-swipeY)*1.5f){JSONArray pages=DashboardPages.load(activity);int next=DashboardPages.index(pages,currentPage)+(dx<0?1:-1);if(next>=0&&next<pages.length())selectPage(DashboardPages.id(pages,next));}else if(!swiping)performClick();swiping=false;swipeValid=false;}return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    void add(){if(!editing)return;if(items.size()>=DashboardLayout.MAX_WIDGETS){Toast.makeText(activity,I18n.t("2560 widgets maximum dans le tableau de bord"),Toast.LENGTH_LONG).show();return;}DashboardEditor.catalogue(activity,false,item->{item.page=currentPage;if(!DashboardLayout.place(items,item)){Toast.makeText(activity,I18n.t("Pas de place pour ce modèle : réduisez ou retirez un widget"),Toast.LENGTH_LONG).show();return;}configure(item,true);});}
    private void configure(DashboardLayout.Item i,boolean fresh){if(!editing)return;DashboardEditor.configure(activity,i,false,fresh,saved->{
        if(!editing)return false;
        List<DashboardLayout.Item> current=DashboardConfig.load(activity,false);if(DashboardPages.index(DashboardPages.load(activity),saved.page)<0)return false;if(!DashboardLayout.fits(current,saved.id,saved.page,saved.x,saved.y,saved.w,saved.h)){Toast.makeText(activity,I18n.t("Taille ou position impossible : cases occupées ou hors de la grille"),Toast.LENGTH_LONG).show();return false;}
        if(fresh){if(current.size()>=DashboardLayout.MAX_WIDGETS){Toast.makeText(activity,I18n.t("2560 widgets maximum dans le tableau de bord"),Toast.LENGTH_LONG).show();return false;}current.add(saved);}else DashboardEditor.replace(current,saved);DashboardConfig.save(activity,false,current);DashboardConfig.prefs(activity).edit().putString("selected_page",saved.page).apply();reload();return true;
    },()->{if(!editing)return;List<DashboardLayout.Item> current=DashboardConfig.load(activity,false);DashboardEditor.remove(current,i.id);DashboardConfig.save(activity,false,current);reload();});}
    void reload(){
        finishPageAnimation();cancelTouchDrag();
        items=DashboardConfig.load(activity,false);
        currentPage=DashboardPages.selected(activity,DashboardPages.load(activity));
        // Configuration changed: cached tiles may hold obsolete sources or dimensions.
        removeAllViews();tiles.clear();renderPages();showPage();
    }
    private void createVisibleTiles(){
        for(DashboardLayout.Item item:items){
            if(!item.page.equals(currentPage)||tiles.containsKey(item.id))continue;
            DashboardTile tile=new DashboardTile(activity,item);
            tile.setOnClickListener(v->{if(editing)configure(item,false);else if(item.renderer.equals("shortcut"))navigate.open(item.source.key);});
            tile.setOnLongClickListener(v->{
                if(!editing)return false;
                android.content.ClipData clip=android.content.ClipData.newPlainText("widget",item.id);
                return AndroidCompat.startDrag(v,clip,new DragShadowBuilder(v),item);
            });
            tile.setOnTouchListener((v,event)->touch(tile,event));
            updateInteraction(tile);tiles.put(item.id,tile);
        }
    }
    private void showPage(){
        removeAllViews();createVisibleTiles();
        // Keep visited pages alive so histories/min/max continue to receive updates.
        for(DashboardTile tile:tiles.values())if(tile.item.page.equals(currentPage))addView(tile);
        update();requestLayout();invalidate();
    }
    void update(){DashboardValues values=new DashboardValues(activity);for(DashboardTile tile:tiles.values())tile.update(values);}
    /** In edit mode, a swipe moves immediately; only a stationary tap opens the editor. */
    private boolean touch(DashboardTile tile,MotionEvent event){
        if(!editing){cancelTouchDrag();return false;}
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
            cancelTouchDrag();touchTile=tile;touchPointer=event.getPointerId(0);downX=event.getRawX();downY=event.getRawY();startLeft=tile.getLeft();startTop=tile.getTop();tile.setPressed(true);return true;
        }
        if(touchTile!=tile)return true;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_MOVE:moveTouchDrag(event);return true;
            case MotionEvent.ACTION_UP:{
                if(!touchMoving){cancelTouchDrag();tile.performClick();return true;}
                moveTouchDrag(event);if(touchTile!=tile)return true;
                int x=targetX,y=targetY;DashboardLayout.Item item=tile.item;boolean fits=DashboardLayout.fits(items,item.id,x,y,item.w,item.h);
                cancelTouchDrag();
                if(fits){if(item.x!=x||item.y!=y){item.x=x;item.y=y;DashboardConfig.save(activity,false,items);}requestLayout();}
                else Toast.makeText(activity,I18n.t("Emplacement occupé : le widget reste à sa place"),Toast.LENGTH_SHORT).show();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:cancelTouchDrag();return true;
            default:return true;
        }
    }
    private void moveTouchDrag(MotionEvent event){
        if(touchTile==null)return;int pointer=event.findPointerIndex(touchPointer);if(pointer<0){cancelTouchDrag();return;}
        float dx=event.getRawX()+event.getX(pointer)-event.getX(0)-downX,dy=event.getRawY()+event.getY(pointer)-event.getY(0)-downY;
        if(!touchMoving){if(Math.hypot(dx,dy)<=ViewConfiguration.get(activity).getScaledTouchSlop())return;touchMoving=true;moving=touchTile.item;touchTile.setPressed(false);touchTile.setAlpha(.85f);touchTile.setTranslationZ(SettingsUi.dp(activity,12));if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);}
        int gap=SettingsUi.dp(activity,4);float left=Math.max(gap,Math.min(getWidth()-touchTile.getWidth()-gap,startLeft+dx)),top=Math.max(gap,Math.min(getHeight()-touchTile.getHeight()-gap,startTop+dy));
        touchTile.setTranslationX(left-touchTile.getLeft());touchTile.setTranslationY(top-touchTile.getTop());
        targetX=Math.max(0,Math.min(8-touchTile.item.w,Math.round((left-gap)*8/Math.max(1,getWidth()))));targetY=Math.max(0,Math.min(5-touchTile.item.h,Math.round((top-gap)*5/Math.max(1,getHeight()))));invalidate();
    }
    private void cancelTouchDrag(){
        if(touchTile==null)return;touchTile.setPressed(false);touchTile.setAlpha(1);touchTile.setTranslationX(0);touchTile.setTranslationY(0);touchTile.setTranslationZ(0);
        touchTile=null;touchPointer=-1;touchMoving=false;moving=null;targetX=targetY=-1;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);invalidate();
    }
    @Override protected void onDetachedFromWindow(){finishPageAnimation();cancelTouchDrag();super.onDetachedFromWindow();}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){finishPageAnimation();cancelTouchDrag();super.onSizeChanged(w,h,oldw,oldh);}
    private int cellX(float x){return Math.max(0,(int)(x*8/Math.max(1,getWidth())));}
    private int cellY(float y){return Math.max(0,(int)(y*5/Math.max(1,getHeight())));}
    @Override protected void onMeasure(int widthSpec,int heightSpec){int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);setMeasuredDimension(w,h);int gap=SettingsUi.dp(activity,4);for(int n=0;n<getChildCount();n++){DashboardLayout.Item i=((DashboardTile)getChildAt(n)).item;getChildAt(n).measure(MeasureSpec.makeMeasureSpec(Math.max(1,i.w*w/8-gap*2),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.max(1,i.h*h/5-gap*2),MeasureSpec.EXACTLY));}}
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){int gap=SettingsUi.dp(activity,4);for(int n=0;n<getChildCount();n++){DashboardLayout.Item i=((DashboardTile)getChildAt(n)).item;int x=i.x*getWidth()/8+gap,y=i.y*getHeight()/5+gap;View v=getChildAt(n);v.layout(x,y,x+v.getMeasuredWidth(),y+v.getMeasuredHeight());}}
    @Override protected void onDraw(Canvas c){super.onDraw(c);DashboardThemes.Palette theme=ThemeUi.current(activity);
        if(editing||getChildCount()==0){paint.setColor(ThemeUi.alpha(theme.muted,55));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1);float w=getWidth()/8f,h=getHeight()/5f;for(int y=0;y<5;y++)for(int x=0;x<8;x++)c.drawRoundRect(x*w+4,y*h+4,(x+1)*w-4,(y+1)*h-4,8,8,paint);}
        if(getChildCount()==0){paint.setStyle(Paint.Style.FILL);paint.setColor(theme.text);paint.setTextSize(SettingsUi.dp(activity,22));String label="Composez votre tableau de bord";c.drawText(label,(getWidth()-paint.measureText(label))/2,getHeight()/2f,paint);paint.setColor(theme.muted);paint.setTextSize(SettingsUi.dp(activity,14));String hint=editing?"Touchez + dans la barre de menu pour ajouter un élément":"Maintenez la barre de menu pour organiser les widgets";c.drawText(hint,(getWidth()-paint.measureText(hint))/2,getHeight()/2f+SettingsUi.dp(activity,30),paint);}
        if(moving!=null&&targetX>=0){boolean fits=DashboardLayout.fits(items,moving.id,targetX,targetY,moving.w,moving.h);paint.setStyle(Paint.Style.FILL);paint.setColor(ThemeUi.alpha(fits?theme.accent:Color.RED,70));c.drawRect(targetX*getWidth()/8f,targetY*getHeight()/5f,(targetX+moving.w)*getWidth()/8f,(targetY+moving.h)*getHeight()/5f,paint);}
    }
}
