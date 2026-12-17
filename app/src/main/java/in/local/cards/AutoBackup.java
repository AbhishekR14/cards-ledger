package in.local.cards;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/**
 * The rules of the daily backup, kept free of Android so they can be tested on a plain JDK.
 *
 * <p>One file per day, named {@code cards-ledger-auto-YYYY-MM-DD.json}. Only files with exactly
 * that name take part in rotation, so a backup saved by hand under any other name is never
 * deleted. The newest {@link #KEEP} days are kept.
 */
public final class AutoBackup {
 private AutoBackup(){}
 public static final String PREFIX="cards-ledger-auto-";
 public static final String SUFFIX=".json";
 public static final int KEEP=7;

 /** The file name for one day's backup. */
 public static String name(LocalDate day){return PREFIX+day+SUFFIX;}

 /** The day a backup file belongs to, or null when the name is not a daily backup's. */
 public static LocalDate day(String name){
  if(name==null||!name.startsWith(PREFIX)||!name.endsWith(SUFFIX))return null;
  String middle=name.substring(PREFIX.length(),name.length()-SUFFIX.length());
  if(!middle.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))return null;
  try{return LocalDate.parse(middle);}catch(DateTimeParseException e){return null;}
 }

 /** True when no daily backup has been written today. */
 public static boolean due(String lastDay,LocalDate today){
  if(lastDay==null||lastDay.isEmpty())return true;
  try{return !LocalDate.parse(lastDay).equals(today);}catch(DateTimeParseException e){return true;}
 }

 /** The daily backups among these names, newest first. Other files are left out. */
 public static List<String> backups(Collection<String> names){
  TreeMap<LocalDate,String> byDay=new TreeMap<>();
  for(String name:names){LocalDate day=day(name);if(day!=null)byDay.put(day,name);}
  return new ArrayList<>(byDay.descendingMap().values());
 }

 /** The daily backups to delete so that only the newest {@code keep} remain. */
 public static List<String> stale(Collection<String> names,int keep){
  List<String> ordered=backups(names);
  return ordered.size()<=keep?new ArrayList<>():new ArrayList<>(ordered.subList(Math.max(0,keep),ordered.size()));
 }
}
