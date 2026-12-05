#!/usr/bin/env python3
"""DayClock: daily budgets must not reset when the device date or time zone changes."""
from pathlib import Path
import subprocess, tempfile
root=Path(__file__).resolve().parents[1]
STUB="""
package android.content;
import java.util.Map;
public interface SharedPreferences {
  String getString(String key,String def);
  int getInt(String key,int def);
  long getLong(String key,long def);
  boolean getBoolean(String key,boolean def);
  boolean contains(String key);
  Map<String,?> getAll();
  Editor edit();
  interface Editor{
    Editor putString(String k,String v);
    Editor putInt(String k,int v);
    Editor putLong(String k,long v);
    Editor putBoolean(String k,boolean v);
    Editor remove(String k);
    boolean commit();
    void apply();
  }
}
"""
TEST="""
package jp.personal.entertainmentguard;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.time.*;
import java.util.*;
public class DayClockTest {
  static class Memory implements SharedPreferences{
    final Map<String,Object> map=new HashMap<>();
    public String getString(String k,String d){return (String)map.getOrDefault(k,d);}
    public int getInt(String k,int d){return (Integer)map.getOrDefault(k,d);}
    public long getLong(String k,long d){return (Long)map.getOrDefault(k,d);}
    public boolean getBoolean(String k,boolean d){return (Boolean)map.getOrDefault(k,d);}
    public boolean contains(String k){return map.containsKey(k);}
    public Map<String,?> getAll(){return map;}
    public Editor edit(){return new Editor(){
      final Map<String,Object> updates=new HashMap<>();
      final Set<String> removals=new HashSet<>();
      public Editor putString(String k,String v){updates.put(k,v);return this;}
      public Editor putInt(String k,int v){updates.put(k,v);return this;}
      public Editor putLong(String k,long v){updates.put(k,v);return this;}
      public Editor putBoolean(String k,boolean v){updates.put(k,v);return this;}
      public Editor remove(String k){removals.add(k);return this;}
      public boolean commit(){removals.forEach(map::remove);map.putAll(updates);return true;}
      public void apply(){commit();}
    };}
  }
  static class Clock implements GroupRules.TimeSource{
    long elapsed=5_000_000L,network=-1,wall;int boot=10;
    public long elapsedMs(){return elapsed;}
    public int bootCount(){return boot;}
    public long networkMs(){return network;}
    public long wallMs(){return wall;}
  }
  static final long H=3600_000L,D=24*H;
  static void eq(Object a,Object b,String m){
    if(!Objects.equals(a,b))throw new AssertionError(m+": "+a+" != "+b);
    System.out.println("PASS "+m);
  }
  static long jst(int y,int mo,int d,int h){
    return ZonedDateTime.of(y,mo,d,h,0,0,0,ZoneId.of("Asia/Tokyo")).toInstant().toEpochMilli();
  }
  static String day(long utc,String zone){
    SimpleDateFormat f=new SimpleDateFormat("yyyyMMdd",Locale.US);
    f.setTimeZone(TimeZone.getTimeZone(zone));return f.format(new Date(utc));
  }
  static Clock fresh(Memory p){
    Clock c=new Clock();c.wall=jst(2026,11,30,12);
    GroupRules.setTimeSource(c);return c;
  }
  public static void main(String[] args){
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
    Memory p=new Memory();Clock c=fresh(p);
    eq(GroupRules.today(p),"20261130","first read follows the wall clock");
    // Usage recorded for today survives every kind of clock tampering.
    p.edit().putString("group.date.g1","20261130").putLong("group.used.g1",600000L).commit();
    c.wall+=3*D;
    eq(GroupRules.today(p),"20261130","same boot: wall clock forward ignored");
    c.wall-=6*D;
    eq(GroupRules.today(p),"20261130","same boot: wall clock backward ignored");
    eq(GroupRules.todayUsed(p,"g1",GroupRules.today(p)),600000L,"usage kept after clock changes");
    TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"));
    eq(GroupRules.today(p),"20261130","same boot: time zone change ignored");
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
    c.wall=jst(2026,11,30,12)+11*H+59*60_000L; // honest wall clock, just before midnight
    c.elapsed+=11*H+59*60_000L;
    eq(GroupRules.today(p),"20261130","before midnight");
    c.elapsed+=2*60_000L;
    eq(GroupRules.today(p),"20261201","natural rollover at midnight from elapsed time");
    eq(GroupRules.todayUsed(p,"g1",GroupRules.today(p)),0L,"new day starts at zero");
    // Reboot: backward wall clock cannot return to an earlier day.
    long beforeReboot=jst(2026,12,1,0)+30*60_000L;
    c.boot++;c.elapsed=60_000L;c.wall=jst(2026,11,29,9);
    eq(GroupRules.today(p),"20261201","reboot with wall clock one day back keeps the day");
    c.elapsed+=D;
    eq(GroupRules.today(p),"20261202","derived day continues after reboot");
    // Reboot after real downtime: moving forward is accepted.
    c.boot++;c.elapsed=60_000L;c.wall=jst(2026,12,5,8);
    eq(GroupRules.today(p),"20261205","reboot after device was off for days advances");
    // A once-far-future clock cannot freeze the day for more than a week.
    c.boot++;c.elapsed=60_000L;c.wall=jst(2027,1,1,8);
    eq(GroupRules.today(p),"20270101","reboot far forward accepted");
    c.boot++;c.elapsed=60_000L;c.wall=jst(2026,12,1,8);
    eq(GroupRules.today(p),day(jst(2026,12,1,8)+GroupRulesBound(),"Asia/Tokyo"),"far-future pin is bounded to 7 days");
    // Independent network time overrides a wrong derived time on the same boot.
    c.network=jst(2026,12,20,10);c.wall=jst(2026,12,1,8);
    eq(GroupRules.today(p),"20261220","network time resyncs a stale anchor");
    c.network=-1;
    c.elapsed+=D;
    eq(GroupRules.today(p),"20261221","derived time continues from network anchor");
    // Boot identity unavailable: fall back to wall clock instead of freezing the day.
    Memory q=new Memory();Clock noBoot=fresh(q);noBoot.boot=-1;
    eq(GroupRules.today(q),"20261130","no boot identity: wall clock");
    noBoot.wall+=2*D;
    eq(GroupRules.today(q),"20261202","no boot identity: follows wall clock");
    // Persisted state is isolated per preference store.
    Memory r=new Memory();fresh(r);
    eq(r.contains("day_clock.anchor_utc"),false,"no state before first use");
    GroupRules.today(r);
    eq(r.contains("day_clock.anchor_utc"),true,"state created on first use");
    // Carry-over on regrouping uses the protected day.
    Memory s=new Memory();Clock sc=fresh(s);GroupRules.ensure(s);
    String g=GroupRules.create(s,"動画",GroupRules.DAILY,30);
    s.edit().putString(GroupRules.dateKey(GroupRules.DEFAULT),"20261130").putLong(GroupRules.usedKey(GroupRules.DEFAULT),480000L).commit();
    GroupRules.today(s); // service has already anchored the real day
    sc.wall-=5*D; // tamper, then move an app into another group
    eq(GroupRules.assignApp(s,g,"com.example.video"),true,"assign app after clock tampering");
    eq(GroupRules.todayUsed(s,g,"20261130"),480000L,"usage carried to the group on the real day");
  }
  static long GroupRulesBound(){return DayClock.MAX_FUTURE_PIN_MS;}
}
"""
with tempfile.TemporaryDirectory(prefix="guard-dayclock-") as directory:
    tmp=Path(directory)
    (tmp/"android/content").mkdir(parents=True)
    (tmp/"jp/personal/entertainmentguard").mkdir(parents=True)
    (tmp/"android/content/SharedPreferences.java").write_text(STUB)
    (tmp/"jp/personal/entertainmentguard/DayClockTest.java").write_text(TEST)
    classes=tmp/"classes";classes.mkdir()
    src=root/"app/src/main/java/jp/personal/entertainmentguard"
    files=[tmp/"android/content/SharedPreferences.java",tmp/"jp/personal/entertainmentguard/DayClockTest.java"]
    files+=[src/(n+".java") for n in ("DayClock","GroupRules","UsageLimit","RestrictionTargets","Classifier","Msg")]
    subprocess.run(["javac","-d",str(classes)]+list(map(str,files)),check=True)
    subprocess.run(["java","-cp",str(classes),"jp.personal.entertainmentguard.DayClockTest"],check=True)
