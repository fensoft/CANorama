package com.fensoft.c4;

/** Immutable theme data; no Android dependencies so contrast and migration are JVM-testable. */
final class DashboardThemes {
    static final String PREFERENCE="dashboard_theme";
    static final String WALLPAPER_OVERRIDE="theme_wallpaper_override";

    static final class Palette {
        final String id,name,description;
        final int background,surface,raised,text,muted,accent,pattern,radius;

        Palette(String id,String name,String description,int background,int surface,int raised,int text,int muted,int accent,int pattern,int radius){
            this.id=id;this.name=name;this.description=description;this.background=opaque(background);this.surface=opaque(surface);this.raised=opaque(raised);this.text=opaque(text);this.muted=opaque(muted);this.accent=opaque(accent);this.pattern=pattern;this.radius=radius;
        }
    }
    private static int opaque(int c){return c|0xff000000;}
    private static Palette p(String id,String name,String description,int bg,int surface,int raised,int text,int muted,int accent,int pattern,int radius){return new Palette(id,name,description,bg,surface,raised,text,muted,accent,pattern,radius);}
    static final Palette LEGACY=p("legacy","Style actuel","Fond HD et courbes historiques",0x0b1118,0x15232c,0x20313a,0xe6f4f4,0xa3bec0,0x64dabc,0,12);
    static final Palette[] ALL={
        p("oem-amber","OEM Ambre","Éclairage ambré · esprit constructeur",0x100d09,0x211b13,0x30271c,0xffedcc,0xd4b98e,0xffb640,0,10),
        p("carbon-sport","Carbone Sport","Trame carbone · rouge vif",0x101012,0x1d1d21,0x2a292e,0xfff2f2,0xc3b7bd,0xff686d,1,6),
        p("midnight-blue","Bleu Nuit","Bleu profond · accents bleu glacier",0x071224,0x111f36,0x1c2d45,0xeaf5ff,0xa9bfdc,0x75caff,0,16),
        p("oled","OLED Minimal","Noir pur · chiffres essentiels",0x000000,0x000000,0x141414,0xffffff,0xb5b5b5,0xffffff,0,0),
        p("gt-red","GT Rouge","Noir satiné · rouge sportif",0x13090c,0x241318,0x342027,0xfff2f4,0xd0b5bf,0xff7185,0,14),
        p("rally","Rallye","Jaune signalétique · lecture technique",0x14140d,0x22221a,0x303024,0xfffee2,0xc9c7a6,0xffdc45,2,2),
        p("endurance","Endurance","Orange course · lignes techniques",0x100e0b,0x211c16,0x30271e,0xfff4e9,0xcdbca7,0xffa64d,2,4),
        p("aviation","Cockpit Aviation","Ardoise · instruments vert pâle",0x0a120e,0x15231c,0x213329,0xe4ffe9,0xaacbb4,0x9fe5b0,2,4),
        p("electric","Électrique Cyan","Bleu pétrole · accents lumineux",0x06161c,0x0c2831,0x153844,0xe5fcff,0xa2c8ce,0x52e6f4,3,20),
        p("emerald","Émeraude","Vert profond · lignes épurées",0x071711,0x10291f,0x1a382c,0xe9fff4,0xa4ccb9,0x5de5ac,0,18),
        p("brushed-metal","Métal Brossé","Graphite métallique · accents rouges",0x171b1e,0x242c32,0x333e46,0xf6faff,0xbcc9d0,0xff9292,4,8),
        p("titanium","Titane Premium","Gris titane · champagne",0x17191d,0x24272e,0x32363f,0xfffaf0,0xc7c5be,0xe7cd9e,4,16),
        p("ivory","Ivoire Classique","Surfaces crème · accents bordeaux",0xe7dcc5,0xfff7e5,0xe9ddc6,0x29251f,0x635444,0x852d42,0,16),
        p("retro-lcd","LCD Rétro","Monochrome olive · grille discrète",0x929e74,0xc4d1a0,0xb2c08c,0x17220e,0x334522,0x203b12,2,2),
        p("synthwave","Synthwave","Violet nocturne · grille magenta",0x130922,0x241135,0x341e49,0xffedff,0xd1abd9,0xff83e5,3,12),
        p("cyberpunk","Cyberpunk","Panneaux anguleux · jaune électrique",0x10131c,0x1a2030,0x293044,0xf6ffe1,0xb7c5d6,0xf3ed51,3,0),
        p("topographic","Topographie","Relief discret · forêt et beige",0x111a14,0x1d2b21,0x2a3b2d,0xfff4d8,0xc0c6a9,0xdacb89,5,12),
        p("horizon","Horizon","Crépuscule bleu · touches orangées",0x101b31,0x1b2b45,0x293c55,0xfff3e7,0xbac7da,0xffba8b,6,20),
        p("daylight","Plein Jour","Surfaces claires · contraste renforcé",0xdce5ec,0xffffff,0xe7eef4,0x101b28,0x44576a,0x0053a4,0,12),
        p("night-red","Nuit Rouge","Noir profond · éclairage rouge atténué",0x080203,0x130608,0x210b0e,0xe88e92,0xc77980,0xe8848b,0,6),
        p("rt3-colour","RT3 couleur historique","T01 · bandeaux bleus inspirés du RT3",0x071325,0x112746,0x1b3555,0xf5f4dd,0xc3cfda,0xffd66a,2,2),
        p("rt3-amber","Monochrome ambre","T02 · une seule famille de couleur",0x0b0700,0x191000,0x291b04,0xffe6ad,0xe1bb72,0xffc04b,0,2),
        p("rt3-green","Monochrome vert","T03 · lecture rétro verte",0x020b04,0x071a0b,0x102912,0xd3ffd2,0xa0ce9f,0x8efa9a,2,2),
        p("c4-oem-plus","C4 OEM+","T04 · graphite discret et accents ambre",0x101113,0x1b1e22,0x2a2e33,0xf4f3e9,0xc1c4c7,0xf4bc6c,0,8),
        p("android-modern","Android moderne","T05 · cartes simples et angles doux",0x0b111c,0x141f30,0x243249,0xf2f6ff,0xb7c9e2,0xaac7ff,0,22),
        p("rt3-night-red","Nuit rouge RT3","T06 · surfaces noires et faible luminance",0x000000,0x080102,0x140406,0xe88e92,0xc77980,0xe8848b,0,2),
        p("rt3-high-contrast","Contraste renforcé","T07 · bordures nettes et contrastes explicites",0x000000,0x080808,0x161616,0xffffff,0xdddddd,0xffff6d,2,0),
        p("rt3-technical","Instrumentation technique","T08 · grille dense pour consultation à l’arrêt",0x07100e,0x101f1b,0x1c3028,0xe3fff2,0xb0ccbf,0x8fe0be,2,0)
    };
    static Palette find(String id){for(Palette t:ALL)if(t.id.equals(id))return t;return LEGACY;}
    static double fraction(double value,double ceiling){if(Double.isNaN(value)||Double.isInfinite(value))return Double.NaN;return Math.max(0,Math.min(1,value/Math.max(1,ceiling)));}
    private DashboardThemes(){}
}
