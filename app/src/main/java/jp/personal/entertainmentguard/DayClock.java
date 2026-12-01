package jp.personal.entertainmentguard;

import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** The calendar day used for daily budgets.
 *  Changing the device date or time zone must not reset today's usage, so the day is
 *  derived from a persisted anchor plus elapsed realtime instead of the wall clock.
 *  Legitimate sources of a new time base: independently synchronized network time
 *  (API 33+) and a reboot (the device may have been off for days). After a reboot
 *  without network time the day never moves backward (bounded by MAX_FUTURE_PIN_MS so
 *  a clock that was once set far ahead cannot freeze the budget). */
public final class DayClock {
  private DayClock(){}
  /** Network time disagreeing with the derived time by more than this wins. */
  public static final long RESYNC_TOLERANCE_MS=5*60_000L;
  /** After a reboot the day may stay at most this far ahead of the wall clock. */
  public static final long MAX_FUTURE_PIN_MS=7*24*3600_000L;
  private static final long PERSIST_INTERVAL_MS=60_000L;
  private static final String ANCHOR_UTC="day_clock.anchor_utc";
  private static final String ANCHOR_ELAPSED="day_clock.anchor_elapsed";
  private static final String BOOT="day_clock.boot";
  private static final String ZONE="day_clock.zone";
  private static final String MAX_UTC="day_clock.max_utc";

  /** Trusted UTC milliseconds for "now" (persisting state when the anchor changes). */
  public static synchronized long now(SharedPreferences p,GroupRules.TimeSource ts){
    long elapsed=ts.elapsedMs(),net=ts.networkMs(),wall=ts.wallMs();
    int boot=ts.bootCount();
    // Without a boot identity a reboot cannot be told apart: fall back to the wall clock
    // rather than risk a day that never advances.
    if(boot<0)return net>0?net:wall;
    long anchorUtc=p.getLong(ANCHOR_UTC,-1);
    long anchorElapsed=p.getLong(ANCHOR_ELAPSED,-1);
    int anchorBoot=p.getInt(BOOT,-1);
    long max=p.getLong(MAX_UTC,-1);
    if(anchorUtc<=0||anchorElapsed<0||anchorBoot<0)
      return anchor(p,net>0?net:wall,elapsed,boot,net>0?net:wall);
    if(boot==anchorBoot&&elapsed>=anchorElapsed){
      long derived=anchorUtc+(elapsed-anchorElapsed);
      if(net>0&&Math.abs(net-derived)>RESYNC_TOLERANCE_MS)
        return anchor(p,net,elapsed,boot,net); // authoritative: may also correct a wrong anchor
      if(derived-max>=PERSIST_INTERVAL_MS)p.edit().putLong(MAX_UTC,derived).apply();
      return derived;
    }
    // Reboot (or elapsed time went backwards): choose a fresh base.
    long candidate=net>0?net:wall;
    long newMax=candidate;
    if(net<=0){
      if(max>candidate)candidate=Math.min(max,candidate+MAX_FUTURE_PIN_MS);
      newMax=Math.max(max,candidate);
    }
    return anchor(p,candidate,elapsed,boot,newMax);
  }
  private static long anchor(SharedPreferences p,long utc,long elapsed,int boot,long max){
    p.edit().putLong(ANCHOR_UTC,utc).putLong(ANCHOR_ELAPSED,elapsed).putInt(BOOT,boot)
      .putString(ZONE,TimeZone.getDefault().getID()).putLong(MAX_UTC,max).commit();
    return utc;
  }
  /** yyyyMMdd of the trusted time in the time zone fixed at the last anchor. */
  public static synchronized String today(SharedPreferences p,GroupRules.TimeSource ts){
    long utc=now(p,ts);
    String id=ts.bootCount()<0?null:p.getString(ZONE,null);
    TimeZone zone=id==null?TimeZone.getDefault():TimeZone.getTimeZone(id);
    SimpleDateFormat format=new SimpleDateFormat("yyyyMMdd",Locale.US);
    format.setTimeZone(zone);
    return format.format(new Date(utc));
  }
}
