package in.local.cards;

import java.time.LocalDate;
import java.util.*;

/**
 * Period totals for any {@link RewardPlan}.
 *
 * <p>Transaction selection, refund netting, duplicate handling and the review count follow
 * {@link Engine#totals} exactly; the difference is that rates, buckets and the cap come from the
 * card's plan instead of being fixed to HSBC Live+. With the {@code hsbc-liveplus} preset the two
 * agree to the paise, which {@code RewardsTest} checks against randomised ledgers.
 *
 * <p>Categories that share a rate, cap flag and rounding form one bucket, and the rate is applied
 * once to the bucket total. That is what keeps four categories at 10% rounding identically to
 * Engine's single {@code accelerated/10}.
 */
public final class Rewards {
 /** One rendered row: a bucket of categories paying at the same rate. */
 public static final class Line {
  public final String label; public final long spend,reward; public final boolean capped,paying;
  Line(String label,long spend,long reward,boolean capped,boolean paying){
   this.label=label;this.spend=spend;this.reward=reward;this.capped=capped;this.paying=paying;
  }
 }
 /**
  * How far one paying tier is toward its own ceiling this period. {@code ceiling} is 0 for a tier
  * with no ceiling, and then {@code spendLeft} is -1.
  */
 public static final class Milestone {
  /** "5% · Swiggy app + Online spends", or "4 pts per ₹150 · Everyday spends". */
  public final String label;
  /** Spend in the tier, its reward after the ceiling, the ceiling, and the spend left to reach it. */
  public final long spend,earned,ceiling,spendLeft;
  Milestone(String label,long spend,long earned,long ceiling,long spendLeft){
   this.label=label;this.spend=spend;this.earned=earned;this.ceiling=ceiling;this.spendLeft=spendLeft;
  }
  public boolean capped(){return ceiling>0;}
  public boolean reached(){return ceiling>0&&earned>=ceiling;}
  /** Reward still to earn before the ceiling, never below 0. */
  public long left(){return ceiling>0?Math.max(0,ceiling-Math.max(0,earned)):-1;}
 }
 public static final class Totals {
  /** Spend, in paise. */
  public long totalSpend,cappedSpend,baseSpend,excludedSpend,unknownSpend,refunds;
  /** Reward, in paise for a cashback plan or in points for a points plan. */
  public long cappedReward,cappedRewardBeforeCap,baseReward,reward;
  /** Headroom. {@code -1} when the plan cannot express it. */
  public long remainingSpend=-1,remainingReward=-1;
  /** Payments to the card in the period, which touch neither spend nor rewards. */
  public long paid;
  /** Credits that reverse spending in a category: they reduce that category's spend and reward. */
  public long reversed;
  /** What was spent less what credits reversed. The figure a tile and the Overview lead with. */
  public long netSpend;
  public long[] spendByCategory=new long[0];
  public final List<Line> lines=new ArrayList<>();
  /** One per paying tier, in the plan's order. */
  public final List<Milestone> milestones=new ArrayList<>();
  /** True when any tier has its own ceiling, which is when milestones are worth showing. */
  public boolean hasMilestones(){for(Milestone m:milestones)if(m.capped())return true;return false;}
  public int review;
  /** Cashback value of {@link #reward}, in paise, for a points plan with a stated point value. */
  public long valuePaise(RewardPlan plan){
   return plan.pointsUnit()?reward*plan.pointValuePaise:reward;
  }
 }

