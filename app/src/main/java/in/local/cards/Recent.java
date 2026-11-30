package in.local.cards;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Every card's transactions in one timeline, for the Recent screen.
 *
 * <p>Rows are read per card and merged here, newest first, so the screen and its tests share one
 * idea of order, filtering and day grouping. Free of Android so it runs on a plain JDK.
 */
public final class Recent {
 private Recent(){}

 public static final String ALL="all",REVIEW="review",CREDITS="credits";
 /** How many more days each "Show older" brings in, and the window the screen opens with. */
 public static final int PAGE_DAYS=30;

 /** One row and the card it belongs to. */
 public static final class Entry {
  public final int cardId;public final Engine.Tx row;
  public Entry(int cardId,Engine.Tx row){this.cardId=cardId;this.row=row;}
 }
 /** The entries dated on one day, newest first. */
 public static final class Day {
  public final LocalDate date;public final List<Entry> entries=new ArrayList<>();
  Day(LocalDate date){this.date=date;}
 }

 /** True when {@code row} belongs under {@code filter}. Deleted rows never do. */
 public static boolean matches(Engine.Tx row,String filter){
  if(row==null||!row.active)return false;
  if(REVIEW.equals(filter))return Rows.needsReview(row);
  if(CREDITS.equals(filter))return Rows.credit(row)||row.refund;
  return true;
 }

 private static LocalDate date(Engine.Tx row){
  try{return LocalDate.parse(row.date);}catch(RuntimeException e){return null;}
 }

 /**
  * The rows of every card in {@code order}, dated {@code since} or later and matching
  * {@code filter}, newest first. A day's rows run by when they arrived, latest first, and rows
  * that arrived together keep the grid's card order, so the list never shuffles between draws.
  */
 public static List<Entry> merge(Map<Integer,List<Engine.Tx>> rows,List<Integer> order,LocalDate since,String filter){
  List<Entry> out=new ArrayList<>();
  final Map<Integer,Integer> position=new HashMap<>();
  for(int i=0;i<order.size();i++)position.put(order.get(i),i);
  for(int cardId:order){
   List<Engine.Tx> list=rows.get(cardId);if(list==null)continue;
   for(Engine.Tx row:list){
    LocalDate day=date(row);
    if(day==null||day.isBefore(since)||!matches(row,filter))continue;
    out.add(new Entry(cardId,row));
   }
  }
  out.sort((a,b)->{
   int byDate=b.row.date.compareTo(a.row.date);if(byDate!=0)return byDate;
   int byArrival=Long.compare(b.row.received,a.row.received);if(byArrival!=0)return byArrival;
   int byCard=Integer.compare(position.get(a.cardId),position.get(b.cardId));if(byCard!=0)return byCard;
   return Long.compare(b.row.id,a.row.id);
  });
  return out;
 }

 /** True when a matching row is dated before {@code since}, so "Show older" has more to show. */
 public static boolean hasOlder(Map<Integer,List<Engine.Tx>> rows,LocalDate since,String filter){
  for(List<Engine.Tx> list:rows.values())for(Engine.Tx row:list){
   LocalDate day=date(row);
   if(day!=null&&day.isBefore(since)&&matches(row,filter))return true;
  }
  return false;
 }

 /** How many rows dated {@code since} or later still want a look. */
 public static int reviewCount(Map<Integer,List<Engine.Tx>> rows,LocalDate since){
  int count=0;
  for(List<Engine.Tx> list:rows.values())for(Engine.Tx row:list){
   LocalDate day=date(row);
   if(day!=null&&!day.isBefore(since)&&matches(row,REVIEW))count++;
  }
  return count;
 }

 /** Merged entries, in order, split into days. */
 public static List<Day> byDay(List<Entry> entries){
  List<Day> days=new ArrayList<>();
  for(Entry entry:entries){
   LocalDate day=date(entry.row);
   if(days.isEmpty()||!days.get(days.size()-1).date.equals(day))days.add(new Day(day));
   days.get(days.size()-1).entries.add(entry);
  }
  return days;
 }

 /** "Today", "Yesterday", "Sat, 28 Nov", or "28 Nov 2025" for an earlier year. */
 public static String dayLabel(LocalDate date,LocalDate today){
  if(date.equals(today))return "Today";
  if(date.equals(today.minusDays(1)))return "Yesterday";
  if(date.getYear()==today.getYear())return date.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.ENGLISH));
  return date.format(DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH));
 }
}
