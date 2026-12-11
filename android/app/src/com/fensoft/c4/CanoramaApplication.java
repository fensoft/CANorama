package com.fensoft.c4;

/** Initializes presentation localization for activities and service-owned overlays alike. */
public final class CanoramaApplication extends android.app.Application {
    @Override public void onCreate(){super.onCreate();I18n.initialize(this);}
}
