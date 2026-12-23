package in.local.cards;

import java.util.*;

/**
 * A ledger row: an {@link Engine.Tx} plus what the app records beyond a purchase.
 *
 * <p>The purchase parser rejects a payment or a credit outright, because it reads spending. The
 * app keeps them anyway, since a card's statement is not only what you spent. A credit is held in
 * the same table and read back as a {@link Row}, which is an {@code Engine.Tx}, so every piece of
 * code that handles a purchase still handles it; the calculations decide what a credit counts as.
 *
 * <p>The extra field lives in this subclass and is read through {@link #credit(Engine.Tx)}.
 */
public final class Rows {
 private Rows(){}

 public static final class Row extends Engine.Tx {
  /** Money posted to the card rather than spent on it: a bill payment, a reversal, a cashback. */
  public boolean credit;
 }

 /** True when this row is money posted to the card rather than spend. */
 public static boolean credit(Engine.Tx row){return row instanceof Row&&((Row)row).credit;}

 /** A copy of {@code row} that can carry the credit flag. */
 public static Row asRow(Engine.Tx row){
  if(row instanceof Row)return (Row)row;
  Row out=new Row();
  out.id=row.id;out.amount=row.amount;out.merchant=row.merchant;out.date=row.date;out.category=row.category;
  out.confirmed=row.confirmed;out.refund=row.refund;out.duplicate=row.duplicate;out.active=row.active;
  out.received=row.received;out.source=row.source;out.event=row.event;out.linked=row.linked;
  return out;
 }
 public static Row credited(long amount,String date,String note,long received,String source,String event){
  Row row=new Row();
  row.credit=true;row.amount=amount;row.date=date;row.merchant=note;row.received=received;
  row.source=source;row.event=event;row.confirmed=true;row.category=0;
  return row;
 }

 /** Only the spending rows, for calculations and counts written for purchases. */
 public static List<Engine.Tx> purchases(List<Engine.Tx> rows){
  List<Engine.Tx> out=new ArrayList<>();
  for(Engine.Tx row:rows)if(!credit(row))out.add(row);
  return out;
 }
 /**
  * True when a row still wants a look. A purchase follows Engine's rule. A credit only does
  * when the category it reverses was suggested rather than chosen, because a wrong suggestion
  * would take a reward back that was never lost.
  */
 public static boolean needsReview(Engine.Tx row){
  if(credit(row))return row.category>0&&!row.confirmed;
  return Engine.needsReview(row);
 }
 public static int reviewCount(List<Engine.Tx> rows,java.time.LocalDate start,java.time.LocalDate end){
  int count=0;
  for(Engine.Tx row:rows){
   if(!row.active||!needsReview(row))continue;
   java.time.LocalDate date=java.time.LocalDate.parse(row.date);
   if(!date.isBefore(start)&&!date.isAfter(end))count++;
  }
  return count;
 }
 /** How far back a credit looks for the purchase it might be reversing. */
 public static final int MATCH_DAYS=60;
 /**
  * The category of the purchase a credit is most likely reversing: the latest active purchase of
  * exactly the same amount, dated on or before the credit and no more than {@link #MATCH_DAYS}
  * earlier. 0 when there is none, which leaves the credit as a plain payment.
  */
 public static int matchCategory(List<Engine.Tx> rows,long amount,String date){
  java.time.LocalDate when;
  try{when=java.time.LocalDate.parse(date);}catch(RuntimeException ignored){return 0;}
  Engine.Tx best=null;java.time.LocalDate bestDate=null;
  for(Engine.Tx row:rows){
   if(credit(row)||row.refund||!row.active||row.duplicate||row.category<=0||row.amount!=amount)continue;
   java.time.LocalDate bought;
   try{bought=java.time.LocalDate.parse(row.date);}catch(RuntimeException ignored){continue;}
   if(bought.isAfter(when)||bought.isBefore(when.minusDays(MATCH_DAYS)))continue;
   if(best==null||bought.isAfter(bestDate)||(bought.equals(bestDate)&&row.id>best.id)){best=row;bestDate=bought;}
  }
  return best==null?0:best.category;
 }
 /** A purchase offered as the one a refund belongs to. */
 public static final class Choice {
  public final Engine.Tx purchase;
  /** What is left of the purchase after its other linked refunds, in paise. */
  public final long left;
  /** False when the refund is more than what is left, so it cannot be linked here. */
  public final boolean fits;
  public final boolean sameAmount,sameMerchant;
  Choice(Engine.Tx purchase,long left,Engine.Tx refund){
   this.purchase=purchase;this.left=left;fits=left>=refund.amount;
   boolean before=purchase.date.compareTo(refund.date)<=0;
   sameAmount=fits&&before&&purchase.amount==refund.amount;
   sameMerchant=fits&&before&&alike(purchase.merchant,refund.merchant);
  }
  int score(){return (sameAmount?2:0)+(sameMerchant?1:0);}
 }
 /**
  * Every purchase on the card, for linking a refund to: those of the refund's amount or merchant
  * first, then the rest, newest first. A purchase too small for the refund is still listed.
  */
 public static List<Choice> refundChoices(List<Engine.Tx> rows,Engine.Tx refund){
  Map<String,Long> used=new HashMap<>();
  for(Engine.Tx row:rows)if(row.active&&row.refund&&row.id!=refund.id&&!row.linked.isEmpty())
   used.put(row.linked,(used.containsKey(row.linked)?used.get(row.linked):0L)+row.amount);
  List<Choice> out=new ArrayList<>();
  for(Engine.Tx row:rows){
   if(!row.active||row.refund||credit(row)||row.id==refund.id)continue;
   Long taken=used.get(String.valueOf(row.id));
   out.add(new Choice(row,Math.max(0,row.amount-(taken==null?0:taken)),refund));
  }
  Collections.sort(out,(a,b)->{
   if(a.score()!=b.score())return b.score()-a.score();
   int byDate=b.purchase.date.compareTo(a.purchase.date);
   return byDate!=0?byDate:Long.compare(b.purchase.id,a.purchase.id);
  });
  return out;
 }
 /** "AMAZON" and "AMAZON PAY IN R" are alike; a name the alert did not give is like nothing. */
 private static boolean alike(String a,String b){
  String x=Alerts.fold(a),y=Alerts.fold(b);
  if(x.length()<3||y.length()<3||x.equals("unknown merchant")||y.equals("unknown merchant"))return false;
  return (" "+x+" ").contains(" "+y+" ")||(" "+y+" ").contains(" "+x+" ");
 }
 /** Turns a refund or a credit into a refund of {@code purchase}. */
 public static void link(Row row,Engine.Tx purchase){
  row.credit=false;row.refund=true;row.category=0;row.linked=String.valueOf(purchase.id);row.confirmed=true;
 }
 /** Turns a refund back into money paid to the card, which touches no purchase. */
 public static void unrefund(Row row){
  row.refund=false;row.credit=true;row.category=0;row.linked="";row.confirmed=true;
 }
 /** What was posted to the card in the period, in paise. */
 public static long credits(List<Engine.Tx> rows,java.time.LocalDate start,java.time.LocalDate end){
  long total=0;
  for(Engine.Tx row:rows){
   if(!credit(row)||!row.active)continue;
   java.time.LocalDate date=java.time.LocalDate.parse(row.date);
   if(!date.isBefore(start)&&!date.isAfter(end))total+=row.amount;
  }
  return total;
 }
}
