# Titan Ledger

Offline Android inventory browser inspired by TQVaultAE for com.dotemu.titanquest.

## Phone-only setup

Install the ARM64 APK on the same Android profile as Titan Quest. Open Ledger and wait for Catalog ready, then tap Pair and import characters. Follow Wireless refresh below. No computer, Shizuku or root is required for this workflow. This is a debug build for testing.

Ledger uses Android package visibility for com.dotemu.titanquest only. It reads database/database.arz and text_en.arc from the installed game APKs with normal app permissions. It builds its local catalog before ADB pairing. Character saves still require the separate wireless debugging step. No Titan Quest database is distributed in this APK.

After a game update Ledger builds a new catalog using the package update timestamp. Sync again to refresh the inventory with the new data. A failed build leaves the last inventory accessible. Tested with game 3.0.5365 on Android 17. Other packages and editions are unverified.

## Build with Gradle

Open the repository root in Android Studio and select JDK 17 for Gradle. Install Android SDK platform 35 and build tools 35.0.0. For a terminal build, set JAVA_HOME to JDK 17 and ANDROID_HOME to the SDK directory or put sdk.dir in local.properties. The included wrapper downloads Gradle on first use.

    .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
    .\gradlew.bat :app:installDebug

The ARM64 debug APK is at app/build/outputs/apk/debug/app-debug.apk. On macOS and Linux use sh gradlew in place of .\gradlew.bat. On Windows, build.ps1 runs the debug build and tests and copies the APK to build/TitanLedger.apk.

For upgrades from the original Windows build, keep a private backup of build/debug.jks and copy it to signing/ledger-debug.jks before running clean. Gradle uses that key when present. Fresh checkouts use the standard Android debug key. Updating an existing installation requires the same signing key.

Run lintDebug for Android checks and bundleRelease for an unsigned release bundle. Python is optional for the Android build. With Python 3.10+ run python -m unittest for the USB tools and python check_alignment.py app/build/outputs/apk/debug/app-debug.apk to check native library alignment.

## Optional USB refresh

Save and exit Titan Quest. Connect one authorized USB debugging device and run python sync.py. This reads current Main character files, skips Backup, and reads database and English text from installed game splits. It verifies the snapshot before replacing the previous one and opening Titan Ledger. Import uses adb run-as with a debug APK. Use only trusted computers. The wireless build requests INTERNET for local ADB sockets. It does not request shared storage access.

## Choose characters

Tap the character filter, check any combination of names, then tap Apply. Storage selects every name beginning with storage, ignoring case. All restores the full inventory. Clear lets you start a custom selection. Cancel discards pending edits.

The selection persists across launches and USB refreshes. The Storage preset automatically includes new storage characters. If no selected characters remain, the app displays all characters.

## Characters and mastery combinations

Open Characters to see each imported character, their level, and chosen masteries. Use the view selector to see all mastery pairs, played pairs, or pairs you have yet to try. The tracker currently includes the eleven masteries in the tested game edition. Sync after upgrading to load character details.

Tap a character to see estimated attributes and open Find gear. Details breaks down base values, masteries, permanent passive bonuses, attached gear and percentage modifiers. Estimates omit temporary effects and individual random rolls. Swapping gear can remove bonuses. Enter in-game totals to override the estimates, or choose Use calculated values and run the search to clear overrides. Sync once after upgrading to populate the new fields.

## Search and details

Tap Search all to choose Stats or Skill bonuses. All words must appear somewhere in the selected fields. Try fire resistance, +2, Brimstone or All Skills. Leaving Skill bonuses empty shows all indexed skill, mastery and universal bonuses. Named searches only match explicit mentions. Search all also includes internal record paths and classes.

Select Pet bonuses to list gear with Bonus to All Pets. Search all accepts pet damage, pet speed or pet damage >= 20%. In Limits, use pet before each pet stat, for example pet damage >= 10%, pet speed >= 5%. Unprefixed limits and the Stats scope use character stats. Percentages are checked per damage type. Sync once after upgrading to populate the new sections.

Tap a row for stats by source. Custom icons represent item types. Database values are indicative. Random rolls, set effects, some triggered effects and final character totals are outside the index. Unmapped fields may use technical labels.

