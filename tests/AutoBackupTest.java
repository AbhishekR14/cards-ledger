import in.local.cards.AutoBackup;
import java.time.LocalDate;
import java.util.*;

/** The daily backup's file names, when it is due and which files rotation removes. */
public class AutoBackupTest {
 static int checks;
 static void check(boolean value,String name){checks++;if(!value)throw new AssertionError(name);}

 public static int run(){
  checks=0;
  LocalDate today=LocalDate.of(2026,12,17);
  check(AutoBackup.name(today).equals("cards-ledger-auto-2026-12-17.json"),"a day's backup is named by its date");
  check(today.equals(AutoBackup.day(AutoBackup.name(today))),"the name reads back as its day");
  check(AutoBackup.day("cards-ledger-2026-12-17.json")==null,"a backup saved by hand is not a daily backup");
  check(AutoBackup.day("cards-ledger-auto-2026-12-17 (1).json")==null,"a copy the folder renamed is not a daily backup");
  check(AutoBackup.day("cards-ledger-auto-2026-02-30.json")==null,"an impossible date is not a daily backup");
  check(AutoBackup.day("cards-ledger-auto-latest.json")==null,"a name without a date is not a daily backup");
  check(AutoBackup.day(null)==null,"a missing name is not a daily backup");

  check(AutoBackup.due("",today),"the first day is due");
  check(AutoBackup.due(null,today),"no record is due");
  check(AutoBackup.due("2026-12-16",today),"a new day is due");
  check(!AutoBackup.due("2026-12-17",today),"a second opening on the same day is not due");
  check(AutoBackup.due("garbled",today),"a damaged record is due rather than stuck");

  List<String> names=new ArrayList<>();
  for(int i=0;i<10;i++)names.add(AutoBackup.name(today.minusDays(i)));
  Collections.shuffle(names,new Random(7));
  names.add("cards-ledger-2026-11-01.json");names.add("notes.txt");
  List<String> ordered=AutoBackup.backups(names);
  check(ordered.size()==10,"only daily backups are listed");
  check(ordered.get(0).equals(AutoBackup.name(today)),"the newest backup comes first");
  check(ordered.get(9).equals(AutoBackup.name(today.minusDays(9))),"the oldest backup comes last");
  List<String> stale=AutoBackup.stale(names,AutoBackup.KEEP);
  check(AutoBackup.KEEP==7,"seven days are kept");
  check(stale.size()==3,"three days beyond seven are removed");
  check(stale.containsAll(Arrays.asList(AutoBackup.name(today.minusDays(7)),AutoBackup.name(today.minusDays(8)),AutoBackup.name(today.minusDays(9)))),"the oldest days are the ones removed");
  check(!stale.contains("cards-ledger-2026-11-01.json")&&!stale.contains("notes.txt"),"other files are never removed");
  check(AutoBackup.stale(names.subList(0,5),AutoBackup.KEEP).isEmpty(),"fewer than seven backups removes nothing");
  // Days missed while the app was not opened leave gaps; the seven newest files are still kept.
  List<String> gappy=Arrays.asList(AutoBackup.name(today),AutoBackup.name(today.minusDays(3)),AutoBackup.name(today.minusDays(30)),AutoBackup.name(today.minusDays(31)),
   AutoBackup.name(today.minusDays(40)),AutoBackup.name(today.minusDays(50)),AutoBackup.name(today.minusDays(60)),AutoBackup.name(today.minusDays(90)));
  check(AutoBackup.stale(gappy,AutoBackup.KEEP).equals(Collections.singletonList(AutoBackup.name(today.minusDays(90)))),"rotation counts files, not calendar days");
  return checks;
 }
}
