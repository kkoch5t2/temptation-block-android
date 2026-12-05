package jp.personal.entertainmentguard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.text.InputType;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Locale;
import java.util.Date;
import java.text.SimpleDateFormat;
import java.util.Calendar;

/** Manage mixed app/domain groups and their independent daily time allowance. */
public class GroupActivity extends GuardActivity {
  private SharedPreferences prefs;
  private LinearLayout layout;
  private String selectedGroup;
  private String groupQuery="",groupFilter="all";
  private final Map<String,LinearLayout> groupCards=new java.util.LinkedHashMap<>();
  private TextView groupCounter;
  private final Map<String,Button> filterButtons=new java.util.LinkedHashMap<>();
  private boolean locked(){return prefs.getBoolean("settings_locked",false);}
  private int d(int dp){return (int)(dp*getResources().getDisplayMetrics().density);}
  private android.graphics.drawable.GradientDrawable cardShape(){
    android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
    bg.setColor(ui.surface);bg.setCornerRadius(d(18));return bg;
  }
  private TextView text(LinearLayout target,String label,int size,int color){
    TextView t=new TextView(this);
    t.setText(label);t.setTextSize(size);t.setTextColor(ui.readable(color));
    t.setPadding(d(3),d(8),d(3),d(8));
    target.addView(t);
    return t;
  }
  private void action(LinearLayout target,String label,Runnable onClick){
    Button b=new Button(this);b.setText(label);
    styleButton(b,true);
    b.setOnClickListener(v->{
      if(locked()){notice(S.s(R.string.group_001));return;}
      onClick.run();
    });
    target.addView(b,actionParams());
  }
  private void notice(String msg){
    new AlertDialog.Builder(this).setMessage(msg).setPositiveButton("OK",null).show();
  }
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    prefs=getSharedPreferences("guard",MODE_PRIVATE);
    GroupRules.ensure(prefs);
    selectedGroup=state!=null?state.getString("selected_group"):getIntent().getStringExtra("group_id");
    if(state!=null){groupQuery=state.getString("group_query","");groupFilter=state.getString("group_filter","all");}
    render();
    if(state==null&&getIntent().getBooleanExtra("create_group",false)&&!locked())editGroup(null);
    if(state==null&&getIntent().getStringExtra("edit_domains")!=null&&!locked()){
      selectedGroup=getIntent().getStringExtra("edit_domains");render();manageDomains(selectedGroup);
    }
    if(state==null&&getIntent().getBooleanExtra("strict_settings",false)){
      if(GroupRules.strict(prefs))notice(strictStatus()+S.s(R.string.group_002));
      else if(!locked())confirmStrictMode();
    }
  }
  @Override protected void onResume(){super.onResume();render();}
  @Override protected void onStrictModeEnded(){render();}
  @Override protected void onSaveInstanceState(Bundle state){
    super.onSaveInstanceState(state);state.putString("selected_group",selectedGroup);
    state.putString("group_query",groupQuery);state.putString("group_filter",groupFilter);
  }
  @Override public void onBackPressed(){
    if(selectedGroup!=null){selectedGroup=null;render();}else super.onBackPressed();
  }
  void showGroupList(){
    resetScrollFor("groups:list");selectedGroup=null;render();
  }
  private void openGroup(String id){selectedGroup=id;render();}
  private void memberButton(LinearLayout row,String id,String kind,int count){
    Button b=new Button(this);b.setAllCaps(false);b.setTextSize(13);
    b.setText(S.f(R.string.group_member_button,kind.equals("app")?S.s(R.string.group_003):S.s(R.string.group_004),S.p(R.plurals.count_items,count,count)));
    styleButton(b,true);
    b.setMinHeight(d(64));b.setOnClickListener(v->showMembers(id,kind));
    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
    lp.setMargins(d(4),0,d(4),0);row.addView(b,lp);
  }
  private void showMembers(String id,String kind){
    List<String> members=new ArrayList<>();
    String prefix="group."+kind+".";
    for(Map.Entry<String,?> e:new TreeMap<>(prefs.getAll()).entrySet()){
      if(!e.getKey().startsWith(prefix)||!id.equals(e.getValue()))continue;
      String value=e.getKey().substring(prefix.length());
      if(kind.equals("app")){
        try{
          CharSequence name=getPackageManager().getApplicationLabel(
            getPackageManager().getApplicationInfo(value,0));
          value=name.toString();
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){
          value+=S.s(R.string.group_005);
        }
      }
      members.add(value);
    }
    String type=kind.equals("app")?S.s(R.string.group_006):S.s(R.string.group_007);
    searchableMembers(S.f(R.string.group_members_title,GroupRules.name(prefs,id),type),members,locked()?null:()->{
      if(locked())return;
      if(kind.equals("app"))chooseApps(id);
      else if(kind.equals("domain"))manageDomains(id);
    });
  }
  private String today(){return GroupRules.today(prefs);}
  private void applyGroupFilters(){
    String query=groupQuery.trim().toLowerCase(Locale.ROOT);int visible=0;
    for(Map.Entry<String,LinearLayout> entry:groupCards.entrySet()){
      String id=entry.getKey();boolean active=GroupRules.enabled(prefs,id);
      boolean match=GroupRules.name(prefs,id).toLowerCase(Locale.ROOT).contains(query)
        &&("all".equals(groupFilter)||"active".equals(groupFilter)&&active||"paused".equals(groupFilter)&&!active);
      entry.getValue().setVisibility(match?android.view.View.VISIBLE:android.view.View.GONE);
      if(match)visible++;
    }
    if(groupCounter!=null)groupCounter.setText(visible==0?S.s(R.string.group_008):S.p(R.plurals.count_groups,visible,visible));
    for(Map.Entry<String,Button> entry:filterButtons.entrySet()){
      styleButton(entry.getValue(),entry.getKey().equals(groupFilter));
      entry.getValue().setSelected(entry.getKey().equals(groupFilter));
    }
  }
  private android.widget.Switch groupStateSwitch(String id,boolean active){
    android.widget.Switch control=new android.widget.Switch(this);
    boolean allowed=!locked()&&!(active&&GroupRules.strict(prefs));
    control.setText(active?S.s(R.string.group_010):S.s(R.string.group_011));control.setTextSize(14);
    control.setTextColor(allowed?ui.text:ui.muted);
    control.setChecked(active);control.setEnabled(allowed);
    control.setMinHeight(d(48));control.setSwitchPadding(d(10));control.setPadding(d(12),0,0,0);
    control.setThumbTintList(new android.content.res.ColorStateList(
      new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
      new int[]{ui.success,ui.muted}));
    control.setTrackTintList(new android.content.res.ColorStateList(
      new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
      new int[]{(ui.success&0x00ffffff)|0x55000000,ui.border}));
    String reason=locked()?S.s(R.string.group_012):!allowed?S.s(R.string.group_013):"";
    String state=active?S.s(R.string.group_010):S.s(R.string.group_011);
    control.setContentDescription(reason.isEmpty()?S.f(R.string.group_desc,state):S.f(R.string.group_desc_reason,state,reason));
    if(!reason.isEmpty())control.setTooltipText(reason);
    final boolean[] restoring={false};
    control.setOnCheckedChangeListener((button,checked)->{
      if(restoring[0]||checked==active)return;
      restoring[0]=true;control.setChecked(active);restoring[0]=false;
      if(locked()){notice(S.s(R.string.group_001));return;}
      toggleGroup(id,checked);
    });
    return control;
  }
  private void render(){
    if(selectedGroup!=null&&!GroupRules.ids(prefs).contains(selectedGroup))selectedGroup=null;
    layout=createScreen("groups:"+(selectedGroup==null?"list":selectedGroup),
      selectedGroup==null?S.s(R.string.group_015):groupTitle(selectedGroup),true,"groups");
    groupCards.clear();filterButtons.clear();groupCounter=null;
    if(locked())text(layout,S.s(R.string.group_016),13,ui.muted);
    else if(GroupRules.strict(prefs)){
      bindStrictCountdown(text(layout,"",13,ui.danger));
    }
    if(selectedGroup==null){
      text(layout,S.s(R.string.group_017),14,ui.muted);
      EditText query=searchBox(layout,S.s(R.string.group_018));query.setText(groupQuery);
      LinearLayout filters=new LinearLayout(this);
      String[] ids={"all","active","paused"},labels={S.s(R.string.group_019),S.s(R.string.group_010),S.s(R.string.group_011)};
      for(int i=0;i<ids.length;i++){
        final String filter=ids[i];Button b=new Button(this);b.setText(labels[i]);
        styleButton(b,filter.equals(groupFilter));b.setOnClickListener(v->{groupFilter=filter;applyGroupFilters();});
        LinearLayout.LayoutParams filterParams=new LinearLayout.LayoutParams(0,-2,1);
        filterParams.setMargins(d(3),0,d(3),0);filters.addView(b,filterParams);filterButtons.put(filter,b);
      }
      layout.addView(filters);
      LinearLayout listHeader=new LinearLayout(this);
      listHeader.setGravity(android.view.Gravity.CENTER_VERTICAL);
      LinearLayout.LayoutParams headerParams=new LinearLayout.LayoutParams(-1,-2);
      headerParams.setMargins(0,d(12),0,d(4));layout.addView(listHeader,headerParams);
      groupCounter=text(listHeader,"",13,ui.muted);
      groupCounter.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
      if(!locked()){
        Button create=new Button(this);create.setText(S.s(R.string.group_020));styleButton(create,true);
        create.setOnClickListener(v->editGroup(null));
        LinearLayout.LayoutParams createParams=new LinearLayout.LayoutParams(-2,-2);
        createParams.setMargins(d(12),d(4),0,d(4));listHeader.addView(create,createParams);
      }
      query.addTextChangedListener(new android.text.TextWatcher(){
        public void beforeTextChanged(CharSequence value,int start,int count,int after){}
        public void onTextChanged(CharSequence value,int start,int before,int count){
          groupQuery=value.toString();applyGroupFilters();
        }
        public void afterTextChanged(android.text.Editable value){}
      });
    }
    for(String id:GroupRules.ids(prefs)){
      if(selectedGroup!=null&&!selectedGroup.equals(id))continue;
      LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
      card.setPadding(d(18),d(14),d(18),d(18));card.setBackground(cardShape());card.setElevation(d(1));
      LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
      lp.setMargins(0,d(6),0,d(8));layout.addView(card,lp);
      String name=GroupRules.name(prefs,id);boolean deny=GroupRules.mode(prefs,id)==GroupRules.BLOCK;
      boolean active=GroupRules.enabled(prefs,id);long total=GroupRules.todayUsed(prefs,id,today());
      long budget=GroupRules.minutes(prefs,id)*60000L;
      LinearLayout titleRow=new LinearLayout(this);titleRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
      card.addView(titleRow,new LinearLayout.LayoutParams(-1,-2));
      TextView nameText=text(titleRow,selectedGroup==null?groupTitle(id):S.s(R.string.group_021),19,ui.text);
      nameText.setTypeface(null,android.graphics.Typeface.BOLD);
      nameText.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
      titleRow.addView(groupStateSwitch(id,active),new LinearLayout.LayoutParams(-2,-2));
      TextView mode=text(card,!active?S.s(R.string.group_022):deny?S.s(R.string.group_023):
        S.f(R.string.group_total_minutes,GroupRules.minutes(prefs,id)),14,!active?ui.muted:deny?ui.danger:ui.success);
      addStatusIcon(mode,active,deny);
      if(active&&!deny){
        TextView remaining=text(card,S.f(R.string.remaining_label,UsageLimit.formatRemaining(budget,total)),23,ui.text);
        remaining.setTypeface(null,android.graphics.Typeface.BOLD);
        long left=Math.max(0,budget-Math.max(0,total));
        remainingBar(card,left,budget);
        text(card,S.f(R.string.remaining_percent,DurationFormat.remainingPercent(left,budget)),12,ui.muted);
      }
      int[] counts=countMembers(id);
      if(selectedGroup==null){
        groupCards.put(id,card);
        text(card,S.f(R.string.group_counts,counts[0],counts[1]),12,ui.muted);
        text(card,S.s(R.string.group_028),14,ui.accent);
        card.setClickable(true);card.setFocusable(true);card.setOnClickListener(v->openGroup(id));
        card.setForeground(new android.graphics.drawable.RippleDrawable(
          android.content.res.ColorStateList.valueOf(ui.border),null,rounded(android.graphics.Color.WHITE,18)));
      }else{
        TextView membersTitle=text(card,S.s(R.string.group_029),16,ui.text);
        membersTitle.setPadding(d(3),d(20),d(3),d(10));
        LinearLayout members=new LinearLayout(this);LinearLayout.LayoutParams memberParams=new LinearLayout.LayoutParams(-1,-2);
        memberParams.setMargins(0,d(4),0,d(8));card.addView(members,memberParams);
        memberButton(members,id,"app",counts[0]);memberButton(members,id,"domain",counts[1]);
        if(GroupRules.DEFAULT.equals(id))
          text(card,S.s(R.string.group_030),12,ui.muted);
        if(!locked()){
          TextView editTitle=text(card,S.s(R.string.group_031),16,ui.text);
          editTitle.setPadding(d(3),d(20),d(3),d(10));
          action(card,S.s(R.string.group_032),()->renameGroup(id));
          action(card,S.f(R.string.group_policy_button,deny?S.s(R.string.group_023):S.s(R.string.group_034)),()->choosePolicy(id,GroupRules.name(prefs,id)));
          if(!deny)action(card,S.f(R.string.group_time_button,GroupRules.minutes(prefs,id)),()->
            chooseMinutes(id,GroupRules.name(prefs,id)));
          if(!GroupRules.DEFAULT.equals(id)&&!GroupRules.strict(prefs)){
            Button remove=new Button(this);remove.setText(S.s(R.string.group_036));styleButton(remove,false);
            remove.setTextColor(ui.danger);remove.setOnClickListener(v->deleteGroup(id));
            LinearLayout.LayoutParams removeParams=actionParams();removeParams.topMargin=d(16);
            card.addView(remove,removeParams);
          }
        }
        Button emoji=new Button(this);emoji.setText(S.s(R.string.group_037));styleButton(emoji,false);
        emoji.setOnClickListener(v->chooseGroupEmoji(id,this::render));card.addView(emoji,actionParams());
      }
    }
    if(selectedGroup==null)applyGroupFilters();
  }
  private void showFieldError(TextView error,String message){
    error.setText(message);error.setVisibility(android.view.View.VISIBLE);
  }
  private void renameGroup(String id){
    if(locked())return;
    LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(d(20),d(8),d(20),d(8));
    EditText input=new EditText(this);input.setSingleLine(true);input.setText(GroupRules.name(prefs,id));
    input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
    panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
    TextView error=text(panel,"",13,ui.danger);error.setVisibility(android.view.View.GONE);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(S.s(R.string.group_032)).setView(panel)
      .setPositiveButton(S.s(R.string.main_029),null).setNegativeButton(S.s(R.string.main_005),null).create();
    dialog.setOnDismissListener(d->hideKeyboard());dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      if(locked())return;String value=input.getText().toString().trim();
      if(value.isEmpty()||value.length()>40){showFieldError(error,S.s(R.string.group_038));return;}
      if(GroupRules.configure(prefs,id,value,GroupRules.mode(prefs,id),GroupRules.minutes(prefs,id))){
        dialog.dismiss();render();
      }else showFieldError(error,S.s(R.string.group_039));
    });
  }
  private void confirmStrictMode(){
    if(GroupRules.strict(prefs)||locked())return;
    LinearLayout panel=new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(d(20),d(10),d(20),d(14));
    text(panel,S.s(R.string.group_040),
      15,Color.rgb(70,80,95));
    EditText count=new EditText(this);
    count.setHint(S.s(R.string.group_041));
    count.setText("7");
    count.setSelectAllOnFocus(true);
    count.setInputType(InputType.TYPE_CLASS_NUMBER);
    count.setSingleLine(true);
    panel.addView(count,new LinearLayout.LayoutParams(-1,-2));
    text(panel,S.s(R.string.group_042),
      13,Color.rgb(90,98,112));
    Button hours=policyButton(panel,S.s(R.string.group_043),Color.rgb(29,113,101));
    Button days=policyButton(panel,S.s(R.string.group_044),Color.rgb(41,86,151));
    Button years=policyButton(panel,S.s(R.string.group_045),Color.rgb(112,69,144));
    text(panel,S.s(R.string.group_046),
      13,Color.rgb(120,76,60));
    AlertDialog dialog=new AlertDialog.Builder(this)
      .setTitle(S.s(R.string.group_047))
      .setView(panel)
      .setNegativeButton(S.s(R.string.main_005),null)
      .create();
    hours.setOnClickListener(v->chooseStrictTime(count,Calendar.HOUR_OF_DAY,R.plurals.span_hours,dialog));
    days.setOnClickListener(v->chooseStrictTime(count,Calendar.DAY_OF_YEAR,R.plurals.span_days,dialog));
    years.setOnClickListener(v->chooseStrictTime(count,Calendar.YEAR,R.plurals.span_years,dialog));
    dialog.show();
  }
  private void chooseStrictTime(EditText entry,int field,int unitPlural,AlertDialog dialog){
    int n;
    try{n=Integer.parseInt(entry.getText().toString().trim());}
    catch(NumberFormatException e){notice(S.s(R.string.group_051));return;}
    if(n<1||n>999){notice(S.s(R.string.group_051));return;}
    Calendar cal=Calendar.getInstance();
    cal.add(field,n);
    long until=cal.getTimeInMillis();
    // Fix the interval when the user chooses a unit; subsequent wall-clock edits
    // during confirmation cannot shorten the lock.
    long duration=until-System.currentTimeMillis();
    if(duration<=0){notice(S.s(R.string.group_052));return;}
    String date=new SimpleDateFormat(S.s(R.string.group_053),S.locale()).format(cal.getTime());
    String span=S.p(unitPlural,n,n);
    dialog.dismiss();
    new AlertDialog.Builder(this)
      .setTitle(S.f(R.string.strict_confirm_title,span))
      .setMessage(S.f(R.string.strict_confirm_message,date))
      .setNegativeButton(S.s(R.string.group_060),null)
      .setPositiveButton(S.s(R.string.group_061),(d,w)->
        new AlertDialog.Builder(this)
          .setTitle(S.s(R.string.group_062))
          .setMessage(S.f(R.string.strict_final_message,span,date))
          .setNegativeButton(S.s(R.string.main_005),null)
          .setPositiveButton(S.s(R.string.group_066),(d2,w2)->{
            if(!locked()&&!GroupRules.strict(prefs) &&
                GroupRules.enableStrictForDuration(prefs,duration,until,span))navigate("strict");
            else notice(S.s(R.string.group_067));
          }).show()
      ).show();
  }
  private void toggleGroup(String id,boolean active){
    if(locked()){notice(S.s(R.string.group_001));return;}
    if(GroupRules.strict(prefs) && !active){
      notice(S.s(R.string.group_068));return;
    }
    if(!active){
      new AlertDialog.Builder(this)
        .setTitle(S.s(R.string.group_069))
        .setMessage(S.f(R.string.group_disable_message,GroupRules.name(prefs,id)))
        .setNegativeButton(S.s(R.string.main_005),null)
        .setPositiveButton(S.s(R.string.group_071),(dialog,which)->{
          if(locked()){notice(S.s(R.string.group_001));return;}
          if(GroupRules.setEnabled(prefs,id,false))render();
          else notice(S.s(R.string.group_072));
        }).show();
      return;
    }
    if(GroupRules.setEnabled(prefs,id,true))render();
    else notice(S.s(R.string.group_072));
  }
  private int[] countMembers(String id){
    int[] r={0,0};
    for(Map.Entry<String,?> e:prefs.getAll().entrySet()){
      if(e.getKey().startsWith("group.app.") && id.equals(e.getValue()))r[0]++;
      if(e.getKey().startsWith("group.domain.") && id.equals(e.getValue()))r[1]++;
    }
    return r;
  }
  private void actionSummary(LinearLayout card,String id){
    StringBuilder out=new StringBuilder();
    for(Map.Entry<String,?> e:new TreeMap<>(prefs.getAll()).entrySet()){
      if(id.equals(e.getValue())&&(e.getKey().startsWith("group.app.")||e.getKey().startsWith("group.domain."))){
        out.append(e.getKey().substring(e.getKey().indexOf('.',6)+1)).append("\n");
      }
    }
    if(out.length()>0)text(card,out.toString(),13,Color.GRAY);
  }
  private void editGroup(String id){
    if(locked())return;
    if(id!=null){renameGroup(id);return;}
    LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(d(20),d(8),d(20),d(8));
    EditText name=new EditText(this);name.setSingleLine(true);name.setHint(S.s(R.string.group_073));
    name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
    panel.addView(name,new LinearLayout.LayoutParams(-1,-2));
    TextView error=text(panel,"",13,ui.danger);error.setVisibility(android.view.View.GONE);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(S.s(R.string.group_074))
      .setView(panel).setNegativeButton(S.s(R.string.main_005),null).setPositiveButton(S.s(R.string.group_061),null).create();
    dialog.setOnDismissListener(d->hideKeyboard());dialog.show();
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      if(locked())return;String value=name.getText().toString().trim();
      if(value.isEmpty()){showFieldError(error,S.s(R.string.group_075));return;}
      dialog.dismiss();choosePolicy(null,value);
    });
  }
  /** Regular, full-width buttons instead of radio-style single-choice rows. */
  private Button policyButton(LinearLayout panel,String title,int tint){
    Button b=new Button(this);
    b.setAllCaps(false);
    b.setText(title);
    b.setTextSize(18);
    b.setTextColor(Color.WHITE);
    b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(tint));
    b.setMinHeight(d(64));
    b.setPadding(d(12),d(10),d(12),d(10));
    LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
    params.setMargins(0,d(10),0,d(3));
    panel.addView(b,params);
    return b;
  }
  private void choosePolicy(String id,String label){
    LinearLayout panel=new LinearLayout(this);
    panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(d(20),d(8),d(20),d(12));
    text(panel,S.s(R.string.group_076),
      15,Color.rgb(76,85,98));
    Button timed=policyButton(panel,S.s(R.string.group_077),
      Color.rgb(29,113,101));
    text(panel,S.s(R.string.group_078),
      14,Color.rgb(84,93,106));
    Button deny=policyButton(panel,S.s(R.string.group_079),
      Color.rgb(155,60,55));
    text(panel,S.s(R.string.group_080),
      14,Color.rgb(84,93,106));
    AlertDialog dialog=new AlertDialog.Builder(this)
      .setTitle(S.f(R.string.group_policy_title,label))
      .setView(panel)
      .setNegativeButton(S.s(R.string.main_005),null)
      .create();
    timed.setOnClickListener(v->{
      dialog.dismiss();
      if(!locked())chooseMinutes(id,label);
    });
    deny.setOnClickListener(v->{
      dialog.dismiss();
      if(!locked())saveGroup(id,label,GroupRules.BLOCK,10);
    });
    if(id!=null&&GroupRules.strict(prefs)&&GroupRules.mode(prefs,id)==GroupRules.BLOCK){
      timed.setEnabled(false);timed.setAlpha(0.45f);
      text(panel,S.s(R.string.group_082),13,ui.muted);
    }
    dialog.show();
  }
  private void chooseMinutes(String id,String label){
    int[] all={1,3,5,10,15,20,30,45,60,90,120,180,240};
    List<Integer> choices=new ArrayList<>();
    boolean strict=GroupRules.strict(prefs)&&id!=null;
    for(int value:all)if(!strict||value<=GroupRules.minutes(prefs,id))choices.add(value);
    String[] options=new String[choices.size()];
    for(int i=0;i<choices.size();i++)options[i]=S.f(R.string.choice_total,choices.get(i));
    new AlertDialog.Builder(this).setTitle(strict?S.s(R.string.group_084):S.s(R.string.group_085))
      .setItems(options,(dlg,which)->saveGroup(id,label,GroupRules.DAILY,choices.get(which)))
      .setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private void saveGroup(String id,String name,int mode,int minutes){
    if(locked())return;
    boolean saved;
    if(id==null){
      String created=GroupRules.create(prefs,name,mode,minutes);saved=created!=null;
      if(saved)selectedGroup=created;
    }else{
      saved=GroupRules.configure(prefs,id,name,mode,minutes);
    }
    if(saved)render();
    else notice(S.s(R.string.group_086));
  }
  private void chooseApps(String id){
    Intent query=new Intent(Intent.ACTION_MAIN);
    query.addCategory(Intent.CATEGORY_LAUNCHER);
    List<ResolveInfo> installed=getPackageManager().queryIntentActivities(query,0);
    Map<String,String> choices=new TreeMap<>();
    for(ResolveInfo info:installed){
      if(info.activityInfo==null)continue;
      String pkg=info.activityInfo.packageName;
      if(pkg.equals(getPackageName())||pkg.equals("com.android.settings")
          ||pkg.equals("com.miui.home")||pkg.equals("com.google.android.dialer")
          ||pkg.equals("com.android.phone")||pkg.equals("com.google.android.apps.messaging"))
        continue;
      CharSequence l=info.loadLabel(getPackageManager());
      choices.put((l==null?pkg:l.toString())+" ["+pkg+"]",pkg);
    }
    List<String> labels=new ArrayList<>(choices.keySet());
    List<String> packages=new ArrayList<>();
    boolean[] selected=new boolean[labels.size()],original=new boolean[labels.size()];
    for(int i=0;i<labels.size();i++){
      String pkg=choices.get(labels.get(i));packages.add(pkg);
      boolean enabled=RestrictionTargets.app(prefs,pkg);
      selected[i]=enabled && id.equals(GroupRules.appGroup(prefs,pkg));
      original[i]=selected[i];
    }
    searchableApps(S.f(R.string.group_pick_apps,GroupRules.name(prefs,id)),labels,selected,()->{
      if(locked())return;
      int rejected=0;
      for(int i=0;i<selected.length;i++){
        if(selected[i]==original[i])continue;
        String pkg=packages.get(i);boolean ok;
        if(selected[i])ok=GroupRules.assignApp(prefs,id,pkg);
        else if(GroupRules.DEFAULT.equals(id))ok=GroupRules.disableApp(prefs,pkg);
        else ok=GroupRules.removeAppFromGroup(prefs,id,pkg);
        if(!ok)rejected++;
      }
      render();
      if(rejected>0)notice(S.f(R.string.group_rejected_changes,rejected));
    });
  }
  private void manageDomains(String id){
    if(locked())return;
    LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
    panel.setPadding(d(20),d(8),d(20),d(8));
    text(panel,S.s(R.string.group_090),14,ui.muted);
    EditText input=new EditText(this);input.setInputType(InputType.TYPE_CLASS_TEXT|
      InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    input.setHint("example.com\nhttps://example.org");input.setMinLines(3);
    panel.addView(input,new LinearLayout.LayoutParams(-1,-2));
    TextView error=text(panel,"",13,ui.danger);error.setVisibility(android.view.View.GONE);
    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(S.f(R.string.group_edit_sites,GroupRules.name(prefs,id)))
      .setView(panel).setPositiveButton(S.s(R.string.group_092),null)
      .setNeutralButton(S.s(R.string.group_093),(d,w)->removeDomainDialog(id)).setNegativeButton(S.s(R.string.main_005),null).create();
    dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
      if(locked())return;String raw=input.getText().toString();
      if(raw.length()>40000){showFieldError(error,S.s(R.string.group_094));return;}
      java.util.Set<String> hosts=new java.util.LinkedHashSet<>();int skipped=0;
      for(String value:raw.split("[,;\\s]+")){
        if(value.isEmpty())continue;String host=Classifier.host(value);
        if(host==null)skipped++;else hosts.add(host);
      }
      if(hosts.isEmpty()){showFieldError(error,S.s(R.string.group_095));return;}
      int added=0,rejected=0;
      for(String host:hosts){if(GroupRules.assignDomain(prefs,id,host))added++;else rejected++;}
      dialog.dismiss();render();
      notice(S.f(R.string.group_added_moved,added)+
        (skipped>0?S.f(R.string.import_skipped,skipped):"")+
        (rejected>0?S.f(R.string.import_rejected,rejected):""));
    });
  }
  private void removeDomainDialog(String id){
    List<String> names=new ArrayList<>();
    for(Map.Entry<String,?> e:new TreeMap<>(prefs.getAll()).entrySet()){
      if(e.getKey().startsWith("group.domain.")&&id.equals(e.getValue()))
        names.add(e.getKey().substring("group.domain.".length()));
    }
    if(names.isEmpty()){notice(S.s(R.string.group_098));return;}
    new AlertDialog.Builder(this).setTitle(S.s(R.string.group_099))
      .setItems(names.toArray(new String[0]),(dlg,which)->{
        String host=names.get(which);
        if(locked())return;
        new AlertDialog.Builder(this).setTitle(S.s(R.string.group_100))
          .setMessage(host+"\n\n"+(GroupRules.DEFAULT.equals(id)?
            S.s(R.string.group_101):
            S.s(R.string.group_102)))
          .setNegativeButton(S.s(R.string.main_005),null).setPositiveButton(S.s(R.string.group_093),(d,w)->{
            if(locked())return;
            boolean ok=GroupRules.DEFAULT.equals(id)?GroupRules.removeDomain(prefs,host):
              GroupRules.removeDomainFromGroup(prefs,id,host);
            if(ok)render();else notice(S.s(R.string.group_103));
          }).show();
      }).setNegativeButton(S.s(R.string.main_005),null).show();
  }
  private void deleteGroup(String id){
    new AlertDialog.Builder(this).setTitle(S.f(R.string.group_delete_title,GroupRules.name(prefs,id)))
      .setMessage(S.s(R.string.group_105))
      .setPositiveButton(S.s(R.string.group_106),(dlg,which)->{
        if(locked())return;
        if(GroupRules.delete(prefs,id))render();
        else notice(S.s(R.string.group_107));
      }).setNegativeButton(S.s(R.string.main_005),null).show();
  }
}
