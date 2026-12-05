package jp.personal.entertainmentguard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ResolveInfo;
import android.widget.EditText;
import android.text.InputType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Map;
import java.util.TreeMap;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;

public class MainActivity extends GuardActivity {
  private enum MonitoringState {
    RUNNING, PAUSED, RESTORE_FAILED, DISABLED, CONNECTING, COMPAT_PERMISSIONS, COMPAT_START_FAILED
  }

  private LinearLayout layout;
  private LinearLayout monitoringStatusPanel;
  private MonitoringState displayedMonitoringState;
  private boolean monitoringStatusOnHome;
  private final Handler monitoringHandler=new Handler(Looper.getMainLooper());
  private final Runnable refreshMonitoring=new Runnable(){
    @Override public void run(){
      updateMonitoringStatus();
      monitoringHandler.postDelayed(this,1000);
    }
  };
  private SharedPreferences prefs;
  private String page="home";
  private int d(float dp){return (int)(getResources().getDisplayMetrics().density*dp);}
  /** App-level settings lock only; not Android Device Owner or uninstall protection. */
  private boolean settingsLocked(){return prefs!=null && prefs.getBoolean("settings_locked",false);}
  private void showLockedNotice(){
    new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_001))
      .setMessage(S.s(R.string.main_002))
      .setPositiveButton("OK",null).show();
  }
  private void confirmPermanentLock(){
    if(settingsLocked()){showLockedNotice();return;}
    new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_003))
      .setMessage(S.s(R.string.main_004))
      .setNegativeButton(S.s(R.string.main_005),null)
      .setPositiveButton(S.s(R.string.main_006),(dialog,which)->{
        if(settingsLocked()){showLockedNotice();return;}
        new AlertDialog.Builder(this)
          .setTitle(S.s(R.string.main_007))
          .setMessage(S.s(R.string.main_008))
          .setNegativeButton(S.s(R.string.main_009),null)
          .setPositiveButton(S.s(R.string.main_010),(d2,w2)->{
            if(settingsLocked()){showLockedNotice();return;}
            prefs.edit().putBoolean("settings_locked",true).commit();
            render();
          }).show();
      }).show();
  }
  @Override public void onCreate(Bundle b){
    super.onCreate(b);
    prefs=getSharedPreferences("guard",MODE_PRIVATE);
    GroupRules.ensure(prefs);
    page=b!=null?b.getString("page","home"):getIntent().getStringExtra("page");
    if(!"settings".equals(page)&&!"strict".equals(page)&&!"newapps".equals(page))page="home";
    render();
  }
  @Override protected void onResume(){
    super.onResume();
    AccessibilityCompatibility.restore(this);
    AccessibilityCompatibility.startIfEnabled(this);
    render();
    monitoringHandler.post(refreshMonitoring);
  }
  @Override protected void onPause(){
    monitoringHandler.removeCallbacks(refreshMonitoring);
    super.onPause();
  }
  @Override protected void onStrictModeEnded(){render();}
  @Override protected void onSaveInstanceState(Bundle state){
    super.onSaveInstanceState(state);state.putString("page",page);
  }
  @Override protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);setIntent(intent);showPage(intent.getStringExtra("page"));
  }
  void showPage(String value){
    String target="settings".equals(value)||"strict".equals(value)||"newapps".equals(value)?value:"home";
    resetScrollFor("main:"+target);
    page=target;render();
  }
  @Override public void onBackPressed(){
    if(!"home".equals(page))showPage("home");else super.onBackPressed();
  }
  private TextView addText(String s,int sp,int color){
    TextView t=new TextView(this);
    t.setText(s);t.setTextSize(sp);t.setTextColor(ui.readable(color));
    t.setPadding(d(0),d(10),d(0),d(10));
    layout.addView(t);
    return t;
  }
  private Button addButton(String label,Runnable action){
    Button b=new Button(this);b.setText(label);
    b.setOnClickListener(v->action.run());
    layout.addView(b,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
    return b;
  }
  private MonitoringState monitoringState(){
    if(AccessibilityCompatibility.suspended(this))
      return AccessibilityCompatibility.restoreFailed(this)?MonitoringState.RESTORE_FAILED:MonitoringState.PAUSED;
    if(!AccessibilityCompatibility.ownEnabled(this))return MonitoringState.DISABLED;
    if(!GuardianService.isConnected())return MonitoringState.CONNECTING;
    if(AccessibilityCompatibility.enabled(this)){
      if(!AccessibilityCompatibility.ready(this))return MonitoringState.COMPAT_PERMISSIONS;
      if(AccessibilityCompatibility.startFailed(this))return MonitoringState.COMPAT_START_FAILED;
    }
    return MonitoringState.RUNNING;
  }
  private void openAccessibilitySettings(){
    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
  }
  private void showCompatibilityPermissions(){
    boolean usageMissing=!AccessibilityCompatibility.usagePermission(this);
    boolean secureMissing=!AccessibilityCompatibility.securePermission(this);
    StringBuilder message=new StringBuilder();
    if(usageMissing)message.append(S.s(R.string.main_011));
    if(secureMissing){
      if(message.length()>0)message.append("\n\n");
      message.append(S.s(R.string.main_012))
        .append("adb shell pm grant ").append(getPackageName())
        .append(" android.permission.WRITE_SECURE_SETTINGS");
    }
    if(message.length()==0)return;
    AlertDialog.Builder dialog=new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_013)).setMessage(message).setNegativeButton(S.s(R.string.main_014),null);
    if(usageMissing)dialog.setPositiveButton(S.s(R.string.main_015),
      (ignored,which)->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
    dialog.show();
  }
  private void addMonitoringStatus(LinearLayout parent,boolean onHome){
    monitoringStatusPanel=new LinearLayout(this);
    monitoringStatusPanel.setOrientation(LinearLayout.VERTICAL);
    parent.addView(monitoringStatusPanel);
    monitoringStatusOnHome=onHome;
    updateMonitoringStatus();
  }
  private void updateMonitoringStatus(){
    if(monitoringStatusPanel==null)return;
    MonitoringState state=monitoringState();
    if(state==displayedMonitoringState)return;
    displayedMonitoringState=state;
    monitoringStatusPanel.removeAllViews();
    String status=switch(state){
      case RUNNING -> S.s(R.string.main_016);
      case PAUSED -> S.s(R.string.main_017);
      case RESTORE_FAILED -> S.s(R.string.main_018);
      case DISABLED -> S.s(R.string.main_019);
      case CONNECTING -> S.s(R.string.main_020);
      case COMPAT_PERMISSIONS -> S.s(R.string.main_021);
      case COMPAT_START_FAILED -> S.s(R.string.main_022);
    };
    int color=monitoringStatusOnHome
      ?(state==MonitoringState.RUNNING?Color.rgb(121,230,184):Color.rgb(255,187,133))
      :(state==MonitoringState.RUNNING?ui.success:ui.danger);
    label(monitoringStatusPanel,status,monitoringStatusOnHome?17:15,color,true)
      .setPadding(0,d(12),0,d(8));
    switch(state){
      case PAUSED -> action(monitoringStatusPanel,S.s(R.string.main_023),()->{
        AccessibilityCompatibility.restore(this);
        updateMonitoringStatus();
      });
      case RESTORE_FAILED -> action(monitoringStatusPanel,S.s(R.string.main_024),
        this::openAccessibilitySettings);
      case DISABLED,CONNECTING -> action(monitoringStatusPanel,S.s(R.string.main_025),
        this::openAccessibilitySettings);
      case COMPAT_PERMISSIONS -> action(monitoringStatusPanel,S.s(R.string.main_026),
        this::showCompatibilityPermissions);
      case COMPAT_START_FAILED -> action(monitoringStatusPanel,S.s(R.string.main_027),
        ()->AccessibilityCompatibility.startIfEnabled(this));
      case RUNNING -> {
        if(!monitoringStatusOnHome)
          action(monitoringStatusPanel,S.s(R.string.main_025),this::openAccessibilitySettings);
      }
    }
  }
  private void chooseApps(){
    if(settingsLocked()){showLockedNotice();return;}
    Intent query=new Intent(Intent.ACTION_MAIN);
    query.addCategory(Intent.CATEGORY_LAUNCHER);
    List<ResolveInfo> candidates=getPackageManager().queryIntentActivities(query,0);
    Map<String,String> options=new TreeMap<>();
    for(ResolveInfo info:candidates){
      if(info.activityInfo==null)continue;
      String pkg=info.activityInfo.packageName;
      if(pkg.equals(getPackageName())||pkg.equals("com.android.settings")
        ||pkg.equals("com.miui.home")||pkg.equals("com.google.android.dialer"))continue;
      CharSequence title=info.loadLabel(getPackageManager());
      String name=(title==null?pkg:title.toString());
      options.put(name+" ["+pkg+"]",pkg);
    }
    List<String> titles=new ArrayList<>(options.keySet());
    List<String> packages=new ArrayList<>();
    boolean[] chosen=new boolean[titles.size()];
    for(int i=0;i<titles.size();i++){
      String pkg=options.get(titles.get(i));
      packages.add(pkg);
      chosen[i]=RestrictionTargets.app(prefs,pkg);
    }
    new AlertDialog.Builder(this).setTitle(S.s(R.string.main_028))
      .setMultiChoiceItems(titles.toArray(new String[0]),chosen,
        (dialog,which,selected)->chosen[which]=selected)
      .setPositiveButton(S.s(R.string.main_029),(dialog,which)->{
        if(settingsLocked()){showLockedNotice();return;}
        SharedPreferences.Editor edit=prefs.edit();
        for(int i=0;i<packages.size();i++)
          edit.putBoolean("app:"+packages.get(i),chosen[i]);
        edit.apply();
        render();
      })
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private void addDomainDialog(){
    if(settingsLocked()){showLockedNotice();return;}
    EditText field=new EditText(this);
    field.setSingleLine(true);
    field.setHint("example.com");
    int pad=d(18);
    field.setPadding(pad,pad,pad,pad);
    new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_030))
      .setView(field)
      .setPositiveButton(S.s(R.string.main_031),(dialog,which)->{
        if(settingsLocked()){showLockedNotice();return;}
        String domain=Classifier.host(field.getText().toString());
        if(domain==null){
          new AlertDialog.Builder(this).setMessage(S.s(R.string.main_032))
            .setPositiveButton("OK",null).show();
          return;
        }
        if(GroupRules.assignDomain(prefs,GroupRules.DEFAULT,domain))render();
        else new AlertDialog.Builder(this)
          .setMessage(S.s(R.string.main_033))
          .setPositiveButton("OK",null).show();
      })
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }

  /** Accept lists copied from another blocker without touching its private app data. */
  private void importDomainsDialog(){
    if(settingsLocked()){showLockedNotice();return;}
    EditText field=new EditText(this);
    field.setHint("youtube.com\nexample.org\nhttps://example.net/path");
    field.setInputType(InputType.TYPE_CLASS_TEXT |
        InputType.TYPE_TEXT_FLAG_MULTI_LINE |
        InputType.TYPE_TEXT_VARIATION_URI);
    field.setMinLines(6);
    field.setMaxLines(12);
    int pad=d(16);
    field.setPadding(pad,pad,pad,pad);
    new AlertDialog.Builder(this).setTitle(S.s(R.string.main_034))
      .setMessage(S.s(R.string.main_035))
      .setView(field)
      .setPositiveButton(S.s(R.string.main_036),(dialog,which)->{
        if(settingsLocked()){showLockedNotice();return;}
        String raw=field.getText().toString();
        if(raw.length()>40000){
          new AlertDialog.Builder(this).setMessage(S.s(R.string.main_037))
            .setPositiveButton("OK",null).show();return;
        }
        HashSet<String> uniques=new HashSet<>();
        int invalid=0;
        for(String token:raw.split("[,;\\s]+")){
          if(token.isEmpty())continue;
          String host=Classifier.host(token);
          if(host!=null)uniques.add(host);
          else invalid++;
        }
        int added=0,rejected=0;
        for(String host:uniques){
          if(GroupRules.assignDomain(prefs,GroupRules.DEFAULT,host))added++;
          else rejected++;
        }
        render();
        new AlertDialog.Builder(this).setTitle(S.s(R.string.main_038))
          .setMessage(S.f(R.string.import_added,added)+
            (invalid>0?S.f(R.string.import_invalid,invalid):"")+
            (rejected>0?S.f(R.string.import_rejected,rejected):""))
          .setPositiveButton("OK",null).show();
      })
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }

  private void chooseCooldownSeconds(){
    if(CooldownSettings.locked(prefs))return;
    int[] choices=CooldownPolicy.secondOptions();
    String[] labels=new String[choices.length];
    int current=CooldownSettings.seconds(prefs),selected=0;
    for(int i=0;i<choices.length;i++){
      labels[i]=CooldownPolicy.label(choices[i]);
      if(choices[i]==current)selected=i;
    }
    new AlertDialog.Builder(this).setTitle(S.s(R.string.main_043))
      .setSingleChoiceItems(labels,selected,(dialog,which)->{
        boolean saved=CooldownSettings.setSeconds(prefs,choices[which]);
        dialog.dismiss();render();
        if(!saved)new AlertDialog.Builder(this)
          .setMessage(S.s(R.string.main_044))
          .setPositiveButton("OK",null).show();
      }).setNegativeButton(S.s(R.string.main_005),null).show();
  }

  private void chooseRestrictionMode(){
    if(settingsLocked()){showLockedNotice();return;}
    String[] options={
      S.f(R.string.cooldown_option_always,CooldownSettings.seconds(prefs)),
      S.f(R.string.cooldown_option_limit,CooldownSettings.seconds(prefs)),
      S.s(R.string.main_047)
    };
    int selected=prefs.getInt("restriction_mode",1);
    if(selected<0||selected>2)selected=0;
    new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_048))
      .setSingleChoiceItems(options,selected,(dialog,which)->{
        if(settingsLocked()){dialog.dismiss();showLockedNotice();return;}
        prefs.edit().putInt("restriction_mode",which).apply();
        dialog.dismiss();
        if(which==1)chooseDailyMinutes();
        else render();
      })
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private void chooseDailyMinutes(){
    if(settingsLocked()){showLockedNotice();return;}
    final int[] choices=UsageLimit.MINUTE_OPTIONS;
    String[] labels=new String[choices.length];
    int current=prefs.getInt("limit_minutes",10);
    int selected=0;
    for(int i=0;i<choices.length;i++){
      labels[i]=S.f(R.string.daily_option,choices[i]);
      if(choices[i]==current)selected=i;
    }
    new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.main_051))
      .setSingleChoiceItems(labels,selected,(dialog,which)->{
        if(settingsLocked()){dialog.dismiss();showLockedNotice();return;}
        // Keep today's usage when changing allowance; prevent reset-based bypass.
        prefs.edit().putInt("limit_minutes",choices[which]).apply();
        dialog.dismiss();
        render();
      })
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private android.graphics.drawable.GradientDrawable shape(int color){
    android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
    bg.setColor(color);bg.setCornerRadius(d(18));return bg;
  }
  private LinearLayout card(int color){
    LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);
    c.setPadding(d(18),d(16),d(18),d(16));
    c.setBackground(shape(color));c.setElevation(d(2));
    LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
    p.setMargins(0,0,0,d(12));layout.addView(c,p);return c;
  }
  private TextView label(LinearLayout parent,String value,int size,int color,boolean bold){
    TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(ui.readable(color));
    if(bold)t.setTypeface(null,android.graphics.Typeface.BOLD);
    parent.addView(t);return t;
  }
  private void action(LinearLayout parent,String value,Runnable task){
    Button b=new Button(this);b.setText(value);styleButton(b,true);
    b.setOnClickListener(v->task.run());
    parent.addView(b,actionParams());
  }
  private void render(){
    monitoringStatusPanel=null;
    displayedMonitoringState=null;
    layout=createScreen("main:"+page,"settings".equals(page)?S.s(R.string.main_052):
      "strict".equals(page)?S.s(R.string.main_053):"newapps".equals(page)?S.s(R.string.main_054):getString(R.string.app_name),
      !"home".equals(page),page);
    if("settings".equals(page)){renderSettings();return;}
    if("strict".equals(page)){renderStrict();return;}
    if("newapps".equals(page)){renderNewApps();return;}
    LinearLayout hero=card(Color.rgb(26,47,76));
    label(hero,S.s(R.string.main_055),23,Color.WHITE,true);
    addMonitoringStatus(hero,true);
    label(hero,settingsLocked()?S.s(R.string.main_056):S.s(R.string.main_057),
      14,Color.rgb(199,218,237),false);
    LinearLayout summary=card(ui.surface);
    int active=0;for(String id:GroupRules.ids(prefs))if(GroupRules.enabled(prefs,id))active++;
    label(summary,S.s(R.string.main_058),18,ui.text,true);
    TextView groups=label(summary,S.f(R.string.active_groups,active,GroupRules.ids(prefs).size()),16,ui.text,true);
    groups.setPadding(0,d(12),0,d(8));
    action(summary,S.s(R.string.main_060),()->navigate("groups"));

    boolean strict=GroupRules.strict(prefs);
    LinearLayout strictCard=card(ui.surface);
    label(strictCard,S.s(R.string.main_061),18,ui.text,true);
    TextView strictState=label(strictCard,strict?S.s(R.string.main_062):S.s(R.string.main_063),16,
      strict?ui.success:ui.muted,true);
    strictState.setPadding(0,d(10),0,d(6));
    if(strict)bindStrictCountdown(label(strictCard,"",14,ui.muted,false));
    if(strict)label(strictCard,S.s(R.string.main_064),14,ui.muted,false);
    action(strictCard,S.s(R.string.main_065),()->showPage("strict"));

    boolean newAppsBlocked=NewAppRules.enabled(prefs);
    LinearLayout appsCard=card(ui.surface);
    label(appsCard,S.s(R.string.main_066),18,ui.text,true);
    TextView appsState=label(appsCard,newAppsBlocked?S.s(R.string.main_067):S.s(R.string.main_068),16,
      newAppsBlocked?ui.success:ui.muted,true);
    appsState.setPadding(0,d(10),0,d(6));
    label(appsCard,S.s(R.string.main_069),14,ui.muted,false);
    action(appsCard,S.s(R.string.main_070),()->showPage("newapps"));
  }

  private void renderStrict(){
    boolean active=GroupRules.strict(prefs);
    LinearLayout status=card(ui.surface);
    label(status,active?S.s(R.string.main_071):S.s(R.string.main_072),20,
      active?ui.success:ui.text,true);
    TextView description=label(status,active?S.s(R.string.main_073):
      S.s(R.string.main_074),14,ui.muted,false);
    description.setPadding(0,d(12),0,d(16));description.setLineSpacing(d(4),1);
    TextView pip=label(status,active?S.s(R.string.main_075):
      S.s(R.string.main_076),15,active?ui.danger:ui.muted,true);
    pip.setPadding(0,0,0,d(8));
    TextView pipHelp=label(status,
      S.s(R.string.main_077),
      14,ui.muted,false);
    pipHelp.setPadding(0,0,0,d(16));pipHelp.setLineSpacing(d(3),1);
    if(active){
      long remaining=GroupRules.strictRemainingMs(prefs);
      label(status,remaining<0?S.s(R.string.main_078):S.s(R.string.main_079),14,ui.muted,true);
      TextView countdown=label(status,"",remaining<0?16:28,ui.text,true);
      countdown.setPadding(0,d(8),0,d(18));bindStrictCountdown(countdown,true);
      long duration=prefs.getLong("strict_duration_elapsed",0);
      if(remaining>=0&&duration>0)bindStrictRemainingBar(status,duration);
      long until=GroupRules.strictUntil(prefs);
      if(until>0){
        label(status,S.f(R.string.strict_until,
          new SimpleDateFormat(S.s(R.string.main_081),S.locale()).format(new Date(until))),
          15,ui.text,false);
      }
      TextView note=label(status,S.s(R.string.main_082),
        14,ui.muted,false);
      note.setPadding(0,d(12),0,0);note.setLineSpacing(d(4),1);
    }else{
      TextView note=label(status,S.s(R.string.main_083),
        14,ui.muted,false);note.setPadding(0,0,0,d(12));
      if(settingsLocked())label(status,S.s(R.string.main_084),14,ui.muted,false);
      else action(status,S.s(R.string.main_085),()->startActivity(
        new Intent(this,GroupActivity.class).putExtra("strict_settings",true)));
    }
    LinearLayout allowed=card(ui.surface);
    label(allowed,S.s(R.string.main_086),18,ui.success,true);
    TextView yes=label(allowed,S.s(R.string.main_087),15,ui.text,false);
    yes.setPadding(0,d(12),0,0);yes.setLineSpacing(d(8),1);
    LinearLayout restricted=card(ui.surface);
    label(restricted,S.s(R.string.main_088),18,ui.danger,true);
    TextView no=label(restricted,S.s(R.string.main_089),
      15,ui.text,false);
    no.setPadding(0,d(12),0,0);no.setLineSpacing(d(8),1);
  }
  /** Dedicated tab keeps policy explanations and controls out of the home summary. */
  private void renderNewApps(){
    boolean blocked=NewAppRules.enabled(prefs);
    LinearLayout panel=card(ui.surface);
    label(panel,S.s(R.string.main_090),19,ui.text,true);
    TextView state=label(panel,blocked?S.s(R.string.main_091):S.s(R.string.main_092),
      16,blocked?ui.success:ui.muted,true);
    state.setPadding(0,d(10),0,d(8));
    TextView description=label(panel,
      S.s(R.string.main_093),
      14,ui.muted,false);
    description.setLineSpacing(d(3),1);description.setPadding(0,0,0,d(8));
    TextView details=label(panel,
      S.s(R.string.main_094),
      14,ui.muted,false);
    details.setLineSpacing(d(3),1);details.setPadding(0,0,0,d(12));
    if(blocked&&(GroupRules.strict(prefs)||settingsLocked()))
      label(panel,settingsLocked()?S.s(R.string.main_095):
        S.s(R.string.main_096),13,ui.muted,false);
    else action(panel,blocked?S.s(R.string.main_097):S.s(R.string.main_098),this::toggleNewApps);
  }
  private void toggleNewApps(){
    boolean active=NewAppRules.enabled(prefs);
    new AlertDialog.Builder(this)
      .setTitle(active?S.s(R.string.main_099):S.s(R.string.main_100))
      .setMessage(active?S.s(R.string.main_101):
        S.s(R.string.new_apps_confirm))
      .setNegativeButton(S.s(R.string.main_005),null)
      .setPositiveButton(active?S.s(R.string.main_104):S.s(R.string.main_105),(dialog,which)->{
        boolean ok=active?NewAppRules.disable(prefs):NewAppGuard.enable(this,prefs);
        render();
        if(!ok)new AlertDialog.Builder(this).setMessage(
          active?S.s(R.string.main_106):S.s(R.string.main_107))
          .setPositiveButton("OK",null).show();
      }).show();
  }
  private void chooseCompatibilityTargets(){
    java.util.Set<String> selected=AccessibilityCompatibility.targets(this);
    java.util.TreeMap<String,String> apps=new java.util.TreeMap<>();
    Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    for(ResolveInfo item:getPackageManager().queryIntentActivities(launcher,0)){
      String pkg=item.activityInfo.packageName;
      if(AccessibilityCompatibility.allowedTarget(this,pkg)||selected.contains(pkg)){
        String name=item.loadLabel(getPackageManager()).toString();
        apps.put(name+" · "+pkg,pkg);
      }
    }
    String[] names=apps.keySet().toArray(new String[0]);
    String[] packages=apps.values().toArray(new String[0]);
    boolean[] checked=new boolean[packages.length];
    for(int i=0;i<packages.length;i++)checked[i]=selected.contains(packages[i]);
    new AlertDialog.Builder(this).setTitle(S.s(R.string.main_108))
      .setMultiChoiceItems(names,checked,(dialog,index,value)->{
        if(value)selected.add(packages[index]);else selected.remove(packages[index]);
      })
      .setPositiveButton(S.s(R.string.main_029),(dialog,which)->{
        if(!AccessibilityCompatibility.setTargets(this,selected))
          new AlertDialog.Builder(this).setMessage(S.s(R.string.main_109)).setPositiveButton("OK",null).show();
        render();
      }).setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private void renderSettings(){
    LinearLayout payment=card(ui.surface);
    label(payment,S.s(R.string.main_110),18,ui.text,true);
    label(payment,AccessibilityCompatibility.enabled(this)?S.s(R.string.main_111):S.s(R.string.main_112),
      16,ui.text,true).setPadding(0,d(10),0,d(8));
    label(payment,S.s(R.string.main_113),
      14,ui.muted,false).setPadding(0,0,0,d(10));
    label(payment,S.f(R.string.target_count,AccessibilityCompatibility.targets(this).size()),14,ui.muted,false);
    action(payment,S.s(R.string.main_115),this::chooseCompatibilityTargets);
    if(AccessibilityCompatibility.enabled(this))
      action(payment,S.s(R.string.main_116),()->startActivity(new Intent(this,CompatibilityLaunchActivity.class)));
    action(payment,AccessibilityCompatibility.enabled(this)?S.s(R.string.main_117):S.s(R.string.main_118),()->{
      boolean value=!AccessibilityCompatibility.enabled(this);
      if(value&&!AccessibilityCompatibility.ready(this)){
        showCompatibilityPermissions();
      }else if(value){
        new AlertDialog.Builder(this).setTitle(S.s(R.string.main_119))
          .setMessage(S.s(R.string.main_120))
          .setPositiveButton(S.s(R.string.main_105),(dialog,which)->{AccessibilityCompatibility.setEnabled(this,true);render();})
          .setNegativeButton(S.s(R.string.main_005),null).show();
      }else{AccessibilityCompatibility.setEnabled(this,false);render();}
    });
    LinearLayout appearance=card(ui.surface);
    label(appearance,S.s(R.string.main_121),19,ui.text,true);
    TextView explanation=label(appearance,S.s(R.string.main_122),13,ui.muted,false);
    explanation.setPadding(0,d(8),0,d(12));
    action(appearance,S.f(R.string.theme_button,themeLabel()),this::chooseTheme);
    LinearLayout language=card(ui.surface);
    label(language,S.s(R.string.language_card_title),19,ui.text,true);
    TextView languageHelp=label(language,S.s(R.string.language_card_help),13,ui.muted,false);
    languageHelp.setPadding(0,d(8),0,d(12));
    action(language,S.f(R.string.language_button,AppLanguage.label(AppLanguage.choice(this))),this::chooseLanguage);
    LinearLayout cooldown=card(ui.surface);
    label(cooldown,S.s(R.string.main_124),19,ui.text,true);
    TextView cooldownHelp=label(cooldown,
      S.s(R.string.main_125),
      13,ui.muted,false);
    cooldownHelp.setPadding(0,d(8),0,d(12));
    Button duration=new Button(this);
    duration.setText(S.f(R.string.cooldown_button,CooldownPolicy.label(CooldownSettings.seconds(prefs))));
    styleButton(duration,true);
    duration.setEnabled(!CooldownSettings.locked(prefs));
    duration.setOnClickListener(v->chooseCooldownSeconds());
    cooldown.addView(duration,actionParams());
    if(GroupRules.strict(prefs)){
      label(cooldown,S.s(R.string.main_127),13,ui.muted,false);
      bindStrictCountdown(label(cooldown,"",13,ui.muted,false));
    }else if(settingsLocked())
      label(cooldown,S.s(R.string.main_128),13,ui.muted,false);
    LinearLayout rules=card(ui.surface);
    label(rules,S.s(R.string.main_129),19,ui.text,true);
    action(rules,S.s(R.string.main_130),()->navigate("groups"));
    if(GroupRules.strict(prefs))bindStrictCountdown(label(rules,"",14,ui.danger,false));
    action(rules,S.s(R.string.main_065),()->showPage("strict"));
    if(!settingsLocked()){
      action(rules,S.s(R.string.main_131),()->startActivity(new Intent(this,GroupActivity.class).putExtra("edit_domains",GroupRules.DEFAULT)));
      action(rules,S.s(R.string.main_132),this::importDomainsDialog);
    }
    if(settingsLocked())label(rules,S.s(R.string.main_133),13,ui.muted,false);
    LinearLayout monitoring=card(ui.surface);
    label(monitoring,S.s(R.string.main_134),19,ui.text,true);
    addMonitoringStatus(monitoring,false);
    TextView blocked=label(monitoring,S.f(R.string.blocked_total,prefs.getInt("blocked_total",0)),14,ui.muted,false);
    blocked.setPadding(0,0,0,d(12));
    LinearLayout help=card(ui.surface);label(help,S.s(R.string.main_137),19,ui.text,true);
    TextView detail=label(help,S.s(R.string.main_138)+
      S.s(R.string.main_139)+
      S.s(R.string.main_140)+
      S.s(R.string.main_141),14,ui.muted,false);
    detail.setPadding(0,d(12),0,0);detail.setLineSpacing(d(5),1);
    addText(S.s(R.string.main_142),13,ui.muted);
  }
}