Tap All items to mix types and rarities. Clear the selection and check Relics, Potions and Epic to see all three together. Anywhere includes bags, equipped items, and character banks. The location filter can narrow results to Bank, Bags, or Equipped. Banks are numbered to match their save files. Shared stash and Components include the transfer storage and three component pages. Choose All sources to include them in crafting and duplicate counts. Storage selects only storage characters. These choices persist across launches.

A green line shows the total quantity and distinct character count when multiple selected characters hold the same base item with the same prefix and suffix. Rolls and sockets can differ. Copies on just one character do not trigger this label. Tap a row for all locations in your character selection, including those outside the current search and item filters.

Bag 1 is the main inventory. Equipped includes alternate weapons. Counts represent nonempty item records. Groups distinguish location, base, affixes, sockets, component levels and completion bonuses. Grid positions and seeds are omitted. Separate stash files and cloud saves are excluded. No item transfers or save edits.


## Required level

Tap Any level beside the result count. Max opens first for quick entry. Enter either or both bounds and tap Apply. Equal bounds select one exact level. Clear removes the range. Bounds are inclusive and reset when the app restarts.

The filter takes the highest requirement across the base, affixes and socket components. When the base has no explicit level, Ledger uses recognized game cost equations and an estimated attribute count, marked (est.). Calculated values can differ from the game. Formula rows use the resulting artifact level. No listed level counts as zero. This checks level only, without testing attribute requirements.

## Collections and crafting

Every tab follows the character selection. Text searches and category filters are independent per tab. Progress totals reflect the selected characters before filtering.

- Craft checks each formula independently. Ready means the selected characters have the formula and ingredients, potentially after pooling loose fragments or crafting intermediate artifacts. It excludes socketed materials. Gold, access to NPCs, quest state and simultaneous crafting are outside the calculation. Tap a recipe to see locations and missing ingredients. Counts beside relic and charm locations are pieces.
- Sets checks explicit member records and shows owned and missing pieces. Tap a set for locations.
- Grail counts distinct named Epic and Legendary armor, jewelry and weapon records in the installed database against the current inventory. Variants can count separately. The catalog may include inaccessible items. This is a snapshot, with no history of items sold or dropped.
- Items > Limits accepts expressions such as fire resistance >= 30%, all skills >= 1. Commas require every condition to match. Supported operators are <, <=, =, >= and >. Each term matches part of a displayed stat name. Identical numeric labels are added within the same unit, and damage ranges use the lower endpoint. These estimates use database values, without evaluating triggers or rolling individual bonuses.

## Wireless refresh prototype

This build targets ARM64 and uses LibADB Android 3.1.1 with Conscrypt, Bouncy Castle and the Java SPAKE2 implementation. Gradle resolves dependencies declared in app/build.gradle. Wireless refresh uses the phone-built catalog.

1. Save and exit Titan Quest. Connect to trusted Wi-Fi. In Titan Ledger, tap Pair and import characters on first launch or Sync for an existing inventory, then Open wireless debugging settings.
2. Ledger requests split screen on supported Android versions. If necessary open Settings alongside it manually. In Developer options enable Wireless debugging, then tap the row to open it.
3. Tap Pair device with pairing code. Keep that popup open, type the six digits in Ledger and tap Pair & sync. Do not share the code.
4. For future refreshes, tap Sync and then Sync inventory. The app detects local pairing and connection services separately using Android NSD. If discovery is unavailable, use Manual ports. The pairing port comes from the temporary popup. The sync port comes from the main Wireless debugging screen. They can change.

The pairing identity is held in Android Keystore. The updated build creates a new signing identity, so pair again if upgrading from the first wireless prototype. Opening Sync runs a loopback mutual TLS 1.3 check with the app certificate to distinguish signing errors from Android pairing failures. Passing this check does not imply that Android has accepted a pairing. Pairing grants broad ADB access. This debug build only targets 127.0.0.1 and issues a fixed read of live character and stash files. It does not edit the game. Disable Wireless debugging after use. To revoke pairing, choose TitanLedger under Paired devices and tap Forget. See https://developer.android.com/tools/adb.

The phone builds a new item list and replaces the previous snapshot atomically after validation. The local catalog is reused while the game version is unchanged. If pairing or connection fails, USB sync remains available.
