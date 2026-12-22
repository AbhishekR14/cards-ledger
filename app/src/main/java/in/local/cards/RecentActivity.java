package in.local.cards;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Every card's recent transactions in one timeline, opened from the Recent pill on the grid.
 *
 * <p>Each card's ledger is read off the main thread, then {@link Recent} merges, filters and
 * groups the rows. Tapping a row opens its card's Activity with that transaction's editor showing.
 */
public class RecentActivity extends Activity {
 int INK,MUTED,BG,SURFACE,CORAL,SUCCESS,ACCENT,ON_ACCENT,TAB_BG,TAB_BORDER,NOTICE,ON_NOTICE;
 boolean darkMode,registered,entrance=true;
 SharedPreferences g;
 LinearLayout root,body;ScrollView scroll;
 String filter=Recent.ALL;int days=Recent.PAGE_DAYS;
 /** What was read from every card, replaced whole on each load so a draw never sees half of one. */
 Snapshot data;
 static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 static final ZoneId ZONE=ZoneId.of("Asia/Kolkata");
 final BroadcastReceiver changed=new BroadcastReceiver(){public void onReceive(Context c,Intent i){load();}};

 static final class Snapshot {
  final List<Integer> order=new ArrayList<>();
  final Map<Integer,List<Engine.Tx>> rows=new HashMap<>();
  final Map<Integer,CardBook.Card> cards=new HashMap<>();
  final Map<Integer,String[]> labels=new HashMap<>();
  final Map<Integer,String> last4=new HashMap<>();
 }

