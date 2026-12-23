package in.local.cards;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.provider.Telephony;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
 // The palette follows the phone's own colours on Android 12 and newer, so these
 // are set per draw rather than fixed. BRAND_INK is what sits on an accent fill, MINT the fill.
 int BRAND_INK=Color.rgb(20,45,53), MINT=Color.rgb(185,237,204);
 int INK,MUTED,BG,SURFACE,NOTICE,CORAL,SUCCESS,SELECTED,ON_SELECTED,REVIEW,ON_REVIEW,TAB_BG,TAB_BORDER;
 boolean darkMode,pendingSmsEnable;
 final Handler settingsHandler=new Handler(Looper.getMainLooper());
 final Map<EditText,Runnable> settingWrites=new LinkedHashMap<>();
 SharedPreferences p; Store store; LinearLayout root,body,nav; String tab="Overview"; boolean reviewOnly=false; LocalDate anchor=LocalDate.now(ZoneId.of("Asia/Kolkata"));
 // P and store belong to one card; g holds the device-wide capture and theme state.
 SharedPreferences g; CardBook.Card card; RewardPlan plan; int cardId; boolean device,registered;
 public static final String EXTRA_DEVICE="in.local.cards.DEVICE",EXTRA_RESTORE="in.local.cards.RESTORE",EXTRA_SETTINGS="in.local.cards.SETTINGS";
 /** A transaction id: the screen opens on Activity, in that row's period, with its editor showing. */
 public static final String EXTRA_TX="in.local.cards.TX";
 long openTx;
 boolean openRestore;
 List<Engine.Tx> drawRows;
 ScrollView scroll;
 Bundle scrollPositions=new Bundle();
 String renderedPage;
 boolean restoringScroll;
 final BroadcastReceiver changed=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(device||"Settings".equals(tab))return;draw();}};
 // The ledger screen, scoped to the card the home grid opened.
 static final String[] TABS={"Overview","Activity","Settings"};
 /** +1 when the next draw arrives from the right, -1 from the left, 0 when it does not move. */
 int slide;
 /** True until the screen's first draw, whose cards rise in; true during any draw that animates. */
 boolean entrance=true,animating,fade;
 @Override public void onCreate(Bundle b){g=Cards.global(this);
  device=getIntent()!=null&&getIntent().getBooleanExtra(EXTRA_DEVICE,false);
  card=device?null:Cards.card(this,getIntent()==null?0:getIntent().getIntExtra(Cards.EXTRA_CARD,0));
  if(card==null&&!device){super.onCreate(b);finish();return;}
  if(device){p=g;plan=RewardPlan.hsbcLivePlus();tab="Settings";}
  else{cardId=card.id;p=Cards.prefs(this,cardId);plan=Cards.plan(this,cardId);if(getIntent().getBooleanExtra(EXTRA_SETTINGS,false))tab="Settings";}
  CaptureStore.prepareEdition(this);darkMode=Palette.dark(this,g.getString("theme","system"));setTheme(darkMode?R.style.AppTheme_Dark:R.style.AppTheme_Light);super.onCreate(b);applyPalette();if(!device)store=new Store(this,card.database());styleSystemBars();if(b==null&&Build.VERSION.SDK_INT>=34)overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,R.anim.enter_forward,R.anim.exit_forward);if(b!=null){pendingSmsEnable=b.getBoolean("pendingSmsEnable",false);tab=b.getString("tab","Overview");anchor=LocalDate.parse(b.getString("anchor",anchor.toString()));reviewOnly=b.getBoolean("reviewOnly",false);Bundle saved=b.getBundle("scrollPositions");if(saved!=null)scrollPositions=saved;}
  // The card grid can send a new card straight into Restore backup.
  if(!device&&b==null&&getIntent().getBooleanExtra(EXTRA_RESTORE,false)){tab="Settings";openRestore=true;}
  // The Recent screen opens one transaction: show its period's Activity, then its editor.
  if(!device&&b==null){openTx=getIntent().getLongExtra(EXTRA_TX,0);Engine.Tx x=row(openTx);if(x!=null){tab="Activity";try{anchor=LocalDate.parse(x.date);}catch(RuntimeException ignored){}}else openTx=0;}}
 @SuppressWarnings("deprecation")
 void styleSystemBars(){
  if(Build.VERSION.SDK_INT<35){getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);}
  if(Build.VERSION.SDK_INT>=30){
   WindowInsetsController c=getWindow().getDecorView().getWindowInsetsController();
   if(c!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;c.setSystemBarsAppearance(darkMode?0:mask,mask);}
  }else getWindow().getDecorView().setSystemUiVisibility(darkMode?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }
 Engine.Tx row(long id){if(id<=0||store==null)return null;for(Engine.Tx x:store.all())if(x.id==id&&x.active)return x;return null;}
 @Override public void onSaveInstanceState(Bundle b){if(card==null&&!device){super.onSaveInstanceState(b);return;}flushSettings();rememberScroll();b.putBoolean("pendingSmsEnable",pendingSmsEnable);b.putString("tab",tab);b.putString("anchor",anchor.toString());b.putBoolean("reviewOnly",reviewOnly);b.putBundle("scrollPositions",new Bundle(scrollPositions));super.onSaveInstanceState(b);}
 @Override public void onResume(){super.onResume();
  // The card's name, plan or very existence can change while this screen is away.
  if(device){draw();return;}
  if(card==null)return;
  CardBook.Card current=Cards.book(this).get(cardId);
  if(current==null){finish();return;}
  card=current;plan=Cards.plan(this,cardId);
  IntentFilter f=new IntentFilter("in.local.cards.CHANGED");if(Build.VERSION.SDK_INT>=33)registerReceiver(changed,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changed,f);registered=true;draw();
  if(openRestore){openRestore=false;root.post(this::restore);}
  if(openTx>0){final Engine.Tx x=row(openTx);openTx=0;if(x!=null)root.post(()->{if(x.refund)refund(x);else edit(x);});}}
 @Override public void onPause(){flushSettings();if(card!=null){rememberScroll();HomeActivity.forget(cardId);}if(registered){unregisterReceiver(changed);registered=false;}super.onPause();}
 @Override public void onDestroy(){flushSettings();settingsHandler.removeCallbacksAndMessages(null);if(velocity!=null){velocity.recycle();velocity=null;}if(store!=null)store.close();super.onDestroy();}
 int themeColor(int attribute){android.util.TypedValue value=new android.util.TypedValue();getTheme().resolveAttribute(attribute,value,true);return value.data;}
 void applyPalette(){
  Palette palette=Palette.of(this,darkMode);
  INK=palette.ink;MUTED=palette.muted;BG=palette.background;SURFACE=palette.surface;
  NOTICE=palette.notice;CORAL=palette.attention;SUCCESS=palette.success;
  SELECTED=palette.accent;ON_SELECTED=palette.onAccent;REVIEW=palette.notice;ON_REVIEW=palette.onNotice;
  TAB_BG=palette.surfaceHigh;TAB_BORDER=palette.outline;
  MINT=palette.accent;BRAND_INK=palette.onAccent;ON_TILE=palette.onTile;
 }
 int ON_TILE=Color.rgb(185,237,204);
 int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+0.5f);}
 TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("tnum");t.setLineSpacing(dp(3),1);if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));return t;}
 LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 void gap(LinearLayout l,int h){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(h)));}
 // Stacked buttons get room between them; pill shapes touching read as one block.
 void add(LinearLayout l,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);if(v instanceof Button){lp.topMargin=dp(5);lp.bottomMargin=dp(5);}l.addView(v,lp);}
 LinearLayout card(LinearLayout parent,int color){LinearLayout l=column();l.setPadding(dp(20),dp(20),dp(20),dp(20));l.setBackground(bg(color,26));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(14);parent.addView(l,lp);return l;}
 Button button(String s,View.OnClickListener click){
  Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(BRAND_INK);b.setTextSize(14);b.setMinHeight(dp(48));
  int ripple=Color.argb(56,Color.red(BRAND_INK),Color.green(BRAND_INK),Color.blue(BRAND_INK));
  b.setBackgroundTintList(null);
  b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ripple),bg(MINT,24),bg(Color.WHITE,24)));
  b.setPadding(dp(20),dp(10),dp(20),dp(10));
  b.setStateListAnimator(null);b.setElevation(0);b.setOnClickListener(click);return b;
 }
 void styleTab(Button button,boolean selected,boolean attention){
  int fill=selected?SELECTED:attention?REVIEW:TAB_BG;
  int foreground=selected?ON_SELECTED:attention?ON_REVIEW:INK;
  int outline=selected?SELECTED:attention?CORAL:TAB_BORDER;
  GradientDrawable normal=bg(fill,18);normal.setStroke(dp(1),outline);
  GradientDrawable focused=bg(fill,18);focused.setStroke(dp(3),CORAL);
  android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
  states.addState(new int[]{android.R.attr.state_focused},focused);states.addState(new int[]{},normal);
  int ripple=Color.argb(48,Color.red(foreground),Color.green(foreground),Color.blue(foreground));
  button.setBackgroundTintList(null);
  button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ripple),states,bg(Color.WHITE,18)));
  button.setTextColor(foreground);button.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
  button.setPadding(dp(8),dp(4),dp(8),dp(4));button.setSelected(selected);button.setStateListAnimator(null);button.setElevation(dp(1));
 }
 String cash(long n){return java.text.NumberFormat.getCurrencyInstance(new Locale("en","IN")).format(n/100d);}
 int day(){return p.getInt("day",0);} long cap(){return p.getLong("cap",plan==null?120000:plan.capAmount);}
 /** The period on screen. Overview follows the plan's cashback period, which can be the calendar
  * month on a card whose bill closes mid-month; Activity always follows the bill. */
 int periodDay(){return !device&&plan!=null&&"Overview".equals(tab)?plan.rewardDay(day()):day();}
 boolean monthly(){return !device&&plan!=null&&plan.calendarMonth()&&"Overview".equals(tab);}
 LocalDate start(){return Engine.cycleStart(anchor,periodDay());} LocalDate end(){return Engine.cycleEnd(start(),periodDay());}
 boolean access(){return CaptureMode.access(this);}
 void rememberScroll(){
  if(scroll!=null&&renderedPage!=null&&!restoringScroll)scrollPositions.putInt(renderedPage,scroll.getScrollY());
 }
 String pageKey(){return device?"Device":tab.equals("Settings")?tab:tab+"/"+start()+"/"+end()+(tab.equals("Activity")?"/"+reviewOnly:"");}
 void restoreScroll(){
  final ScrollView target=scroll;
  final int position=scrollPositions.getInt(renderedPage,0);
  restoringScroll=true;
  target.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener(){
   public void onGlobalLayout(){
    target.getViewTreeObserver().removeOnGlobalLayoutListener(this);
    if(scroll!=target)return;
    target.scrollTo(0,position);
    restoringScroll=false;
   }
  });
 }
 String sourceLabel(String source){
  if(source.equals("manual"))return "Manual";
  if(source.startsWith("Alert"))return "Alert";
  if(source.startsWith("Pasted"))return "Pasted";
  return source;
 }
 void draw(){
  flushSettings();rememberScroll();
  drawRows=!device&&store!=null?store.all():Collections.<Engine.Tx>emptyList();
  animating=entrance||slide!=0;
  root=column();root.setBackgroundColor(BG);root.setPadding(dp(20),dp(12),dp(20),0);setContentView(root);
  root.setOnApplyWindowInsetsListener((v,i)->{int[] bars=HomeActivity.systemBarInsets(i);root.setPadding(dp(20),Math.max(dp(12),bars[0])+dp(14),dp(20),bars[1]);return i;});
  // The card's own name heads the screen, with a way back to the grid.
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
  Button back=button("‹",v->finish());back.setContentDescription("Back to all cards");top.addView(back,new LinearLayout.LayoutParams(dp(46),dp(46)));
  TextView brand=text(device?"Settings":card.name,25,INK,true);LinearLayout.LayoutParams brandLayout=new LinearLayout.LayoutParams(0,-2,1);brandLayout.setMarginStart(dp(10));top.addView(brand,brandLayout);add(root,top);
  String four=device?"":p.getString("last4","");
  TextView subtitle=text(device?"Capture, appearance and this app":card.issuer+(four.isEmpty()?"":" ···· "+four)+" · "+plan.name,13,MUTED,false);add(root,subtitle);gap(root,12);
  nav=new LinearLayout(this);
  if(!device)for(String name:new String[]{"Overview","Activity","Settings"}){
   boolean selected=tab.equals(name);
   Button b=button(name,v->go(name));styleTab(b,selected,false);
   b.setContentDescription(name+" tab"+(selected?", selected":", tap to open"));
   LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(50),1);if(nav.getChildCount()>0)params.setMarginStart(dp(6));nav.addView(b,params);
  }
  add(root,nav);gap(root,8);
  if(!device&&tab.equals("Activity"))activityActions();
  scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);scroll.setHorizontalScrollBarEnabled(false);scroll.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);scroll.setFocusableInTouchMode(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=column();body.setPadding(0,dp(6),0,dp(24));scroll.addView(body);
  renderedPage=pageKey();
  if(device)deviceSettings();else if(tab.equals("Settings"))settings();else{period();if(tab.equals("Overview"))overview();else activity();}
  // A tab slides in from the side it was reached from; a freshly opened screen's cards rise in.
  if(slide!=0)Motion.slideIn(body,slide,dp(56));else if(entrance)Motion.stagger(body,dp(22));else if(fade)Motion.fadeIn(body);
  slide=0;entrance=false;animating=false;fade=false;
  restoreScroll();
 }
 void period(){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);Button prev=button("‹",v->{anchor=start().minusDays(1);slide=-1;draw();});prev.setContentDescription("Previous reward period");row.addView(prev,new LinearLayout.LayoutParams(dp(48),dp(48)));TextView t=text(start().format(DateTimeFormatter.ofPattern("d MMM"))+" to "+end().format(DateTimeFormatter.ofPattern("d MMM yyyy")),15,INK,true);t.setGravity(Gravity.CENTER);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));Button next=button("›",v->{anchor=end().plusDays(1);slide=1;draw();});next.setContentDescription("Next reward period");row.addView(next,new LinearLayout.LayoutParams(dp(48),dp(48)));add(body,row);TextView mode=text(periodLabel(),12,MUTED,false);mode.setGravity(Gravity.CENTER);add(body,mode);gap(body,16);}
 String periodLabel(){
  if(plan!=null&&plan.calendarMonth()&&day()!=0)return monthly()?"Cashback month · the bill closes on day "+day():"Bill period · closes on day "+day()+" · cashback counts by calendar month";
  return day()==0?"Calendar month":"Statement period · closes on day "+day();
 }
 /** One row per paying tier: what it earned against its own ceiling, and how much spend is left. */
 void milestones(Rewards.Totals t){
  LinearLayout c=card(body,SURFACE);add(c,text("MILESTONES",11,MUTED,true));
  String when=monthly()?"this month":"this period";
  for(Rewards.Milestone m:t.milestones){
   gap(c,12);
   LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
   head.addView(text(m.label,14,INK,true),new LinearLayout.LayoutParams(0,-2,1));
   LinearLayout.LayoutParams figure=new LinearLayout.LayoutParams(-2,-2);figure.setMarginStart(dp(10));
   head.addView(text(m.capped()?reward(Math.max(0,m.earned))+" of "+reward(m.ceiling):reward(Math.max(0,m.earned)),14,INK,true),figure);
   add(c,head);
   if(m.capped()){
    ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);
    int filled=(int)Math.max(0,Math.min(1000,Math.max(0,m.earned)*1000/Math.max(1,m.ceiling)));
    if(animating)Motion.fill(bar,filled);else bar.setProgress(filled);
    bar.setProgressTintList(ColorStateList.valueOf(m.reached()?SUCCESS:SELECTED));bar.setProgressBackgroundTintList(ColorStateList.valueOf(TAB_BORDER));
    LinearLayout.LayoutParams barLayout=new LinearLayout.LayoutParams(-1,-2);barLayout.topMargin=dp(6);c.addView(bar,barLayout);
   }
   String note=!m.capped()?"No cap "+when
    :m.reached()?"Cap reached · more spend here earns nothing "+when
    :reward(m.left())+" left · "+cash(m.spendLeft)+" more spend reaches the cap";
   TextView detail=text(note,12,m.reached()?SUCCESS:MUTED,m.reached());detail.setPadding(0,dp(4),0,0);add(c,detail);
  }
 }
 /** On a card counted by calendar month, the bill this month's dates fall in, which is what is paid. */
 void bill(){
  LocalDate billStart=Engine.cycleStart(anchor,day()),billEnd=Engine.cycleEnd(billStart,day());
  Rewards.Totals b=Rewards.totals(drawRows,billStart,billEnd,plan);
  LocalDate today=LocalDate.now(ZoneId.of("Asia/Kolkata"));
  boolean open=!today.isBefore(billStart)&&!today.isAfter(billEnd);
  DateTimeFormatter format=DateTimeFormatter.ofPattern("d MMM");
  LinearLayout c=card(body,SURFACE);
  LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);
  LinearLayout words=column();
  words.addView(text(open?"CURRENT BILL":"BILL",11,MUTED,true));
  words.addView(text(billStart.format(format)+" to "+billEnd.format(format)+(open?" · so far":""),14,INK,false));
  r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
  r.addView(text(cash(b.netSpend),18,INK,true));
  add(c,r);
  c.setForeground(ripple());
  c.setOnClickListener(v->{anchor=billStart;go("Activity");});
  c.setContentDescription((open?"Current bill, ":"Bill, ")+billStart.format(format)+" to "+billEnd.format(format)+", "+cash(b.netSpend)+". Tap to see its activity.");
 }
 // The figures and every rate in the wording come from this card's reward plan. With
 // the HSBC Live+ preset they are Engine.totals' own numbers, which RewardsTest checks.
 void overview(){
  Rewards.Totals t=Rewards.totals(drawRows,start(),end(),plan);
  if(p.getString("last4","").isEmpty()||!p.getBoolean("periodSet",false)){LinearLayout setup=card(body,NOTICE);add(setup,text("Make it yours",20,INK,true));gap(setup,6);add(setup,text("Set your card’s last four digits and reward period before you start tracking.",14,INK,false));add(setup,button("Set up my card",v->{tab="Settings";draw();}));}
  boolean capped=!RewardPlan.CAP_NONE.equals(plan.capBasis)&&plan.capAmount>0;
  long headline=capped?t.cappedReward:t.reward;
  LinearLayout hero=card(body,card.accent);hero.setBackground(Palette.gradient(card.accent,dp(26)));add(hero,text((capped?"ACCELERATED ":"")+(plan.pointsUnit()?"REWARD POINTS":"CASHBACK")+" · ESTIMATE",11,ON_TILE,true));gap(hero,8);
  TextView amount=text(reward(headline),42,Color.WHITE,true);add(hero,amount);
  if(animating)Motion.countUp(amount,headline,this::reward);
  add(hero,text(capped?"of "+reward(plan.capAmount)+" cap this "+(monthly()?"month":"period"):"estimated for this "+(monthly()?"month":"period"),14,Color.rgb(202,220,222),false));gap(hero,18);
  if(capped){ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);int filled=(int)Math.max(0,Math.min(1000,headline*1000/Math.max(1,plan.capAmount)));if(animating)Motion.fill(bar,filled);else bar.setProgress(filled);bar.setProgressTintList(ColorStateList.valueOf(ON_TILE));bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(60,255,255,255)));add(hero,bar);gap(hero,12);}
  RewardPlan.Category single=plan.singleCappedRate();
  if(t.remainingSpend>=0&&single!=null)add(hero,text(cash(t.remainingSpend)+" eligible spend left at "+rate(single),17,ON_TILE,true));
  else if(t.remainingReward>=0)add(hero,text(reward(t.remainingReward)+" of the cap left this period",17,ON_TILE,true));
  else add(hero,text(cash(t.netSpend)+" spent this "+(monthly()?"month":"period"),17,ON_TILE,true));
  if(plan.calendarMonth()&&day()!=0)bill();
  if(t.hasMilestones())milestones(t);
  LinearLayout info=card(body,SURFACE);add(info,text(monthly()?"THIS MONTH":"THIS PERIOD",11,MUTED,true));gap(info,10);
  for(Rewards.Line line:t.lines){
   if(line.paying)cashbackMetric(info,line.label,line.spend,line.reward);
   else metric(info,line.label,cash(line.spend));
  }
  if(t.unknownSpend>0)metric(info,"Unclassified / possible duplicate",cash(t.unknownSpend));
  if(t.reversed>0)metric(info,"Reversed by credits","−"+cash(t.reversed));
  if(t.paid>0)metric(info,"Paid to the card",cash(t.paid));
  View divider=new View(this);divider.setBackgroundColor(TAB_BORDER);info.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));gap(info,4);
  if(t.reversed>0)metric(info,"Spent before credits",cash(t.totalSpend));
  cashbackMetric(info,t.reversed>0?"Net spend":"Total spend",t.netSpend,t.reward,plan.pointsUnit()?"Total estimated points":"Total estimated cashback");
  if(plan.pointsUnit()&&plan.pointValuePaise>0)metric(info,"Estimated value",cash(t.valuePaise(plan)));
  if(t.review>0){LinearLayout review=card(body,NOTICE);add(review,text(t.review+" item"+(t.review==1?"":"s")+" to review",19,INK,true));gap(review,5);add(review,text("Suggested categories count toward the estimate. Unknown categories, refunds and possible duplicates need your review.",13,INK,false));add(review,button("Review activity",v->{tab="Activity";reviewOnly=true;draw();}));}
  LinearLayout capture=card(body,SURFACE);boolean live=g.getBoolean("capture",false)&&access()&&card.capture;
  add(capture,text(live?"●  Capture enabled":"○  Capture is off",16,live?SUCCESS:MUTED,true));gap(capture,6);
  add(capture,text(live?"New "+card.issuer+" alerts naming this card are added here. Existing messages are never read."
   :card.capture?"Turn capture on for this device in All cards → Settings.":"Automatic capture is off for this card. Turn it on in Settings below.",13,MUTED,false));
  if(g.getLong("lastCaptured",0)>0)add(capture,text("Last captured purchase on any card: "+Instant.ofEpochMilli(g.getLong("lastCaptured",0)).atZone(ZoneId.of("Asia/Kolkata")).format(DateTimeFormatter.ofPattern("d MMM, h:mm a")),12,MUTED,false));
  if(g.getBoolean("captureError",false))add(capture,text("A transaction may have been missed. Check Activity and add it manually.",13,CORAL,true));
  add(body,button("Add purchase",v->edit(null)));
  gap(body,12);add(body,text("Estimates use merchant suggestions until you verify the bank’s category. No bank login or full card number is needed. Independent app, not affiliated with "+card.issuer+".",12,MUTED,false));
 }
 /** Reward amounts are paise for a cashback plan and whole points for a points plan. */
 String reward(long value){return plan.pointsUnit()?java.text.NumberFormat.getIntegerInstance(new Locale("en","IN")).format(value)+(value==1?" pt":" pts"):cash(value);}
 String rate(RewardPlan.Category category){
  return category.pointsBased()?category.points+(category.points==1?" pt":" pts")+" per "+RewardPlan.rupees(category.blockPaise):RewardPlan.percent(category.rateBps);
 }
 /** The card's category labels, including index 0. */
 String label(int category){String[] labels=plan.labels();return category>=0&&category<labels.length?labels[category]:RewardPlan.UNKNOWN;}
 void metric(LinearLayout l,String label,String value){LinearLayout r=new LinearLayout(this);r.setPadding(0,dp(7),0,dp(7));r.addView(text(label,14,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));r.addView(text(value,16,INK,true));add(l,r);}
 void cashbackMetric(LinearLayout parent,String label,long spend,long cashback){
  // A points plan earns points here, not rupees.
  cashbackMetric(parent,label,spend,cashback,plan.pointsUnit()?"Estimated points":"Estimated cashback");
 }
 void cashbackMetric(LinearLayout parent,String label,long spend,long cashback,String cashbackLabel){
  metric(parent,label,cash(spend));
  LinearLayout row=new LinearLayout(this);row.setPadding(0,0,0,dp(9));
  row.addView(text(cashbackLabel,12,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
  row.addView(text(reward(cashback),14,INK,true));add(parent,row);
 }
 void activityActions(){
  LinearLayout actions=new LinearLayout(this);
  LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.setMarginEnd(dp(5));left.bottomMargin=dp(5);
  LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);right.setMarginStart(dp(5));right.bottomMargin=dp(5);
  actions.addView(button("Add purchase",v->edit(null)),left);
  actions.addView(button("Paste alert",v->paste()),right);
  add(root,actions);
  int count=Rows.reviewCount(drawRows,start(),end());
  Button review=button((reviewOnly?"✓ ":"")+"Needs review"+(count>0?" ("+count+")":""),v->{reviewOnly=!reviewOnly;fade=true;draw();});
  styleTab(review,reviewOnly,count>0);
  review.setContentDescription("Needs review, "+count+" item"+(count==1?"":"s")+" in this period. "+(reviewOnly?"Filter on. Tap to show all transactions.":"Tap to show only items needing review."));
  add(root,review);gap(root,6);
 }
 void activity(){
  int count=0;for(Engine.Tx x:drawRows){
   LocalDate d=LocalDate.parse(x.date);if(!x.active||d.isBefore(start())||d.isAfter(end()))continue;
   boolean credit=Rows.credit(x);
   boolean needs=Rows.needsReview(x);if(reviewOnly&&!needs)continue;count++;
   LinearLayout c=card(body,SURFACE);LinearLayout r=new LinearLayout(this);r.addView(text(x.merchant,17,INK,true),new LinearLayout.LayoutParams(0,-2,1));r.addView(text((x.refund||credit?"−":"")+cash(x.amount),17,credit?SUCCESS:INK,true));add(c,r);gap(c,6);
   String status=credit?(x.category>0?"Reverses "+label(x.category)+(x.confirmed?" · checked":" · suggested")+" · reward taken back":"Paid to the card · no reward effect"):x.refund?refundStatus(x):(x.duplicate?"Possible duplicate · excluded from estimate":label(x.category)+(x.confirmed?" · checked":" · suggested"));add(c,text(status,13,needs?CORAL:MUTED,false));add(c,text(x.date+"  /  "+sourceLabel(x.source),11,MUTED,false));c.setOnClickListener(v->{if(x.refund)refund(x);else edit(x);});c.setForeground(ripple());c.setContentDescription(x.merchant+", "+cash(x.amount)+", "+status+". Tap to edit.");
  }
  if(count==0){LinearLayout c=card(body,SURFACE);add(c,text(reviewOnly?"All caught up":"A fresh start",24,INK,true));gap(c,8);add(c,text(reviewOnly?"No items need review in this period.":"There are no transactions in this period. You can add a purchase or paste a transaction alert.",14,MUTED,false));}

 }
 // A field is a quiet label over a filled, rounded well (the theme's LedgerField style).
 EditText input(LinearLayout l,String label,String value,int type){
  TextView caption=text(label,13,MUTED,false);caption.setPadding(dp(4),0,dp(4),dp(6));add(l,caption);
  EditText e=new EditText(this);e.setText(value);e.setTextSize(16);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setInputType(type);e.setSingleLine(true);
  add(l,e);gap(l,14);return e;
 }
 LinearLayout dialogBody(){LinearLayout l=column();l.setPadding(dp(24),dp(6),dp(24),dp(6));l.setLayoutTransition(new android.animation.LayoutTransition());return l;}
 ScrollView scrolled(LinearLayout l){ScrollView s=new ScrollView(this);s.setVerticalScrollBarEnabled(false);s.addView(l);return s;}
 void dateInput(LinearLayout parent,LocalDate[] selected){
  add(parent,text("Date",13,MUTED,true));
  DateTimeFormatter format=DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH);
  Button date=button(selected[0].format(format),v->{});
  date.setContentDescription("Transaction date, "+selected[0].format(format)+". Tap to choose a date.");
  date.setOnClickListener(v->{
   android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
   if(keyboard!=null)keyboard.hideSoftInputFromWindow(v.getWindowToken(),0);
   LocalDate current=selected[0];
   DatePickerDialog picker=new DatePickerDialog(this,darkMode?R.style.AppDialog_Dark:R.style.AppDialog_Light,(view,year,month,day)->{
    selected[0]=LocalDate.of(year,month+1,day);date.setText(selected[0].format(format));
    date.setContentDescription("Transaction date, "+selected[0].format(format)+". Tap to choose a date.");
   },current.getYear(),current.getMonthValue()-1,current.getDayOfMonth());
   picker.show();
  });
  add(parent,date);gap(parent,10);
 }
 void edit(Engine.Tx old){
  boolean fresh=old==null;Rows.Row x=Rows.asRow(fresh?new Rows.Row():old);LinearLayout l=dialogBody();
  // The same dialog records money paid to the card, which earns nothing.
  CheckBox paid=new CheckBox(this);paid.setText("Money paid to the card, not spent");paid.setChecked(x.credit);add(l,paid);
  EditText merchant=input(l,"Merchant",fresh?"":x.merchant,1);EditText amount=input(l,"Amount in ₹",fresh?"":BigDecimalValue(x.amount),8194);LocalDate[] selectedDate={fresh?LocalDate.now(ZoneId.of("Asia/Kolkata")):LocalDate.parse(x.date)};dateInput(l,selectedDate);
  add(l,text("Reward category",13,MUTED,true));Spinner cat=new Spinner(this);cat.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,plan.labels()));cat.setSelection(Math.max(0,Math.min(x.category,plan.count()-1)));add(l,cat);gap(l,8);add(l,text("Choose based on the bank’s merchant category, not the item purchased.",12,MUTED,false));
  CheckBox learn=new CheckBox(this);learn.setText("Remember this merchant’s category");learn.setChecked(x.category!=0&&store.rule(x.merchant)==x.category);add(l,learn);
  // A credit can name the category it reverses, which takes that category's reward
  // back. Left on the first entry, it is a bill payment and changes nothing.
  String[] creditLabels=plan.labels();creditLabels[0]="Not a reversal · a bill payment";
  TextView creditHint=text("Pick the category this credit reverses to take its "+(plan.pointsUnit()?"points":"cashback")+" back. A bill payment changes nothing.",12,MUTED,false);
  creditHint.setVisibility(x.credit?View.VISIBLE:View.GONE);add(l,creditHint);
  if(x.credit)cat.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,creditLabels));
  cat.setSelection(Math.max(0,Math.min(x.category,plan.count()-1)));
  learn.setEnabled(!x.credit);
  boolean[] forgetRule={false},programmatic={false};
  paid.setOnCheckedChangeListener((view,checked)->{
   int chosen=cat.getSelectedItemPosition();
   cat.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,checked?creditLabels:plan.labels()));
   cat.setSelection(Math.max(0,chosen));
   creditHint.setVisibility(checked?View.VISIBLE:View.GONE);
   learn.setEnabled(!checked);
   if(checked){programmatic[0]=true;learn.setChecked(false);programmatic[0]=false;}
  });
  // An untouched unchecked box must not remove a different saved category for an older purchase.
  learn.setOnCheckedChangeListener((view,checked)->{if(!programmatic[0])forgetRule[0]=!checked;});
  add(l,text("Applies to future alerts from this merchant. Save to apply changes.",12,MUTED,false));
  // Many banks word a refund as a plain credit, so any credit can be linked to its purchase.
  AlertDialog[] editor={null};
  if(!fresh&&x.credit){gap(l,8);Button link=button("It's a refund · link to a purchase",v->{editor[0].dismiss();refund(x);});add(l,link);}
  if(x.duplicate)add(l,text("Possible duplicate: saving confirms this is a separate purchase. Delete it if another alert already represents it.",13,CORAL,false));
  AlertDialog dlg=new AlertDialog.Builder(this).setTitle(fresh?"Add purchase or payment":"Edit entry").setView(scrolled(l)).setPositiveButton("Save",null).setNegativeButton("Cancel",null).setNeutralButton(fresh?"":"Delete",null).create();editor[0]=dlg;dlg.setOnShowListener(v->{
   dlg.getButton(-1).setOnClickListener(w->{try{long n=Engine.money(amount.getText().toString());LocalDate d=selectedDate[0];String m=merchant.getText().toString().trim();if(n<=0||n>1000000000L||m.isEmpty()||m.length()>90)throw new Exception();if(learn.isChecked()&&cat.getSelectedItemPosition()==0){toast("Choose a category before remembering this merchant.");return;}long linked=0;for(Engine.Tx r:store.all())if(r.active&&r.refund&&r.linked.equals(""+x.id))linked+=r.amount;if(n<linked){toast("Amount is smaller than linked refunds. Unlink the refund first.");return;}x.amount=n;x.merchant=m;x.date=d.toString();x.credit=paid.isChecked();x.category=cat.getSelectedItemPosition();x.confirmed=x.credit||x.category!=0;x.duplicate=false;if(fresh)x.received=System.currentTimeMillis();store.save(x);if(x.credit)for(Engine.Tx r:store.all())if(r.refund&&r.linked.equals(""+x.id)){r.linked="";store.save(r);}if(learn.isChecked()&&!x.credit)store.rule(m,x.category);else if(forgetRule[0]&&!x.credit)store.forgetRule(m);dlg.dismiss();draw();}catch(Exception e){toast("Enter a merchant and a positive amount, and select a date.");}});
   if(!fresh)dlg.getButton(-3).setOnClickListener(w->new AlertDialog.Builder(this).setMessage("Delete this purchase? Linked refund alerts will return to review.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(a,b)->{x.active=false;store.save(x);for(Engine.Tx r:store.all())if(r.refund&&r.linked.equals(""+x.id)){r.linked="";store.save(r);}dlg.dismiss();draw();}).show());else dlg.getButton(-3).setVisibility(View.GONE);
  });dlg.show();
 }
 String BigDecimalValue(long n){return java.math.BigDecimal.valueOf(n,2).toPlainString();}
 // Links a refund, or a credit that turns out to be one, to any purchase on this card.
 void refund(Engine.Tx old){
  Rows.Row refund=Rows.asRow(old);
  List<Rows.Choice> all=Rows.refundChoices(store.all(),refund),shown=new ArrayList<>(all);
  LinearLayout l=column();l.setPadding(dp(24),dp(6),dp(24),0);
  add(l,text((refund.credit?"Credit of ":"Refund of ")+cash(refund.amount)+("Unknown merchant".equals(refund.merchant)?"":" · "+refund.merchant),17,INK,true));gap(l,6);
  add(l,text(all.isEmpty()?"No purchases on this card yet. Add the original purchase first.":"Tap the purchase this refunds. It reduces that purchase's spend and reward, in the purchase's own period.",13,MUTED,false));gap(l,10);
  AlertDialog[] dialog={null};
  if(!all.isEmpty()){
   EditText search=new EditText(this);search.setHint("Search merchant, amount or date");search.setSingleLine(true);search.setTextSize(15);search.setTextColor(INK);search.setHintTextColor(MUTED);add(l,search);gap(l,6);
   ListView list=new ListView(this);list.setVerticalScrollBarEnabled(true);
   BaseAdapter adapter=new BaseAdapter(){
    @Override public int getCount(){return shown.size();}
    @Override public Object getItem(int i){return shown.get(i);}
    @Override public long getItemId(int i){return shown.get(i).purchase.id;}
    @Override public boolean areAllItemsEnabled(){return false;}
    @Override public boolean isEnabled(int i){return shown.get(i).fits;}
    @Override public View getView(int i,View reuse,ViewGroup parent){return purchaseChoice(shown.get(i),refund);}
   };
   list.setAdapter(adapter);
   list.setOnItemClickListener((parent,view,position,id)->{
    Rows.Choice choice=shown.get(position);if(!choice.fits)return;
    Rows.link(refund,choice.purchase);store.save(refund);dialog[0].dismiss();
    toast("Linked to "+choice.purchase.merchant+", "+day(choice.purchase.date));draw();
   });
   TextView none=text("No purchase matches.",14,MUTED,false);none.setVisibility(View.GONE);add(l,none);
   search.addTextChangedListener(new android.text.TextWatcher(){
    @Override public void beforeTextChanged(CharSequence c,int a,int b,int d){}
    @Override public void onTextChanged(CharSequence c,int a,int b,int d){}
    @Override public void afterTextChanged(android.text.Editable typed){
     String want=typed.toString().trim().toLowerCase(Locale.ROOT),digits=want.replaceAll("[₹,\\s]","");
     shown.clear();
     for(Rows.Choice c:all)if(want.isEmpty()||c.purchase.merchant.toLowerCase(Locale.ROOT).contains(want)||day(c.purchase.date).toLowerCase(Locale.ROOT).contains(want)||c.purchase.date.contains(want)||(!digits.isEmpty()&&BigDecimalValue(c.purchase.amount).startsWith(digits)))shown.add(c);
     none.setVisibility(shown.isEmpty()?View.VISIBLE:View.GONE);adapter.notifyDataSetChanged();
    }
   });
   // The list gives way first, so the search box and buttons stay on screen above the keyboard.
   l.addView(list,new LinearLayout.LayoutParams(-1,0,1));
  }
  AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(refund.linked.isEmpty()?"Link to a purchase":"Change linked purchase").setView(l).setNegativeButton("Close",null);
  // A credit keeps its own editor for everything but linking.
  if(!refund.credit)builder.setNeutralButton("More",(d,w)->{
   boolean linked=!refund.linked.isEmpty();
   String[] actions=linked?new String[]{"Unlink refund","Not a refund · money paid to the card","Delete this alert"}:new String[]{"Not a refund · money paid to the card","Delete this alert"};
   new AlertDialog.Builder(this).setItems(actions,(a,i)->{
    int action=linked?i:i+1;
    if(action==0){refund.linked="";refund.confirmed=false;}else if(action==1)Rows.unrefund(refund);else refund.active=false;
    store.save(refund);draw();
   }).show();
  });
  dialog[0]=builder.create();
  dialog[0].getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  dialog[0].show();
 }
 View purchaseChoice(Rows.Choice choice,Engine.Tx refund){
  Engine.Tx x=choice.purchase;boolean current=refund.linked.equals(""+x.id);
  LinearLayout row=column();row.setPadding(dp(4),dp(12),dp(4),dp(12));
  LinearLayout top=new LinearLayout(this);top.addView(text(x.merchant,15,choice.fits?INK:MUTED,true),new LinearLayout.LayoutParams(0,-2,1));top.addView(text(cash(x.amount),15,choice.fits?INK:MUTED,true));add(row,top);
  StringBuilder detail=new StringBuilder(day(x.date)).append(" · ").append(label(x.category));
  if(choice.left<x.amount)detail.append(" · ").append(cash(choice.left)).append(" not refunded");
  if(!choice.fits)detail.append(" · less than this refund");
  add(row,text(detail.toString(),12,MUTED,false));
  String hint=current?"Linked now":choice.sameAmount&&choice.sameMerchant?"Same amount and merchant":choice.sameAmount?"Same amount":choice.sameMerchant?"Same merchant":"";
  if(!hint.isEmpty())add(row,text(hint,12,SUCCESS,true));
  return row;
 }
 String day(String date){return LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH));}
 String refundStatus(Engine.Tx x){
  if(x.linked.isEmpty())return "Refund · tap to link to its purchase";
  for(Engine.Tx q:drawRows)if(x.linked.equals(""+q.id))return "Refund of "+q.merchant+", "+day(q.date);
  return "Refund linked to purchase #"+x.linked;
 }
 // The pasted alert is read for this card's bank and suffix, through the same gate
 // the automatic router uses.
 void paste(){LinearLayout l=dialogBody();add(l,text("Paste one "+card.issuer+" purchase or refund alert. OTPs are rejected. Alert text is parsed on this phone and is not saved.",14,MUTED,false));EditText e=new EditText(this);e.setHint(card.issuer+" transaction alert");e.setMinLines(4);e.setGravity(Gravity.TOP);add(l,e);AlertDialog dlg=new AlertDialog.Builder(this).setTitle("Import one alert").setView(scrolled(l)).setPositiveButton("Preview",null).setNegativeButton("Cancel",null).create();dlg.setOnShowListener(v->dlg.getButton(-1).setOnClickListener(w->{String pasted=e.getText().toString();boolean[] paidIn={false};Engine.Parsed a=Alerts.parse("",pasted,p.getString("last4",""),System.currentTimeMillis(),card.issuer);
   if(a==null){Credits.Posted posted=Credits.parse("",pasted,p.getString("last4",""),System.currentTimeMillis());if(posted!=null){a=Alerts.asTransaction(posted);paidIn[0]=true;}}
   if(a==null){toast("Could not match a transaction. Check your card’s last four digits, or add it manually.");return;}Rows.Row x=new Rows.Row();x.credit=paidIn[0];x.amount=a.amount;x.merchant=a.merchant;x.date=a.date;x.refund=a.refund;x.received=System.currentTimeMillis();x.source="Pasted";if(x.credit){x.category=a.billPayment?0:Rows.matchCategory(store.all(),x.amount,x.date);x.confirmed=x.category==0;}else store.categorize(x,p.getBoolean("myntra",false),Cards.usesBuiltInCategories(plan),plan);new AlertDialog.Builder(this).setTitle("Confirm import").setMessage(x.merchant+"\n"+cash(x.amount)+"\n"+x.date+"\n"+(x.credit?(x.category>0?"Reverses "+label(x.category)+" · matched to an earlier purchase of the same amount":"Paid to the card · no reward effect"):x.refund?"Refund · needs linking":label(x.category))+"\n\nCheck for an existing purchase before importing.").setNegativeButton("Cancel",null).setPositiveButton("Add",(q,z)->{store.save(x);dlg.dismiss();draw();}).show();}));dlg.show();}
 void merchantRules(){
  LinearLayout l=dialogBody();
  add(l,text("Your remembered and added merchant mappings. Tap a mapping to edit or delete it. These apply to new alerts and pasted purchases.",13,MUTED,false));gap(l,10);
  Map<String,Integer> mappings=store.rules();
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Merchant categories").setView(scrolled(l)).setPositiveButton("Add mapping",(d,w)->editMerchantRule(null,0)).setNegativeButton("Close",null).create();
  if(mappings.isEmpty())add(l,text("No saved mappings yet. Add one here or remember a category while editing a purchase.",15,MUTED,false));
  for(Map.Entry<String,Integer> rule:mappings.entrySet()){
   String merchant=rule.getKey();int category=rule.getValue();
   add(l,button(merchant+"\n"+label(category),v->{dialog.dismiss();editMerchantRule(merchant,category);}));
  }
  dialog.show();
 }
 void editMerchantRule(String previous,int initialCategory){
  LinearLayout l=dialogBody();EditText merchant=input(l,"Exact merchant name",previous==null?"":previous,1);
  add(l,text("Category",13,MUTED,true));Spinner category=new Spinner(this);category.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,plan.labels()));category.setSelection(Math.max(0,Math.min(initialCategory,plan.count()-1)));add(l,category);gap(l,10);
  add(l,text("Use the merchant name from the alert. Capitalization and repeated spaces do not matter.",12,MUTED,false));
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(previous==null?"Add merchant mapping":"Edit merchant mapping").setView(scrolled(l)).setPositiveButton("Save",null).setNegativeButton("Cancel",(d,w)->merchantRules()).create();
  if(previous!=null)dialog.setButton(AlertDialog.BUTTON_NEUTRAL,"Delete",(d,w)->new AlertDialog.Builder(this).setMessage("Forget this merchant’s category? Existing transactions keep their categories.").setPositiveButton("Delete",(q,z)->{store.forgetRule(previous);draw();merchantRules();}).setNegativeButton("Cancel",(q,z)->merchantRules()).show());
  dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
   String name=merchant.getText().toString().trim();int chosen=category.getSelectedItemPosition();
   if(name.isEmpty()||name.length()>90||Engine.key(name).equals("unknown merchant")||chosen==0){toast("Enter an exact merchant name and choose a category.");return;}
   if((previous==null||!Engine.key(previous).equals(Engine.key(name)))&&store.rule(name)>=0){toast("A mapping already exists for this merchant. Edit that mapping instead.");return;}
   store.saveRule(previous,name,chosen,plan.count());dialog.dismiss();draw();merchantRules();
  }));dialog.show();
 }
 void chooseTheme(){
  String[] values={"system","light","dark"},labels={"Follow the system","Light","Dark"};
  int selected=Arrays.asList(values).indexOf(g.getString("theme","system"));
  new AlertDialog.Builder(this).setTitle("Theme").setSingleChoiceItems(labels,Math.max(0,selected),(dialog,which)->{
   dialog.dismiss();
   if(!values[which].equals(g.getString("theme","system"))){rememberScroll();g.edit().putString("theme",values[which]).apply();recreate();}
  }).setNegativeButton("Cancel",null).show();
 }
 void appearance(){
  LinearLayout appearance=card(body,SURFACE);add(appearance,text("Appearance",23,INK,true));gap(appearance,8);
  String theme=g.getString("theme","system");
  add(appearance,button("dark".equals(theme)?"Dark":"light".equals(theme)?"Light":"Follow the system",v->chooseTheme()));
  add(appearance,text(Palette.of(this,darkMode).dynamic?"Colours follow your wallpaper, as Android sets them.":"Colours follow the app's own scheme on this version of Android.",12,MUTED,false));
  gap(appearance,10);
  Switch sort=new Switch(this);sort.setText("Sort cards by spend");sort.setChecked(g.getBoolean(Cards.SORT_BY_SPEND,true));sort.setPadding(0,dp(10),0,dp(10));
  sort.setOnCheckedChangeListener((view,checked)->g.edit().putBoolean(Cards.SORT_BY_SPEND,checked).apply());
  add(appearance,sort);
  add(appearance,text("Cards that spent most this period come first and cards at ₹0 go last. Turn it off to keep the order you set by pressing and holding a card.",12,MUTED,false));
 }
 /** The daily backup: a switch, the folder, how the last run went and the saved files. */
 void dailyBackup(){
  LinearLayout daily=card(body,SURFACE);add(daily,text("Daily backup",23,INK,true));gap(daily,8);
  add(daily,text("Once a day, when you open the app, everything is saved to a folder you choose. The newest "+AutoBackup.KEEP+" days are kept and older daily files are removed. Backups you save by hand are never touched.",13,MUTED,false));
  boolean hasFolder=Backups.folder(this)!=null;
  Switch on=new Switch(this);on.setText("Back up every day");on.setChecked(g.getBoolean(Backups.ENABLED,false)&&hasFolder);on.setPadding(0,dp(10),0,dp(10));add(daily,on);
  on.setOnCheckedChangeListener((view,checked)->{
   if(checked&&Backups.folder(this)==null){on.setChecked(false);pendingBackupEnable=true;chooseBackupFolder();return;}
   g.edit().putBoolean(Backups.ENABLED,checked).apply();
   if(checked)backupNow(false);
  });
  String folder=hasFolder?Backups.folderName(this):"";
  add(daily,text(hasFolder?"Folder: "+(folder.isEmpty()?"chosen":folder):"No folder chosen yet.",13,INK,false));
  String error=g.getString(Backups.ERROR,"");long at=g.getLong(Backups.LAST_AT,0);
  if(!error.isEmpty())add(daily,text("Last attempt failed: "+error,12,CORAL,false));
  else if(at>0)add(daily,text("Last backup: "+DateTimeFormatter.ofPattern("d MMM, h:mm a",Locale.ENGLISH).format(Instant.ofEpochMilli(at).atZone(Backups.ZONE)),12,MUTED,false));
  gap(daily,6);
  add(daily,button(hasFolder?"Change folder":"Choose folder",v->{pendingBackupEnable=!hasFolder;chooseBackupFolder();}));
  if(hasFolder)add(daily,button("Back up now",v->backupNow(true)));
  if(!hasFolder)return;
  LinearLayout saved=column();add(daily,saved);
  final Context app=getApplicationContext();
  HomeActivity.WORK.execute(()->{
   List<Backups.Entry> entries=Backups.list(app);
   runOnUiThread(()->{if(isFinishing()||isDestroyed()||!saved.isAttachedToWindow())return;showBackups(saved,entries);});
  });
 }
 boolean pendingBackupEnable;
 void chooseBackupFolder(){
  Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  try{startActivityForResult(pick,53);}catch(ActivityNotFoundException e){pendingBackupEnable=false;toast("This phone has no folder picker.");}
 }
 void showBackups(LinearLayout saved,List<Backups.Entry> entries){
  saved.removeAllViews();gap(saved,12);
  if(entries.isEmpty()){add(saved,text("No daily backups in this folder yet.",12,MUTED,false));return;}
  add(saved,text("SAVED BACKUPS",12,MUTED,true));gap(saved,4);
  DateTimeFormatter day=DateTimeFormatter.ofPattern("EEE d MMM yyyy",Locale.ENGLISH);
  for(Backups.Entry entry:entries){
   LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);line.setPadding(0,dp(4),0,dp(4));
   LinearLayout words=column();
   words.addView(text(day.format(AutoBackup.day(entry.name)),14,INK,true));
   words.addView(text(entry.size>0?String.format(Locale.ENGLISH,"%.1f KB",entry.size/1024d):entry.name,12,MUTED,false));
   line.addView(words,new LinearLayout.LayoutParams(0,-2,1));
   Button restore=button("Restore",v->new AlertDialog.Builder(this).setTitle("Restore "+day.format(AutoBackup.day(entry.name))+"?")
    .setMessage("This replaces every card on this phone, with its transactions, merchant mappings, reward plan and settings, by what this backup holds. Anything added since is lost. Capture stays off until you turn it on again.")
    .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{try{restoreFrom(entry.uri);}catch(Exception e){toast("Could not restore: "+e.getMessage());}}).show());
   line.addView(restore,new LinearLayout.LayoutParams(-2,dp(44)));
   saved.addView(line,new LinearLayout.LayoutParams(-1,-2));
  }
 }
 void backupNow(boolean asked){
  final Context app=getApplicationContext();
  HomeActivity.WORK.execute(()->{
   boolean written=Backups.run(app,asked);
   runOnUiThread(()->{if(isFinishing()||isDestroyed())return;if(asked)toast(written?"Backed up":"Backup failed: "+Cards.global(app).getString(Backups.ERROR,""));draw();});
  });
 }
 // One card's own settings. What the device holds once (capture, the SMS app, the theme)
 // is in deviceSettings() below, reached from the card grid.
 void settings(){
  boolean capped=!RewardPlan.CAP_NONE.equals(plan.capBasis);
  LinearLayout c=card(body,SURFACE);add(c,text("Your card",23,INK,true));gap(c,10);EditText last=input(c,"Last four digits only",p.getString("last4",""),2);last.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
  EditText day=input(c,"Statement closing day (1 to 31), or 0 for calendar month",""+day(),2);add(c,text("Choose the period in your card’s terms. Enter the statement closing day, not the payment due date. Dates near the boundary may post in the following period. You can edit them in Activity.",12,MUTED,false));gap(c,10);
  EditText limit=capped?input(c,
   plan.pointsUnit()&&RewardPlan.CAP_REWARD.equals(plan.capBasis)?"Reward points cap":RewardPlan.CAP_SPEND.equals(plan.capBasis)?"Qualifying spend cap in ₹":"Accelerated cashback cap in ₹",
   plan.pointsUnit()&&RewardPlan.CAP_REWARD.equals(plan.capBasis)?String.valueOf(cap()):BigDecimalValue(cap()),
   plan.pointsUnit()&&RewardPlan.CAP_REWARD.equals(plan.capBasis)?2:8194):null;
  watchSetting(last,()->saveLastFour(last));watchSetting(day,()->saveDay(day));if(limit!=null)watchSetting(limit,()->saveCap(limit));
  LinearLayout rewards=card(body,SURFACE);add(rewards,text("Reward plan",23,INK,true));gap(rewards,8);
  add(rewards,text(planSummary(),13,MUTED,false));gap(rewards,8);
  add(rewards,button("Edit reward plan",v->new PlanEditor(this).open()));
  LinearLayout capture=card(body,SURFACE);add(capture,text("Automatic capture",23,INK,true));gap(capture,8);
  boolean live=g.getBoolean("capture",false)&&access();
  add(capture,text(live?"Capture is on for this device.":"Capture is off for this device. Turn it on in All cards → Settings.",13,live?MUTED:CORAL,false));
  Switch mine=new Switch(this);mine.setText("Add this card’s alerts automatically");mine.setChecked(card.capture);mine.setPadding(0,dp(10),0,dp(10));add(capture,mine);
  mine.setOnCheckedChangeListener((view,checked)->setCapture(checked));
  EditText issuer=input(capture,"Bank name as its messages write it",card.issuer,1);
  EditText senders=input(capture,"Sender ids, comma separated (optional)",card.senders,1);
  add(capture,text("An alert is added to this card when it names this bank and ends in these four digits. Sender ids narrow it further, for example AD-AXISBK.",12,MUTED,false));
  watchSetting(issuer,()->saveIssuer(issuer,senders));watchSetting(senders,()->saveIssuer(issuer,senders));
  LinearLayout merchants=card(body,SURFACE);add(merchants,text("Merchant categories",23,INK,true));gap(merchants,8);
  add(merchants,button("Manage merchant categories",v->merchantRules()));
  LinearLayout data=card(body,SURFACE);add(data,text("Your data",23,INK,true));gap(data,8);add(data,text("This card's ledger is stored in this app’s private storage. Uninstalling removes it. Export a backup before reinstalling or changing phones. Backups contain financial data. store them privately.",13,MUTED,false));add(data,button("Export backup (JSON)",v->export()));add(data,button("Restore backup",v->restore()));add(data,button("Erase this card's ledger",v->new AlertDialog.Builder(this).setTitle("Erase this ledger?").setMessage("This removes every transaction, merchant rule and setting for "+card.name+". Other cards are untouched. Export a backup first if you need it.").setNegativeButton("Cancel",null).setPositiveButton("Erase",(a,b)->{store.wipe();p.edit().clear().apply();Cards.savePlan(this,cardId,plan);scrollPositions.clear();toast("This card's ledger was erased");recreate();}).show()));
  if(Cards.usesBuiltInCategories(plan)){
   LinearLayout rules=card(body,SURFACE);add(rules,text("Reward rules & limits",21,INK,true));gap(rules,8);
   add(rules,text("Rules checked 3 Nov 2026: 10% up to ₹1,200 per month on eligible dining, grocery, shopping and utilities. Most other eligible spends earn 1.5%. Amazon, Flipkart and Myntra shopping earn 1.5%. Fuel and several other merchant codes are excluded. International transactions should be marked excluded.\n\nUnknown categories are left out of estimates. Suggested categories are provisional. Accelerated spend beyond the cap earns no additional cashback in this estimate. Refunds require linking. The estimate does not predict exact bank rounding, delayed posting, cross-period clawbacks, fee-waiver eligibility or welcome offers.\n\nChanging period or cap applies to all displayed history. Check your statement and amend categories or dates when necessary.",13,MUTED,false));
   add(rules,button("Open HSBC service guide",v->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.hsbc.bank.in/content/dam/hsbc/in/documents/credit-cards/live-plus-credit-card-services-guide.pdf")))));
  }
  gap(body,8);add(body,text("Cards Ledger "+appVersion()+"\nIndependent personal tracker. No affiliation with "+card.issuer+".",12,MUTED,false));
 }
 String planSummary(){
  StringBuilder out=new StringBuilder(plan.name);
  for(RewardPlan.Category category:plan.categories)out.append("\n· ").append(category.name).append(": ").append(rate(category)).append(category.capped?" (shares the cap)":"");
  if(!RewardPlan.CAP_NONE.equals(plan.capBasis))
   out.append("\nCap: ").append(reward(plan.capAmount)).append(RewardPlan.CAP_SPEND.equals(plan.capBasis)?" of qualifying spend":" of rewards").append(" per period");
  return out.toString();
 }
 void setCapture(boolean on){
  CardBook book=Cards.book(this);CardBook.Card current=book.get(cardId);if(current==null)return;
  book.replace(current.with(current.name,current.issuer,current.senders,current.accent,on));
  Cards.save(this,book);card=book.get(cardId);
 }
 boolean saveIssuer(EditText issuer,EditText senders){
  try{
   CardBook book=Cards.book(this);CardBook.Card current=book.get(cardId);if(current==null)return false;
   book.replace(current.with(current.name,issuer.getText().toString(),senders.getText().toString(),current.accent,current.capture));
   Cards.save(this,book);card=book.get(cardId);issuer.setError(null);return true;
  }catch(IllegalArgumentException error){issuer.setError(error.getMessage());return false;}
 }
 /** The device-wide settings, reached from the card grid rather than from one card's own
  * screen. */
 void deviceSettings(){
  LinearLayout capture=card(body,SURFACE);add(capture,text("Automatic capture",23,INK,true));gap(capture,8);
  add(capture,text("Capture new transaction SMS for your cards. Existing messages are never read.",13,MUTED,false));
  Switch enabled=new Switch(this);enabled.setText("Capture new transaction SMS");enabled.setChecked(g.getBoolean("capture",false)&&access());enabled.setPadding(0,dp(10),0,dp(10));add(capture,enabled);
  enabled.setOnCheckedChangeListener((view,checked)->{
   if(!checked){g.edit().putBoolean("capture",false).apply();return;}
   if(!Cards.anyReady(this)){enabled.setChecked(false);toast("First give a card its bank and last four digits.");return;}
   if(!access()){enabled.setChecked(false);requestSmsAccess(true);return;}
   startCapture();
  });
  add(capture,button(access()?"SMS permission enabled · manage":"Enable SMS permission",v->{if(access())openAppSettings();else requestSmsAccess(false);}));
  add(capture,text("Each card decides whether its own alerts are added, in that card's Settings.",12,MUTED,false));
  appearance();
  LinearLayout everything=card(body,SURFACE);add(everything,text("Everything on this phone",23,INK,true));gap(everything,8);
  add(everything,text("One file holding every card, its transactions and payments, its merchant mappings, its reward plan and its settings. Restore it after reinstalling and the app is as it was. Backups hold financial data, so keep them privately.",13,MUTED,false));
  add(everything,button("Back up everything",v->backupEverything()));
  add(everything,button("Restore everything",v->restoreEverything()));
  dailyBackup();
  LinearLayout about=card(body,SURFACE);add(about,text("About",23,INK,true));gap(about,8);
  add(about,text("Cards Ledger "+appVersion()+"\nTrack spending and rewards across your credit cards. Independent, and not affiliated with any bank.\n\nEach card keeps its own ledger, merchant mappings and reward plan on this phone. The app has no internet permission.",13,MUTED,false));
 }
 void watchSetting(EditText field,Runnable save){
  Runnable commit=()->{settingWrites.remove(field);save.run();};
  field.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence text,int start,int count,int after){}
   public void onTextChanged(CharSequence text,int start,int before,int count){}
   public void afterTextChanged(android.text.Editable value){field.setError(null);settingsHandler.removeCallbacks(commit);settingWrites.put(field,commit);settingsHandler.postDelayed(commit,650);}
  });
  field.setOnFocusChangeListener((view,focused)->{if(!focused&&settingWrites.containsKey(field)){settingsHandler.removeCallbacks(commit);commit.run();}});
 }
 void flushSettings(){
  List<Runnable> pending=new ArrayList<>(settingWrites.values());settingWrites.clear();
  for(Runnable save:pending){settingsHandler.removeCallbacks(save);save.run();}
 }
 boolean saveLastFour(EditText field){
  try{
   String previous=p.getString("last4","");String four=SettingsValues.last4(field.getText().toString(),previous,!previous.isEmpty()&&!previous.equals(field.getText().toString())&&!store.all().isEmpty());
   if(!four.equals(previous)){p.edit().putString("last4",four).putBoolean("periodSet",true).apply();if(g.getBoolean("capture",false)&&access())startCapture();}
   field.setError(null);return true;
  }catch(IllegalArgumentException error){field.setError(error.getMessage());return false;}
 }
 boolean saveDay(EditText field){
  try{int day=SettingsValues.day(field.getText().toString());p.edit().putInt("day",day).putBoolean("periodSet",true).apply();field.setError(null);return true;}catch(IllegalArgumentException error){field.setError(error.getMessage());return false;}
 }
 boolean saveCap(EditText field){
  try{long amount=SettingsValues.cap(field.getText().toString(),plan);p.edit().putLong("cap",amount).apply();field.setError(null);return true;}catch(IllegalArgumentException error){field.setError(error.getMessage());return false;}
 }
 // Capture may start as soon as any card is set up.
 boolean savedCardReady(){return Cards.anyReady(this);}
 // Capture is one device-wide switch shared by every card.
 void startCapture(){g.edit().putBoolean("capture",true).putBoolean("captureError",false).putString("captureEdition",CaptureMode.ID).putLong("started",System.currentTimeMillis()).apply();}
 void openAppSettings(){try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(Exception ignored){toast("Open Android Settings → Apps → Cards Ledger.");}}
 void requestSmsAccess(boolean enableAfterGrant){
  pendingSmsEnable=enableAfterGrant;
  new AlertDialog.Builder(this).setTitle("Allow new SMS capture?").setMessage("Android grants access to new incoming SMS from all senders. Cards Ledger keeps only messages that name one of your cards' banks and end in its four digits, ignores OTPs and everything else, and stores the transaction details on this phone.\n\nExisting messages are never read. The app cannot send SMS and has no internet permission. You can revoke SMS access in Android Settings.").setNegativeButton("Not now",(dialog,which)->pendingSmsEnable=false).setOnCancelListener(dialog->pendingSmsEnable=false).setPositiveButton("Continue",(dialog,which)->requestPermissions(new String[]{"android.permission.RECEIVE_SMS"},73)).show();
 }
 @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
  super.onRequestPermissionsResult(request,permissions,results);if(request!=73)return;
  boolean enable=pendingSmsEnable;pendingSmsEnable=false;
  if(access()){
   if(enable&&savedCardReady())startCapture();
   toast(enable?"New SMS capture enabled":"SMS permission granted. Turn on capture to begin.");draw();
  }else{
   g.edit().putBoolean("capture",false).apply();draw();
   new AlertDialog.Builder(this).setTitle("SMS access was not granted").setMessage("Capture stays off. Android, the installer or device policy may restrict permission. Review App info → Permissions, or use Paste alert or Add purchase.").setNegativeButton("Close",null).setPositiveButton("App settings",(dialog,which)->openAppSettings()).show();
  }
 }
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 /** A press ripple in the card's own shape, laid over a tappable card. */
 android.graphics.drawable.Drawable ripple(){
  return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(36,Color.red(INK),Color.green(INK),Color.blue(INK))),null,bg(Color.WHITE,26));
 }
 int tabIndex(String name){for(int i=0;i<TABS.length;i++)if(TABS[i].equals(name))return i;return 0;}
 /** Moves to a tab, sliding the content in from the direction of travel. */
 void go(String next){
  if(next.equals(tab))return;
  slide=tabIndex(next)>tabIndex(tab)?1:-1;
  tab=next;reviewOnly=false;draw();
 }
 /*
  * Sideways drags move the page with the finger. Let go past a third of the screen, or with a
  * quick flick, and it carries on into the next tab (left) or the previous one (right); from
  * Overview, or from the device settings, a right drag goes back. Anything less springs back.
  * The drag only starts once the finger is clearly moving sideways, so vertical scrolling is
  * untouched, and the views under the finger are cancelled so nothing is tapped by accident.
  */
 float downX,downY,origin;boolean dragging,decided;VelocityTracker velocity;
 int screenWidth(){return Math.max(1,getWindow().getDecorView().getWidth());}
 /** -1 for the previous tab or back, +1 for the next tab, 0 when nothing lies that way. */
 int destination(float move){
  if(device)return move>0?-1:0;
  if(move<0)return tabIndex(tab)<TABS.length-1?1:0;
  return -1;
 }
 @Override public boolean dispatchTouchEvent(MotionEvent event){
  if((card==null&&!device)||body==null)return super.dispatchTouchEvent(event);
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   downX=event.getRawX();downY=event.getRawY();dragging=false;decided=false;
   if(velocity!=null)velocity.recycle();
   velocity=VelocityTracker.obtain();
  }
  if(velocity!=null)velocity.addMovement(event);
  if(action==MotionEvent.ACTION_MOVE&&!decided){
   float dx=event.getRawX()-downX,dy=event.getRawY()-downY,slop=ViewConfiguration.get(this).getScaledTouchSlop()*1.5f;
   if(Math.abs(dx)>slop&&Math.abs(dx)>Math.abs(dy)*1.5f){
    decided=true;dragging=true;origin=event.getRawX();
    body.animate().cancel();
    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);cancel.recycle();
   }else if(Math.abs(dy)>slop)decided=true;
  }
  if(!dragging)return super.dispatchTouchEvent(event);
  float move=event.getRawX()-origin;
  if(action==MotionEvent.ACTION_MOVE){
   // The page follows the finger, and resists where there is nowhere to go.
   float shift=destination(move)==0?move*0.18f:move*0.9f;
   body.setTranslationX(shift);
   body.setAlpha(1f-Math.min(0.45f,Math.abs(shift)/(screenWidth()*1.3f)));
   return true;
  }
  if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
   dragging=false;
   float vx=0f;
   if(velocity!=null){velocity.computeCurrentVelocity(1000);vx=velocity.getXVelocity();velocity.recycle();velocity=null;}
   int to=destination(move);
   boolean far=Math.abs(move)>screenWidth()*0.3f;
   boolean flung=Math.abs(vx)>dp(600)&&Math.signum(vx)==Math.signum(move)&&Math.abs(move)>dp(24);
   if(action==MotionEvent.ACTION_UP&&to!=0&&(far||flung))settle(to,move);
   else body.animate().translationX(0f).alpha(1f).setStartDelay(0).setDuration(Motion.MEDIUM).setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
  }
  return true;
 }
 /** Carries the page off the way it was dragged, then opens where it was heading. */
 void settle(int to,float move){
  if(device||(to<0&&tabIndex(tab)==0)){finish();return;}
  final String next=TABS[tabIndex(tab)+to];
  body.animate().translationX(Math.signum(move)*screenWidth()).alpha(0f).setStartDelay(0).setDuration(Motion.SHORT)
   .setInterpolator(Motion.EASE).withEndAction(()->go(next)).start();
 }
 /** Leaving a card slides back toward the grid. */
 @SuppressWarnings("deprecation")
 @Override public void finish(){
  super.finish();
  if(Build.VERSION.SDK_INT>=34)overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,R.anim.enter_back,R.anim.exit_back);
  else overridePendingTransition(R.anim.enter_back,R.anim.exit_back);
 }
 /** Replaces everything on the phone by a whole-app backup, then reopens the grid. */
 void restoreFrom(Uri uri)throws Exception{
  ByteArrayOutputStream buffer=new ByteArrayOutputStream();
  try(InputStream in=getContentResolver().openInputStream(uri)){
   if(in==null)throw new Exception("The file could not be opened");
   byte[] chunk=new byte[8192];int n;
   while((n=in.read(chunk))!=-1){buffer.write(chunk,0,n);if(buffer.size()>Vault.MAX_FILE_LENGTH)throw new Exception("File too large");}
  }
  Vault.Snapshot snapshot=Vault.decode(buffer.toString("UTF-8"));
  Cards.apply(this,snapshot);
  HomeActivity.TILES.clear();
  toast("Restored "+snapshot.cards.size()+(snapshot.cards.size()==1?" card":" cards")+" and "+snapshot.rowCount()+" entries. Turn capture on again.");
  startActivity(new Intent(this,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
  finish();
 }
 // The whole device in one file, so an uninstall is recoverable.
 void backupEverything(){
  startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE)
   .putExtra(Intent.EXTRA_TITLE,"cards-ledger-"+LocalDate.now(ZoneId.of("Asia/Kolkata"))+".json"),51);
 }
 void restoreEverything(){
  new AlertDialog.Builder(this).setTitle("Restore everything?")
   .setMessage("This replaces every card on this phone, with its transactions, merchant mappings, reward plan and settings, by what the backup holds. Anything here that is not in the backup is lost. Capture stays off until you turn it on again.")
   .setNegativeButton("Cancel",null)
   .setPositiveButton("Choose file",(d,w)->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),52))
   .show();
 }
 void export(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"cards-ledger-"+(card==null?"card":card.name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-"))+"-"+LocalDate.now(ZoneId.of("Asia/Kolkata"))+".json");startActivityForResult(i,41);}
 void restore(){new AlertDialog.Builder(this).setTitle("Restore a backup").setMessage("Restore is available into an empty ledger. It restores transactions and settings. Capture stays off until you enable it again.").setNegativeButton("Cancel",null).setPositiveButton("Choose file",(d,w)->{if(!store.all().isEmpty()){toast("Export and erase existing data first.");return;}startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),42);}).show();}
 @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;try{
  // 51 and 52 are the whole-device backup; 41 and 42 below back up one card.
  if(req==51){
   String text=Vault.encode(Cards.snapshot(this));
   try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){if(out==null)throw new IOException("The file could not be opened");out.write(text.getBytes(StandardCharsets.UTF_8));}
   toast("Everything backed up");return;
  }
  if(req==52){restoreFrom(data.getData());return;}
  if(req==53){
   Uri tree=data.getData();
   getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
   Uri previous=Backups.folder(this);
   if(previous!=null&&!previous.equals(tree))try{getContentResolver().releasePersistableUriPermission(previous,Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);}catch(Exception ignored){}
   SharedPreferences.Editor change=g.edit().putString(Backups.FOLDER,tree.toString()).remove(Backups.ERROR).remove(Backups.LAST_DAY);
   if(pendingBackupEnable)change.putBoolean(Backups.ENABLED,true);
   pendingBackupEnable=false;change.apply();
   if(g.getBoolean(Backups.ENABLED,false))backupNow(false);else draw();
   return;
  }
  if(req==41){
   JSONObject o=new JSONObject();o.put("format","cards-ledger-card-v1");o.put("last4",p.getString("last4",""));o.put("day",day());o.put("cap",cap());o.put("periodSet",p.getBoolean("periodSet",false));o.put("myntra",p.getBoolean("myntra",false));
   if(plan!=null)o.put("plan",plan.toJson());
   JSONArray rules=new JSONArray();for(Map.Entry<String,Integer> entry:store.rules().entrySet()){JSONObject r=new JSONObject();r.put("merchant",entry.getKey());r.put("category",(int)entry.getValue());rules.put(r);}
   o.put("merchants",rules);
   o.put("transactions",store.exportRows());
   try(OutputStream s=getContentResolver().openOutputStream(data.getData(),"wt")){if(s==null)throw new IOException("The file could not be opened");s.write(o.toString(2).getBytes(StandardCharsets.UTF_8));}
   toast("Backup exported");
  }
  else if(req==42){if(!store.all().isEmpty())throw new Exception("Ledger must be empty");ByteArrayOutputStream buffer=new ByteArrayOutputStream();try(InputStream in=getContentResolver().openInputStream(data.getData())){if(in==null)throw new IOException("The file could not be opened");byte[] chunk=new byte[8192];int n;while((n=in.read(chunk))!=-1){buffer.write(chunk,0,n);if(buffer.size()>10_000_000)throw new Exception("File too large");}}JSONObject o=new JSONObject(buffer.toString("UTF-8"));String format=o.getString("format");if(!format.equals("cards-ledger-card-v1")&&!format.equals("liveplus-ledger-v1"))throw new Exception("This is not a card backup");JSONArray a=o.getJSONArray("transactions");if(a.length()>20000)throw new Exception("Too many rows");String four=o.getString("last4");int close=o.getInt("day");long max=o.getLong("cap");if(!four.matches("[0-9]{4}")||close<0||close>31||max<0||max>RewardPlan.MAX_CAP)throw new Exception("Invalid settings");
   String savedPlan=o.optString("plan","");
   RewardPlan restoredPlan=savedPlan.isEmpty()?null:RewardPlan.fromJson(savedPlan);
   List<Engine.Tx> rows=new ArrayList<>();Set<Long> ids=new HashSet<>();Set<String> events=new HashSet<>();for(int i=0;i<a.length();i++){JSONObject v=a.getJSONObject(i);Rows.Row x=new Rows.Row();x.credit=v.optBoolean("credit",false);x.id=v.getLong("id");x.amount=v.getLong("amountPaise");x.merchant=v.getString("merchant");x.date=LocalDate.parse(v.getString("date")).toString();x.category=v.getInt("category");x.confirmed=v.getBoolean("confirmed");x.refund=v.getBoolean("refund");x.duplicate=v.getBoolean("duplicate");x.active=v.getBoolean("active");x.received=v.getLong("received");x.source=v.getString("source");x.event=v.optString("event","");x.linked=v.optString("linked","");if(x.id<=0||!ids.add(x.id)||x.amount<=0||x.amount>1000000000L||x.category<0||x.category>RewardPlan.MAX_CATEGORIES||x.merchant.length()>90||x.source.length()>100||(!x.event.isEmpty()&&!events.add(x.event)))throw new Exception("Invalid transaction");rows.add(x);}
   for(Engine.Tx x:rows)if(x.active&&!x.linked.isEmpty()){Engine.Tx original=null;for(Engine.Tx q:rows)if(x.linked.equals(""+q.id)&&q.active&&!q.refund&&!Rows.credit(q))original=q;if(!x.refund)throw new Exception("Invalid refund link");if(original==null){x.linked="";x.confirmed=false;continue;}long refunds=0;for(Engine.Tx r:rows)if(r.active&&r.refund&&r.linked.equals(x.linked))refunds+=r.amount;if(refunds>original.amount)throw new Exception("Refund exceeds purchase");}
   android.database.sqlite.SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();try{for(Engine.Tx x:rows){ContentValues values=new ContentValues();values.put("id",x.id);values.put("amount",x.amount);values.put("merchant",x.merchant);values.put("date",x.date);values.put("category",x.category);values.put("confirmed",x.confirmed?1:0);values.put("refund",x.refund?1:0);values.put("duplicate",x.duplicate?1:0);values.put("active",x.active?1:0);values.put("received",x.received);values.put("source",x.source);values.put("linked",x.linked);values.put("credit",Rows.credit(x)?1:0);if(!x.event.isEmpty())values.put("event",x.event);db.insertOrThrow("tx",null,values);}JSONArray rules=o.optJSONArray("merchants");if(rules!=null)for(int i=0;i<rules.length();i++){JSONObject r=rules.getJSONObject(i);String m=r.optString("merchant","").trim();int cat=r.optInt("category",0);if(!m.isEmpty()&&m.length()<=90&&cat>0&&cat<=RewardPlan.MAX_CATEGORIES){ContentValues rv=new ContentValues();rv.put("merchant",Engine.key(m));rv.put("category",cat);db.insertWithOnConflict("rules",null,rv,android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE);}}db.setTransactionSuccessful();}finally{db.endTransaction();}
   SharedPreferences.Editor ed=p.edit().putString("last4",four).putInt("day",close).putLong("cap",max).putBoolean("periodSet",o.optBoolean("periodSet",true)).putBoolean("myntra",o.optBoolean("myntra",false));
   if(restoredPlan!=null)ed.putString("plan",restoredPlan.toJson());
   ed.apply();
   plan=Cards.plan(this,cardId);HomeActivity.forget(cardId);
   toast("Backup restored. Re-enable capture in Settings.");draw();
  }
 }catch(Exception e){toast("Could not complete operation: "+e.getMessage());}}
 String appVersion(){
  try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(PackageManager.NameNotFoundException ignored){return "unknown";}
 }
}
