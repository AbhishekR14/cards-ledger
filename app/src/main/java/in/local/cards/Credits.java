package in.local.cards;

import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;

/**
 * Reads an alert about money posted <em>to</em> a card: a bill payment, a reversed charge, a
 * cashback credit.
 *
 * <p>{@link Engine#parse} rejects these on purpose, since it reads spending, so this is a
 * separate reader rather than a change to it. A refund against a purchase is left to
 * the purchase parser, which already records and links those; this only takes what it turns away.
 *
 * <p>The amount, the card suffix and the date are read with Engine's own helpers, so every
 * wording the purchase parser understands is understood here too.
 */
public final class Credits {
 private static final Pattern REJECT=Pattern.compile("(?i)\\b(otp|one.time.password|verification.code|declined|failed|unsuccessful|attempt|blocked|cancelled)\\b");
 private static final Pattern PROMO=Pattern.compile("(?i)\\b(congrats|congratulations|get\\s+(?:a\\s+)?credit|offer|win|when\\s+you\\s+spend|eligible\\s+(?:for|to)|pre.?approved)\\b");
 /** Due-amount wording, which a payment confirmation may also quote, as in "Total due: Rs.0". */
 private static final Pattern DUE=Pattern.compile("(?i)\\b(pending\\s+payment|payment\\s+due|amount\\s+due|min(?:imum)?\\s+due|total\\s+due|bill\\s+due)\\b");
 private static final Pattern RECEIVED=Pattern.compile("(?i)\\b(received|thank\\s+you)\\b");
 /** The purchase parser owns refunds against a purchase, so they are not credits here. */
 private static final Pattern REFUND=Pattern.compile("(?i)\\b(refund(?:ed)?|reversal|reversed)\\b");
 private static final Pattern SPEND=Pattern.compile("(?i)\\b(spent|debited|charged|purchase)\\b");
 /**
  * The wordings that mean money arrived. The spans allow a decimal point, because the amount sits
  * between the words ("payment of INR 5,000.00 towards your card"). "Successful" and "processed"
  * are deliberately absent: a purchase confirmation uses them too.
  */
 private static final Pattern CREDIT=Pattern.compile("(?i)(\\bcredited\\b|\\bcredit\\s+of\\b"
  +"|\\bpayment\\b[^\\n]{0,80}?\\b(?:received|towards|credited)\\b"
  +"|\\breceived\\b[^\\n]{0,60}?\\btowards\\b"
  +"|thank\\s+you\\s+for\\s+(?:your\\s+)?payment)");

 /**
  * The wordings that mean the cardholder paid the bill. A payment made "at" a merchant is not one,
  * so its credit can still be matched to the purchase it reverses.
  */
 private static final Pattern BILL_PAYMENT=Pattern.compile("(?i)(\\bpayment\\b(?:(?!\\bat\\b)[^\\n]){0,80}?\\b(?:received|towards)\\b"
  +"|\\bpayment\\s+of\\b(?:(?!\\bat\\b)[^\\n]){0,80}?\\bcredited\\b"
  +"|\\breceived\\s+(?:a\\s+|your\\s+|the\\s+)?payment\\b"
  +"|thank\\s+you\\s+for\\s+(?:your\\s+)?payment)");
 /** Money received towards the card without the word payment, unless the bank itself gave it. */
 private static final Pattern RECEIVED_TOWARDS=Pattern.compile("(?i)\\breceived\\b[^\\n]{0,60}?\\btowards\\b");
 private static final Pattern BANK_GAVE=Pattern.compile("(?i)\\b(cashback|interest)\\b");
 private static final Pattern GIVEN_BACK=Pattern.compile("(?i)\\bcredited\\s+back\\b");

 /** What a credit alert says. {@code note} is the wording shown in the ledger. */
 public static final class Posted {
  public long amount; public String date="",note="Payment or credit";
  /** True when the alert says the bill was paid, so it never reverses a purchase. */
  public boolean billPayment;
 }

 /**
  * Reads a credit for the given card, or returns null when the message is not one.
  *
  * @param context the SMS sender
  * @param body the message itself
  * @param last4 the card's last four digits
  * @param time when the message arrived, for a message that carries no date
  */
 public static Posted parse(String context,String body,String last4,long time){
  if(last4==null||!last4.matches("[0-9]{4}")||body==null||body.length()>6000)return null;
  String all=(context==null?"":context)+" "+body;
  if(REJECT.matcher(all).find())return null;
  if(PROMO.matcher(body).find())return null;
  if(DUE.matcher(body).find()&&!RECEIVED.matcher(body).find())return null;
  if(REFUND.matcher(body).find())return null;
  if(SPEND.matcher(body).find())return null;
  if(!CREDIT.matcher(body).find())return null;
  if(!Engine.namesCard(all,last4))return null;
  Matcher amount=Engine.transactionAmount(body);
  if(amount==null)return null;
  Posted posted=new Posted();
  try{posted.amount=Engine.money(amount.group(1));}catch(RuntimeException ignored){return null;}
  if(posted.amount<=0||posted.amount>1000000000L)return null;
  LocalDate received=Instant.ofEpochMilli(time).atZone(ZoneId.of("Asia/Kolkata")).toLocalDate();
  LocalDate stated=Engine.statedDate(body,received);
  posted.date=(stated==null?received:stated).toString();
  posted.billPayment=billPayment(body);
  posted.note=note(body,posted.billPayment);
  return posted;
 }
 private static boolean billPayment(String body){
  if(GIVEN_BACK.matcher(body).find())return false;
  if(BILL_PAYMENT.matcher(body).find())return true;
  return RECEIVED_TOWARDS.matcher(body).find()&&!BANK_GAVE.matcher(body).find();
 }
 private static String note(String body,boolean billPayment){
  String lower=body.toLowerCase(Locale.ROOT);
  if(billPayment)return "Payment received";
  if(lower.contains("cashback"))return "Cashback credited";
  if(lower.contains("interest"))return "Interest credited";
  return "Credited to card";
 }
}
