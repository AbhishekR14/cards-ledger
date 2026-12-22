package in.local.cards;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

/**
 * The card grid: one tile per credit card, plus a tile to add another.
 *
 * <p>Tapping a tile opens {@link MainActivity}, the ledger screen, scoped to that card. The Recent
 * pill floating over the grid opens {@link RecentActivity}, every card's transactions in one list.
 */
public class HomeActivity extends Activity {
 int MINT=Color.rgb(185,237,204),ON_ACCENT=Color.rgb(20,45,53),ON_TILE=Color.rgb(185,237,204),ON_NOTICE=Color.BLACK;
 int INK,MUTED,BG,SURFACE,NOTICE,CORAL,SUCCESS,TAB_BORDER;
 boolean darkMode;
 SharedPreferences g;
 LinearLayout root,body,pill;TextView pillLabel;boolean pillCollapsed;android.animation.ValueAnimator pillMotion;
 /** Tiles shorter than this grow to it; every tile on the grid then matches the tallest. */
 static final int TILE_HEIGHT=176;
 final BroadcastReceiver changed=new BroadcastReceiver(){public void onReceive(Context c,Intent i){forget(i.getIntExtra(Cards.EXTRA_CARD,0));draw();}};

 /*
  * Each card's figures as last worked out. The grid draws from these at once, then works every
  * card out again off the main thread and redraws only if something changed, so coming back to
  * the grid never waits on several databases. A card whose ledger has just changed is forgotten,
  * and worked out straight away the next time the grid draws.
  */
 static final java.util.Map<Integer,Rewards.Totals> TILES=new java.util.concurrent.ConcurrentHashMap<>();
 static final java.util.concurrent.ExecutorService WORK=java.util.concurrent.Executors.newSingleThreadExecutor();
 static void forget(int cardId){if(cardId>0)TILES.remove(cardId);}
 /** The card's figures for the statement period running today. */
 static Rewards.Totals compute(Context context,CardBook.Card card){
  // The tile follows the plan's cashback period, the calendar month for a card counted that way.
  RewardPlan plan=Cards.plan(context,card.id);
  int day=plan.rewardDay(Cards.prefs(context,card.id).getInt("day",0));
  LocalDate start=Engine.cycleStart(LocalDate.now(ZoneId.of("Asia/Kolkata")),day),end=Engine.cycleEnd(start,day);
  try(Store store=Cards.store(context,card.id)){return Rewards.totals(store.all(),start,end,plan);}
 }
 static String signature(Rewards.Totals t){return t.netSpend+"|"+t.reward+"|"+t.cappedReward+"|"+t.review+"|"+t.reversed+"|"+t.totalSpend;}
 void refresh(){
  final Context app=getApplicationContext();
  final java.util.List<CardBook.Card> cards=new java.util.ArrayList<>(Cards.book(this).cards());
  WORK.execute(()->{
   boolean different=false;
   for(CardBook.Card card:cards){
    try{
     Rewards.Totals fresh=compute(app,card),old=TILES.put(card.id,fresh);
     if(old==null||!signature(old).equals(signature(fresh)))different=true;
    }catch(RuntimeException ignored){}
   }
   if(different)runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())draw();});
  });
 }

 @Override public void onCreate(Bundle state){
  g=Cards.global(this);
  darkMode=Palette.dark(this,g.getString("theme","system"));
  setTheme(darkMode?R.style.AppTheme_Dark:R.style.AppTheme_Light);
  super.onCreate(state);
  palette();
  styleSystemBars();
  // OnResume draws; the first draw after opening lets the tiles rise in.
  entrance=true;
 }
 @SuppressWarnings("deprecation")
 void styleSystemBars(){
  if(Build.VERSION.SDK_INT<35){getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);}
  if(Build.VERSION.SDK_INT>=30){
   WindowInsetsController c=getWindow().getDecorView().getWindowInsetsController();
   if(c!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;c.setSystemBarsAppearance(darkMode?0:mask,mask);}
  }else getWindow().getDecorView().setSystemUiVisibility(darkMode?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }
 boolean entrance;
 /** Opens a screen with the forward slide that its back swipe reverses. */
 @SuppressWarnings("deprecation")
 void open(Intent intent){
  startActivity(intent);
  if(Build.VERSION.SDK_INT<34)overridePendingTransition(R.anim.enter_forward,R.anim.exit_forward);
 }
 @Override public void onResume(){
  super.onResume();
  IntentFilter filter=new IntentFilter("in.local.cards.CHANGED");
  if(Build.VERSION.SDK_INT>=33)registerReceiver(changed,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changed,filter);
  if(darkMode!=Palette.dark(this,g.getString("theme","system"))){recreate();return;}
  draw();
  // The daily backup runs when the app is opened, after the grid's own figures.
  final Context app=getApplicationContext();
  WORK.execute(()->Backups.runIfDue(app));
 }
 @Override public void onPause(){unregisterReceiver(changed);super.onPause();}

 int themeColor(int attribute){android.util.TypedValue value=new android.util.TypedValue();getTheme().resolveAttribute(attribute,value,true);return value.data;}
 void palette(){
  Palette palette=Palette.of(this,darkMode);
  INK=palette.ink;MUTED=palette.muted;BG=palette.background;SURFACE=palette.surface;
  NOTICE=palette.notice;CORAL=palette.attention;SUCCESS=palette.success;TAB_BORDER=palette.outline;
  MINT=palette.accent;ON_ACCENT=palette.onAccent;ON_TILE=palette.onTile;ON_NOTICE=palette.onNotice;
 }
 int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+0.5f);}
 TextView text(String value,int size,int color,boolean bold){
  TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("tnum");t.setLineSpacing(dp(2),1);
  if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
  return t;
 }
 LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 void add(LinearLayout parent,View child){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);if(child instanceof Button){lp.topMargin=dp(5);lp.bottomMargin=dp(5);}parent.addView(child,lp);}
 void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
 Button button(String label,View.OnClickListener click){
  Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(ON_ACCENT);b.setTextSize(14);b.setMinHeight(dp(48));
  int ripple=Color.argb(56,Color.red(ON_ACCENT),Color.green(ON_ACCENT),Color.blue(ON_ACCENT));
  b.setBackgroundTintList(null);
  b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ripple),background(MINT,24),background(Color.WHITE,24)));
  b.setPadding(dp(20),dp(10),dp(20),dp(10));
  b.setStateListAnimator(null);b.setElevation(0);b.setOnClickListener(click);return b;
 }
 void toast(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
 String cash(long paise){return java.text.NumberFormat.getCurrencyInstance(new Locale("en","IN")).format(paise/100d);}

 /** The tiles on screen by card id, so a redraw can slide each one from where it was. */
 Map<Integer,View> tileViews=new HashMap<>();
 ScrollView gridScroll;
 /** Each tile's place within the grid: its left and top relative to the grid, not the screen. */
 static int[] place(View tile){View row=(View)tile.getParent();return new int[]{row.getLeft()+tile.getLeft(),row.getTop()+tile.getTop()};}
 @SuppressWarnings("deprecation")
 static int[] systemBarInsets(WindowInsets insets){
  if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());return new int[]{bars.top,bars.bottom};}
  return new int[]{insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetBottom()};
 }
 void draw(){
  int keepScroll=gridScroll==null?0:gridScroll.getScrollY();
  CardBook book=Cards.book(this);
  final Map<Integer,int[]> before=new HashMap<>();
  if(!entrance)for(Map.Entry<Integer,View> tile:tileViews.entrySet())if(tile.getValue().getParent()!=null)before.put(tile.getKey(),place(tile.getValue()));
  tileViews=new HashMap<>();
  // The grid scrolls beneath the Recent pill, which floats in the bottom corner.
  FrameLayout frame=new FrameLayout(this);frame.setBackgroundColor(BG);
  root=column();root.setPadding(dp(20),dp(12),dp(20),0);
  frame.addView(root,new FrameLayout.LayoutParams(-1,-1));
  setContentView(frame);
  final FrameLayout.LayoutParams pillLayout=new FrameLayout.LayoutParams(-2,dp(56),Gravity.BOTTOM|Gravity.END);
  pillLayout.setMarginEnd(dp(20));pillLayout.bottomMargin=dp(20);
  pill=book.isEmpty()?null:pill();
  if(pill!=null)frame.addView(pill,pillLayout);
  frame.setOnApplyWindowInsetsListener((v,insets)->{
   int[] bars=systemBarInsets(insets);
   root.setPadding(dp(20),Math.max(dp(12),bars[0])+dp(14),dp(20),bars[1]);
   if(pill!=null){pillLayout.bottomMargin=bars[1]+dp(20);pill.setLayoutParams(pillLayout);}
   return insets;
  });
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
  top.addView(text("Cards Ledger",28,INK,true),new LinearLayout.LayoutParams(0,-2,1));
  Button settings=button("Settings",v->open(new Intent(this,MainActivity.class).putExtra(MainActivity.EXTRA_DEVICE,true)));
  settings.setContentDescription("Device settings: capture, appearance and about");
  top.addView(settings,new LinearLayout.LayoutParams(-2,dp(44)));
  add(root,top);
  boolean live=g.getBoolean("capture",false)&&CaptureMode.access(this);
  add(root,text(live?"Capture is on · "+book.size()+(book.size()==1?" card":" cards"):"Your cards, in view.",13,live?SUCCESS:MUTED,false));
  gap(root,14);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
  gridScroll=scroll;
  root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  // Room under the last row, so the pill never has to sit on a tile.
  body=column();body.setPadding(0,0,0,dp(book.isEmpty()?24:96));scroll.addView(body);
  // Scrolling down tucks the pill into a round button; scrolling up brings its label back.
  scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->{
   if(y<=dp(24)||y<oldY-dp(4))collapsePill(false);
   else if(y>oldY+dp(4))collapsePill(true);
  });
  if(book.isEmpty())welcome();
  grid(book,before);
  if(keepScroll>0)scroll.post(()->scroll.scrollTo(0,keepScroll));
  refresh();
  if(entrance){
   // Each tile rises in after the one before it, reading across the grid.
   int order=0;
   for(int i=0;i<body.getChildCount();i++){
    View child=body.getChildAt(i);
    if(child instanceof LinearLayout&&((LinearLayout)child).getOrientation()==LinearLayout.HORIZONTAL){
     LinearLayout row=(LinearLayout)child;
     for(int j=0;j<row.getChildCount();j++)Motion.rise(row.getChildAt(j),order++,dp(28));
    }else Motion.rise(child,order++,dp(28));
   }
   if(pill!=null)Motion.rise(pill,order,dp(28));
   entrance=false;
  }
 }
 void welcome(){
  LinearLayout c=column();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(background(NOTICE,26));
  add(c,text("Add your first card",21,ON_NOTICE,true));gap(c,6);
  add(c,text("Each card keeps its own ledger, merchant mappings and reward plan. Start with the card you already track, then add the others.\n\nRestoring a whole-app backup instead? Open Settings above and choose Restore everything.",14,ON_NOTICE,false));
  LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);layout.bottomMargin=dp(14);
  body.addView(c,layout);
 }
 void grid(CardBook book,final Map<Integer,int[]> before){
  // With sorting on, the cards that spent most this period lead and the ones at zero sit last;
  // cards that spent the same keep their hand-chosen order.
  List<CardBook.Card> cards=book.cards();
  if(g.getBoolean(Cards.SORT_BY_SPEND,true)){
   Map<Integer,Long> spend=new HashMap<>();
   for(CardBook.Card card:cards){
    Rewards.Totals totals=TILES.get(card.id);
    spend.put(card.id,totals==null?0L:totals.netSpend);
   }
   cards=CardBook.bySpend(cards,spend);
  }
  List<View> tiles=new ArrayList<>();
  for(CardBook.Card card:cards){View tile=tile(card);tileViews.put(card.id,tile);tiles.add(tile);}
  tiles.add(addTile(book));
  final List<LinearLayout> rows=new ArrayList<>();
  for(int i=0;i<tiles.size();i+=2){
   LinearLayout row=new LinearLayout(this);
   for(int column=0;column<2;column++){
    // Each tile fills its row's height, so a row is as tall as its taller tile.
    LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(0,-1,1);
    layout.bottomMargin=dp(12);
    if(column==1)layout.setMarginStart(dp(12));
    if(i+column<tiles.size()){View tile=tiles.get(i+column);tile.setMinimumHeight(dp(TILE_HEIGHT));row.addView(tile,layout);}
    // The empty half of a short last row is a Space: a plain view takes all the height it is
    // offered, which stretched every tile on a grid shorter than the screen.
    else row.addView(new Space(this),layout);
   }
   add(body,row);rows.add(row);
  }
  // Then every row takes the tallest row's height, before anything is drawn, so the whole grid
  // keeps one tile size even when one card has more to show.
  body.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener(){
   int passes;
   public boolean onPreDraw(){
    int tallest=0;for(LinearLayout row:rows)tallest=Math.max(tallest,row.getHeight());
    boolean changed=false;
    for(LinearLayout row:rows)if(row.getHeight()!=tallest){ViewGroup.LayoutParams layout=row.getLayoutParams();layout.height=tallest;row.setLayoutParams(layout);changed=true;}
    // Skip this frame and lay out again until the rows agree; a few passes always settle it.
    if(changed&&++passes<4)return false;
    body.getViewTreeObserver().removeOnPreDrawListener(this);
    slide(before);
    return true;
   }
  });
 }
 /**
  * Tiles whose place changed glide from the old place to the new one, so a card climbing past
  * another as its spend grows is seen moving rather than jumping.
  */
 void slide(Map<Integer,int[]> before){
  if(before.isEmpty()||!Motion.on())return;
  for(Map.Entry<Integer,View> entry:tileViews.entrySet()){
   int[] was=before.get(entry.getKey());if(was==null)continue;
   View tile=entry.getValue();int[] now=place(tile);
   if(was[0]==now[0]&&was[1]==now[1])continue;
   tile.setTranslationX(was[0]-now[0]);tile.setTranslationY(was[1]-now[1]);
   tile.animate().translationX(0f).translationY(0f).setStartDelay(0).setDuration(Motion.LONG).setInterpolator(Motion.SETTLE).start();
  }
 }
 /** The width inside a tile, for fitting its figures to one line. */
 int tileTextWidth(){return (getResources().getDisplayMetrics().widthPixels-dp(40)-dp(12))/2-dp(32);}
 /** One line: the text shrinks, no smaller than {@code minSp}, until it fits, then ellipsizes. */
 void fit(TextView view,int width,float minSp){
  view.setSingleLine(true);view.setEllipsize(android.text.TextUtils.TruncateAt.END);
  float smallest=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,minSp,getResources().getDisplayMetrics());
  float size=view.getTextSize();String value=view.getText().toString();
  while(size>smallest&&view.getPaint().measureText(value)>width){
   size=Math.max(smallest,size-getResources().getDisplayMetrics().density);
   view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size);
  }
 }
 /** The floating Recent pill: an icon and a label, tucked to the icon alone while scrolling down. */
 LinearLayout pill(){
  // A redraw replaces the pill, so an animation still running belongs to the old one.
  if(pillMotion!=null){pillMotion.cancel();pillMotion=null;}
  LinearLayout p=new LinearLayout(this);p.setGravity(Gravity.CENTER_VERTICAL);p.setPadding(dp(16),0,dp(20),0);
  int ripple=Color.argb(56,Color.red(ON_ACCENT),Color.green(ON_ACCENT),Color.blue(ON_ACCENT));
  p.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(ripple),background(MINT,28),background(Color.WHITE,28)));
  p.setElevation(dp(6));
  ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_recent);icon.setImageTintList(ColorStateList.valueOf(ON_ACCENT));
  p.addView(icon,new LinearLayout.LayoutParams(dp(24),dp(24)));
  pillLabel=text("Recent",15,ON_ACCENT,true);pillLabel.setSingleLine(true);
  LinearLayout.LayoutParams label=new LinearLayout.LayoutParams(-2,-2);label.setMarginStart(dp(10));
  p.addView(pillLabel,label);
  pillCollapsed=false;
  p.setOnClickListener(v->open(new Intent(this,RecentActivity.class)));
  p.setContentDescription("Recent: transactions from all cards");
  Motion.pressable(p);
  return p;
 }
 void collapsePill(final boolean collapse){
  if(pill==null||pillLabel==null||collapse==pillCollapsed)return;
  pillCollapsed=collapse;
  if(pillMotion!=null)pillMotion.cancel();
  pillLabel.measure(View.MeasureSpec.UNSPECIFIED,View.MeasureSpec.UNSPECIFIED);
  final int full=pillLabel.getMeasuredWidth();
  final LinearLayout.LayoutParams label=(LinearLayout.LayoutParams)pillLabel.getLayoutParams();
  final float from=label.width<0?1f:Math.min(1f,label.width/(float)Math.max(1,full)),to=collapse?0f:1f;
  pillMotion=android.animation.ValueAnimator.ofFloat(from,to);
  pillMotion.setDuration(Motion.on()?Motion.SHORT+40:0);pillMotion.setInterpolator(Motion.EASE);
  pillMotion.addUpdateListener(a->{
   float shown=(float)a.getAnimatedValue();
   label.width=Math.round(full*shown);label.setMarginStart(Math.round(dp(10)*shown));
   pillLabel.setAlpha(shown);pillLabel.setLayoutParams(label);
   pill.setPadding(dp(16),0,dp(16)+Math.round(dp(4)*shown),0);
  });
  pillMotion.start();
 }
 View tile(final CardBook.Card card){
  SharedPreferences p=Cards.prefs(this,card.id);
  RewardPlan plan=Cards.plan(this,card.id);
  Rewards.Totals totals=TILES.get(card.id);
  boolean ready=totals!=null;
  if(!ready)totals=new Rewards.Totals();
  boolean capped=!RewardPlan.CAP_NONE.equals(plan.capBasis)&&plan.capAmount>0;
  long earned=capped?totals.cappedReward:totals.reward;
  String four=p.getString("last4","");
  LinearLayout tile=column();
  tile.setPadding(dp(16),dp(16),dp(16),dp(16));
  tile.setBackground(Palette.gradient(card.accent,dp(26)));
  tile.setForeground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(46,255,255,255)),null,background(Color.WHITE,26)));
  tile.setElevation(dp(2));
  Motion.pressable(tile);
  // The tile leads with what was spent this period; the reward it earned sits under it.
  String earnedText=plan.pointsUnit()?earned+(earned==1?" pt":" pts"):cash(earned);
  // Names and figures keep to one line each, shrinking a little rather than wrapping.
  int width=tileTextWidth();
  TextView name=text(card.name,17,Color.WHITE,true);fit(name,width,14);add(tile,name);
  TextView issuer=text(card.issuer+(four.isEmpty()?"":"  ···· "+four),12,Color.rgb(202,220,222),false);fit(issuer,width,11);add(tile,issuer);
  gap(tile,8);
  TextView spent=text(ready?cash(totals.netSpend):"—",24,Color.WHITE,true);fit(spent,width,16);add(tile,spent);
  TextView spentLabel=text(!ready?"loading…":totals.reversed>0?"net, after "+cash(totals.reversed)+" credited":plan.calendarMonth()?"spent this month":"spent this period",11,Color.rgb(202,220,222),false);fit(spentLabel,width,9);add(tile,spentLabel);
  gap(tile,6);
  TextView reward=text(!ready?" ":capped?earnedText+" of "+(plan.pointsUnit()?plan.capAmount+" pts":cash(plan.capAmount)):earnedText+" earned",13,ON_TILE,true);fit(reward,width,10);add(tile,reward);
  if(capped){
   ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
   bar.setMax(1000);bar.setProgress(ready?(int)Math.min(1000,earned*1000/Math.max(1,plan.capAmount)):0);
   bar.setProgressTintList(ColorStateList.valueOf(ON_TILE));bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.argb(60,255,255,255)));
   LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);layout.topMargin=dp(6);
   tile.addView(bar,layout);
  }
  LinearLayout footer=new LinearLayout(this);footer.setGravity(Gravity.BOTTOM);
  if(ready&&totals.review>0)footer.addView(text("● "+totals.review+" to review",11,Color.rgb(255,173,144),true),new LinearLayout.LayoutParams(0,-2,1));
  LinearLayout.LayoutParams footerLayout=new LinearLayout.LayoutParams(-1,0,1);
  footerLayout.topMargin=dp(4);
  tile.addView(footer,footerLayout);
  tile.setOnClickListener(v->open(new Intent(this,MainActivity.class).putExtra(Cards.EXTRA_CARD,card.id)));
  tile.setOnLongClickListener(v->{manage(card);return true;});
  tile.setContentDescription(card.name+", "+card.issuer+(four.isEmpty()?"":" ending "+four)+", "
   +(ready?cash(totals.netSpend)+" net spent this period, "+earnedText+" earned"
   +(totals.review>0?", "+totals.review+" to review":""):"loading")+". Tap to open, press and hold to manage.");
  return tile;
 }
 View addTile(final CardBook book){
  LinearLayout tile=column();
  tile.setGravity(Gravity.CENTER);
  tile.setPadding(dp(16),dp(16),dp(16),dp(16));
  GradientDrawable outline=background(SURFACE,26);outline.setStroke(dp(1),TAB_BORDER);
  tile.setForeground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(40,Color.red(INK),Color.green(INK),Color.blue(INK))),null,background(Color.WHITE,26)));
  Motion.pressable(tile);
  tile.setBackground(outline);
  TextView plus=text("+",30,INK,true);plus.setGravity(Gravity.CENTER);
  add(tile,plus);
  TextView label=text(book.isEmpty()?"Add a card":"Add another card",13,MUTED,false);label.setGravity(Gravity.CENTER);
  add(tile,label);
  tile.setOnClickListener(v->addCard());
  tile.setContentDescription("Add a card");
  return tile;
 }

 void addCard(){
  LinearLayout l=column();l.setPadding(dp(24),dp(6),dp(24),dp(6));
  final EditText name=input(l,"Card name, for example Axis Ace","",1);
  final EditText issuer=input(l,"Bank name as its messages write it","",1);
  final EditText last4=input(l,"Last four digits","",2);
  last4.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
  final EditText day=input(l,"Statement closing day (1 to 31), or 0 for calendar month","0",2);
  add(l,text("Reward plan",13,MUTED,true));
  final List<RewardPlan> presets=RewardPlan.presets();
  String[] names=new String[presets.size()];
  for(int i=0;i<names.length;i++)names[i]=presets.get(i).name;
  final Spinner plan=new Spinner(this);
  plan.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
  add(l,plan);gap(l,8);
  add(l,text("Pick the closest one; you can edit every rate afterwards in the card's own settings.",12,MUTED,false));
  final CheckBox capture=new CheckBox(this);
  capture.setText("Add this card's alerts automatically");capture.setChecked(true);
  add(l,capture);
  ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.addView(l);
  final AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Add a card").setView(scroll)
   .setPositiveButton("Add",null).setNegativeButton("Cancel",null).create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   try{
    String digits=last4.getText().toString().trim();
    if(!digits.isEmpty()&&!digits.matches("[0-9]{4}")){toast("Enter all four digits, or leave them blank for now.");return;}
    int statementDay=SettingsValues.day(day.getText().toString());
    CardBook.Card card=Cards.create(this,name.getText().toString(),issuer.getText().toString(),"",
     presets.get(plan.getSelectedItemPosition()),digits,statementDay,capture.isChecked());
    dialog.dismiss();
    offerRestore(card);
   }catch(IllegalArgumentException error){toast(error.getMessage());}
  }));
  dialog.show();
 }
 void offerRestore(final CardBook.Card card){
  draw();
  new AlertDialog.Builder(this).setTitle(card.name+" added")
   .setMessage("Open it now, or restore a backup into it if you are moving from another install of this app.")
   .setNegativeButton("Open the card",(d,w)->open(new Intent(this,MainActivity.class).putExtra(Cards.EXTRA_CARD,card.id)))
   .setPositiveButton("Restore a backup",(d,w)->open(new Intent(this,MainActivity.class).putExtra(Cards.EXTRA_CARD,card.id).putExtra(MainActivity.EXTRA_RESTORE,true)))
   .show();
 }
 void manage(final CardBook.Card card){
  new AlertDialog.Builder(this).setTitle(card.name).setItems(
   new String[]{"Rename and recolour","Move earlier","Move later","Open card settings","Remove this card"},
   (d,which)->{
    if(which==0){rename(card);return;}
    if(which==1||which==2){
     CardBook book=Cards.book(this);book.move(card.id,which==1?-1:1);Cards.save(this,book);draw();return;
    }
    if(which==3){open(new Intent(this,MainActivity.class).putExtra(Cards.EXTRA_CARD,card.id).putExtra(MainActivity.EXTRA_SETTINGS,true));return;}
    confirmRemove(card);
   }).setNegativeButton("Close",null).show();
 }
 void rename(final CardBook.Card card){
  LinearLayout l=column();l.setPadding(dp(24),dp(6),dp(24),dp(6));
  final EditText name=input(l,"Card name",card.name,1);
  add(l,text("Tile colour",13,MUTED,true));
  final Spinner colour=new Spinner(this);
  String[] names=new String[CardBook.ACCENTS.length];
  int selected=0;
  for(int i=0;i<names.length;i++){
   names[i]="Colour "+(i+1);
   if(CardBook.ACCENTS[i]==card.accent)selected=i;
  }
  colour.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
  colour.setSelection(selected);
  add(l,colour);
  ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.addView(l);
  new AlertDialog.Builder(this).setTitle("Rename and recolour").setView(scroll)
   .setNegativeButton("Cancel",null)
   .setPositiveButton("Save",(d,w)->{
    try{
     CardBook book=Cards.book(this);
     CardBook.Card current=book.get(card.id);
     if(current==null)return;
     book.replace(current.with(name.getText().toString(),current.issuer,current.senders,CardBook.ACCENTS[colour.getSelectedItemPosition()],current.capture));
     Cards.save(this,book);draw();
    }catch(IllegalArgumentException error){toast(error.getMessage());}
   }).show();
 }
 void confirmRemove(final CardBook.Card card){
  new AlertDialog.Builder(this).setTitle("Remove "+card.name+"?")
   .setMessage("This deletes that card's transactions, merchant mappings and settings on this phone. Other cards are untouched. Export a backup from the card's own settings first if you want to keep it.")
   .setNegativeButton("Cancel",null)
   .setPositiveButton("Remove",(d,w)->{Cards.delete(this,card.id);toast(card.name+" removed");draw();})
   .show();
 }
 EditText input(LinearLayout parent,String label,String value,int type){
  TextView caption=text(label,13,MUTED,false);caption.setPadding(dp(4),0,dp(4),dp(6));add(parent,caption);
  EditText field=new EditText(this);
  field.setText(value);field.setTextSize(16);field.setTextColor(INK);field.setHintTextColor(MUTED);field.setInputType(type);field.setSingleLine(true);
  add(parent,field);gap(parent,14);
  return field;
 }
}
