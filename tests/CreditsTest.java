import in.local.cards.Alerts;
import in.local.cards.Credits;
import in.local.cards.Engine;
import java.time.*;
import java.util.*;

public class CreditsTest {
 static int checks;
 static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
 static final long NOW=LocalDate.of(2026,11,21).atTime(12,0).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli();
 static Credits.Posted read(String body){return Credits.parse("AD-ICICIB",body,"1001",NOW);}

 public static int run(){
  // The wordings a bank uses for money arriving on the card.
  Credits.Posted payment=read("Dear Customer, your payment of INR 5,000.00 towards ICICI Bank Credit Card XX1001 has been received on 21-Nov-26.");
  check(payment!=null,"a payment towards the card is read");
  check(payment.amount==500000,"the payment amount is read");
  check(payment.date.equals("2026-11-21"),"the payment date is read");
  check(payment.note.equals("Payment received"),"a payment is labelled as one");

  Credits.Posted received=read("Payment of Rs.2500.00 received on your Credit Card ending 1001. Thank you.");
  check(received!=null&&received.amount==250000,"\"payment received\" is read");

  Credits.Posted credited=read("INR 1,500.75 credited to your Credit Card XX1001 on 20-Nov-26.");
  check(credited!=null&&credited.amount==150075,"\"credited to your card\" is read");
  check(credited.date.equals("2026-11-20"),"the alert's own date wins over the arrival time");
  check(credited.note.equals("Credited to card"),"a bare credit is labelled plainly");

  Credits.Posted cashback=read("Cashback of INR 250.00 has been credited to your Credit Card XX1001.");
  check(cashback!=null&&cashback.note.equals("Cashback credited"),"a cashback credit is labelled as one");

  // A bill payment is told apart from a credit that may reverse a purchase.
  for(Credits.Posted paid:Arrays.asList(payment,received,
    read("We have received payment of Rs.2,000 towards your Credit Card XX1001."),
    read("Payment of Rs.2,000 was credited to your Credit Card XX1001."),
    read("Rs.2,000 received towards your Credit Card XX1001."),
    read("Thank you for your payment of Rs.2,000 on Credit Card XX1001.")))
   check(paid!=null&&paid.billPayment&&paid.note.equals("Payment received"),"a bill payment is marked as one");
  for(Credits.Posted other:Arrays.asList(credited,cashback,
    read("Cashback of Rs.50 received towards your Credit Card XX1001."),
    read("Your payment of INR 500 at AMAZON has been credited to your Credit Card XX1001."),
    read("Your payment of INR 500 towards AMAZON was credited back to your Credit Card XX1001.")))
   check(other!=null&&!other.billPayment&&!other.note.equals("Payment received"),"another credit is not marked as a bill payment");

  // What is not a credit.
  check(read("INR 500.00 spent using ICICI Bank Card XX1001 on 21-Nov-26 on AMAZON PAY IN R.")==null,"spending is not a credit");
  check(read("Refund of INR 500 credited to your Credit Card XX1001 at AMAZON")==null,"a refund is left to the purchase parser, which links it to its purchase");
  check(read("OTP 445566 for the payment of INR 500 credited to Card XX1001")==null,"an OTP is rejected");
  check(read("Payment of INR 500 received on your Credit Card ending 9999")==null,"another card's payment is ignored");
  check(read("Your Credit Card XX1001 statement is ready. Amount due INR 5,000.")==null,"a statement notice is not a credit");
  check(read("Your Credit Card XX1001 payment of INR 500 was declined")==null,"a declined payment is rejected");
  check(Credits.parse("AD-ICICIB","INR 500 credited to your Credit Card XX1001","12",NOW)==null,"a card with no four digits captures nothing");
  check(Credits.parse("AD-ICICIB",null,"1001",NOW)==null,"no text is handled");

  // Routing: a credit reaches the card and is marked as one.
  List<Alerts.Target> cards=Arrays.asList(new Alerts.Target(3,"1001","ICICI",Collections.<String>emptyList()));
  Alerts.Match match=Alerts.route("AD-ICICIB","Payment of INR 5,000.00 received on your ICICI Bank Credit Card XX1001.",NOW,cards);
  check(match!=null&&match.cardId==3,"a credit routes to its card");
  check(match.credit,"the match is marked as a credit");
  check(match.transaction.amount==500000&&!match.transaction.refund,"the credit carries its amount and is not a refund");

  Alerts.Match spend=Alerts.route("AD-ICICIB","INR 50.00 spent using ICICI Bank Card XX1001 on 21-Nov-26 on AMAZON PAY IN R.",NOW,cards);
  check(spend!=null&&!spend.credit,"a purchase is still a purchase");

  // Through the incoming-SMS path, which assembles and fingerprints the message.
  Alerts.SmsMatch sms=Alerts.routeSms(Arrays.asList(new in.local.cards.SmsCapture.Part("AD-ICICIB","Payment of INR 1,000.00 received on your ICICI Bank Credit Card XX1001.",NOW)),NOW-1000,NOW,-1,cards);
  check(sms!=null&&sms.credit&&sms.candidate.transaction.amount==100000,"a credit arrives through the SMS path");
  check(sms.candidate.transaction.billPayment&&match.transaction.billPayment,"both paths carry the bill payment mark");
  check(!sms.candidate.event.isEmpty(),"a credit carries a replay fingerprint");
  Alerts.SmsMatch same=Alerts.routeSms(Arrays.asList(new in.local.cards.SmsCapture.Part("AD-ICICIB","Payment of INR 1,000.00 received on your ICICI Bank Credit Card XX1001.",NOW)),NOW-1000,NOW,-1,cards);
  check(sms.candidate.event.equals(same.candidate.event),"the same message fingerprints the same way, so it is not added twice");
  check(read("Congrats! Get credit of Rs.500 on your Credit Card XX1001 when you spend today.")==null,"promotional credit offer is not a posted credit");
  check(read("You have a credit of Rs. 5000 on Credit Card XX1001 pending payment due.")==null,"pending payment due notice is not a posted credit");
  Credits.Posted paidWithDue=read("Payment of Rs.5,000.00 received on your Credit Card XX1001. Total due: Rs.0.00. Thank you.");
  check(paidWithDue!=null&&paidWithDue.amount==500000,"a received payment that quotes the total due is still a credit");
  Credits.Posted paidMinDue=read("We have received payment of Rs.2,000 towards your Credit Card XX1001. Minimum due is now Rs.0.");
  check(paidMinDue!=null&&paidMinDue.amount==200000,"a received payment that quotes the minimum due is still a credit");
  Credits.Posted trailingDot=read("Payment of INR 5,000.00. received towards Credit Card XX1001.");
  check(trailingDot!=null&&trailingDot.amount==500000,"payment amount followed by period keeps full amount");
  check(Alerts.routeSms(Arrays.asList(new in.local.cards.SmsCapture.Part("AD-ICICIB","Payment of INR 1,000.00 received on your ICICI Bank Credit Card XX1001.",NOW)),NOW+9000,NOW,-1,cards)==null,
   "a credit older than the capture start is ignored");
  return checks;
 }
 public static void main(String[] args){System.out.println("CreditsTest: "+run()+" checks");}
}
