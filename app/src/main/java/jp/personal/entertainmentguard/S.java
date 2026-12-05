package jp.personal.entertainmentguard;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import java.util.Locale;

/** Context-free access to strings in the language chosen in the app (or the device language). */
public final class S {
  private static Context app;
  private static Resources cached;
  private static String cachedFor;
  private S(){}
  static synchronized void init(Context context){
    Context base=context.getApplicationContext()==null?context:context.getApplicationContext();
    app=base;cached=null;cachedFor=null;
    Msg.install(key->{
      Resources r=resources();
      int id=r.getIdentifier(key,"string",app.getPackageName());
      return id==0?null:r.getString(id);
    });
  }
  static synchronized void reset(){cached=null;cachedFor=null;}
  static synchronized Resources resources(){
    if(app==null)throw new IllegalStateException("S.init has not run");
    // Android 13+ applies the per-app language to the whole app, so the application resources are already right.
    if(android.os.Build.VERSION.SDK_INT>=33)return app.getResources();
    if(cached==null){
      String choice=AppLanguage.choice(app);
      if(AppLanguage.SYSTEM.equals(choice))cached=app.getResources();
      else{
        Configuration c=new Configuration(app.getResources().getConfiguration());
        c.setLocale(Locale.forLanguageTag(choice));
        cached=app.createConfigurationContext(c).getResources();
      }
      cachedFor=choice;
    }
    // Following the device: the application resources track system language changes by themselves.
    return AppLanguage.SYSTEM.equals(cachedFor)?app.getResources():cached;
  }
  public static String s(int id){return resources().getString(id);}
  public static String f(int id,Object... args){return resources().getString(id,args);}
  public static String p(int id,long count,Object... args){
    return resources().getQuantityString(id,(int)Math.min(count,Integer.MAX_VALUE),args);
  }
  /** Locale of the displayed language, for dates and numbers. */
  public static Locale locale(){
    Resources r=resources();
    Locale shown=Locale.forLanguageTag(r.getString(R.string.locale_tag));
    Locale device=r.getConfiguration().getLocales().get(0);
    // Keep regional formats when the device language is the displayed one; otherwise use the displayed language.
    return device.getLanguage().equals(shown.getLanguage())?device:shown;
  }
  /**
   * Display name of a block category. Categories are stored and compared by their original
   * Japanese keys, so only the text shown to the user is translated.
   */
  public static String category(String key){
    int id=switch(key==null?"":key){
      case "動画"->R.string.category_video;
      case "音楽・ラジオ"->R.string.category_music;
      case "スポーツ観戦"->R.string.category_sports;
      case "ゲーム"->R.string.category_games;
      case "漫画"->R.string.category_manga;
      case "アニメ"->R.string.category_anime;
      case "指定アプリ"->R.string.category_app;
      case "指定サイト"->R.string.category_site;
      case "未対応ブラウザ"->R.string.category_browser;
      case "新規アプリ"->R.string.category_new_app;
      case "娯楽"->R.string.category_entertainment;
      default->0;
    };
    return id==0?String.valueOf(key):s(id);
  }
}
