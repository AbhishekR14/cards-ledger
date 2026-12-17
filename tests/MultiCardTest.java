/**
 * Runs the multi-card suites: plans, rewards, the card registry, alert routing, credits, the
 * whole-app backup and the Recent timeline. The parser and capture suites run under EngineTest.
 */
public class MultiCardTest {
 public static void main(String[] args){
  int checks=JsonTest.run()+RewardPlanTest.run()+RewardsTest.run()+CardBookTest.run()+AlertsTest.run()
   +CreditsTest.run()+VaultTest.run()+RecentTest.run()+AutoBackupTest.run();
  System.out.println("PASS: "+checks+" JSON, reward plan, reward calculation, card registry, alert routing, credit, backup, recent-timeline and daily-backup checks");
 }
}
