package jp.personal.entertainmentguard;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/**
 * In-app language choice: follow the device (default), Japanese or English.
 * Android 13+ keeps the choice in the system per-app language setting (shared with Settings);
 * Android 8-12 keep it in a private preference and wrap each Context.
 */
public final class AppLanguage {
  public static final String SYSTEM="system",JAPANESE="ja",ENGLISH="en";
  static final String PREFS="guard_language",KEY="choice";
  private AppLanguage(){}
  public static String[] choices(){return new String[]{SYSTEM,JAPANESE,ENGLISH};}
  static String normalize(String value){return JAPANESE.equals(value)||ENGLISH.equals(value)?value:SYSTEM;}
  static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
  /** Current choice as one of SYSTEM, JAPANESE, ENGLISH. */
  public static String choice(Context c){
    if(Build.VERSION.SDK_INT>=33){
      LocaleManager manager=c.getSystemService(LocaleManager.class);
      if(manager!=null){
        LocaleList list=manager.getApplicationLocales();
        return list.isEmpty()?SYSTEM:normalize(list.get(0).getLanguage());
      }
    }
    return normalize(prefs(c).getString(KEY,SYSTEM));
  }
  /** Wrap a base Context so framework strings (dialogs, pickers) follow the chosen language on Android 8-12. */
  public static Context wrap(Context base){
    if(Build.VERSION.SDK_INT>=33)return base;
    String choice=choice(base);
    if(SYSTEM.equals(choice))return base;
    Configuration c=new Configuration(base.getResources().getConfiguration());
    Locale l=Locale.forLanguageTag(choice);
    c.setLocale(l);c.setLayoutDirection(l);
    return base.createConfigurationContext(c);
  }
  /** Save a new choice; the caller's screen is recreated here on Android 12 and lower. */
  public static void set(Activity activity,String value){
    String choice=normalize(value);
    if(choice.equals(choice(activity)))return;
    if(Build.VERSION.SDK_INT>=33){
      LocaleManager manager=activity.getSystemService(LocaleManager.class);
      manager.setApplicationLocales(SYSTEM.equals(choice)?LocaleList.getEmptyLocaleList():LocaleList.forLanguageTags(choice));
    }else{
      prefs(activity).edit().putString(KEY,choice).commit();
    }
    S.reset();
    if(Build.VERSION.SDK_INT<33)activity.recreate();
  }
  /** Label of a choice, always in its own language except "follow device". */
  public static String label(String choice){
    return JAPANESE.equals(choice)?"日本語":ENGLISH.equals(choice)?"English":S.s(R.string.language_system);
  }
}
