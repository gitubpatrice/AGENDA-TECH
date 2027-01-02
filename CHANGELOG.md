# Journal des modifications

Toutes les versions notables d'Agenda Tech. Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/) ;
versions selon [SemVer](https://semver.org/lang/fr/).

## [Unreleased]

### Added

- **Open a calendar file from another app.** Agenda Tech is now offered when an `.ics` is opened from a mail,
  a browser or a file manager. Its events are shown first — when, where, what, and what each would replace
  in the agenda — and nothing is added before the "Add" button. Behind the PIN when there is one.
- **"Add to calendar" in another app fills in a new event** here: title, place, dates, repetition, notes. It is
  saved only by you. No new permission for either, and still no Internet access.

- **A month widget**: the days of the month, today marked, and up to three dots under a day that holds events.
  A tap on a day opens it. It shows no title, and follows the first day of the week of the settings.

### Changed

- **Each widget shows what it looks like in the phone's list of widgets**, where all of them were the app's icon.
- **The day and week views open where there is something to see**: today on the current hour, another day or a
  week on its first event. They opened on midnight, an evening appointment out of sight.
- **"Today" looks like a button** in the month, week and day views, instead of plain blue text between the
  arrows (#111, suggested by Zokii0).
- **Text fields are outlined visibly in the dark theme**: 4.1:1 against the page instead of 1.55:1, the cause
  behind #108. The line between two weeks, in the month shown one row per day, takes the same grey.
- **Date and time buttons, and the choices drawn as chips**, are outlined like the text fields, in both
  themes: 4.1:1 instead of 1.2:1 in the dark one. The choice made is ringed in blue.
- The store listing says what the widgets show: upcoming events, the month, and today's date the size of an icon.

### Fixed

- **A cancelled event is no longer imported as if it took place**, from an `.ics` (`STATUS:CANCELLED`,
  `METHOD:CANCEL`) or from the device calendar: it is left out, and the import says how many were. An
  occurrence deleted from a series in the phone's calendar came back beside it for the same reason.
- **An occurrence moved in the calendar an `.ics` comes from is no longer shown twice**, at its new date and at
  the old one: `RECURRENCE-ID` is now read, and the date it replaces leaves the series.
- **A file that holds one occurrence of a series no longer overwrites the whole series.** "The meeting of the
  11th moves to the 12th", sent by mail, turned the series of the agenda into that single event. The
  occurrence now joins its series, with its reminders, and takes the place of that one date. The export
  writes `RECURRENCE-ID` too, so an occurrence changed here or elsewhere comes back as one. Except for a series
  copied from the phone's calendar, which no file can name: the occurrence is added beside it.
- **An occurrence deleted from an all-day series in the phone's calendar** is now deleted from the imported
  one too.
- **An imported event deleted in the app no longer comes back at the next import** from the device calendar
  (#110, reported by Zokii0). The import found no row under its identifier and added it again. It now
  remembers what was removed, identifier only. Two neighbours of the same defect, found on the way: an
  **occurrence** deleted from an imported series came back (and one moved in the app was drawn twice), and
  an imported event **moved to another calendar** was imported a second time. Undoing the deletion forgets
  it, deleting the imported calendars gives a clean start, and the encrypted backup carries the list.
  Events deleted before this version come back once more. Database version 9, purely additive.
- **"First day of week: Automatic" follows the phone's region**, not the app's language (#109, by Zokii0).
  On a phone set to Serbian then English (US), Android hands the app the English it is translated into
  first, and the week started on Sunday. The phone's own locale is now read from Android's locale service,
  so a language chosen for the app alone (Android 13 and later) does not change the day either.
- **Long messages are shown whole.** Since Android 12 a toast is cut after two lines: the end of "your data was
  reset", "the app lock has been switched off", or of what an import left out was never seen. They now
  stay on screen until they are closed.
- An `.ics` export that fails no longer says that the file could not be **read**.
- **Sunday can be picked on a narrow phone** in an event repeated every week: the days now wrap, where the
  last one was cut by the edge of the screen.
- **The clock and the icons of the status bar stay readable** when the app's theme is not the phone's (#115, by
  Zokii0): they followed the phone's theme, and were dark on dark with the app set to "Dark" on a light phone.
  They keep following the app when the phone turns dark or light while it is open.
- **Switches that are off are visible in the dark theme** (#108, by Zokii0): their outline stood at 1.55:1
  against the page, where 3:1 is the minimum for a control; it is now 6.15:1.

## [1.6.0] — 2026-12-22

Holidays by region, Polish, a widget sorted by day, and automatic backups that reach a cloud folder whole.

### Added

- **Regional public holidays** (Settings → Public holidays → Region): under the country, a region whose
  own holidays are added to the national ones — the 16 German Länder, the 26 Swiss cantons,
  Alsace-Moselle and France's overseas departments and Saint-Barthélemy and Saint-Martin, England and
  Wales, Scotland, Northern Ireland. Only the holidays kept across the whole region: one a single town
  keeps is left out, as the screen says (the Assumption in Bavaria's Catholic communes, Corpus Christi
  in Le Landeron). For Switzerland, the days the federal list treats as holidays count too — Easter
  Monday in Fribourg, say. The bridge days follow the region. Asked for by a user in Switzerland.
- **Checked like the national ones**: every holiday of every region, day by day from 1990 (1991 for
  Germany) to 2060, against python-holidays 0.106 (`tools/make-holiday-references.py` writes the
  reference and checks the national one still comes out the same). Three cases follow the law rather
  than the reference, each written in the test with its source: overseas, Good Friday, Mid-Lent and
  Victor Schœlcher's day are days off by custom, not holidays; Saint-Martin commemorates the abolition
  of slavery on the 27th of May; Neuchâtel's Corpus Christi is Le Landeron's alone. Alsace-Moselle
  shows Good Friday, which the law gives to the communes with a Protestant or shared church but which
  is a day off nearly everywhere there.
- **Polish (pl)**, the eighth language: the whole app, the store listing and the language picker of
  Android 13. Written by the maintainer with machine assistance and **not yet reviewed by a native
  speaker**; corrections are welcome (TRANSLATING.md). Polish declines its months, so the title above the
  month grid uses the standalone form ("Grudzień 2026", not "Grudnia 2026"), and the search takes `l` for
  `ł` as it already took `e` for `é`.
- **Public holidays of Poland**, a twelfth country, with its bridge days: the days off of the 1951 law,
  fourteen today (Epiphany since 2011, Christmas Eve since 2025), and the 12th of November 2018, given
  once for the centenary of independence. Checked day by day from 1990 to 2060 against python-holidays
  0.106, like the others.
- **The automatic backup runs every day or every week** (Settings → Backup), as you pick; weekly stays the
  default. The files of the last four weeks are kept, and never fewer than four: a daily backup reaches as
  far back as a weekly one, instead of four days. Asked for by a user who keeps it on a server.
- **Leaving the event editor with something typed asks first**: "Discard changes?" [Keep editing]
  [Discard], by the back arrow and the back gesture alike. Back used to drop the form without a word.
  Nothing is asked when nothing changed, nor for a field changed and changed back; a copy made by
  "Duplicate" counts as unsaved.

### Fixed

- **A backup written into a cloud folder could be empty, and announced as done.** When the folder picked
  for the automatic backup lives on a server, the file is uploaded after the app has finished writing it.
  The app then renamed it, too early: through DAVx5, from 0.3 s of latency on, the backup was left with
  0 bytes; with the Nextcloud app, always. The previous backup of the same day was already deleted, and the
  rotation of the four files went on deleting good ones. Present since 1.1.0; a folder on the phone was
  never affected. Now:
  - each backup is a file of its own, named after its date and time
    (`agenda-tech-auto-2026-12-21-193000.atbak`), never renamed, and nothing older is touched to write it;
  - it is read back and compared before it is called done;
  - an empty file no longer counts as a backup, so it cannot push a good one out;
  - if the backup before is still empty in the folder, the screen says that it never arrived.
- **The backup and the `.ics` file exported by hand are checked the same way**: "Backup created" and
  "events exported" used to appear even when the server had refused the file.
- **An automatic backup that could not be written is tried again** over about a day, instead of waiting
  for the next week: the phone may simply have been offline.
- **Unlocking with a fingerprint is offered again on Android 8.** A library the app relies on had stopped
  looking for the sensor there, so the setting said that the device had none.
- **Two quick taps on "Back" no longer leave a white screen.** The second one reached the screen that was
  still leaving, and removed the month view underneath too. For the same reason, a double tap on an event
  opened the editor twice.
- **A phone with no app to pick a file** — its "Files" app disabled, for one — is told so. Importing or
  exporting an `.ics` file, backing up, restoring and choosing the reminder sound closed the app there.
- **The PIN is no longer asked again after a file picker slow to open**: importing, exporting or choosing a
  folder on a busy phone locked the app on the way back.
- **"Allow calendar access" works again after two refusals** (Settings → Import from the device calendar):
  Android no longer asks then, and the button did nothing. It opens the app's settings page instead, and
  the calendars show up on the way back.
- **The lock screen scrolls and stays above the keyboard**: with the phone held sideways "Unlock" was
  behind it. The keyboard's "Done" key unlocks too. The other windows with fields scroll as well, for
  large text.
- **Choosing a date or a time with the phone held sideways**: the dial covered the minutes and left the
  window, and the last weeks of the month ran over "Cancel" and "OK". The time is typed when there is no
  room for the dial, and can be typed everywhere else too.
- **Large text (200%)**: "Starts" and "Ends" in the editor were written one letter a line, and the hours of
  the week and day views lost their last digit to a second line.
- **The buttons of the automatic backup stay readable at a large font size**: they wrap to the next line;
  at 200%, "Change folder" was squeezed into two letters a line in French.

### Changed

- **The widget shows its events under their day**: "Today", "Tomorrow", then the date ("Thursday,
  December 24"), with a light line between two days. It reads the coming week, but a line gave only the
  time, so an appointment tomorrow at 10:00 looked like one today at 10:00. Asked for by a user. Today and
  tomorrow come from the phone's own language data, so the eight languages needed no new text. An event
  begun the day before shows when it ends ("→ 08:00"), not its start of the day before. Both widgets are
  redrawn at midnight: they showed yesterday's date for up to half an hour. With "Hide titles in the
  widget" (or the app lock) the days stay, and the setting now says so: "Show only the days and times".
- **A new icon**: a white calendar on the blue and red checkerboard of the Files Tech logo, from the new
  Files Tech icon set — on the home screen, in themed icons (Android 13+, now the calendar itself), on the
  splash screen, the lock screen and in About. Reminders show the calendar in the status bar, at full size;
  they showed a plain square.
- **The folded hands of the thank-you note** (About) rest on a blue lotus, in natural colours, with cuffs
  in the checkerboard of the Files Tech logo; the same picture as in Notes Tech and SMS Tech.
- **Libraries**: androidx.biometric 1.4.0, AppCompat 1.8.0 (already brought in by biometric, now
  declared), core-ktx 1.20.0, SQLCipher 4.22.0, Hilt 2.61.
- **Build chain**: Gradle 9.9.4, KSP 2.3.16.

## [1.5.1] — 2026-12-05

The app lock holds in two rare cases, and Switzerland's holidays explain themselves.

### Fixed

- **The app lock stays closed when the start is interrupted** (#76): going back while the start screen
  was opening the database cancelled the opening, and the cancellation was taken for a failure — which
  unlocked the process-wide lock to show its message. The next screen of the same process could then
  show the agenda unlocked. A cancellation is now told from a failure by the state of the coroutine,
  not by the type of the exception. The weekly backup no longer records a cancellation as a failed
  backup either, and its password is wiped in every case.
- **A database that fails to open for a moment no longer unlocks the app** (#77): the failure message
  lifts the start screen without touching the lock. Only a proof — a PIN accepted, a fingerprint whose
  cryptographic check ran — or a lock that is not configured opens it; a test reads the sources and
  refuses any other call.

### Changed

- **The folded hands of the thank-you note** (About) are a picture in gold (#80), in place of the white
  🙏 emoji with a grey outline; the same picture as in Notes Tech and SMS Tech.
- **Build chain**: Gradle 9.9.3, Android Gradle Plugin 9.5.3, KSP 2.3.14.
- **Swiss public holidays say what they are**: with Switzerland chosen, Settings → Public holidays now
  reads that the four shown (New Year's Day, Ascension, the 1st of August, Christmas) are the ones every
  canton keeps, and that a canton's others — St Stephen's Day, Good Friday, Easter and Whit Monday in
  most — are not shown. A user had taken the missing 26th of December for an error; it is no holiday in
  Geneva, Vaud or the Jura (Federal Office of Justice, list of cantonal public holidays).

## [1.5.0] — 2026-11-30

Bridge days, Brazil's public holidays, and Dutch.

### Added

- **Brazilian public holidays**, suggested by TraduxBR (#70): New Year's Day, Good Friday, Tiradentes,
  Labour Day, Independence Day, Our Lady of Aparecida, All Souls' Day, Proclamation of the Republic,
  Black Awareness Day (from 2024) and Christmas, checked day by day from 1990 to 2060 against the same
  independent reference as the other ten countries. National ones only: Carnival and Corpus Christi
  are optional days off (pontos facultativos), not holidays, and a state's or a city's own are not
  shown. None is moved off a weekend.
- **Bridge days** (Settings → Bridge days, once a country's holidays are shown): the one or two working
  days caught between a holiday and a weekend, which taken off make a long weekend of it — the Friday
  after an Ascension Thursday gives four days in a row. This year's still ahead, or next year's; for each, the days to
  take and the rest they give. Worked out on the phone from the national holidays alone, with Saturday
  and Sunday off: neither regional holidays nor anyone's own working days are known, as the screen and
  the terms of use say.
- **Dutch**: every screen, notification and widget, and the store listing. Produced by the
  maintainer with machine assistance and not yet reviewed by a native speaker — corrections welcome
  ([TRANSLATING.md](TRANSLATING.md)). On Android 13 and later it can also be chosen for Agenda Tech
  alone (Settings → Apps → Agenda Tech → Language).
- **Store listing in Brazilian Portuguese** (`fastlane/metadata/android/pt-BR`), contributed by
  TraduxBR (#69): the app has spoken it since 1.4.0, its store page had not. TraduxBR also reworded
  the privacy sentence of the About screen.

### Fixed

- **A birthday's age after a change of language**: the activity handles a change of language itself,
  without being recreated, and the age was read through `LocalContext.current.resources`, which does
  not follow it: after switching from English to Portuguese, "1 year" could stay in place of "1 ano"
  until the app was restarted. It is read through `LocalResources` now.

### Changed

- **Terms of use**: the paragraph on holidays no longer says bridge days are left out; it says how the
  ones now listed are worked out, and names Brazil's states and Carnival among what is not shown.
- **Lint reports no warning.** Version notices are left to Dependabot, which watches every version
  each week and whose held versions say why in `gradle/libs.versions.toml`; `app/lint.xml` gives the
  reason. `targetSdk` stays at 35: 36 changes how the app behaves on Android 16 and needs its own
  testing.

## [1.4.0] — 2026-11-22

Monthly repeats by position, and imported series on their real dates.

### Added

- **Monthly repeats by position**: "On the second Tuesday", "On the last Friday", "On the last day of the
  month", besides "On day 10". Offered in the editor once "Monthly" is chosen, from the start date (the
  last weekday when the start is in the month's last seven days, the last day when it is the last day);
  moving the start keeps the choice and works the weekday out again. A fifth Tuesday skips the months that
  have only four, as RFC 5545 says. Kept in the database (migration 7 → 8, which only adds two columns:
  every existing monthly series stays on its day number), in the encrypted backup, and in `.ics` exports
  (`BYDAY=2TU`, `BYDAY=-1FR`, `BYMONTHDAY=-1`). A backup that holds such a series is refused by Agenda
  Tech 1.3.4 and earlier with "written by a newer version — update the app, do not delete the file",
  instead of being restored with those series on the wrong days; every other backup still restores in
  older versions.
- **Brazilian Portuguese**, contributed by TraduxBR (#55): every screen, notification and widget. On
  Android 13 and later it can also be chosen for Agenda Tech alone (Settings → Apps → Agenda Tech →
  Language).
- **Snooze delay of your choice**: 5, 10, 15, 30 minutes or 1 hour (Settings → Reminder notifications).
  Ten minutes stays the default, the delay every earlier version had. The delay is written on the
  notification's button when it appears, so the button says what it will do even if the setting
  changes meanwhile; a notification shown by the previous version keeps its ten minutes.
- **Themed icon** (Android 13 and later): with themed icons turned on, the launcher icon takes the
  colours of the wallpaper like the system's own apps — the four squares, the lettering cut out.

### Fixed

- **Imported repeating events landed on wrong dates, without a word.** "Every second Tuesday"
  (`FREQ=MONTHLY;BYDAY=2TU`), imported from a `.ics` file or from the phone's calendar, repeated on its
  start's day number — from Tuesday 10 November, on Thursday 10 December instead of Tuesday 8 December — and
  "every weekday" written as `FREQ=DAILY;BYDAY=MO,TU,WE,TH,FR` came in weekends included. The two imports
  read repeat rules with two different parsers, which had already drifted apart; they now share one, which
  also understands Outlook's `BYSETPOS` form and the yearly rules Outlook writes. A rule the app cannot
  reproduce (by week number, hourly, every Tuesday of the month…) is imported as its first date only, and
  the import now says how many. A series an earlier version imported on the wrong dates is corrected by
  importing the same file again, when its rule is one the app now reproduces.
- **Imported rules were bent to fit.** An `INTERVAL` above 999 was cut to 999 (and 0 raised to 1), a
  `COUNT=0` or an unreadable `UNTIL` made the series endless, and `FREQ=YEARLY;BYMONTHDAY=15` — the 15th
  of every month — was read as once a year. They now arrive as their first date only, and the import says
  how many. So does a rule with more than 5 000 cancelled occurrences: a crafted file could otherwise make
  the agenda crash at every launch. A backup is held to the same kind of ceiling (40 000 per series, far
  above any real one) and refused whole beyond it.
- **Re-importing an event the agenda already holds as a series** no longer turns that series into a single
  event when the file's rule is one the app cannot reproduce — which lost its cancelled occurrences and
  stranded the occurrences moved in the app. The series is left as it was, and counted in the import's
  message.
- **The default duration was lost as soon as the start was chosen** (reported on 1.3.4): with 15
  minutes set, a new event ended one hour after its start. The form opens at 09:00, and a later start
  left the end before it, which was then replaced by a fixed hour; an earlier start stretched the event
  instead. Moving the start now moves the end with it, keeping the duration shown — the default one for
  a new event, the event's own when editing or after "Duplicate". It is counted on the clock, so an
  event moved across the change to summer or winter time still ends at the same hour.
- **Counts read right with one**, in the six languages: "1 events imported from 1 calendar(s)" after
  an import from the phone's calendar, "Backup created: 1 event(s)", "Restored: 1 calendar(s)…". A
  count now takes its proper singular or plural; where a sentence holds several numbers, each follows
  its label ("Calendars read: 2"), since a plural can only be chosen on one number.

### Changed

- Lint: 47 warnings → 8, every one a version notice kept on purpose (below). Fixed: the plurals
  above, KTX forms (`toUri`, `SharedPreferences.edit`, synchronous writes kept with `commit = true`),
  the Android 13 checks made visible where lint looks for them, the widgets' Android 12 sizes
  declared as such, and the launcher icon's monochrome layer.
- Dependencies, aligned on what SMS Tech and Notes Tech already ship and F-Droid already rebuilt:
  AGP 9.5.1, WorkManager 2.12.0 (frozen at 2.7.1 while the F-Droid inclusion request pinned a
  commit), Glance 1.2.0, documentfile 1.1.0, SQLCipher 4.20.0, lifecycle 2.11.1, KSP 2.3.13. Kept on
  purpose, each with its reason in `gradle/libs.versions.toml`: kotlinx-serialization 1.7.3 (it
  writes the `.atbak` backup, whose format was verified independently), DataStore 1.1.1, Compose
  BOM 2026.09.00 (the next one needs compileSdk 37.1), Kotlin 2.4.10 (CodeQL), targetSdk 35.
- The translation check knows the plural categories of Portuguese, now fails on a language whose
  categories it does not know (it skipped its plurals without a word), and reads `locales_config.xml`
  in BCP 47 (`pt-BR`), the form Android parses — it expected `pt-rBR`, which Android reads as plain
  Portuguese.

## [1.3.4] — 2026-10-31

Selected text stays in the app.

### Fixed

- **The selection toolbar handed the selected text to other apps.** Selecting text in an event — a
  title, a place, a note — offered **Translate** (Android's text classifier) and the text actions of
  other installed apps; each received the selected text. They are gone on every Android version:
  before Android 11 every installed app could add its action. The toolbar keeps Cut, Copy, Paste and
  Select all. One loss to state: Android's **Read aloud** no longer appears there; it stays reachable
  through its accessibility shortcut.

### Changed

- **Terms of use, liability, in the five languages.** The clause said the publisher was liable for no
  damage at all, direct or indirect, and that any data loss was the user's alone: a clause that broad
  risks being set aside whole. It now says the app is free and published by a private individual, and
  limits liability to indirect damage (a reminder Android did not show among them) and to the data lost
  through functions meant to be irreversible or a forgotten password or PIN — never gross negligence,
  wilful misconduct, or what the law forbids excluding (Civil Code 1231-3, 1171).
- **Privacy policy, the e-mail you write to the developer.** It is used only to answer you, kept for the
  time of the exchange, then erased; access and erasure on request, and the CNIL (GDPR article 13).

## [1.3.3] — 2026-10-22

The widget is back: it stayed a blue box on the home screen.

### Fixed

- **The home-screen widget showed only a blue box with "Agenda Tech"** (issue #37), in every release
  build. The code shrinker removed a constructor that WorkManager 2.7.1 builds by reflection, so the
  work that draws the widget failed before it started. A keep rule restores it, and the CI now checks,
  on every release build, that what WorkManager and Glance build by reflection survives. The weekly
  automatic backup, a periodic work, was not affected.
- **A change made right after the widget was drawn reached it only up to 30 minutes later** — a new
  event, and the lock turned on, whose titles the widget was meant to hide at once. The widget now
  reads the agenda, the settings and the lock as they change.

## [1.3.2] — 2026-10-22

Labels that answer: three display defects seen while testing 1.3.0, and the lines built like them.

### Fixed

- **Week view: the "+2" under a day did nothing.** A day with more than three all-day events said how
  many more and offered no way to see them. A tap on it now unfolds the all-day row, as does the arrow
  in the hours' column; the arrow folds it back. The row stays unfolded from one week to the next.
- **Month in dots: a public holiday with no event floated halfway down the screen**, far from its
  date. It now opens the day's list, with "No events on this day" right under it, and the list
  scrolls when the screen is short. A day with neither keeps its message centred.
- **A tap on the label did nothing** for "All day" in the editor, for the automatic backup and for
  "Never / After / On" at the end of a series: only the switch or the button answered. The whole line
  now acts.
- **On a small screen, the default event colour could not be grey or lavender**: the row of colours
  in the settings did not scroll, and its last two swatches fell off the screen. It scrolls now, like
  the editor's.
- **TalkBack**: it read each setting twice, the line without its state, then the switch — it now
  reads one switch with its label and state. The colour swatches had no name; each now says its
  colour and whether it is the chosen one. The calendars' switches had no name ("Switch, on"); each now
  says which calendar's events it shows.

### Changed

- The lines with a switch and the colour swatches are each drawn by one shared component, and a test
  keeps a new screen from drawing its own again.
- The translation check counts store texts in characters, as F-Droid does, and caps the current
  changelog at the 500 characters F-Droid keeps; `TRANSLATING.md` said these were uncapped.

## [1.3.1] — 2026-10-22

Exports that come back: an agenda exported to `.ics` and imported back is no longer doubled.

### Fixed

- **An `.ics` exported from the agenda and imported back doubled every event created on the phone,
  and each further round trip added one more copy.** Such an event left under a UID nothing on the
  phone answered to. It now receives an identifier of its own the first time it leaves the app —
  export or share — and keeps it: importing the file again updates the event in place.
- **Every phone wrote the same UIDs** (`row-<n>@filestech`), so two events shared from two phones
  replaced each other in the calendar that received them. The identifier is now random, and says
  nothing about the phone or its user.
- **An update in place keeps what the file does not carry** — the event's calendar, colour, address
  and series — and any text the file carries as the app wrote it: a description longer than 4,000
  characters is not cut, and a shared event that comes back keeps its place name.
- Importing a file again also finds an event that sits in another calendar than the current default
  one, instead of adding a copy there.

### Changed

- The first export after the update brings up the backup reminder: a backup taken before it does not
  hold the identifiers the exported file now carries.

### Known limits

- Copies of events imported from the phone's own calendars (Google, Exchange, local) still come back
  as copies: their identifier is the provider's, and nothing makes it unique across phones.
- A file exported by 1.3.0 or earlier still adds, once, a copy of the events created on the phone.

## [1.3.0] — 2026-10-13

Public holidays, sharing, undo and the maps app — and the week view finally shows all-day events.

### Added

- **The day's list shows where and what**: under each event's time, its place (name, street,
  postal code and city) and its notes, with light lines between the parts and between events — in
  the day opened over the month and in the list under the grid.
- **Open a place in your maps app** from its address or its name, not only from GPS coordinates:
  the place line of the day's list, and a pin on the Address and Place fields of the editor. The app
  still sends nothing itself; with no maps app on the phone, it says so.
- **Share an event** as text or as an `.ics` file, from the editor's new "⋮" menu (which also holds
  Duplicate). The `.ics` carries the full place; a series goes with its moved occurrences.
- **Undo a deletion**: a red bar offers "Undo" for a few seconds — the event comes back with its
  reminders, or the date comes back to its series.
- **Public holidays** of ten countries (Austria, Belgium, France, Germany, Italy, Luxembourg, Spain,
  Switzerland, the United Kingdom, the United States), national ones, worked out on the phone and off
  by default (Settings → Appearance): the date in red in every view, the name in grey.

### Changed

- **The maps app gets the place, never the event's title**: GPS coordinates go labelled with the
  place name, or with nothing. A GPS pin with no place name used to carry the title.

### Fixed

- **The week view never showed all-day events.** They now sit under the days, with the holidays.
- **Moving to the next day or week, or jumping to a far month, showed for an instant the previous
  one's events — or an empty month — before its own.** Each view is now drawn from what it read.
- The editor's title broke in the middle of a word on a narrow screen; it now keeps one line.
- The delete confirmation no longer says "permanently": the event can be brought back.

## [1.2.0] — 2026-10-05

The month now shows what each day holds, the app speaks German, Italian and Spanish, and all-day
events keep their own date wherever the phone is.

### Added

- **Three ways to show the month**, chosen from the top bar or by pinching the month: *dots*, as
  before; *titles* inside the grid, where a lone event uses every free line of its day instead of
  being cut after a few letters; and *one row per day*, with every title whole and the free days kept
  in place. In the titles view a tap opens the day over the month, and a swipe moves to the next day
  without closing it. Asked by a user who could not see what each day held without tapping it.
- **Long-press a day to create an event on it**, in all three views, and **tap the month name to jump
  to any date**.
- **The month speaks to screen readers**: each day announces its full date and how many events it
  holds, instead of a bare number.
- **German, Italian and Spanish**, alongside English and French: every screen, notification and
  widget, the F-Droid listing, the privacy policy and the new terms of use. Machine-assisted and not
  yet reviewed by a native speaker — corrections welcome, see `TRANSLATING.md`.
- **Language entry in Settings** (Android 13 and later): it opens Android's per-app language screen.
  Below Android 13 the app follows the phone's language, as before.
- **Terms of use** (`TERMS.md`), linked from About. For them and for the privacy policy, the French
  version prevails; the policy now names its publisher and a contact address.

### Changed

- **The main action of each screen is a filled button in the app's blue**: the "+" button, Save
  (green until now), the backup banner, "See updates" in About.
- **The selected day is outlined** rather than filled, in the three month views.
- **Swiping to the next month slides in a month already filled in**: the neighbouring months are
  read with the one shown.
- **The splash logo has rounded corners**; the splash's circle clipped them.
- **A busy month settles faster** in the titles view: the titles a full day cannot show are no longer
  measured (an agenda of 16 events a day: worst frame 105–150 ms before, 61–69 ms after, on a Galaxy
  S9).
- Build: Android Gradle Plugin 9.4.1, Gradle 9.8.0, SQLCipher 4.19.1 (same database format; a 1.1.1
  agenda opens in place).

### Fixed

- **An all-day event created in another time zone spilled onto two days.** Its days were read on the
  phone's clock: after a journey, or after restoring a backup made in another time zone, a holiday
  showed on two days in the month, week and day views, was listed the day before in the agenda and showed a day
  late in the widget. Opening it and saving without a change moved it by a day. Its dates are now read
  in the zone it was created in, everywhere, and its reminders ring at the phone's midnight. Also in
  1.1.1.
- **One day of an all-day series could open ending the day before it began**, when summer time started
  or ended in the series, and saving it stored a day of no length. Its end is now counted the way the
  calendar views count it, and an all-day end before the start is refused. Found by external review.
- **An open app kept the old time zone after a journey**: times, days and "today" stayed those of the
  zone it was opened in until it was closed, and the widget waited up to half an hour. The screens, the
  widgets and the reminders now follow a change of time zone at once. Also in 1.1.1.
- **After changing the app's language, the week kept the old language's first day** — a German month
  starting on Sunday — until the app was closed.
- **An all-day reminder showed a clock time** (00:00, or another hour after a journey); it no longer
  does.
- **Reminder and repeat labels read "day(s)"**: they now agree with their number in every language —
  "1 day before", "every 2 weeks", "after 1 occurrence".
- **Coming back to the month could show the next one.** After swiping to another month, a visit to
  Settings, the editor or search came back one month further — every time.
- **At the largest text sizes, two-digit day numbers were cut** ("1" for the 12th), and so were
  week numbers.
- **A day with more than four events showed four dots and nothing else**; a "+" now says there are
  more.
- **The first calendar kept the language the app was first opened in.** "Perso" stayed "Perso" on a
  German screen, because the name was written once at first run. It is now shown in the current
  language, on existing installs too, as long as it still has its original name. A calendar you named
  yourself, or one imported from the phone, is never renamed.
- **The French plurals lacked their `many` form** (exact millions: *1 000 000 d'événements*).
- **The F-Droid listing claimed "Argon2-grade PBKDF2".** Backups use PBKDF2-HMAC-SHA256 at 600,000
  iterations, which is not Argon2; the claim is withdrawn.

### Français

- **Trois façons d'afficher le mois**, au choix dans la barre du haut ou en pinçant le mois : les
  *points*, comme avant ; les *titres* dans la grille, où un événement seul occupe toutes les lignes
  libres de sa case au lieu d'être coupé après quelques lettres ; et *une ligne par jour*, titres
  entiers, jours libres conservés. En mode titres, un tap ouvre le jour par-dessus le mois, et un
  glissement passe au jour suivant sans le refermer. Demandé par un utilisateur qui ne voyait pas ce
  que contenait chaque jour sans le toucher.
- **Appui long sur un jour pour y créer un événement**, dans les trois affichages, et **tap sur le nom
  du mois pour aller à n'importe quelle date**.
- **Le mois se lit avec un lecteur d'écran** : chaque jour annonce sa date complète et son nombre
  d'événements, au lieu d'un simple chiffre.
- **L'action principale de chaque écran est un bouton plein, du bleu de l'application** : le « + »,
  Enregistrer (vert jusqu'ici), le bandeau de sauvegarde, « Voir les mises à jour » dans À propos.
- **Le jour sélectionné est entouré** plutôt que surligné, dans les trois affichages.
- **Glisser au mois suivant fait arriver un mois déjà rempli** : les mois voisins sont lus avec celui
  qui est affiché.
- **Le logo de démarrage a ses coins arrondis** ; le cercle de l'écran de démarrage les coupait.
- **Un mois chargé s'affiche plus vite** en mode titres : les titres qu'une journée pleine ne peut pas
  montrer ne sont plus mesurés (16 événements par jour : pire image de 105–150 ms à 61–69 ms sur un
  Galaxy S9).
- Chaîne de build : Android Gradle Plugin 9.4.1, Gradle 9.8.0, SQLCipher 4.19.1 (même format de base ;
  un agenda 1.1.1 s'ouvre tel quel).
- **Revenir au mois pouvait afficher le suivant.** Après un glissement vers un autre mois, un passage
  par les réglages, l'éditeur ou la recherche ramenait un mois plus loin — à chaque fois.
- **Aux plus grandes tailles de texte, les numéros de jour à deux chiffres étaient coupés** (« 1 » pour
  le 12), les numéros de semaine aussi.
- **Un jour de plus de quatre événements montrait quatre points et rien d'autre** ; un « + » signale
  désormais les suivants.
- **Une journée entière créée dans un autre fuseau horaire débordait sur deux jours.** Ses dates étaient
  lues à l'heure du téléphone : après un voyage, ou après la restauration d'une sauvegarde faite dans
  un autre fuseau, un jour férié s'affichait sur deux jours dans les vues mois, semaine et jour, figurait la veille dans
  l'agenda et un jour trop tard dans le widget. L'ouvrir et l'enregistrer sans rien changer le
  déplaçait d'un jour. Ses dates sont désormais lues partout dans le fuseau où elle a été créée, et ses
  rappels sonnent à minuit, heure du téléphone. Présent aussi dans la 1.1.1.
- **Un jour d'une série « journée entière » pouvait s'ouvrir avec une fin la veille de son début**
  autour d'un changement d'heure, et l'enregistrer créait une journée de durée nulle. Sa fin est
  désormais comptée comme dans les vues du calendrier, et une fin antérieure au début est refusée.
  Trouvé par une relecture externe.
- **L'application ouverte gardait l'ancien fuseau après un voyage** : heures, jours et « aujourd'hui »
  restaient ceux du fuseau d'ouverture jusqu'à sa fermeture, et le widget attendait jusqu'à une
  demi-heure. Les écrans, les widgets et les rappels suivent désormais aussitôt un changement de
  fuseau. Présent aussi dans la 1.1.1.
- **Après un changement de langue de l'application, la semaine gardait le premier jour de l'ancienne**
  — un mois allemand commençant le dimanche — jusqu'à la fermeture de l'application.
- **Le rappel d'une journée entière affichait une heure** (00:00, ou une autre après un voyage) ; ce
  n'est plus le cas.
- **Les libellés de rappel et de répétition disaient « jour(s) »** : ils s'accordent désormais avec leur
  nombre dans toutes les langues — « 1 jour avant », « 2 semaines », « 1 occurrence ».
- **Allemand, italien et espagnol**, en plus de l'anglais et du français : tous les écrans, les
  notifications et le widget, la fiche F-Droid, la politique de confidentialité et les nouvelles
  conditions d'utilisation. Traductions assistées par machine, pas encore relues par un locuteur
  natif — corrections bienvenues, voir `TRANSLATING.md`.
- **Entrée « Langue de l'application » dans les réglages** (Android 13 et plus) : elle ouvre l'écran
  Android de langue par application. Sous Android 13, l'application suit la langue du téléphone.
- **Conditions d'utilisation** (`TERMS.fr.md`), accessibles depuis « À propos ». Pour elles comme pour
  la politique de confidentialité, la version française fait foi ; la politique nomme désormais son
  éditeur et une adresse de contact.
- **Le premier calendrier gardait la langue du premier lancement** : « Perso » restait « Perso » sur
  un écran allemand. Il s'affiche désormais dans la langue courante, installations existantes
  comprises, tant qu'il porte son nom d'origine. Un calendrier que vous avez nommé, ou importé du
  téléphone, n'est jamais renommé.
- **Les pluriels français n'avaient pas leur forme `many`** (millions exacts).
- **La fiche F-Droid annonçait « Argon2-grade PBKDF2 ».** Les sauvegardes utilisent
  PBKDF2-HMAC-SHA256 à 600 000 itérations, qui n'est pas Argon2 ; la mention est retirée.

## [1.1.1] — 2026-09-15

Two fixes that matter to anyone on 1.1.0. One was found by testing on a phone, the other by an
external code review; both were checked against the code and on a device before being fixed.

### Fixed

- **With the app lock on, restoring a backup stopped after the PIN.** Opening the file picker
  locked the app, and unlocking rebuilt the navigation on the month view, so the password dialog
  never appeared. The app no longer asks for the PIN after a file picker it opened itself, and
  unlocking always returns to the screen you left — an event being typed survives a phone call.
  The lock still applies when you leave the app, when the screen turns off while a picker is open,
  when you come back through a notification, the widget or the app icon, and when you come back more
  than 3 minutes later.
- **Android 8 to 11: a key store that briefly stopped responding could erase the agenda.** On those
  versions the system reports a key it cannot reach as missing. The app then created a new key,
  which destroyed the real one: the agenda was reset, or the PIN could never be verified again. A
  key is now never created while reading. The app refuses to open, erases nothing, and says to
  restart the phone.

### Changed

- Build toolchain: Android Gradle Plugin 9.4, Gradle 9.7.1, Kotlin 2.4.10, compileSdk 37 (target
  unchanged, 35). SQLCipher 4.19, checked by opening a 1.1.0 database in place.

### Français

- **Avec le verrouillage par code PIN, la restauration s'arrêtait après le code.** Ouvrir le
  sélecteur de fichier verrouillait l'application, et le déverrouillage ramenait sur le mois : la
  fenêtre du mot de passe ne s'ouvrait jamais. L'application ne redemande plus le code après un
  sélecteur qu'elle a ouvert, et le déverrouillage ramène toujours à l'écran quitté. Le verrou
  s'applique toujours en quittant l'application, si l'écran s'éteint pendant un sélecteur, au retour
  par une notification, le widget ou l'icône, et au retour après plus de 3 minutes.
- **Android 8 à 11 : un stockage de clés muet un instant pouvait effacer l'agenda.** La clé est
  désormais toujours relue, jamais recréée : l'application refuse d'ouvrir sans rien effacer et
  invite à redémarrer le téléphone.
- Chaîne de build : AGP 9.4, Gradle 9.7.1, Kotlin 2.4.10, compileSdk 37 ; SQLCipher 4.19.

## [1.1.0] — 2026-09-11

Trois fonctionnalités nouvelles, et l'audit global le plus profond que l'application ait reçu :
20 constats corrigés, puis 6 déviations de cohérence, chacune revérifiée dans le code avant
correction.

### Ajouté

- **Sauvegarde chiffrée automatique.** Une fois par semaine, dans le dossier de votre choix, sans
  rien faire. Le mot de passe est conservé dans le magasin sécurisé du téléphone.
- **Événements d'anniversaire.** L'âge se déduit de l'année de naissance et se met à jour tout
  seul : rien à ressaisir chaque année.
- **Dupliquer un événement** en une tape, depuis l'éditeur.

### Corrigé

- **Un `.ics` « toute la journée » sans `DTEND` devenait invisible.** La RFC 5545 rend `DTEND`
  facultatif et admet `DURATION` à sa place ; l'import donnait à ces événements une durée nulle,
  et tous les filtres par jour les écartaient. L'événement était bien en base, mais introuvable
  dans les vues mois, jour et semaine. Mesuré sur appareil, avec contrôle négatif.
- **Les rappels ne survivaient pas à un « forcer l'arrêt »** jusqu'au redémarrage du téléphone,
  alors que la sauvegarde automatique, elle, était bien ré-armée au lancement.
- **Le widget n'était jamais redessiné après une écriture.** Un événement supprimé y restait
  affiché jusqu'à une demi-heure. Tous les points d'écriture passent désormais par une couture
  unique, et un test refuse à quiconque de redessiner le widget à la main.
- **Un double-tap créait deux événements**, et sur l'écran Calendriers, deux calendriers.
- **Un échec d'enregistrement pouvait passer inaperçu** : le PIN, le calendrier et la suppression
  se refermaient comme si l'écriture avait eu lieu.
- **Un ré-import `.ics` d'un fichier déjà importé** pouvait écraser des lignes lorsque plusieurs
  événements partageaient un `UID`, ce que la RFC 5545 autorise.
- **Supprimer un calendrier laissait ses alarmes armées** : la cascade effaçait les rappels sans
  que rien ne désarme les alarmes déjà posées auprès du système.

### Modifié

- **Les widgets prennent les couleurs du logo** — le bleu et le rouge de son damier, prélevés au
  pixel — et des angles arrondis qui fonctionnent dès Android 8, non plus seulement à partir
  d'Android 12. La date sur le bleu, les événements sur le rouge.
- **L'import `.ics` affiche enfin qu'il travaille**, au lieu de laisser l'écran immobile.

### Sécurité

- **Aucune vulnérabilité trouvée.** La promesse « aucune permission Internet » est désormais
  vérifiée **au niveau du noyau** sur appareil : le processus n'appartient pas au groupe
  `AID_INET` (gid 3003), sans lequel l'ouverture d'un socket réseau échoue quoi que le code
  tente. Mesuré avec un témoin positif dans la même session.
- La CI construit maintenant la variante **release minifiée** : R8 n'était exercé par aucun job,
  donc aucune règle `keep` manquante n'aurait été vue avant la publication. CodeQL a été ajouté.

## [1.0.3] — 2026-08-14

Aucun changement fonctionnel. **La release qui rend le binaire analysable sans réserve.**

### Corrigé

- **L'APK transportait un bloc destiné à la console Google Play.** AGP glissait dans le bloc de
  signature une liste chiffrée de nos dépendances (« Dependency metadata »), à destination d'un
  magasin sur lequel Agenda Tech n'est pas publiée. Le scanner F-Droid le refuse, et un blob
  illisible n'a rien à faire dans un binaire dont l'intérêt est précisément d'être vérifiable.
  `dependenciesInfo { includeInApk = false }` le supprime. Le défaut ne pouvait pas apparaître
  plus tôt : tant que `Binaries:` n'était pas déclaré, F-Droid n'analysait que l'APK **non signé**
  qu'il reconstruisait lui-même, où le bloc de signature n'existe pas.

## [1.0.2] — 2026-08-14

Aucun changement fonctionnel. **La release qui rend la build reproductible.**

### Corrigé

- **Deux builds de la même source ne donnaient pas le même fichier.** Le plugin `foojay-resolver`
  de `settings.gradle.kts` changeait `classes.dex` — R8 renommait autrement, +7 `field_ids` — ainsi
  que le profil ART. Comme la recette F-Droid le retirait par `sed` alors que la release publiée
  était construite avec, les deux binaires ne pouvaient structurellement pas coïncider. Le plugin
  est retiré à la source. C'est ce qui permet à F-Droid de distribuer l'APK que **nous** avons
  signé plutôt que de le resigner avec sa propre clé : l'application installée depuis l'un ou
  l'autre canal reste la même, et continue de se mettre à jour.

## [1.0.1] — 2026-08-14

Aucun changement de code. **Uniquement la description affichée par le magasin.**

### Corrigé

- **La description du magasin s'affichait en Markdown brut.** F-Droid ne met pas en forme le
  Markdown : les titres apparaissaient tels quels, soulignements « === » compris. La description
  est réécrite dans le HTML restreint que F-Droid rend réellement (`<b>`, `<ul>`, `<li>`).
- Plus aucune mention de Google dans la description.
- Une release à part entière est nécessaire, malgré l'absence de changement de code : F-Droid lit
  les métadonnées fastlane dans l'arbre du commit référencé par l'entrée de build, pas au `HEAD`.

## [1.0.0] — 2026-08-08

**Première version stable**, au terme de cinq passes d'audit (base et migrations, import `.ics`,
crypto de sauvegarde, alarmes, widget et notifications, interactions), de quatre relectures externes
croisées, de `detekt` ramené de 520 constats à 0 **sans baseline**, et de la première exécution de
la CI de l'histoire du dépôt.

### Sécurité

- **Le widget continuait d'afficher les titres après l'activation du verrou.** Il les masque
  désormais à l'instant où le verrou est activé, sans attendre le rafraîchissement suivant.
- L'import `.ics` appliquait son plafond **par agenda** et non globalement, et tronquait sans le
  dire.

### Corrigé

- **Les rappels n'étaient pas réarmés de façon fiable après un redémarrage du téléphone.** Le
  correctif a demandé plusieurs passes : une version intermédiaire, écrite le même soir, effaçait
  des événements qu'elle était censée protéger. Les deux défauts sont corrigés et couverts par des
  tests.
- **Une sauvegarde écrite par une version plus récente était reniée comme « pas une sauvegarde ».**
  Le message poussait à supprimer un fichier parfaitement valide. Il indique maintenant qu'il faut
  mettre l'application à jour — et surtout ne pas effacer le fichier.
- L'export d'une sauvegarde pouvait échouer **en silence**.
- La restauration annonçait un échec alors qu'elle était encore en train de remplacer l'agenda.
- L'icône de l'écran de démarrage était découpée en cercle ; elle retrouve ses coins arrondis.

## [0.5.4] — 2026-08-01

Release de **sécurité**.

### Sécurité

- **Le déverrouillage biométrique n'était pas adossé au coffre matériel.** L'agenda s'ouvrait sur
  la seule parole de l'application, sans que l'AndroidKeyStore ait à constater que l'appareil avait
  réellement authentifié l'empreinte. La clé de déverrouillage est désormais liée à
  l'authentification : sans elle, rien ne s'ouvre.
- **Si la biométrie enregistrée sur l'appareil change, la clé est perdue pour de bon.** Le
  déverrouillage biométrique se désactive alors de lui-même et le dit, au lieu de laisser un bouton
  qui échoue à chaque fois. Le code PIN reste disponible.

### Corrigé

- Un agenda importé de très grande taille pouvait figer l'affichage.
- Import `.ics` : une règle de répétition malformée faisait perdre sa récurrence à l'événement.

## [0.5.3] — 2026-08-01

Release de **sécurité**. Dix correctifs, dont un qui rendait l'application inutilisable sans recours.

### Sécurité

- **Un fichier `.ics` piégé pouvait faire planter l'agenda en boucle dès le lancement**, sans aucun
  moyen de supprimer l'événement fautif — l'application se fermait avant d'avoir affiché de quoi
  l'atteindre. Corrigé, y compris pour les événements **déjà enregistrés** avant la mise à jour.
- **Un événement importé pouvait glisser de fausses lignes dans les `.ics` que vous exportez**
  (injection de champs). Les valeurs sont désormais échappées à l'écriture.
- **Biométrie : seuls les capteurs de Classe 3 sont acceptés.** Une photo ne suffit plus à
  déverrouiller. Le code PIN reste disponible en toutes circonstances.

### Corrigé

- Un rendez-vous annulé réapparaissait après un import `.ics`.

## [0.5.2] — 2026-07-31

Release de **sécurité**. Trois défauts trouvés par audit, dont un critique présent depuis le tout
premier commit.

### Sécurité

- **La base n'était pas réellement protégée : elle était chiffrée avec une clé nulle.** La vraie
  passphrase — 32 octets aléatoires, scellés sous l'AndroidKeyStore — était bien générée et bien
  stockée, mais jamais utilisée. Le tableau qui la portait était effacé de la mémoire juste après
  la construction de la base, or Room n'ouvre réellement le fichier qu'à la première requête :
  quand SQLCipher réclamait enfin la clé, il ne recevait que des zéros. Le fichier `agendatech.db`
  était donc déchiffrable par quiconque parvenait à l'extraire de l'appareil, sans avoir à toucher
  au coffre matériel. Corrigé, et **les bases existantes sont rechiffrées automatiquement au
  premier lancement**, sans perte : l'agenda est copié de côté avant l'opération et remis en place
  si quoi que ce soit échoue. Le rechiffrement s'exécute une seule fois, en arrière-plan.
- **Le compteur anti-force-brute du code PIN se réinitialisait trop facilement.** Il ne vivait
  qu'en mémoire : fermer l'application de force — quelques appuis dans les réglages, aucun outil,
  aucun privilège — remettait le compteur à zéro et redonnait cinq essais. L'escalade des délais ne
  servait donc à rien face à quelqu'un de patient. Le compteur est désormais conservé d'un
  lancement à l'autre. Le plafond d'une minute est inchangé, un blocage ne peut pas s'éterniser.
- **L'application se figeait pendant la sauvegarde et la restauration.** Le calcul cryptographique
  qui protège un fichier `.atbak` (volontairement lent, c'est ce qui le rend résistant) tournait
  sur le fil d'exécution de l'interface. D'où un gel d'environ une seconde à chaque export — et
  bien plus long face à un fichier hostile, au point de pouvoir faire tuer l'application par
  Android. Ces opérations sont passées en arrière-plan.

### Corrigé

- **Démarrage plus fluide.** La base de données était ouverte sur le fil de l'interface au
  lancement de l'application, ce qui pouvait la faire saccader — d'autant plus avec le
  rechiffrement ci-dessus. L'ouverture se fait désormais en arrière-plan.

## [0.5.1] — 2026-07-17

### Corrigé

- **La sonnerie choisie pour les rappels est enfin prise en compte.** Choisir une sonnerie ne
  changeait rien : le rappel continuait de jouer le son par défaut. En cause, une subtilité
  Android — la configuration son/vibration/écran-verrouillé d'un canal de notification est figée à
  sa création, et supprimer puis recréer le canal sous le même identifiant restaure en réalité
  l'ancienne configuration. Chaque réglage vit désormais dans un canal dédié, si bien qu'un
  changement crée un nouveau canal réellement appliqué. Le vibreur et l'affichage sur écran
  verrouillé, touchés par le même défaut, sont corrigés du même coup.

### Modifié

- **Retrait du choix d'un fichier audio (musique) comme sonnerie de rappel.** Le sélecteur de
  sonnerie du système reste — il propose les sons de notification de l'appareil.

## [0.5.0] — 2026-07-15

### Ajouté

- **Bouton « Répéter 10 min » sur les rappels.** Le moment où un rappel sonne est précisément
  celui où vous êtes occupé : sans ce bouton, le choix était d'agir tout de suite ou de perdre le
  rappel. Un appui ferme la notification et la représente dix minutes plus tard — sans toucher aux
  rappels suivants de la série.
- **Proposition de restauration sur un agenda vide.** La sauvegarde chiffrée n'aidait que ceux qui
  savaient déjà qu'elle existe : après un changement de téléphone, il fallait la deviner et aller la
  chercher dans les réglages. Elle est désormais proposée là où vous atterrissez — et une seule
  fois : répondre non est une réponse.
- **Rappel de sauvegarde.** Vos événements ne vivent que sur ce téléphone : c'est le principe de
  l'app, et cela veut dire qu'un téléphone perdu sans sauvegarde perd tout. L'app vous le rappelle
  désormais — mais rarement, et seulement quand c'est mérité : jamais avant que vous ayez quelque
  chose à perdre, jamais si votre agenda n'a pas changé depuis votre dernière sauvegarde, et
  « Plus tard » vaut deux semaines de silence.
  L'app ne prétend jamais savoir si vous *avez* une sauvegarde : elle sait seulement quand vous avez
  utilisé l'export. Le fichier a pu être supprimé, ou vos données protégées autrement.

### Technique

- 211 tests unitaires (0 échec), lint sans erreur, parité français/anglais complète.
- `EventEditorViewModel` — le chemin de sauvegarde le plus emprunté de l'app — est enfin couvert par
  des tests. C'est le fichier où vivait le plantage corrigé en v0.4.1.

## [0.4.1] — 2026-07-15

### Corrigé

- **L'application ne plante plus quand vous enregistrez un événement modifié qui a un rappel.**
  C'était un plantage systématique, présent depuis les toutes premières versions et jusqu'à la
  v0.4.0 incluse. Il ne se déclenchait que si l'événement portait au moins un rappel — d'où le fait
  qu'il ait pu passer inaperçu si longtemps.
  En interne : Room signale une mise à jour par `-1` au lieu de l'identifiant de la ligne, et cette
  valeur servait ensuite à rattacher les rappels — aucun événement ne porte l'identifiant `-1`, donc
  la base refusait l'écriture. Corrigé à la source : les repositories tiennent désormais la promesse
  de leur contrat (« renvoie l'identifiant de l'événement »), et cette valeur ne peut plus s'échapper.

## [0.4.0] — 2026-07-15

### Ajouté

- **Sauvegarde chiffrée `.atbak`** — export et restauration de **tout** l'agenda (calendriers,
  événements, récurrences, lieux, rappels) dans un fichier protégé par mot de passe, à ranger où
  vous voulez, y compris un cloud : il reste illisible sans le mot de passe.
  PBKDF2-HMAC-SHA256 600 000 itérations + AES-256-GCM, en-tête authentifié (une tentative
  d'abaisser le coût de dérivation rend le fichier invalide). Format documenté dans
  [SECURITY.md](SECURITY.md). Le mot de passe n'est stocké nulle part : oublié, le fichier est
  définitivement illisible.
  Réglages → Confidentialité → « Sauvegarde chiffrée ».
- **Recherche** dans tout l'agenda — titre, description, lieu, adresse, ville. Insensible aux
  accents et à la casse : « reunion » trouve « Réunion », et la correspondance fonctionne au milieu
  d'un mot. Résultats à venir en premier, puis passés. Loupe dans la barre du mois.

### Corrigé

- **La permission `ACCESS_NETWORK_STATE` a disparu de l'APK.** Elle y était en v0.3.0 — non pas
  déclarée par l'app, mais injectée par une bibliothèque (`androidx.work`, tirée par les widgets).
  Elle ne donnait pas l'accès à Internet, mais elle apparaissait dans la liste des permissions et
  contredisait la promesse « zéro réseau ». L'app ne demande désormais plus **aucune** permission
  réseau, ce qui est vérifiable dans les réglages Android.
- **L'import du calendrier de l'appareil dit maintenant clairement que c'est une copie, pas une
  synchronisation** — un événement créé dans Agenda Tech ne remonte pas vers la source, et cela
  s'affiche au moment du choix plutôt que se découvrir des mois plus tard.
- **Déplacer une seule occurrence d'un événement récurrent** écrit l'occurrence déplacée et
  l'exclusion de sa date d'origine **en une seule opération**. Interrompue entre les deux, l'ancienne
  version pouvait laisser un rappel sonner à la date abandonnée et exporter un `.ics` déclarant une
  occurrence déjà déplacée.

### Modifié

- Le `versionCode` est figé dans `version.properties` au lieu d'être dérivé du nombre de commits
  git : un rebase le faisait baisser, et Android refuse alors l'installation sans explication.
- Le build de debug s'appelle « Agenda Tech (debug) » — il n'est plus confondable avec la version
  publiée, notamment dans le sélecteur de widgets.

### Technique

- 182 tests unitaires (0 échec), lint sans erreur, parité français/anglais complète.

## [0.3.0] — 2026-07-15

Première version publique. Agenda local chiffré : vues Mois/Semaine/Jour/Agenda, récurrences
RFC 5545 avec modification par occurrence, rappels par alarmes exactes, import/export `.ics`,
import du calendrier de l'appareil (lecture seule), verrou PIN/biométrie, widgets, thème sombre.

[0.5.0]: https://github.com/gitubpatrice/AGENDA-TECH/releases/tag/v0.5.0
[0.4.1]: https://github.com/gitubpatrice/AGENDA-TECH/releases/tag/v0.4.1
[0.4.0]: https://github.com/gitubpatrice/AGENDA-TECH/releases/tag/v0.4.0
[0.3.0]: https://github.com/gitubpatrice/AGENDA-TECH/releases/tag/v0.3.0
