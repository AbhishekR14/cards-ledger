package in.local.cards;

/** Validation before an automatic settings write. Invalid edits never replace saved values. */
public final class SettingsValues {
 public static String last4(String value,String previous,boolean hasTransactions){
  if(value==null||!value.matches("[0-9]{4}"))throw new IllegalArgumentException("Enter all four digits.");
  if(hasTransactions&&previous!=null&&!previous.isEmpty()&&!previous.equals(value))throw new IllegalArgumentException("Export and erase this ledger before changing cards.");
  return value;
 }
 public static int day(String value){
  try{if(value==null||!value.trim().matches("[0-9]{1,2}"))throw new Exception();int day=Integer.parseInt(value.trim());if(day>31)throw new Exception();return day;}catch(Exception ignored){throw new IllegalArgumentException("Enter a day from 0 to 31.");}
 }
 public static long cap(String value){
  try{long amount=Engine.money(value);if(amount<=0||amount>10000000L)throw new Exception();return amount;}catch(Exception ignored){throw new IllegalArgumentException("Enter an amount above ₹0 and up to ₹1,00,000.");}
 }
 public static long cap(String value,RewardPlan plan){
  if(plan!=null&&plan.pointsUnit()&&RewardPlan.CAP_REWARD.equals(plan.capBasis)){
   String text=value==null?"":value.replace(",","").trim();
   if(!text.matches("[0-9]{1,7}"))throw new IllegalArgumentException("Enter a points cap as a whole number from 1 to 10,00,000.");
   long points=Long.parseLong(text);
   if(points<=0||points>RewardPlan.MAX_POINTS)throw new IllegalArgumentException("Enter a points cap from 1 to 10,00,000.");
   return points;
  }
  if(plan!=null&&RewardPlan.CAP_SPEND.equals(plan.capBasis)){
   try{long amount=Engine.money(value);if(amount<=0||amount>RewardPlan.MAX_CAP)throw new Exception();return amount;}catch(Exception ignored){throw new IllegalArgumentException("Enter a spend cap above ₹0 and up to ₹1,00,00,000.");}
  }
  return cap(value);
 }
}
