package jp.personal.entertainmentguard;

import java.util.Locale;

/**
 * Language lookup for the pure-Java rule classes that the logic tests compile without Android.
 * Without an installed source (logic tests) the Japanese fallback is returned, so those tests keep
 * checking the original wording. The app installs a resource-backed source in {@link S}.
 */
public final class Msg {
  public interface Source { String get(String key); }
  private static volatile Source source;
  static void install(Source value){source=value;}
  public static String t(String key,String fallback){
    Source s=source;String v=s==null?null:s.get(key);return v==null?fallback:v;
  }
  public static String f(String key,String fallback,Object... args){
    return String.format(Locale.ROOT,t(key,fallback),args);
  }
  private Msg(){}
}