 @Override public void onCreate(Bundle state){
  g=Cards.global(this);
  darkMode=Palette.dark(this,g.getString("theme","system"));
  setTheme(darkMode?R.style.AppTheme_Dark:R.style.AppTheme_Light);
  super.onCreate(state);
  Palette palette=Palette.of(this,darkMode);
  INK=palette.ink;MUTED=palette.muted;BG=palette.background;SURFACE=palette.surface;CORAL=palette.attention;
  SUCCESS=palette.success;ACCENT=palette.accent;ON_ACCENT=palette.onAccent;TAB_BG=palette.surfaceHigh;
  TAB_BORDER=palette.outline;NOTICE=palette.notice;ON_NOTICE=palette.onNotice;
  styleSystemBars();
  if(state==null&&Build.VERSION.SDK_INT>=34)overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN,R.anim.enter_forward,R.anim.exit_forward);
  if(state!=null){filter=state.getString("filter",Recent.ALL);days=state.getInt("days",Recent.PAGE_DAYS);}
  draw();
 }
 @SuppressWarnings("deprecation")
 void styleSystemBars(){
  if(Build.VERSION.SDK_INT<35){getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);}
  if(Build.VERSION.SDK_INT>=30){
   WindowInsetsController c=getWindow().getDecorView().getWindowInsetsController();
   if(c!=null){int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;c.setSystemBarsAppearance(darkMode?0:mask,mask);}
  }else getWindow().getDecorView().setSystemUiVisibility(darkMode?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
 }
 @Override public void onSaveInstanceState(Bundle state){state.putString("filter",filter);state.putInt("days",days);super.onSaveInstanceState(state);}
 @Override public void onResume(){
  super.onResume();
  IntentFilter f=new IntentFilter("in.local.cards.CHANGED");
  if(Build.VERSION.SDK_INT>=33)registerReceiver(changed,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(changed,f);
  registered=true;
  load();
 }
 @Override public void onPause(){if(registered){unregisterReceiver(changed);registered=false;}super.onPause();}
 @Override public void onDestroy(){if(velocity!=null){velocity.recycle();velocity=null;}super.onDestroy();}
 @SuppressWarnings("deprecation")
 @Override public void finish(){
  super.finish();
  if(Build.VERSION.SDK_INT>=34)overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE,R.anim.enter_back,R.anim.exit_back);
  else overridePendingTransition(R.anim.enter_back,R.anim.exit_back);
 }
 @SuppressWarnings("deprecation")
 void openTx(int cardId,long txId){
  startActivity(new Intent(this,MainActivity.class).putExtra(Cards.EXTRA_CARD,cardId).putExtra(MainActivity.EXTRA_TX,txId));
  if(Build.VERSION.SDK_INT<34)overridePendingTransition(R.anim.enter_forward,R.anim.exit_forward);
 }

 /** Reads every card's ledger in the background, then redraws with what it found. */
 void load(){
  final Context app=getApplicationContext();
  final List<CardBook.Card> cards=new ArrayList<>(Cards.book(this).cards());
  WORK.execute(()->{
   Snapshot next=new Snapshot();
   for(CardBook.Card card:cards){
    try(Store store=Cards.store(app,card.id)){
     next.rows.put(card.id,store.all());
     next.order.add(card.id);next.cards.put(card.id,card);
     next.labels.put(card.id,Cards.plan(app,card.id).labels());
     next.last4.put(card.id,Cards.prefs(app,card.id).getString("last4",""));
    }catch(RuntimeException ignored){}
   }
   runOnUiThread(()->{if(isFinishing()||isDestroyed())return;data=next;draw();});
  });
 }

 int dp(float n){return (int)(getResources().getDisplayMetrics().density*n+0.5f);}
 TextView text(String value,int size,int color,boolean bold){
  TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("tnum");t.setLineSpacing(dp(2),1);
  if(bold)t.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
  return t;
 }
 LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
 GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 void add(LinearLayout parent,View child){parent.addView(child,new LinearLayout.LayoutParams(-1,-2));}
 void gap(LinearLayout parent,int height){View v=new View(this);parent.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
 String cash(long paise){return java.text.NumberFormat.getCurrencyInstance(new Locale("en","IN")).format(paise/100d);}
 android.graphics.drawable.Drawable ripple(int radius){
  return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(36,Color.red(INK),Color.green(INK),Color.blue(INK))),null,bg(Color.WHITE,radius));
 }
 Button button(String label,View.OnClickListener click){
  Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(ON_ACCENT);b.setTextSize(14);b.setMinHeight(dp(48));
  b.setBackgroundTintList(null);
  b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(56,Color.red(ON_ACCENT),Color.green(ON_ACCENT),Color.blue(ON_ACCENT))),bg(ACCENT,24),bg(Color.WHITE,24)));
  b.setPadding(dp(20),dp(10),dp(20),dp(10));b.setStateListAnimator(null);b.setElevation(0);b.setOnClickListener(click);return b;
 }
 /** A filter chip, filled when chosen, like the tabs on a card's screen. */
 Button chip(String label,boolean selected,boolean attention,View.OnClickListener click){
  Button b=button(label,click);
  int fill=selected?ACCENT:attention?NOTICE:TAB_BG,foreground=selected?ON_ACCENT:attention?ON_NOTICE:INK,outline=selected?ACCENT:attention?CORAL:TAB_BORDER;
  GradientDrawable shape=bg(fill,18);shape.setStroke(dp(1),outline);
  b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Color.argb(48,Color.red(foreground),Color.green(foreground),Color.blue(foreground))),shape,bg(Color.WHITE,18)));
  b.setTextColor(foreground);b.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));b.setTextSize(13);
  b.setPadding(dp(8),dp(4),dp(8),dp(4));b.setSelected(selected);b.setElevation(dp(1));
  return b;
 }

 void draw(){
  int keep=scroll==null?0:scroll.getScrollY();boolean sameList=scroll!=null&&!entrance;
  root=column();root.setBackgroundColor(BG);root.setPadding(dp(20),dp(12),dp(20),0);setContentView(root);
  root.setOnApplyWindowInsetsListener((v,insets)->{int[] bars=HomeActivity.systemBarInsets(insets);root.setPadding(dp(20),Math.max(dp(12),bars[0])+dp(14),dp(20),bars[1]);return insets;});
  LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
  Button back=button("‹",v->finish());back.setContentDescription("Back to all cards");
  top.addView(back,new LinearLayout.LayoutParams(dp(46),dp(46)));
  LinearLayout.LayoutParams titleLayout=new LinearLayout.LayoutParams(0,-2,1);titleLayout.setMarginStart(dp(10));
  top.addView(text("Recent activity",25,INK,true),titleLayout);
  add(root,top);
  add(root,text("All cards · last "+days+" days",13,MUTED,false));
  gap(root,12);
  LocalDate today=LocalDate.now(ZONE),since=today.minusDays(days-1);
  int review=data==null?0:Recent.reviewCount(data.rows,since);
  LinearLayout chips=new LinearLayout(this);
  String[][] options={{Recent.ALL,"All"},{Recent.REVIEW,"Needs review"+(review>0?" ("+review+")":"")},{Recent.CREDITS,"Credits"}};
  for(String[] option:options){
   boolean selected=filter.equals(option[0]);
   Button b=chip(option[1],selected,option[0].equals(Recent.REVIEW)&&review>0,v->{if(!filter.equals(option[0])){filter=option[0];scroll=null;fadeNext=true;draw();}});
   b.setContentDescription(option[1]+(selected?", selected":", tap to show"));
   LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(option[0].equals(Recent.REVIEW)?-2:0,dp(42),option[0].equals(Recent.REVIEW)?0:1);
   if(chips.getChildCount()>0)layout.setMarginStart(dp(6));
   chips.addView(b,layout);
  }
  add(root,chips);gap(root,10);
  scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
  root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  body=column();body.setPadding(0,dp(4),0,dp(24));scroll.addView(body);
  if(data==null)return;
  List<Recent.Entry> entries=Recent.merge(data.rows,data.order,since,filter);
  for(Recent.Day day:Recent.byDay(entries))day(day,today);
  if(entries.isEmpty())empty();
  if(Recent.hasOlder(data.rows,since,filter)){
   gap(body,6);
   Button older=button("Show older",v->{days+=Recent.PAGE_DAYS;draw();});
   older.setContentDescription("Show the "+Recent.PAGE_DAYS+" days before these");
   add(body,older);
  }
  if(entrance){Motion.stagger(body,dp(22));entrance=false;}
  else if(fadeNext)Motion.fadeIn(body);
  fadeNext=false;
  // A reload or "Show older" keeps the reader where they were.
  if(sameList&&keep>0){final ScrollView target=scroll;target.post(()->target.scrollTo(0,keep));}
 }
 boolean fadeNext;

 void day(Recent.Day day,LocalDate today){
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.BOTTOM);header.setPadding(dp(4),dp(10),dp(4),dp(8));
  header.addView(text(Recent.dayLabel(day.date,today).toUpperCase(Locale.ENGLISH),11,MUTED,true),new LinearLayout.LayoutParams(0,-2,1));
  long spent=0;
  for(Recent.Entry entry:day.entries){Engine.Tx x=entry.row;if(!Rows.credit(x)&&!x.refund&&!x.duplicate)spent+=x.amount;}
  if(Recent.ALL.equals(filter)&&spent>0)header.addView(text(cash(spent)+" spent",11,MUTED,true));
  add(body,header);
  for(Recent.Entry entry:day.entries)row(entry);
 }

 String label(int cardId,int category){
  String[] labels=data.labels.get(cardId);
  return labels!=null&&category>=0&&category<labels.length?labels[category]:RewardPlan.UNKNOWN;
 }
 /** The short status under a row, worded as the card's own Activity words it. */
 String status(int cardId,Engine.Tx x){
  if(Rows.credit(x))return x.category>0?"Reverses "+label(cardId,x.category)+(x.confirmed?"":" · suggested"):"Paid to the card";
  if(x.refund)return x.linked.isEmpty()?"Refund · link to its purchase":"Refund";
  if(x.duplicate)return "Possible duplicate";
  return label(cardId,x.category)+(x.category>0&&!x.confirmed?" · suggested":"");
 }

 void row(Recent.Entry entry){
  final Engine.Tx x=entry.row;final CardBook.Card card=data.cards.get(entry.cardId);
  boolean credit=Rows.credit(x),needs=Rows.needsReview(x),back=credit||x.refund;
  String four=data.last4.get(entry.cardId);
  LinearLayout r=new LinearLayout(this);
  r.setPadding(dp(12),dp(14),dp(16),dp(14));r.setBackground(bg(SURFACE,22));r.setForeground(ripple(22));
  View stripe=new View(this);stripe.setBackground(bg(card.accent,3));
  LinearLayout.LayoutParams stripeLayout=new LinearLayout.LayoutParams(dp(5),-1);stripeLayout.setMarginEnd(dp(12));
  r.addView(stripe,stripeLayout);
  LinearLayout c=column();
  LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);
  TextView merchant=text(x.merchant,16,INK,true);merchant.setSingleLine(true);merchant.setEllipsize(TextUtils.TruncateAt.END);
  line.addView(merchant,new LinearLayout.LayoutParams(0,-2,1));
  TextView amount=text((back?"−":"")+cash(x.amount),16,back?SUCCESS:INK,true);
  LinearLayout.LayoutParams amountLayout=new LinearLayout.LayoutParams(-2,-2);amountLayout.setMarginStart(dp(10));
  line.addView(amount,amountLayout);
  add(c,line);gap(c,3);
  String status=status(entry.cardId,x);
  TextView detail=text(card.name+(four==null||four.isEmpty()?"":" ···· "+four)+" · "+status+(needs?" · review":""),12,needs?CORAL:MUTED,false);
  detail.setMaxLines(2);detail.setEllipsize(TextUtils.TruncateAt.END);
  add(c,detail);
  r.addView(c,new LinearLayout.LayoutParams(0,-2,1));
  r.setOnClickListener(v->openTx(entry.cardId,x.id));
  r.setContentDescription(x.merchant+", "+(back?"credit of ":"")+cash(x.amount)+", "+card.name+", "+status+(needs?", needs review":"")+". Tap to open.");
  LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(-1,-2);layout.bottomMargin=dp(8);
  body.addView(r,layout);
 }

 void empty(){
  LinearLayout c=column();c.setPadding(dp(20),dp(20),dp(20),dp(20));c.setBackground(bg(SURFACE,26));
  String title=Recent.REVIEW.equals(filter)?"All caught up":Recent.CREDITS.equals(filter)?"No credits":"Nothing yet";
  String detail=Recent.REVIEW.equals(filter)?"Nothing needs review in the last "+days+" days."
   :Recent.CREDITS.equals(filter)?"No payments, reversals or refunds in the last "+days+" days."
   :"No transactions in the last "+days+" days. Purchases captured or added on any card appear here.";
  add(c,text(title,22,INK,true));gap(c,6);add(c,text(detail,14,MUTED,false));
  add(body,c);
 }

 /*
  * A right drag carries the page off and goes back, as on a card's own screen. Anything short of a
  * third of the screen, or a flick, springs back. Vertical scrolling is untouched.
  */
 float downX,downY,origin;boolean dragging,decided;VelocityTracker velocity;
 int screenWidth(){return Math.max(1,getWindow().getDecorView().getWidth());}
 @Override public boolean dispatchTouchEvent(MotionEvent event){
  if(scroll==null)return super.dispatchTouchEvent(event);
  int action=event.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   downX=event.getRawX();downY=event.getRawY();dragging=false;decided=false;
   if(velocity!=null)velocity.recycle();
   velocity=VelocityTracker.obtain();
  }
  if(velocity!=null)velocity.addMovement(event);
  if(action==MotionEvent.ACTION_MOVE&&!decided){
   float dx=event.getRawX()-downX,dy=event.getRawY()-downY,slop=ViewConfiguration.get(this).getScaledTouchSlop()*1.5f;
   if(dx>slop&&Math.abs(dx)>Math.abs(dy)*1.5f){
    decided=true;dragging=true;origin=event.getRawX();
    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
    super.dispatchTouchEvent(cancel);cancel.recycle();
   }else if(Math.abs(dx)>slop||Math.abs(dy)>slop)decided=true;
  }
  if(!dragging)return super.dispatchTouchEvent(event);
  float move=Math.max(0f,event.getRawX()-origin);
  if(action==MotionEvent.ACTION_MOVE){
   root.setTranslationX(move*0.9f);
   root.setAlpha(1f-Math.min(0.45f,move/(screenWidth()*1.3f)));
   return true;
  }
  if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
   dragging=false;
   float vx=0f;
   if(velocity!=null){velocity.computeCurrentVelocity(1000);vx=velocity.getXVelocity();velocity.recycle();velocity=null;}
   boolean far=move>screenWidth()*0.3f,flung=vx>dp(600)&&move>dp(24);
   if(action==MotionEvent.ACTION_UP&&(far||flung))
    root.animate().translationX(screenWidth()).alpha(0f).setDuration(Motion.SHORT).setInterpolator(Motion.EASE).withEndAction(this::finish).start();
   else root.animate().translationX(0f).alpha(1f).setDuration(Motion.MEDIUM).setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
  }
  return true;
 }
}
