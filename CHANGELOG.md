# Changelog

All notable changes to Cards Ledger are recorded here. The project follows
[semantic versioning](https://semver.org).

## 1.2.2

### Added

- **Link a refund to any purchase on its card**, however old: a searchable list with the purchases of
  the same amount or merchant first. Purchases smaller than the refund are listed but cannot be chosen.
- A credit that is really a refund can be linked to its purchase from its editor, and a refund can be
  turned back into money paid to the card.

### Changed

- Activity names the purchase a refund is linked to instead of showing its number.
- Releases are signed with a permanent key, so later versions install over this one. Moving to 1.2.2
  from an earlier release still needs a backup, uninstall and restore.

## 1.2.1

### Changed

- A bill payment never reverses a purchase, even one of exactly the same amount. Any other credit
  that matches a purchase is still suggested as its reversal, for review.

### Fixed

- Home tiles no longer stretch to fill the screen when the grid has an odd number of tiles, as with
  no cards or two cards.
- A capital letter in the statement-day help in a card's Settings.
- Amounts at the end of a sentence, as in "INR 1,234.50.", keep their rupees and paise, and an
  available-limit figure before the purchase amount is no longer taken for it.
- Safety footers such as "Never share your OTP" and "will appear in your statement" no longer drop
  a purchase alert, while a declined or failed transaction is still ignored.
- Promotional "get credit" messages are no longer recorded as payments; a payment confirmation
  that quotes the total or minimum due still is.
- Whole-app backups larger than about 450 transactions restore again. A refund whose purchase was
  deleted or marked as a payment restores unlinked, for review, instead of stopping the restore.
- A card's own backup now carries its reward plan and merchant categories.
- Points caps are whole points, and spend caps accept amounts above ₹1,00,000.
- The screens draw under the system bars on Android 15 without hiding content behind the keyboard,
  and the home grid works out each card's figures off the main thread.

### Added

- **UI tests** in `uitest/`: the real screens and SMS capture, run on Robolectric without a phone.

## 1.2.0

### Added

- **Daily backup**: once a day, when the app opens, everything is saved to a folder you choose. The
  newest seven daily files are kept; backups saved by hand are never removed. Settings lists the
  saved files with a Restore button for each, and **Back up now**. No new permission.
- **Milestones** on a card's Overview: each tier with a ceiling shows what it has earned, what is
  left and how much more spend reaches the cap.
- **Cashback period** in the reward plan: the statement period, or the calendar month for cards
  that count cashback from the 1st while the bill closes mid-month. Overview then follows the
  month and shows a **Current bill** card; Activity follows the bill. PhonePe HDFC Ultimo uses the
  calendar month.
- **Swiggy HDFC Ornge** preset: 5% on Swiggy and online spends, capped at ₹1,500 a month, and 1%
  elsewhere, capped at ₹1,000. The earlier preset is now **Swiggy HDFC (original)**.
- **Sort cards by spend**, on by default: cards that spent most this period lead the grid and
  cards at ₹0 sit last. Tiles glide to their new places. Turn it off in Settings.

## 1.1.0

### Added

- **Recent**: a pill on the home screen that opens every card's transactions in one timeline,
  grouped by day, with Needs review and Credits filters. Tapping a row opens that transaction's
  editor on its card.

### Changed

- Home tiles grow when a card has more to show, and every tile on the grid keeps the same size.
  Names and figures stay on one line, so a capped card's "of ₹1,200.00" and the review dot are no
  longer cut off.

### Removed

- The notification capture build, which was never published. The app still captures alerts from
  new incoming SMS exactly as before; only unused code is gone, and the build no longer takes an
  `-Edition` option.

## 1.0.1

### Fixed

- HDFC alerts are now captured. Their card number was written as `x1234` or a bare `Card 1234`,
  and only `XX1234`, `**1234` or "ending 1234" were recognised. Credits read the suffix the same way.
- Alerts dated year first, as HDFC does with `2026-11-13:00:30:59`, keep their own date instead of
  the day the message was pasted.

### Changed

- Swiping between a card's tabs follows your finger: let go past a third of the screen, or flick,
  to move on, or let go early to spring back.
- Stepping through statement periods slides, the review filter crossfades, dialogs grow in and
  settle out, and fields that appear in a dialog ease into place.
- The home screen draws straight away from each card's last figures and catches up in the
  background, so returning to it never waits on the cards' ledgers.
- Scrollbars are gone throughout the app.
- The Reward rules & limits section appears only on HSBC Live+ cards, whose rules it describes.

## 1.0.0

The first release.

### Cards

- A home screen of cards, each tile showing the period's net spend and the reward earned against
  its cap, with a marker when something needs review.
- A separate ledger, statement period, reward plan and set of merchant mappings for each card.
- Swipe navigation between a card's Overview, Activity and Settings.

### Capture

- Automatic capture from new incoming SMS, matched to a card by its bank and last four digits.
- Merchant names read from HSBC, ICICI and Axis alert wordings, among others.
- OTPs, declined transactions and statement reminders discarded; possible duplicates flagged.
- Payments and credits recorded alongside spending. A credit can reverse a category, taking its
  reward back; one matching a recent purchase's amount is suggested as a reversal for review.
- Paste alert and manual entry for anything capture misses.

### Rewards

- Reward plans with percentage or points-per-block categories, a shared cap on rewards or on
  qualifying spend, per-category ceilings and statement-style rounding.
- Presets for HSBC Live+, Amazon Pay ICICI, Swiggy HDFC, PhonePe HDFC Ultimo, Axis NEO, IDFC FIRST
  Millennia, Scapia Federal, HDFC Regalia Gold and IndusInd Tiger, plus blank starting plans.
- Plans editable in the app and importable or exportable as JSON.

### Data

- A whole-app backup of every card, transaction, mapping, plan and setting, restored exactly after a
  reinstall; per-card backups too.
- No internet permission, analytics or advertising.

### Appearance

- Material You colours from the wallpaper on Android 12 and newer, light and dark themes following
  the system, rounded dialogs and filled text fields, and motion throughout that respects Android's
  Remove animations setting.
- An adaptive C+ launcher icon that fits every launcher's shape, with a themed variant for
  Android 13 and newer.