 public static Totals totals(List<Engine.Tx> rows,LocalDate start,LocalDate end,RewardPlan plan){
  Totals t=new Totals();
  t.spendByCategory=new long[plan.count()];
  for(Engine.Tx x:rows){
   if(!x.active)continue;
   LocalDate date=LocalDate.parse(x.date);
   if(date.isBefore(start)||date.isAfter(end))continue;
   // A credit with no category is a payment: it touches neither spend nor rewards. A credit
   // with one reverses spending in that category, in the period it posts, so that category's
   // spend and reward go down by what it took back.
   if(Rows.credit(x)){
    if(x.category>0&&plan.category(x.category)!=null){
     t.reversed+=x.amount;t.spendByCategory[x.category]-=x.amount;
     if(!x.confirmed)t.review++;
    }else t.paid+=x.amount;
    continue;
   }
   if(x.refund){if(x.linked.isEmpty()){t.refunds+=x.amount;t.review++;}continue;}
   long net=x.amount;
   for(Engine.Tx refund:rows)if(refund.active&&refund.refund&&refund.linked.equals(String.valueOf(x.id)))net-=refund.amount;
   net=Math.max(0,net);
   if(!x.duplicate)t.totalSpend+=net;
   if(Engine.needsReview(x))t.review++;
   RewardPlan.Category category=plan.category(x.category);
   if(x.duplicate||x.category==0||category==null){t.unknownSpend+=net;continue;}
   t.spendByCategory[x.category]+=net;
  }

  // Collect spend per bucket, keeping the plan's own order.
  Map<String,Long> bucketSpend=new LinkedHashMap<>();
  Map<String,RewardPlan.Category> buckets=new LinkedHashMap<>();
  Map<String,Integer> members=new HashMap<>();
  Map<String,List<String>> names=new HashMap<>();
  for(int index=1;index<plan.count();index++){
   RewardPlan.Category category=plan.category(index);
   String bucket=category.bucket();
   if(!buckets.containsKey(bucket))buckets.put(bucket,category);
   members.put(bucket,(members.containsKey(bucket)?members.get(bucket):0)+1);
   if(!names.containsKey(bucket))names.put(bucket,new ArrayList<String>());
   names.get(bucket).add(category.name);
   bucketSpend.put(bucket,(bucketSpend.containsKey(bucket)?bucketSpend.get(bucket):0L)+t.spendByCategory[index]);
  }

  long capSpendLeft=RewardPlan.CAP_SPEND.equals(plan.capBasis)?plan.capAmount:Long.MAX_VALUE;
  for(Map.Entry<String,RewardPlan.Category> entry:buckets.entrySet()){
   RewardPlan.Category category=entry.getValue();
   long spend=bucketSpend.get(entry.getKey());
   boolean paying=category.rateBps>0||category.points>0;
   long earning=spend,reward;
   if(spend<0){
    // More was reversed than spent in this period: the reward is taken back, as a statement shows it.
    reward=-earn(category,-spend);
   }else{
    if(category.capped&&capSpendLeft!=Long.MAX_VALUE){earning=Math.min(spend,Math.max(0,capSpendLeft));capSpendLeft-=earning;}
    reward=earn(category,earning);
   }
   // A tier with its own ceiling stops there, whatever the plan's shared cap does.
   if(category.ceiling>0)reward=Math.min(category.ceiling,reward);
   if(category.capped){t.cappedSpend+=spend;t.cappedRewardBeforeCap+=reward;}
   else if(paying){t.baseSpend+=spend;t.baseReward+=reward;}
   else t.excludedSpend+=spend;
   // A tier holding one category is named after it ("Amazon (Prime) · 5%"); several categories
   // sharing a rate keep the generic wording, as HSBC's four 10% categories do.
   // Several uncapped categories sharing a tier, as Swiggy and online do on the Ornge card, are
   // named together, because the generic wording would call them "other" spend.
   int count=members.get(entry.getKey());
   String together=join(names.get(entry.getKey()));
   t.lines.add(new Line(count==1?category.label():category.capped?label(category):together+" · "+rate(category),spend,reward,category.capped,paying));
   if(paying)t.milestones.add(new Milestone(rate(category)+" · "+(count==1?category.name:together),spend,reward,category.ceiling,
    category.ceiling>0&&reward<category.ceiling?Math.max(0,needed(category,category.ceiling)-Math.max(0,spend)):category.ceiling>0?0:-1));
  }

  t.cappedReward=RewardPlan.CAP_REWARD.equals(plan.capBasis)?Math.min(plan.capAmount,t.cappedRewardBeforeCap):t.cappedRewardBeforeCap;
  t.reward=t.cappedReward+t.baseReward;

  RewardPlan.Category single=plan.singleCappedRate();
  long countedCapped=Math.max(0,t.cappedSpend);
  if(RewardPlan.CAP_SPEND.equals(plan.capBasis))t.remainingSpend=Math.max(0,plan.capAmount-countedCapped);
  else if(RewardPlan.CAP_REWARD.equals(plan.capBasis)&&single!=null&&!single.pointsBased()&&single.rateBps>0)
   t.remainingSpend=Math.max(0,plan.capAmount*10000/single.rateBps-countedCapped);
  else if(RewardPlan.CAP_REWARD.equals(plan.capBasis)&&single!=null&&single.pointsBased()&&single.points>0)
   t.remainingSpend=Math.max(0,plan.capAmount*single.blockPaise/single.points-countedCapped);
  if(RewardPlan.CAP_REWARD.equals(plan.capBasis))t.remainingReward=Math.max(0,plan.capAmount-t.cappedReward);
  t.netSpend=t.totalSpend-t.reversed;
  return t;
 }

 /**
  * The reward a bucket earns on {@code spend}, in paise or points.
  *
  * <p>Rounding mirrors Engine rather than improving on it: {@code floor} truncates, as
  * {@code Engine.totals} does for accelerated cashback with its {@code accelerated/10}, and
  * {@code round} goes through the same {@code Math.round(spend*rate)} double that Engine uses
  * for the base rate. Reproducing that exactly is what lets the HSBC Live+ tile's figures agree with
  * Engine to the paise.
  */
 public static long earn(RewardPlan.Category category,long spend){
  if(spend<=0)return 0;
  if(category.pointsBased()){
   if(category.blockPaise<=0||category.points<=0)return 0;
   return category.round?Math.round(spend*((double)category.points/category.blockPaise)):spend/category.blockPaise*category.points;
  }
  if(category.rateBps<=0)return 0;
  return category.round?Math.round(spend*(category.rateBps/10000.0)):spend*category.rateBps/10000;
 }

 /** The spend at which {@code category} earns {@code reward}: what its ceiling takes to reach. */
 public static long needed(RewardPlan.Category category,long reward){
  if(reward<=0)return 0;
  if(category.pointsBased())return category.points<=0?0:((reward+category.points-1)/category.points)*category.blockPaise;
  if(category.rateBps<=0)return 0;
  return (reward*10000+category.rateBps-1)/category.rateBps;
 }
 /** "5%" or "4 pts per ₹150". */
 public static String rate(RewardPlan.Category category){
  return category.pointsBased()?category.points+(category.points==1?" pt":" pts")+" per "+RewardPlan.rupees(category.blockPaise):RewardPlan.percent(category.rateBps);
 }
 private static String join(List<String> values){
  StringBuilder out=new StringBuilder();
  for(String value:values)out.append(out.length()==0?"":" + ").append(value);
  return out.toString();
 }
 /** Engine's wording for the three HSBC buckets, generalised to any rate. */
 public static String label(RewardPlan.Category category){
  if(category.pointsBased())return "Spend earning "+category.points+(category.points==1?" pt":" pts")+" per "+RewardPlan.rupees(category.blockPaise);
  if(category.rateBps<=0)return "Excluded spend · 0%";
  if(category.capped)return "Eligible spend at "+RewardPlan.percent(category.rateBps);
  return "Other eligible spend · "+RewardPlan.percent(category.rateBps);
 }
}
