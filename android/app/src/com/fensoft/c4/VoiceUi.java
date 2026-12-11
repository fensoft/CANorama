package com.fensoft.c4;
import android.content.Context;

/** Android adapter for the pure voice catalog. */
final class VoiceUi {
    static String t(Context context,String source){return VoiceTranslations.t(I18n.language(context),source);}
}
