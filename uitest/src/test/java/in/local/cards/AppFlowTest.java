package in.local.cards;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.Looper;
import android.provider.Telephony;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowToast;

/**
 * Drives the real activities on Android 15 the way a person would: tapping tiles and buttons,
 * filling dialogs, and receiving SMS as the radio delivers them. Each step that matters is saved
 * as a screenshot under build/screenshots. Test data is synthetic.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xxhdpi")
public class AppFlowTest {
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  @Rule public TemporaryFolder temporary = new TemporaryFolder();
  Application app;

  @Before public void reset() {
    app = RuntimeEnvironment.getApplication();
    // The grid's figures are cached in a static map, which outlives one test's app.
    HomeActivity.TILES.clear();
  }

  // ---------- Screens ----------

  @Test public void firstRunShowsWelcome() throws Exception {
    HomeActivity h = home();
    String text = screenText(h);
    assertTrue(text, text.contains("Add your first card"));
    assertTrue(text, text.contains("Your cards, in view."));
    assertTrue(text, text.contains("Add a card"));
    shot(h, "01-home-first-run");
  }

  @Test public void addCardThroughTheDialog() throws Exception {
    HomeActivity h = home();
    tap(byDescription(h, "Add a card"));
    AlertDialog d = dialog();
    assertEquals("Add a card", title(d));
    List<EditText> fields = views(d, EditText.class);
    assertEquals("name, bank, digits, statement day", 4, fields.size());
    fields.get(0).setText("Live Plus");
    fields.get(1).setText("HSBC");
    fields.get(2).setText("1234");
    fields.get(3).setText("15");
    Spinner plan = views(d, Spinner.class).get(0);
    for (int i = 0; i < plan.getCount(); i++) if ("HSBC Live+".equals(plan.getItemAtPosition(i))) plan.setSelection(i);
    shot(d, "02-add-card-dialog");
    tap(d.getButton(AlertDialog.BUTTON_POSITIVE));

    AlertDialog added = dialog();
    assertEquals("Live Plus added", title(added));
    shot(h, "03-home-one-card");
    tap(added.getButton(AlertDialog.BUTTON_NEGATIVE)); // Open the card
    Intent next = shadowOf(h).getNextStartedActivity();
    assertEquals(MainActivity.class.getName(), next.getComponent().getClassName());

    CardBook book = Cards.book(app);
    assertEquals(1, book.size());
    CardBook.Card c = book.at(0);
    assertEquals("HSBC", c.issuer);
    assertEquals("1234", Cards.prefs(app, c.id).getString("last4", ""));
    assertEquals(15, Cards.prefs(app, c.id).getInt("day", -1));
    assertEquals("HSBC Live+", Cards.plan(app, c.id).name);

    MainActivity m = Robolectric.buildActivity(MainActivity.class, next).setup().get();
    settle();
    String text = screenText(m);
    assertTrue(text, text.contains("HSBC ···· 1234 · HSBC Live+"));
    assertTrue(text, text.contains("Statement period · closes on day 15"));
    shot(m, "04-card-overview-empty");
  }

  @Test public void addCardRefusesBadDigitsAndRepeatedNames() throws Exception {
    makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    HomeActivity h = home();
    tap(byDescription(h, "Add a card"));
    AlertDialog d = dialog();
    List<EditText> f = views(d, EditText.class);
    f.get(0).setText("Another");
    f.get(1).setText("HSBC");
    f.get(2).setText("12");
    tap(d.getButton(AlertDialog.BUTTON_POSITIVE));
    assertEquals("Enter all four digits, or leave them blank for now.", toast());
    assertTrue("the dialog stays open", d.isShowing());
    f.get(0).setText("Live Plus");
    f.get(2).setText("9999");
    tap(d.getButton(AlertDialog.BUTTON_POSITIVE));
    assertEquals("Another card is already called \"Live Plus\".", toast());
    assertTrue("the dialog stays open", d.isShowing());
    assertEquals(1, Cards.book(app).size());
  }

  /** Every tile on the grid matches, at the height its figures need, whatever the card count. */
  @Test public void tilesKeepTheirSize() throws Exception {
    float dp = app.getResources().getDisplayMetrics().density;
    for (int cards = 0; cards <= 3; cards++) {
      if (cards > 0) makeCard("Card " + cards, "HSBC", "HSBC Live+", "000" + cards);
      HomeActivity.TILES.clear();
      HomeActivity h = home();
      Set<Integer> heights = new TreeSet<>();
      for (View v : all(h.getWindow().getDecorView())) {
        CharSequence d = v.getContentDescription();
        if (d != null && (d.toString().equals("Add a card") || d.toString().endsWith("press and hold to manage."))) heights.add(Math.round(v.getHeight() / dp));
      }
      shot(h, "tiles-" + cards + "-cards");
      assertEquals("one tile height with " + cards + " cards: " + heights, 1, heights.size());
      int height = heights.iterator().next();
      assertTrue("tile height with " + cards + " cards: " + height + "dp", height >= HomeActivity.TILE_HEIGHT && height < 240);
      h.finish();
    }
  }

  // ---------- Ledger ----------

  @Test public void pasteAlertAddsPurchaseAndUpdatesOverview() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    assertTrue(screenText(m).contains("A fresh start"));
    tap(button(m, "Paste alert"));
    AlertDialog paste = dialog();
    assertEquals("Import one alert", title(paste));
    views(paste, EditText.class).get(0).setText("INR 1,234.50 spent on your HSBC Credit Card ending 1234 at SWIGGY on " + today("dd/MM/yyyy") + ". Avl limit INR 40,000.");
    shot(paste, "05-paste-alert-dialog");
    tap(paste.getButton(AlertDialog.BUTTON_POSITIVE)); // Preview
    AlertDialog confirm = dialog();
    assertEquals("Confirm import", title(confirm));
    String preview = shadowOf(confirm).getMessage().toString();
    assertTrue(preview, preview.contains("SWIGGY"));
    assertTrue(preview, preview.contains("₹1,234.50"));
    assertTrue(preview, preview.contains("Dining / food delivery"));
    shot(confirm, "06-paste-confirm");
    tap(confirm.getButton(AlertDialog.BUTTON_POSITIVE)); // Add
    settle();

    assertEquals(1, rows(c).size());
    assertEquals(123450, rows(c).get(0).amount);
    assertTrue(screenText(m).contains("SWIGGY"));
    shot(m, "07-activity-one-purchase");

    tap(button(m, "Overview"));
    String overview = screenText(m);
    assertTrue(overview, overview.contains("₹123.45")); // 10% of ₹1,234.50
    assertTrue(overview, overview.contains("₹10,765.50 eligible spend left at 10%"));
    shot(m, "08-overview-after-purchase");
  }

  @Test public void pastedOtpIsRejected() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(button(m, "Paste alert"));
    AlertDialog paste = dialog();
    views(paste, EditText.class).get(0).setText("OTP 123456 for a transaction of INR 500 on HSBC card ending 1234");
    tap(paste.getButton(AlertDialog.BUTTON_POSITIVE));
    assertTrue(toast(), toast().startsWith("Could not match a transaction"));
    assertEquals(0, rows(c).size());
  }

  @Test public void periodArrowsMoveBetweenPeriods() throws Exception {
    seedTwoCards();
    MainActivity m = card(Cards.book(app).at(0));
    tap(button(m, "Activity"));
    assertTrue(screenText(m).contains("SWIGGY"));
    tap(byDescription(m, "Previous reward period"));
    assertTrue(screenText(m).contains("A fresh start"));
    tap(byDescription(m, "Next reward period"));
    assertTrue(screenText(m).contains("SWIGGY"));
  }

  // ---------- Capture ----------

  @Test public void smsCaptureRoutesEachAlertToItsCard() throws Exception {
    CardBook.Card hsbc = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    CardBook.Card swiggy = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    CardBook.Card regalia = makeCard("Regalia", "HDFC Bank", "HDFC Regalia Gold", "9012");

    // Without the permission, the switch asks for it and capture stays off.
    MainActivity settings = deviceSettings().get();
    switchFor(settings).setChecked(true);
    idle();
    assertEquals("Allow new SMS capture?", title(dialog()));
    assertFalse(Cards.global(app).getBoolean("capture", false));
    dialog().dismiss();
    shot(settings, "09-device-settings");

    startCapture();
    String d = today("yyyy-MM-dd");
    deliverSms("AX-HSBCBK", "INR 1,234.50 spent on your HSBC Credit Card ending 1234 at SWIGGY on " + today("dd/MM/yyyy") + ". Avl limit INR 40,000.");
    deliverSms("VM-HDFCBK", "Rs.640 spent on HDFC Bank Card x5678 at RAZ*SWIGGY on " + d + ":12:30:59.Not U? To Block & Reissue Call 18002586161");
    deliverSms("VM-HDFCBK", "Rs.2100 spent on HDFC Bank Card x9012 at AMAZON on " + d + ":13:10:00.Not U? Call 18002586161");
    deliverSms("AX-HSBCBK", "OTP 123456 for a transaction of INR 500 on HSBC card ending 1234");
    deliverSms("VM-HDFCBK", "Rs.300 spent on HDFC Bank Card x4444 at CAFE on " + d + ":14:00:00");
    deliverSms("VM-HDFCBK", "Payment of Rs.1000.00 received on your HDFC Bank Card x5678 on " + d + ":15:00:00. Thank you.");

    assertEquals("the HSBC purchase, and not the OTP: " + describe(rows(hsbc)), 1, rows(hsbc).size());
    assertEquals(123450, rows(hsbc).get(0).amount);
    assertEquals("a purchase and a payment on 5678: " + describe(rows(swiggy)), 2, rows(swiggy).size());
    assertEquals("one purchase on 9012: " + describe(rows(regalia)), 1, rows(regalia).size());
    assertEquals(210000, rows(regalia).get(0).amount);
    assertFalse(Cards.global(app).getBoolean("captureError", false));

    HomeActivity h = home();
    assertTrue(screenText(h), screenText(h).contains("Capture is on · 3 cards"));
    shot(h, "10-home-three-cards-captured");

    MainActivity m = card(swiggy);
    tap(button(m, "Activity"));
    String activity = screenText(m);
    assertTrue(activity, activity.contains("Paid to the card · no reward effect"));
    shot(m, "11-hdfc-activity-with-payment");
  }

  /** A bill payment never reverses a purchase, even one of exactly its amount. */
  @Test public void billPaymentEqualToAPurchaseLeavesTheRewardAlone() throws Exception {
    CardBook.Card c = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    startCapture();
    String d = today("yyyy-MM-dd");
    deliverSms("VM-HDFCBK", "Rs.640 spent on HDFC Bank Card x5678 at RAZ*SWIGGY on " + d + ":12:30:59.Not U? Call 18002586161");
    deliverSms("VM-HDFCBK", "Payment of Rs.640.00 received on your HDFC Bank Card x5678 on " + d + ":15:00:00. Thank you.");
    shot(card(c), "bill-payment-equal-to-purchase");
    assertEquals(describe(rows(c)), 2, rows(c).size());
    for (Engine.Tx x : rows(c)) if (Rows.credit(x)) {
      assertEquals("the payment reverses no category: " + describe(rows(c)), 0, x.category);
      assertFalse("the payment needs no review", Rows.needsReview(x));
    }
  }

  /** Any other credit of a purchase's amount still suggests reversing it, for review. */
  @Test public void creditEqualToAPurchaseIsSuggestedAsItsReversal() throws Exception {
    CardBook.Card c = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    startCapture();
    String d = today("yyyy-MM-dd");
    deliverSms("VM-HDFCBK", "Rs.640 spent on HDFC Bank Card x5678 at RAZ*SWIGGY on " + d + ":12:30:59.Not U? Call 18002586161");
    deliverSms("VM-HDFCBK", "Rs.640.00 credited to your HDFC Bank Card x5678 on " + d + ".");
    assertEquals(describe(rows(c)), 2, rows(c).size());
    int purchase = 0, credit = 0;
    for (Engine.Tx x : rows(c)) if (Rows.credit(x)) { credit = x.category; assertTrue(Rows.needsReview(x)); } else purchase = x.category;
    assertTrue(purchase > 0);
    assertEquals("the credit takes the purchase's category", purchase, credit);
  }

  @Test public void pastedBillPaymentEqualToAPurchaseReversesNothing() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    try (Store s = Cards.store(app, c.id)) {
      Rows.Row purchase = new Rows.Row();
      purchase.amount = 64000; purchase.merchant = "SWIGGY"; purchase.date = today("yyyy-MM-dd"); purchase.category = 1; purchase.confirmed = true;
      s.save(purchase);
    }
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(button(m, "Paste alert"));
    AlertDialog paste = dialog();
    views(paste, EditText.class).get(0).setText("Payment of INR 640.00 received on your HSBC Credit Card ending 1234. Thank you.");
    tap(paste.getButton(AlertDialog.BUTTON_POSITIVE));
    String preview = shadowOf(dialog()).getMessage().toString();
    assertTrue(preview, preview.contains("Paid to the card · no reward effect"));
  }

  // ---------- Grid, Recent and backups ----------

  @Test public void recentTimelineShowsEveryCard() throws Exception {
    seedTwoCards();
    HomeActivity h = home();
    shot(h, "12-home-two-cards");
    tap(byDescription(h, "Recent"));
    Intent next = shadowOf(h).getNextStartedActivity();
    assertEquals(RecentActivity.class.getName(), next.getComponent().getClassName());
    RecentActivity r = Robolectric.buildActivity(RecentActivity.class, next).setup().get();
    settle();
    String text = screenText(r);
    for (String merchant : new String[] {"SWIGGY", "BIGBASKET", "ZOMATO"}) assertTrue(text, text.contains(merchant));
    assertTrue(text, text.contains("Needs review (3)"));
    shot(r, "13-recent-timeline");
  }

  @Test public void removeACardFromItsTileMenu() throws Exception {
    seedTwoCards();
    HomeActivity h = home();
    assertTrue(byDescription(h, "Swiggy,").performLongClick());
    idle();
    AlertDialog menu = dialog();
    assertEquals("Swiggy", title(menu));
    shot(menu, "14-tile-manage-menu");
    shadowOf(menu).clickOnItem(4); // Remove this card
    idle();
    AlertDialog confirm = dialog();
    assertEquals("Remove Swiggy?", title(confirm));
    tap(confirm.getButton(AlertDialog.BUTTON_POSITIVE));
    assertEquals("Swiggy removed", toast());
    assertEquals(1, Cards.book(app).size());
    assertFalse(screenText(h).contains("Swiggy"));
  }

  @Test public void backUpEverythingThenRestoreAfterWipe() throws Exception {
    seedTwoCards();
    File file = temporary.newFile("everything.json");
    MainActivity s = deviceSettings().get();
    tap(button(s, "Back up everything"));
    Intent save = shadowOf(s).getNextStartedActivityForResult().intent;
    assertEquals(Intent.ACTION_CREATE_DOCUMENT, save.getAction());
    shadowOf(s).receiveResult(save, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(file)));
    idle();
    assertEquals("Everything backed up", toast());
    assertTrue(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains("BIGBASKET"));

    for (CardBook.Card c : Cards.book(app).cards()) Cards.delete(app, c.id);
    assertEquals(0, Cards.book(app).size());

    s = deviceSettings().get();
    tap(button(s, "Restore everything"));
    tap(dialog().getButton(AlertDialog.BUTTON_POSITIVE)); // Choose file
    Intent open = shadowOf(s).getNextStartedActivityForResult().intent;
    assertEquals(Intent.ACTION_OPEN_DOCUMENT, open.getAction());
    shadowOf(s).receiveResult(open, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(file)));
    idle();
    assertTrue(toast(), toast().startsWith("Restored 2 cards and 3 entries"));
    assertEquals(2, Cards.book(app).size());
    int total = 0;
    for (CardBook.Card c : Cards.book(app).cards()) total += rows(c).size();
    assertEquals(3, total);
  }

  @Test public void darkTheme() throws Exception {
    seedTwoCards();
    Cards.global(app).edit().putString("theme", "dark").apply();
    HomeActivity h = home();
    assertTrue(h.darkMode);
    shot(h, "15-home-dark");
    MainActivity m = card(Cards.book(app).at(0));
    shot(m, "16-overview-dark");
    tap(button(m, "Settings"));
    shot(m, "17-card-settings-dark");
  }

  // ---------- Regressions found reviewing fix/review-bugs-and-validation ----------

  @Test public void declinedAndFailedSmsAreNotRecorded() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    startCapture();
    deliverSms("AX-HSBCBK", "Your HSBC Credit Card ending 1234 transaction of INR 500 at AMAZON was declined.");
    deliverSms("AX-HSBCBK", "Txn of INR 900 at ZOMATO failed on HSBC Credit Card ending 1234 due to insufficient limit");
    assertEquals("nothing recorded: " + describe(rows(c)), 0, rows(c).size());
  }

  @Test public void paymentThatQuotesTheTotalDueIsCaptured() throws Exception {
    CardBook.Card c = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    startCapture();
    deliverSms("VM-HDFCBK", "Payment of Rs.5,000.00 received on your HDFC Bank Card x5678. Total due: Rs.0.00. Thank you.");
    assertEquals("one payment: " + describe(rows(c)), 1, rows(c).size());
    assertTrue(Rows.credit(rows(c).get(0)));
    assertEquals(500000, rows(c).get(0).amount);
  }

  /** A purchase with a linked refund, later marked as a payment, must not make the backup unrestorable. */
  @Test public void backupStillRestoresAfterAPurchaseWithARefundBecomesAPayment() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    long purchaseId;
    try (Store s = Cards.store(app, c.id)) {
      Rows.Row purchase = new Rows.Row();
      purchase.amount = 100000; purchase.merchant = "AMAZON"; purchase.date = today("yyyy-MM-dd"); purchase.category = 3; purchase.confirmed = true;
      purchaseId = s.save(purchase);
      Rows.Row refund = new Rows.Row();
      refund.amount = 40000; refund.merchant = "AMAZON"; refund.date = today("yyyy-MM-dd"); refund.refund = true; refund.confirmed = true; refund.linked = "" + purchaseId;
      s.save(refund);
    }
    // Mark the purchase as money paid to the card, through its editor.
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(byDescription(m, "AMAZON, ₹1,000.00"));
    AlertDialog edit = dialog();
    find(edit.getWindow().getDecorView(), CheckBox.class, "Money paid to the card, not spent").setChecked(true);
    idle();
    tap(edit.getButton(AlertDialog.BUTTON_POSITIVE));
    for (Engine.Tx x : rows(c)) if (x.id == purchaseId) assertTrue("the purchase is now a payment", Rows.credit(x));

    File file = temporary.newFile("everything.json");
    MainActivity s = deviceSettings().get();
    tap(button(s, "Back up everything"));
    shadowOf(s).receiveResult(shadowOf(s).getNextStartedActivityForResult().intent, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(file)));
    idle();
    assertEquals("Everything backed up", toast());
    try {
      Vault.decode(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    } catch (IllegalArgumentException e) {
      fail("The app wrote a backup it cannot restore: " + e.getMessage());
    }
  }

  /** A refund can be linked to any purchase on its card, however old, and corrects that purchase. */
  @Test public void refundLinksToAPurchaseFromAnEarlierPeriod() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    LocalDate old = LocalDate.now(IST).minusDays(200);
    long target = purchase(c, "CROMA RETAIL", 250000, old.toString());
    purchase(c, "BIGBASKET", 82000, today("yyyy-MM-dd"));
    purchase(c, "IKEA", 900000, today("yyyy-MM-dd"));
    startCapture();
    deliverSms("AX-HSBCBK", "Refund of INR 2,500.00 from CROMA has been credited to your HSBC Credit Card ending 1234 on " + today("dd/MM/yyyy") + ".");
    Engine.Tx refund = only(c, true);
    assertTrue(refund.linked.isEmpty());

    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(byDescription(m, refund.merchant + ", ₹2,500.00"));
    AlertDialog d = dialog();
    assertEquals("Link to a purchase", title(d));
    ListView list = views(d, ListView.class).get(0);
    assertEquals("every purchase on the card", 3, list.getAdapter().getCount());
    assertEquals("the likely one comes first", target, list.getAdapter().getItemId(0));
    assertFalse("BIGBASKET is smaller than the refund", list.getAdapter().isEnabled(1) && list.getAdapter().isEnabled(2));
    shot(d, "18-link-refund");
    EditText search = views(d, EditText.class).get(0);
    search.setText("ikea");
    idle();
    assertEquals(1, list.getAdapter().getCount());
    search.setText("2500");
    idle();
    assertEquals(1, list.getAdapter().getCount());
    assertEquals(target, list.getAdapter().getItemId(0));
    choose(list, 0);

    refund = only(c, true);
    assertEquals("" + target, refund.linked);
    assertTrue(refund.confirmed);
    assertFalse(d.isShowing());
    assertTrue(screenText(m), screenText(m).contains("Refund of CROMA RETAIL, "));
    Rewards.Totals then = Rewards.totals(rows(c), old, old, Cards.plan(app, c.id));
    assertEquals("the old purchase is fully refunded", 0, then.totalSpend);
  }

  /** With a long history the list scrolls, and the search box and buttons stay on screen. */
  @Test public void refundPickerFitsALongHistory() throws Exception {
    CardBook.Card c = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    LocalDate now = LocalDate.now(IST);
    for (int i = 0; i < 300; i++) purchase(c, "SHOP " + i, 100000 + i, now.minusDays(i).toString());
    try (Store s = Cards.store(app, c.id)) {
      Rows.Row r = new Rows.Row();
      r.merchant = "Unknown merchant"; r.amount = 5000; r.date = now.toString(); r.refund = true;
      s.save(r);
    }
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(byDescription(m, "Unknown merchant, ₹50.00"));
    AlertDialog d = dialog();
    ListView list = views(d, ListView.class).get(0);
    assertEquals(300, list.getAdapter().getCount());
    assertTrue("only visible rows are built: " + list.getChildCount(), list.getChildCount() > 0 && list.getChildCount() < 20);
    shot(d, "20-link-refund-long");
    View root = d.getWindow().getDecorView();
    int screen = app.getResources().getDisplayMetrics().heightPixels;
    for (View v : new View[] {views(d, EditText.class).get(0), d.getButton(AlertDialog.BUTTON_NEGATIVE)}) {
      int[] at = new int[2];
      v.getLocationInWindow(at);
      assertTrue("on screen: " + v, v.getHeight() > 0 && at[1] >= 0 && at[1] + v.getHeight() <= root.getHeight() && root.getHeight() <= screen);
    }
  }

  /** Many banks word a refund as a plain credit; it can still be linked, and unlinked again. */
  @Test public void plainCreditCanBeLinkedAsARefund() throws Exception {
    CardBook.Card c = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    long target = purchase(c, "AMAZON", 100000, LocalDate.now(IST).minusDays(3).toString());
    startCapture();
    deliverSms("VM-HDFCBK", "Rs.400.00 credited to your HDFC Bank Card x5678 on " + today("yyyy-MM-dd") + ".");
    MainActivity m = card(c);
    tap(button(m, "Activity"));
    tap(byDescription(m, "Credited to card, ₹400.00"));
    AlertDialog edit = dialog();
    shot(edit, "19-edit-credit");
    tap(find(edit.getWindow().getDecorView(), Button.class, "It's a refund · link to a purchase"));
    choose(views(dialog(), ListView.class).get(0), 0);
    Engine.Tx refund = only(c, true);
    assertFalse(Rows.credit(refund));
    assertEquals("" + target, refund.linked);

    // More → Not a refund puts it back as money paid to the card.
    tap(byDescription(m, "Credited to card, ₹400.00"));
    assertEquals("Change linked purchase", title(dialog()));
    tap(dialog().getButton(AlertDialog.BUTTON_NEUTRAL));
    choose(dialog().getListView(), 1);
    for (Engine.Tx x : rows(c)) assertFalse(x.refund);
    assertTrue(screenText(m), screenText(m).contains("Paid to the card · no reward effect"));
  }

  /** New in this branch: a card's own backup carries its reward plan and merchant categories. */
  @Test public void cardBackupCarriesPlanAndMerchantRules() throws Exception {
    seedTwoCards();
    CardBook.Card c = Cards.book(app).at(0);
    try (Store s = Cards.store(app, c.id)) { s.rule("BIGBASKET", 2); }
    RewardPlan edited = Cards.plan(app, c.id).withName("My Live+");
    Cards.savePlan(app, c.id, edited);
    File file = temporary.newFile("card.json");

    MainActivity m = card(c);
    tap(button(m, "Settings"));
    tap(button(m, "Export backup (JSON)"));
    shadowOf(m).receiveResult(shadowOf(m).getNextStartedActivityForResult().intent, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(file)));
    idle();
    assertEquals("Backup exported", toast());

    // Restore into a fresh card.
    CardBook.Card fresh = makeCard("Restored", "HSBC", "Flat cashback", "4321");
    MainActivity r = card(fresh);
    tap(button(r, "Settings"));
    tap(button(r, "Restore backup"));
    tap(dialog().getButton(AlertDialog.BUTTON_POSITIVE)); // Choose file
    shadowOf(r).receiveResult(shadowOf(r).getNextStartedActivityForResult().intent, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(file)));
    idle();
    assertEquals("Backup restored. Re-enable capture in Settings.", toast());
    assertEquals(2, rows(fresh).size());
    assertEquals("My Live+", Cards.plan(app, fresh.id).name);
    try (Store s = Cards.store(app, fresh.id)) { assertEquals(2, s.rule("BIGBASKET")); }
  }

  // ---------- Helpers ----------

  static void idle() { shadowOf(Looper.getMainLooper()).idle(); }

  /** Lets the app's own background threads (tile figures, SMS capture) finish and post back. */
  static void settle() throws InterruptedException {
    for (int i = 0; i < 6; i++) { Thread.sleep(150); idle(); }
  }

  static void shot(View root, String name) throws IOException {
    idle();
    if (root.getWidth() == 0 || System.getProperty("screenshots") == null) return;
    Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
    root.draw(new Canvas(b));
    try (FileOutputStream out = new FileOutputStream(new File(System.getProperty("screenshots"), name + ".png"))) {
      b.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
  }
  static void shot(Activity a, String name) throws IOException { shot(a.getWindow().getDecorView(), name); }
  static void shot(Dialog d, String name) throws IOException { shot(d.getWindow().getDecorView(), name); }

  static List<View> all(View root) {
    List<View> out = new ArrayList<>();
    Deque<View> todo = new ArrayDeque<>(Collections.singleton(root));
    while (!todo.isEmpty()) {
      View v = todo.removeFirst();
      out.add(v);
      if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) todo.add(((ViewGroup) v).getChildAt(i));
    }
    return out;
  }
  static <T extends View> List<T> views(Dialog d, Class<T> type) {
    List<T> out = new ArrayList<>();
    for (View v : all(d.getWindow().getDecorView())) if (type.isInstance(v)) out.add(type.cast(v));
    return out;
  }
  static String screenText(View root) {
    StringBuilder s = new StringBuilder();
    for (View v : all(root)) if (v instanceof TextView && v.isShown()) s.append(((TextView) v).getText()).append('\n');
    return s.toString();
  }
  static String screenText(Activity a) { return screenText(a.getWindow().getDecorView()); }
  static <T extends TextView> T find(View root, Class<T> type, String text) {
    for (View v : all(root)) if (type.isInstance(v) && ((TextView) v).getText().toString().equals(text)) return type.cast(v);
    throw new AssertionError("No " + type.getSimpleName() + " \"" + text + "\" on screen:\n" + screenText(root));
  }
  static Button button(Activity a, String label) { return find(a.getWindow().getDecorView(), Button.class, label); }
  static Switch switchFor(Activity a) { return find(a.getWindow().getDecorView(), Switch.class, "Capture new transaction SMS"); }
  static View byDescription(Activity a, String prefix) {
    for (View v : all(a.getWindow().getDecorView()))
      if (v.getContentDescription() != null && v.getContentDescription().toString().startsWith(prefix)) return v;
    throw new AssertionError("Nothing on screen is described as \"" + prefix + "\"");
  }
  static void tap(View v) { assertTrue("not clickable: " + v, v.performClick()); idle(); }
  static void choose(ListView list, int position) {
    assertTrue("row " + position + " is disabled", list.getAdapter().isEnabled(position));
    list.performItemClick(list.getAdapter().getView(position, null, list), position, list.getAdapter().getItemId(position));
    idle();
  }
  static AlertDialog dialog() { idle(); return (AlertDialog) ShadowDialog.getLatestDialog(); }
  static String title(AlertDialog d) {
    assertNotNull("no dialog is showing", d);
    return shadowOf(d).getTitle().toString();
  }
  static String toast() { return ShadowToast.getTextOfLatestToast(); }
  static String today(String pattern) { return LocalDate.now(IST).format(DateTimeFormatter.ofPattern(pattern)); }

  CardBook.Card makeCard(String name, String issuer, String preset, String last4) {
    for (RewardPlan plan : RewardPlan.presets()) if (plan.name.equals(preset)) return Cards.create(app, name, issuer, "", plan, last4, 0, true);
    throw new AssertionError("No preset " + preset);
  }
  /** Two cards with three purchases this month, as if captured. */
  void seedTwoCards() {
    CardBook.Card a = makeCard("Live Plus", "HSBC", "HSBC Live+", "1234");
    CardBook.Card b = makeCard("Swiggy", "HDFC Bank", "Swiggy HDFC Ornge", "5678");
    long now = System.currentTimeMillis();
    String slashed = today("dd/MM/yyyy");
    CaptureStore.save(app, a.id, Engine.parse("AX-HSBCBK", "INR 1,234.50 spent on your HSBC Credit Card ending 1234 at SWIGGY on " + slashed, "1234", now), "seed-1", now, false, "SMS", false);
    CaptureStore.save(app, a.id, Engine.parse("AX-HSBCBK", "INR 820 spent on your HSBC Credit Card ending 1234 at BIGBASKET on " + slashed, "1234", now), "seed-2", now, false, "SMS", false);
    CaptureStore.save(app, b.id, Alerts.parse("VM-HDFCBK", "Rs.640 spent on HDFC Bank Card x5678 at ZOMATO on " + today("yyyy-MM-dd") + ":12:30:59", "5678", now, "HDFC Bank"), "seed-3", now, false, "SMS", false);
  }
  long purchase(CardBook.Card c, String merchant, long amount, String date) {
    try (Store s = Cards.store(app, c.id)) {
      Rows.Row x = new Rows.Row();
      x.merchant = merchant; x.amount = amount; x.date = date; x.category = 1; x.confirmed = true;
      return s.save(x);
    }
  }
  /** The card's one refund, or its one purchase. */
  Engine.Tx only(CardBook.Card c, boolean refund) {
    Engine.Tx found = null;
    for (Engine.Tx x : rows(c)) if (x.refund == refund && !Rows.credit(x)) { assertNull("more than one: " + describe(rows(c)), found); found = x; }
    assertNotNull("none: " + describe(rows(c)), found);
    return found;
  }
  List<Engine.Tx> rows(CardBook.Card c) {
    try (Store s = Cards.store(app, c.id)) { return s.all(); }
  }
  static String describe(List<Engine.Tx> rows) {
    StringBuilder s = new StringBuilder();
    for (Engine.Tx x : rows) s.append('[').append(x.merchant).append(' ').append(x.amount).append(Rows.credit(x) ? " credit" : "").append(" category ").append(x.category).append("] ");
    return s.toString();
  }

  HomeActivity home() throws Exception {
    HomeActivity h = Robolectric.buildActivity(HomeActivity.class).setup().get();
    settle();
    return h;
  }
  MainActivity card(CardBook.Card c) throws Exception {
    MainActivity m = Robolectric.buildActivity(MainActivity.class, new Intent(app, MainActivity.class).putExtra(Cards.EXTRA_CARD, c.id)).setup().get();
    settle();
    return m;
  }
  ActivityController<MainActivity> deviceSettings() {
    return Robolectric.buildActivity(MainActivity.class, new Intent(app, MainActivity.class).putExtra(MainActivity.EXTRA_DEVICE, true)).setup();
  }
  /** Grants SMS access and turns capture on from the device settings switch. */
  void startCapture() throws Exception {
    shadowOf(app).grantPermissions("android.permission.RECEIVE_SMS");
    switchFor(deviceSettings().get()).setChecked(true);
    idle();
    assertTrue(Cards.global(app).getBoolean("capture", false));
    Thread.sleep(1100); // an SMS sent before capture started is ignored
  }

  /** A 3GPP SMS-DELIVER PDU from an alphanumeric sender, as the radio hands it to Android. */
  static byte[] pdu(String sender, String body, long sentMillis) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(0x00); // no SMSC address
    out.write(0x04); // SMS-DELIVER, no more messages
    byte[] address = com.android.internal.telephony.GsmAlphabet.stringToGsm7BitPacked(sender);
    out.write(((address[0] & 0xff) * 7 + 3) / 4); // address length in semi-octets
    out.write(0xD0); // alphanumeric, as banks' sender IDs are
    out.write(address, 1, address.length - 1);
    out.write(0x00); // protocol identifier
    out.write(0x00); // GSM 7-bit
    ZonedDateTime t = Instant.ofEpochMilli(sentMillis).atZone(ZoneOffset.UTC);
    for (int v : new int[] {t.getYear() % 100, t.getMonthValue(), t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond(), 0})
      out.write(((v % 10) << 4) | (v / 10)); // semi-octets swapped
    byte[] text = com.android.internal.telephony.GsmAlphabet.stringToGsm7BitPacked(body);
    out.write(text, 0, text.length); // starts with the length in septets
    return out.toByteArray();
  }
  /** Broadcasts one incoming SMS to the app's manifest receiver and waits for it to be stored. */
  void deliverSms(String sender, String body) throws Exception {
    long sent = (System.currentTimeMillis() / 1000) * 1000 + 1000;
    app.sendBroadcast(new Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
        .putExtra("pdus", new Object[] {pdu(sender, body, sent)})
        .putExtra("format", "3gpp")
        .setPackage(app.getPackageName()));
    settle();
  }
}
