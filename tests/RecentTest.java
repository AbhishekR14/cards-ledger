import in.local.cards.Engine;
import in.local.cards.Recent;
import in.local.cards.Rows;
import java.time.*;
import java.util.*;

/** The Recent screen's merge: order across cards, filters, the window and day grouping. */
public class RecentTest {
 static int checks;
 static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}
 static final LocalDate TODAY=LocalDate.of(2026,11,30);
 static long id=1;

 static Engine.Tx purchase(String merchant,long amount,LocalDate date,long received){
  Engine.Tx x=new Engine.Tx();x.id=id++;x.merchant=merchant;x.amount=amount;x.date=date.toString();x.received=received;
  x.category=1;x.confirmed=true;return x;
 }
 static Engine.Tx credit(String note,long amount,LocalDate date,long received){
  Rows.Row x=Rows.credited(amount,date.toString(),note,received,"SMS","credit-"+id);x.id=id++;return x;
 }

 public static int run(){
  checks=0;
  Map<Integer,List<Engine.Tx>> rows=new HashMap<>();
  List<Integer> order=Arrays.asList(3,1,2);
  // Card 3 sits first on the grid, then card 1, then card 2.
  Engine.Tx cafe=purchase("CAFE",10000,TODAY,5000);
  Engine.Tx books=purchase("BOOKS",20000,TODAY,9000);
  Engine.Tx grocer=purchase("GROCER",30000,TODAY.minusDays(1),1000);
  Engine.Tx unknown=purchase("NEW SHOP",40000,TODAY.minusDays(2),1000);unknown.category=0;unknown.confirmed=false;
  Engine.Tx paid=credit("Payment received",500000,TODAY.minusDays(1),2000);
  Engine.Tx deleted=purchase("DELETED",50000,TODAY,9999);deleted.active=false;
  Engine.Tx old=purchase("OLD",60000,TODAY.minusDays(45),1000);
  Engine.Tx refund=purchase("REFUND",70000,TODAY.minusDays(3),1000);refund.refund=true;
  Engine.Tx twinA=purchase("TWIN A",1000,TODAY.minusDays(4),7000);
  Engine.Tx twinB=purchase("TWIN B",1000,TODAY.minusDays(4),7000);
  rows.put(1,new ArrayList<>(Arrays.asList(cafe,paid,deleted,twinA)));
  rows.put(2,new ArrayList<>(Arrays.asList(books,unknown,old)));
  rows.put(3,new ArrayList<>(Arrays.asList(grocer,refund,twinB)));
  rows.put(9,new ArrayList<>(Arrays.asList(purchase("ORPHAN",1,TODAY,1))));
  LocalDate since=TODAY.minusDays(Recent.PAGE_DAYS-1);

  List<Recent.Entry> all=Recent.merge(rows,order,since,Recent.ALL);
  check(all.size()==8,"every active row inside the window from every listed card is merged");
  check(all.get(0).row==books&&all.get(0).cardId==2,"the newest day comes first, latest arrival first within it");
  check(all.get(1).row==cafe,"an earlier arrival on the same day follows");
  check(all.get(2).row==paid&&all.get(3).row==grocer,"yesterday's rows follow today's, by arrival");
  for(Recent.Entry entry:all){
   check(entry.row!=deleted,"a deleted row is left out");
   check(entry.row!=old,"a row before the window is left out");
   check(!entry.row.merchant.equals("ORPHAN"),"a card no longer on the grid is left out");
  }
  check(all.get(6).row==twinB&&all.get(7).row==twinA,"rows that arrived together keep the grid's card order");
  check(Recent.merge(rows,order,since,Recent.ALL).get(6).row==twinB,"the order is stable from one draw to the next");

  List<Recent.Entry> review=Recent.merge(rows,order,since,Recent.REVIEW);
  check(review.size()==2,"Needs review keeps the unknown purchase and the unlinked refund");
  check(Recent.reviewCount(rows,since)==2,"the review count matches the filter");
  List<Recent.Entry> credits=Recent.merge(rows,order,since,Recent.CREDITS);
  check(credits.size()==2&&credits.get(0).row==paid&&credits.get(1).row==refund,"Credits keeps money back on a card: payments and refunds");

  check(Recent.hasOlder(rows,since,Recent.ALL),"an older row means there is more to show");
  check(!Recent.hasOlder(rows,since,Recent.CREDITS),"no older credit means nothing more under Credits");
  check(Recent.merge(rows,order,since.minusDays(Recent.PAGE_DAYS),Recent.ALL).size()==9,"a longer window brings the older row in");

  List<Recent.Day> days=Recent.byDay(all);
  check(days.size()==5,"rows are split into one group per day");
  check(days.get(0).date.equals(TODAY)&&days.get(0).entries.size()==2,"today's group holds today's rows");
  check(days.get(1).date.equals(TODAY.minusDays(1))&&days.get(1).entries.size()==2,"yesterday's group holds yesterday's rows");
  check(Recent.byDay(new ArrayList<>()).isEmpty(),"no rows means no days");

  check(Recent.dayLabel(TODAY,TODAY).equals("Today"),"today is labelled Today");
  check(Recent.dayLabel(TODAY.minusDays(1),TODAY).equals("Yesterday"),"yesterday is labelled Yesterday");
  check(Recent.dayLabel(LocalDate.of(2026,11,28),TODAY).equals("Sat, 28 Nov"),"a day this year shows its weekday");
  check(Recent.dayLabel(LocalDate.of(2025,12,31),TODAY).equals("31 Dec 2025"),"a day in an earlier year shows its year");
  check(Recent.dayLabel(LocalDate.of(2027,1,1),LocalDate.of(2027,1,1).plusDays(1)).equals("Yesterday"),"Yesterday works across a new year");

  Engine.Tx broken=purchase("BROKEN",1,TODAY,1);broken.date="not a date";
  rows.get(1).add(broken);
  check(Recent.merge(rows,order,since,Recent.ALL).size()==8,"a row with an unreadable date is skipped, not fatal");
  check(!Recent.matches(null,Recent.ALL),"a missing row matches nothing");
  return checks;
 }
 public static void main(String[] args){System.out.println("RecentTest: "+run()+" checks");}
}
