## 3.2.0

- Vacation mode: plan a trip with a name, dates and country, and end it early if you like. Hold your weight or keep your normal target; your saved plan is never changed. Today, the widget, the watch and Wisp show the same target.
- Days you don't log during a trip don't break your streak and aren't counted in it. Adaptive TDEE skips the trip and the five days after it. Food research, menu scans and caches use the country you're in.
- Photograph your leftovers, right away or later, and Nomi subtracts them food by food. An amount you type in always wins.
- Add a side photo for the height of the food, and save objects with their size in millimetres as a scale. A photo asks one question at most, only when the answer changes the meal by more than 80 kcal, and you can skip it.
- Buffet mode turns several plates into one meal. Each plate can have its own leftover photo and be changed or deleted.
- Meal photos stay on the phone without location data. Settings shows how much space they use and can delete them. A new switch also saves the photos you take to your gallery.
- OpenAI + Exa works for every AI task, the smart fallback included, and can be set up during onboarding or with one tap in AI settings. Exa is only used when nutrition has to be researched. The model comparison includes OpenAI models, and Usage & cost uses current OpenAI prices.
- The widget and watch now apply the walking-calorie adjustment like Today does.

## 3.1.0

- Today shows remaining calories again after you back out of food entry. Unfinished text stays available to resume.
- Redesigned Goals, Settings, nutrition details, History, Progress, the food library, and manual entry. Nutrient goals now use progress bars for everyone.
- Exa searches use Auto with a nutrition-specific objective. Source icons appear as results arrive, and GPT-6 Luna on OpenRouter uses a shorter response format for foods that need no serving conversion.
- More measured entries skip remote interpretation. Matching entries can share research across the journal, background queue, and paired watch.
- Weight charts respect the time between measurements and show changes in the selected units.

## 3.0

- Redesigned Today, Progress, Settings, food details, and capture flows with Material 3 Expressive.
- Added a glyph-only animated summary reveal, a compact scan amount prompt, and toast and haptic confirmations.
- Combined the redesign with the GPT-6 Luna and Exa performance update, including faster lookup, local parsing, cache reuse, and background processing.

## 2.14.4

- **Consistent meal processing cards:** Editing an existing food entry now uses the same Material 3 Expressive processing card as new entries, while retaining text editing, cancellation, and research sources. The background-processing hint is shown only for queued entries.

## 2.14.3

- **Offline & background logging queue reliability:** Added exponential backoff and a max retry limit for transient network failures while online (preventing tight retry loops), added a persisted `JobService` (`PendingQueueJobService`) so offline-queued meals still drain automatically after Android process death, handled non-auto-saved preview states in headless queue runs, and computed completion notification calories from newly added log IDs instead of whole-day deltas.
- **Adaptive TDEE accuracy:** Switched to bidirectional, time-aware EWMA trend endpoints so a single early weigh-in spike no longer skews TDEE and irregular weigh-in gaps decay accurately by elapsed days, and aligned the calorie intake average to the observed weight span.
- **Complete backups:** Included Adaptive TDEE preferences, AI usage preferences, advanced AI toggles (`openRouterPreferredProvider`, `exaFullPageText`, `aiRequestTimeoutDisabled`), and `ai_usage_events` in backup export/restore while keeping older backups fully backward-compatible.
- **Swipe-to-duplicate on Today:** Swiping a logged food row right now duplicates it with haptic feedback and snaps back cleanly, alongside swipe-left to delete.
- **Settings-consistent card styling on Nutrition details:** Unified `NomiFoodDetailScreen` and `CalorieOriginSection` onto the flat `surfaceBright` (`26 dp` outer / `6 dp` inner grouped corners) tile style and tonal page canvas used in Settings.
- **Performance optimizations:** Cached `NumberFormat` and `DateTimeFormatter` instances in `QuantityDisplayFormatter`, `CalorieOriginSection`, `NomiFoodDetailScreen`, and `AiUsageScreen`, precompiled hot-path regular expressions, moved AI usage and Adaptive TDEE aggregations onto `Dispatchers.Default`, and replaced full-table Exa cost summation with a direct SQL `SUM` query.

## 2.14.2

- **Fixed historical AI usage backfill (`NomiDatabase` v8 -> v9, `MIGRATION_8_9`):** Pre-update food logs (`input_method = 'ai'`, `recent`, `favorite`, `saved_meal`, `copied_*`, `shared`, Open Food Facts/library cache, and localized nutrition label photos) are now accurately backfilled without double-counting live events.
- **Recent requests list in Usage & cost:** Added a **Recent requests** (`Vorherige Anfragen`) list to **Usage & cost** with localized model labels and full 10-language translations.

## 2.14.1

- **Settings-consistent card styling:** Updated the **Usage & cost** overview & Exa free tier cards, **AI provider** sections, **Food library**, and Today queue cards to use the same flat `surfaceBright` grouped tiles (`26 dp` outer / `6 dp` inner corners, zero elevation) as the main Settings screen.
- **Full 10-language localization:** Translated all new Usage & cost, Exa free tier, Adaptive TDEE, and Offline Queue strings into German, Spanish, French, Italian, Dutch, Portuguese, Albanian, Swedish, and Turkish.

## 2.14.0

- **AI usage & cost tracker:** New **Usage & cost** dashboard under **Settings → AI provider** with 7-day, 30-day, and all-time views, estimated spend, cache/local savings ring, token & Exa search breakdown, per-model and per-task charts, Exa \$10 free starter credit tracking (with out-of-pocket calculation), and automatic historical backfill from pre-update food logs.
- **Adaptive TDEE & weekly calorie check-in:** New **Adaptive TDEE** card on **Progress** that smooths weigh-ins with an EWMA trend, compares real expenditure against the formula baseline, and offers gentle weekly calorie & macro check-ins bounded by safety floors.
- **Offline logging queue & exit-safe background processing:** Meals submitted on Today are persisted immediately and processed in the background so leaving or closing Nomi never cancels an in-flight lookup. Meals logged while offline stay queued on Today and log automatically once connectivity returns.
- **Material 3 Expressive polish across the app:** Unified expressive `MaterialShapes` icon badges, tonal back/action buttons, and grouped tonal tiles across Progress, Food Library, History, Goals Sheet, and Nutrition Details.

## 2.13.0

- Add a **Reasoning** dropdown to every AI task in Settings (food research, food interpretation, portion changes, photo recognition and fallback): Default, Off, Low, Medium or High. Default sends nothing extra, so models that reject the setting keep working.
- Faster logging: an entry you have logged before is answered from the research cache without asking the interpretation model first.
- Faster logging: plain lists in which every food starts with its own amount, such as "2 Eier, 100 g Haferflocken und 1 Banane", are understood on the phone without an AI round trip.
- Faster research with Exa + Gemini: Gemini 2.5 Flash no longer spends time thinking before it reads the sources, unless you pick a reasoning level.
- Fix "The provider returned a response Nomi couldn't read" appearing for answers that were nearly right: a null where a list belongs, a quoted number, an answer split into text parts, or reasoning printed before the JSON are now read.
- An answer that still cannot be read is requested once more before an error is shown.

## 2.12.1

- Support Wisp background food logging and return saved calories and the remaining daily budget.
- Add caller validation and request deduplication for the local assistant endpoint.

# Changelog

## Nomi v2.12.0 — 2026-11-07

### A new look for Settings, inspired by Wisp

- Settings rows are now grouped into tiles with large outer and small inner corners, on a soft tonal page.
- Row icons sit in tonal badges with expressive shapes, and section titles use the accent colour.
- The whole app now uses the Outfit typeface and larger corner radii; characters Outfit lacks fall back to the system font.
- Sub-pages use a tonal back button.


## Nomi v2.11.3 — 2026-11-03

### More reliable Wear OS day and sync updates

- The open watch screen now checks the date every minute, clearing yesterday's nutrition totals after midnight even without a new phone update.
- Fixed a startup race that could miss a phone update while the watch was loading its initial snapshot.
- Removing the synced day now clears the watch screen instead of leaving stale totals visible.


## Nomi v2.11.2 — 2026-10-15

### More reliable barcode scanning

- Barcode products that list their energy only in kilojoules now show calories, converted from kJ to kcal.
- Products that list only salt now show sodium, converted from the salt value.
- A throttled Open Food Facts request (HTTP 429) is retried instead of showing an error.
- One malformed number in a product's data, such as a quoted value, no longer makes the whole product look unknown.

## Nomi v2.11.1 — 2026-10-09

### Wear OS stability and sharper launcher icon

- Fixed a crash when the watch displays synced nutrition targets, including while the phone app is closed. Macro progress bars now use the supported Wear OS stroke width.
- Added density-specific, filtered launcher artwork for a sharper fox icon on the watch.
- Refreshed the v2.11.1 APKs as build 144: enabled R8 optimization for the watch, removed per-frame card morphing, reused number formatters and added stable favorite row keys to reduce scrolling and touch overhead.

## Nomi v2.11.0 — 2026-10-09

### Send to Nomi and Nomi on Wear OS

#### Send to Nomi

- Nomi now appears in the Android share sheet as **Log in Nomi**.
- Shared text, such as a recipe title, a delivery order or a message, opens on the Today page as a draft. Read or trim it, then send it as you would a typed meal. Nothing goes to your AI provider until you send it.
- A shared photo goes through the normal photo flow and stops at its review step before anything is saved.

#### Nomi on your watch

- New Wear OS app, attached to this release as `Nomi-v2.11.0-wear-release.apk`. It needs Nomi on the phone and logs everything through it, using the phone's AI providers, keys and food log.
- The watch shows the calories left today, with protein, carbs and fat against your targets.
- **Log a meal** opens dictation on the watch. The phone researches the meal and saves it just like a meal dictated on the phone. The watch then confirms how many kcal were added, or shows why it could not log the meal.
- **Favorites** lists your favorite foods and saved meals. Tap one to log it at once, with no provider request.
- A tile shows a calorie ring and a button that goes straight to dictation. A watch-face complication shows the calories left, as a number or a ring.
- The watch uses the language chosen in Nomi on the phone.

#### Installing the watch app

Wear OS cannot install an APK from a phone browser. Install `Nomi-v2.11.0-wear-release.apk` on the watch with `adb install` over Wi-Fi debugging, or with a sideloading app such as Wear Installer. It is signed with the same key as the phone app, which the watch needs to reach the phone.

Install the phone APK over your existing Nomi installation to keep your data.

## Nomi v2.10.6 — 2026-10-05

### More reliable food logging and corrections

- Rewriting a food now replaces its original entry and all grouped foods in one database transaction. If saving fails, the original meal remains intact.
- Text, photo, nutrition-label and barcode lookups share one request owner. Switching logging methods cancels the previous lookup, and its late results or citations cannot overwrite the new draft.
- A logging request keeps the day and entry it started with, even if you navigate to another day while it is running.
- Automatic and confirmed meals use the same save path, preserving food grouping, original wording and research references.
- The configured research fallback is tried before requesting a separate estimate. Estimates remain labeled, and Exa + OpenRouter keeps its price limits.
- Delete and Undo now share one controller. A failed delete restores the normal row, a failed Undo can be retried, and undo windows expire even after leaving Today.
- Internal cleanup separates menu scanning, capture, portion correction, evidence grounding and Today-screen interactions into focused components.

Install the attached APK over your existing Nomi installation to keep your data.

## Nomi v2.10.5 — 2026-10-04

### Preferred OpenRouter provider for every task

- The preferred OpenRouter provider now applies to every request Nomi sends through OpenRouter, not only Exa + OpenRouter. That covers food research, reading what you log, portion changes, photos and the fallback.
- The field is easier to find. It has its own OpenRouter section under Settings → AI provider whenever any task uses OpenRouter or Exa + OpenRouter. It also appears in the provider editor of every OpenRouter task.
- Enter a provider such as "baseten", and OpenRouter asks it first. If that provider is unavailable, OpenRouter uses the next one. Leave the field blank to let OpenRouter choose. The price ceiling for Exa + OpenRouter stays as before.

Install the attached APK over your existing Nomi installation to keep your data.

## Nomi v2.10.4 — 2026-10-04

### Exa + OpenRouter

- New food research provider under Settings → AI provider → Provider and model per task → Food research. Exa still finds the sources, and a cheap OpenRouter model reads them instead of Gemini. The default is z-ai/glm-5.3-flash; openai/gpt-6-luna and qwen/qwen3.8-flash are suggested too.
- It uses your OpenRouter key, so a key already saved for the fallback works without entering it again. The Exa key is shared with Exa + Gemini.
- Optional preferred provider: under Settings → AI provider → Food research, enter an OpenRouter provider such as "baseten". Nomi then asks that provider first. If it is unavailable, OpenRouter falls back to the next one within the price ceiling.
- Spending limits: Nomi only uses OpenRouter endpoints that cost at most $1 per million input and $5 per million output tokens. Each answer is capped at 8,000 tokens, and reasoning runs at low effort. If a model has no endpoint under that price, Nomi says so and sends nothing. For a hard spending limit, set a credit limit on the key at OpenRouter.

### Compare OpenRouter models

- New page under Settings → AI provider → Food research. Type a meal and pick up to four models, for example the three suggestions plus google/gemini-3.8-flash as a reference. Every model reads the same Exa search, so you pay for one search and all models see the same sources.
- Each model gets its own card with calories, protein, carbs and fat, whether the values are verified or estimated, the source, and the time it took. A model that fails shows its error without stopping the others. "Use for food research" makes that model the one food research runs on.

### Read whole source pages

- The switch now describes the AI in general instead of Gemini, since it works the same with Exa + OpenRouter.

Install the attached APK over your existing Nomi installation to keep your data.

## Nomi v2.10.3 — 2026-10-04

### Restaurant food without an amount

- Fix restaurant items logged without an amount, such as "Hans im Glück Classic Burger", failing with "the nutrition Nomi found is given for a serving it cannot convert to your amount" or a missing unit, even when Exa + Gemini found the right values on the restaurant's own page.
- A food named without an amount now logs one of it: a burger, sandwich, wrap or croissant counts as one piece, anything else as one serving. Nomi never guesses a weight for it.

### Read whole source pages

- New switch under Settings → AI provider → Food research, shown when research runs on Exa + Gemini. When it is on, Exa sends Gemini each page's full text, not only the excerpts it picks. Nomi then also finds headings and serving notes an excerpt leaves out, for example on restaurant nutrition pop-ups.
- It is off by default. Exa bills page text separately, and Gemini reads more text per lookup.

### AI debug log

- When every source is refused, the reported reason now comes from the page Gemini took the numbers from, not the last page tried. The reasons for the other pages follow in the log.
- A lookup that fails keeps the exact source text Gemini was given in the debug log, so a refused quote can be told apart from one the excerpt left out.

Install the attached APK over your existing Nomi installation to keep your data.

## Nomi v2.10.2 — 2026-10-01

### Activity target

- The "Adjust target from activity" switch now adds Nomi's estimated step calories to today's food calorie target. The target, remaining calories, and progress update as steps change; the goal card shows the base target plus the step estimate.
- Health Connect active calories are not added on top of the step estimate. Days without a step estimate and past days keep their planned target. The saved nutrition plan and macro goals stay unchanged.
- The replacement v2.10.2 APK has a higher Android version code so it can install over the first v2.10.2 APK.

### History

- Fix the empty search message using dark text on a gray background with some Material color schemes. The History page and its "Nothing found" heading now use the active theme's readable foreground color.

## Nomi v2.10.1 — 2026-10-01

### Counted foods and Gemini model suggestions

- Fix counted restaurant items such as “1 McDonald’s Cheeseburger” when the source reports nutrition per portion and the model omits the logged weight. Half portions and multiple items scale correctly.
- Use an explicitly printed portion weight to convert per-100 g nutrition for individual burgers, sandwiches, wraps and croissants.
- Resolve counted drinks such as “one Red Bull” from a printed can or bottle size, including German labels. Per-100 ml and per-container nutrition scale to the logged count without inventing a weight.
- Keep ambiguous container sizes and multi-item servings unresolved instead of treating them as one item.
- Suggest `gemini-3.8-flash` in the model buttons for Google Gemini and Exa + Gemini across all AI tasks. Existing saved model selections are preserved.

Install the attached APK over your existing Nomi installation to keep your data.

## Nomi v2.10.0 — 2026-10-01

### Setup and settings

**Your AI key**

- Setup now asks for the one thing Nomi cannot work without. The last step before your plan takes a Google Gemini key and an Exa key, checks them with a real request, and saves them. You can skip it; Today then says a key is missing and takes you to where it goes.
- Gemini + Exa is the recommended setup and the default on a new install: Exa finds the nutrition sources, and Gemini reads what you log, changes portions and looks at photos. One Gemini key covers all of it.
- Installs that were already set up keep their providers. Nothing is switched for you, and your stored keys keep working.
- An error that says "check it in Settings" now has a button that opens that page. Before, the first meal on a new install failed with a sentence pointing at a setting nobody had been shown.
- Error messages on Today appear in your language. They were shown in English whatever the app was set to.

**Settings**

- Everything about AI is behind one row, **AI provider**, which says whether it is ready. The page opens with the keys your setup needs: Gemini and Exa on the recommended setup, a single field when one provider runs everything.
- The provider and model of each task are still there, folded under "Provider and model per task". The calorie estimate bias, "Never time out" and the AI debug log moved to the same page.
- Theme, Dynamic colors and Goals view each have their own icon.

**Provider editor**

- It is a page instead of a dialog. Test connection and Save stay at the bottom while the form scrolls.
- The key field has a show/hide eye, and a link to the page where the provider issues keys.
- Known models are offered as one-tap suggestions, so an empty model field is no longer a dead end.
- Switching provider keeps a key you had already pasted, and shows whether the new provider already has one stored.
- The address of a built-in provider is no longer shown as a field you cannot type in.

**Onboarding**

- Continue is pinned to the bottom of every step. It used to be the last row of the list, so it scrolled away on long questions and went under the keyboard on typed ones. Start tracking is pinned the same way.
- A refused answer is explained directly above the button you tapped.

**History**

- History matches the rest of the app. Each day is a card with its calories against the target, a progress bar and its carbs, protein and fat, on the same tinted page as Progress and Settings.
- The foods of a day are written the way Today writes them, and a picked food is highlighted as a whole row.
- "Add items to today" and "Save meal" confirm in a floating bar at the bottom instead of a strip across the screen.
- An empty history and a search without results each say so, with the fox.

**Health Connect and AI debug**

- Both pages use the same rows and cards as the rest of Settings.
- Recording debug events is a switch. It was a button whose label flipped between Enable and Disable.

Screens that take a key stay out of screenshots and the recent-apps preview.

## Nomi v2.9.4 — 2026-10-01

### Under the hood

Nothing about how Nomi looks or behaves is meant to change in this release. It is a cleanup of the code underneath.

- The 4,359-line view model is split into focused parts: provider configuration, key handling, Health Connect sync, the debug log, the on-device food catalogue and the screen-state mappers each live on their own.
- The Today page and the root screen are split into files by what they draw. The largest single function went from 766 lines to under 250.
- Unused code is gone: the pre-notes Today page, the system speech recogniser that Whisper replaced, and several models nothing referenced.
- Reading a photo for a meal, a label or a menu page goes through one shared loader instead of five copies of the same block.

## Nomi v2.9.3 — 2026-10-01

### Fixes

**Amounts**

- Correcting a food to "12 pieces" sets it to 12 pieces. Before, two-digit counts were read as a fraction ("1 of 2 pieces") and the food was halved.
- A fat percentage is part of the product name: "Milch 1,5% 250 ml" logs 250 ml, not 1.5 % of it. "50% of a 200 g bag" still logs half the bag.
- Chia seeds, almonds, flaxseed, bran and cocoa powder are no longer refused as "not possible per 100 g". Fibre was being counted twice for sources that already include it in the carbohydrates.
- With the calorie estimate set to overestimate, oil, butter and sugar can be logged again. The setting now also applies when Food research runs on Exa + Gemini.

**Your entries**

- Duplicating an entry creates a separate entry. Before, the copy was merged into the original's row and deleting it removed both. Duplicating a meal row copies the whole meal.
- Starting a new entry by voice, photo or barcode while a logged line is open for rewriting no longer deletes that line.
- Changing the amount in the preview's edit dialog no longer makes the meal impossible to save, and an impossible correction shows a message instead of closing the app. Tapping Apply without changing anything leaves a verified entry verified.
- A food logged onto an earlier day is written to Health Connect on that day instead of on today.
- A label photo or a re-scanned barcode no longer shows the web sources of the meal researched before it.

**Barcodes and backups**

- A barcode Open Food Facts does not know is researched on the web, as intended, instead of showing a provider error.
- One entry can no longer block every backup: a manual entry saved without a unit, or a very long typed entry, used to make each later export fail. Manual entries now need a unit.
- A failed backup import puts back your tracked nutrients, estimate setting and goals card, not only the other settings.

**Smaller things**

- After a time-zone change, "today" and new entries follow the new zone without restarting Nomi.
- The update check orders pre-releases correctly (beta.10 is newer than beta.2).
- A shared day from a phone whose date is ahead lands on today instead of on a day you cannot open.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.9.2 — 2026-10-01

### Fixes

- Restaurant items such as a McDonald's Hamburger no longer fail with "Nomi found nutrition for … but could not resolve that serving" when the page gives the nutrition per portion and you logged a count. A portion with its printed weight (for example "per portion (105 g)") is now matched to the burgers you logged through that weight, and a serving the page names after the food itself ("per hamburger") counts as one piece. A weight the source does not print is left out instead of failing an item that did not need it.
- A portion that holds several pieces, such as six nuggets, is still never read as one piece, and a per-100 g value still needs a printed weight before it is scaled to a count.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.9.1 — 2026-10-01

### Fixes

- Restaurant meals such as a McDonald's Cheeseburger no longer fail with "the nutrition is given for a serving it cannot convert to your amount" when the source is fine. Nutrition pages that print "per 100 g" and "per serving" side by side, or whose table text reaches Nomi without the spaces the page shows, are now read correctly. A serving that is really only "per 100 g", or a quote that is not on the page, is still refused.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.9.0 — 2026-10-01

### A friendlier start

- The welcome screen says what Nomi does in one line: **Say what you ate. Nomi does the math.** The fox settles in with a small nod, and the button now reads **Set up my plan**.
- While you answer, Nomi tells you what your answers already mean: how far your target is from today, about how many calories a day keep you where you are, and roughly when the chosen pace gets you there. The numbers come from the same calculation as your plan.
- Picking an answer gives a light haptic tick, and the plan's calorie target lands with one.
- The fox also hands over the finished plan instead of a generic icon.

### Progress

- **Longest streak** on the Progress page: the best run of consecutive logged days you have ever had. A lapsed streak no longer makes your record disappear from view.

### Fixes

- Food logged after midnight in an app left open overnight now lands on the new day instead of yesterday. Progress, the streak and History follow the date change too.
- Right after midnight, steps and activity calories showed "Not synced yet" and disappeared from Today even though the sync worked. A day with no steps yet now reads 0, and the new day is read as soon as the date changes.
- The home-screen widget keeps updating live after midnight.
- "500 milliliters juice", "2 liters milk", "8 ounces steak", "1 lb chicken" and "12 floz cola" are understood as amounts. Before, spelled-out and US units were logged as that many pieces, or the entry failed.
- "vier", "fünf" and "sechs" are understood as counts, like "four" to "six".
- Correcting a food with "only 2" sets the count to 2 instead of doubling it. "halb" halves.
- A shared day with half a portion in it imports again. Amounts are sent with two decimals instead of being rounded to whole numbers.
- The message after importing a shared day shows the date in the app's language.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.8.0 — 2026-09-29

### Where do the calories come from?

- The nutrition detail page has a new section that explains every entry in the language the app is set to, not only in English.
- **Data origin**: whether the values came from a published nutrition table, Open Food Facts, your photo of a label, a Nomi estimate, your food library, your own input or another Nomi, with the website, the product on the page and the serving the values describe. A combined meal shows the origin of each food.
- **Calorie composition**: a bar and one row per macronutrient (grams × kcal per gram, kcal and share), the macro sum next to the logged total, and the calculation from the source's serving to your portion.
- **Good to know**: the main calorie driver, energy density, protein share, why a total can differ from its macros, the largest part of a meal, and a note on estimates.
- Everything is worked out on the phone from what was saved with the entry, so it works for entries logged before this version too.

### Translations

- Error and status messages from AI providers, AI answer checks, speech recognition, photos, Health Connect, onboarding and backups now appear in all ten languages, including messages that carry a value such as an HTTP status or a provider name.
- The Health Connect privacy page and the package-size note are no longer limited to German and English.
- Source names such as "Manual entry" and "Nomi favorite" are shown translated.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.6.0 — 2026-09-28

### Sharing a day by tapping two phones together

- **Share** is new in a food's long-press menu, and so is **Receive a shared day**. Long-press a food, tick the foods you want to send, then tap **Tap to share** and hold the other phone to the back of this one. There is nothing to pair, no account, and no server: the two phones talk directly over NFC while they are touching.
- A food logged as one combined meal is a box per food, so you can send the rice and leave the fish. Everything is ticked to begin with, and the day's total updates as you untick, so the number shown is the number that is sent.
- **Include totals** adds the running total for exactly the foods you ticked, not for the whole day.
- The receiving phone shows the day that arrived — which day it was eaten on, which foods, and what they add up to — before anything is written. **Add to my diary** keeps it, **Discard** drops it. Nothing is logged until you say so.
- An arriving day keeps the date it was eaten on. Somebody's Monday stays their Monday rather than being rewritten into your today, and each food becomes its own row so you can delete one of them.
- Arriving foods are marked as shared and estimated. Nomi does not look them up in its own food catalogue, because a shared portion is the other person's number for their own plate and quietly matching it to a Nomi food would invent a link they never made.
- A locked phone cannot hand over a day, so a phone left face up on a table will not offer its diary to the next person who taps it.
- Four different things can go wrong with a tap, and each says which one: phones too far apart, a transfer interrupted by movement, a share that arrived damaged, and a phone that is not a Nomi this version understands. A damaged transfer is refused rather than logged.

### Fixes

- The Bluetooth share prototype this replaces has been removed, along with the `BLUETOOTH_CONNECT` permission. Nomi no longer asks to reach your paired devices at all.
- A failed tap no longer leaves you staring at *Waiting for a phone* after the transfer has already failed, and a phone that was listening stops listening rather than going on to read whatever card comes near next.
- A day offered for sharing is replaced rather than added to, so a reader that asks for the second day is handed the second day and not the first.

### Requirements

- Tap to share needs NFC on both phones. A phone without it still installs and says so rather than hiding the feature.
- The phone that is *receiving* must be unlocked with Nomi open, because a locked phone cannot be read.

### Verification

- 721 unit tests across 79 classes, all passing.
- The wire protocol is covered by tests that run the sending phone and the receiving phone against each other over a loopback, at every file size from one byte to forty thousand, including a tap that is abandoned halfway and a transfer that arrives with a byte flipped.
- The tap itself has **not** been run between two physical phones yet. Android has no NFC in the emulator, so the radio is the one part of this release that has not been exercised on hardware.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.5.2 — 2026-09-27

- Always show Nomi’s calorie estimate from steps in the goals panel and activity pill. Health Connect active calories no longer override it.
- The reported example now consistently shows approximately 40 kcal, instead of switching to 191 kcal.
- When no Nomi estimate is available, no substitute Health Connect calorie value is shown. Food targets remain unchanged.

## Nomi v2.5.1 — 2026-09-27

- Fixed the confusing burned-calorie display in both goals layouts. Health Connect totals now identify their source instead of appearing beside a different calorie estimate from steps.
- Steps remain visible. When Health Connect has no active-calorie total, Nomi still shows its clearly labeled walking estimate.
- Improved spacing between the activity description and calorie value.

Your food log, settings, and calorie targets are unchanged.

## Nomi v2.5.0 — 2026-09-27

### History

- The per-meal "Copy Breakfast / Copy Lunch / Copy Dinner / Copy Snack" chips are gone. A four-meal day had five chips above its foods, which made the screen a control panel rather than a browser. Each day now carries one overflow menu instead, with the three actions that actually apply to a day.
- **Save meal** no longer takes the whole day or nothing. Choosing it turns History's own rows into a picker: tap a food once to select it, tap again to deselect, and the bottom bar counts the selection and names what confirming will do (*Save 3 items*). The name is asked for afterwards, and only the picked foods are saved, at the portions that were logged.
- **Add items to today** is new, and reuses that same picker rather than being a second one. Only the picked foods are copied to today, with their quantities and macros untouched.
- A food logged as one combined entry is selected as a whole, so half a meal is never saved or copied as if it were a meal. Different meals are never merged into one.
- Tapping a food while browsing still opens its nutrition detail. Tapping outside a selection is inert rather than navigating away from a half-made selection, and the system back gesture cancels a selection rather than leaving History looking mid-pick.
- Entering a selection clears an active search filter, because the picker is scoped to one whole day and a filter could otherwise hide the rows being chosen between.

### Progress

- The streak is now the first thing on the page: the real total, large, with a ring of exactly 30 segments showing the day inside the current 30-day cycle. Both numbers are on screen together and neither contradicts the other.
- **The 30-day milestone cycle is fixed.** Day 30 reads *30 / 30* instead of *0 / 30*, and day 31 starts the next cycle at *1 / 30*, so the indicator no longer sits stuck at the end of a cycle. Milestones continue 30 → 60 → 90 → 120 → 150. A streak of 67 reads *67 day streak*, *7 / 30*, *Next milestone 90 days*. This is presentation only; persisted streak data is not touched.
- A milestone trail shows the last few rungs reached and the next ones ahead, in plain words rather than badges.
- Logging consistency gained a 30-column activity strip showing *when* the range was logged, not only how much: one column per day at 30 days, thirty even slices at a year. A column is a fraction of the days it covers, and a range that does not divide evenly no longer leaves a dead final column.
- Weight states how much it moved over the range (*1.4 kg down over this range*) in words, instead of leaving the reader to subtract the two figures.
- Daily averages say what they are an average of, and the macros are a row of figures that can be compared rather than a list to read down.
- Empty and no-data states are handled explicitly, spacing and card rhythm are tightened, and every new animation collapses to an instant change when the system animation scale is zero.

### Fixes

- The Open Food Facts user agent no longer keeps its own hard-coded copy of the app version, which had to be bumped in a second place on every release and had already drifted. It reads the real version like the app's other three version references do.

### Verification

- 678 unit tests across 76 classes, all passing.
- The release build refuses to produce an unsigned APK when the signing key is missing, and the published certificate is byte-for-byte the identity v2.4.0 was signed with: `9344CD48425664BF8B010AC6CDAFF835FB4E9524591DDF7A00E98184867EE8BF`.
- Checked on an emulator in light and dark themes: the History picker, both of its actions, the saved-meal name step, and the redesigned Progress page at 7-day and 30-day ranges.

## Nomi v2.4.0 — 2026-09-27

### History

- The History screen is reachable. It was fully built but nothing could open it; it is now one tap from the Today day-pager row, alongside the arrows that move between days.
- Each day lists its own totals against the day's target, and the foods under it. Tapping a food opens the same detail screen as everywhere else.
- Search covers the whole visible window by food and brand.
- "Copy" is offered per meal rather than per day: a day with breakfast and dinner gets two chips, one for each, because copying a whole day and calling it a meal would have had to guess which meal you meant.
- The copied food lands on today as one meal, so it can be undone or deleted as a meal.
- "Copy" and "Copy day" are not offered for today itself, since copying today onto today would only duplicate the plate.
- "Save meal" asks for a name, pre-filled with the date. Saving keeps the exact portions that were eaten, so editing the original entry later cannot rewrite a meal you already kept.

### Update check

- Nomi checks GitHub for a newer release once, after the first frame is drawn, so it can never delay startup. The check is a few kilobytes of plain text, unauthenticated, with a short timeout, and any failure is treated as "no update".
- Versions are compared numerically, so 2.10.0 correctly sorts above 2.9.9 — a string comparison would not. Drafts are never offered, and a pre-release is only offered to a pre-release build.
- The dialog is Nomi's own, and the release notes are stripped of markup and shortened to something readable.
- "View update" always opens that exact release, never the repository homepage.

### Fixes

- Correcting a researched food's calories or macros no longer makes the whole meal unsaveable. The correction is now re-derived against the per-100 basis instead of being written over it, so a corrected entry still passes the check that guards portion maths. An impossible correction is still refused.
- Metric and Imperial units are now honoured. The weight setting was displayed and stored but read by nothing, so an Imperial user's real 180 lb was saved as 180 kg — and that number fed the calorie target and the step estimate. Storage stays metric; only the screen and the field convert.
- "Weight in lb" is now translated. It was used but never added to the catalogue, so the label was English in all nine other languages.
- Numbers typed with a decimal comma are accepted everywhere, including the manual food form, where a comma previously left Save permanently disabled with no explanation.
- "200 g instead of 400 g" now corrects the amount. The word "instead" was being stripped along with the number it introduced, so the stated amount was deleted instead of replaced.
- A single backwards clock correction no longer makes every future backup fail to export, and no longer makes an existing backup refuse to import.
- Backups are larger than before (up to 256 MiB) and are written as gzip, which roughly halves them. Old uncompressed backups still import, and are detected automatically.
- Preferences that were previously dropped from a backup — micronutrients, calorie estimate bias, goals card style, smart fallback provider — now round-trip.
- Deleting one food from a meal now deletes the whole meal, whichever screen you delete from. It previously removed a single product, which left the day's total permanently wrong and turned the rest into orphans.
- A food older than 30 days can be opened again from its history entry. It previously reported "This entry is no longer available."
- Favouriting the same food twice no longer fails with a message about saving it first, and a favourite can now be un-favourited.
- The midnight widget refresh receiver is no longer exported.
- Open Food Facts requests identify themselves, time out, and retry only on server errors — never on a barcode that genuinely does not exist.
- Nomi now follows the system 24-hour setting.

### Verification

- All 616 unit tests passed across 72 classes, with no failures, errors or skips.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- The APK signature matches the previous stable release (v2.3.0): certificate SHA-256 `9344cd48425664bf8b010ac6cdaff835fb4e9524591ddf7a00e98184867ee8bf`, verified against the published v2.3.0 artifact. This installs over an existing Nomi without losing the food log.
- A release build can no longer be produced unsigned: a missing signing key now fails the build instead of silently shipping an APK that cannot install over the previous one.
- The update dialog was captured on-device in both light and dark themes, and the debug override used to force it is a build-time resource that is `false` in a release APK.

## Nomi v2.3.0 — 2026-09-27

### Animated welcome

- The welcome screen now demonstrates what Nomi does instead of describing it: a meal is written in plain language, taken apart into separate foods with real weights, totalled, and shown with the sources behind the numbers.
- All quantities in the demo are actual gram weights, and the figures are typical values for the foods as described. The card carries an "Example" label so the demo cannot be read as a measurement the user took.
- The three other ways in are named in turn — photo, barcode, nutrition label — while the food rows and total stay exactly where they are. The claim being made is that four different ways of describing a meal arrive at the same precise answer.
- The sequence plays once, in about 3.6 seconds. Tapping the card lands it on its finished state immediately, and when the system animation scale is zero it never plays at all.
- Nomi now reads the system animation scale. It previously ignored that setting everywhere, which matters most for the one sequence a user did not ask for.
- The welcome screen's fox logo takes a neutral tone from the colour scheme rather than a hard-coded cream that only looked right in light mode.
- New copy in all ten languages.

### Verification

- All 519 unit tests passed across 64 classes, with no failures, errors or skips.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- The APK signature matches the previous stable release (v2.2.1): certificate SHA-256 `9344cd48425664bf8b010ac6cdaff835fb4e9524591ddf7a00e98184867ee8bf`, verified against the published v2.2.1 artifact. This installs over an existing Nomi without losing the food log.
- Signed with APK Signature Scheme v2, and packaged for `arm64-v8a`, `armeabi-v7a` and `x86_64`.

SHA-256: `0B5D15438A87BE657A63637C8D5DDE4C229B54D0A392D2C1B10E930D02540A34`

## Nomi v2.2.1 — 2026-09-26

- Count-based quantities such as “1 Oreo”, “3 eggs” and “half a pizza” no longer require grams.
- Preserve the user's quantity and unit in parsing, nutrition research, display and saved entries.
- Keep optional resolved grams and millilitres separate for nutrition calculations; preserve volume and conversion sources in saved meals and backups.
- Prefer manufacturer/product unit weights and volumes. Source package sizes cannot replace the requested count; unknown conversions remain unknown and estimates are labelled.
- Add regression coverage for counts, containers, fractions, manufacturer weights, source precedence, display, backups, and existing gram/ml inputs.

## Nomi v2.2.0 — 2026-09-09

### Photo weight estimates

- Uses visible plate size, bowls, cutlery, food height, coverage and perspective to estimate total edible food weight.
- Makes estimated grams editable in photo review and retains visible piece counts as context.
- Shows the AI's scale assumptions and uncertainty in both photo-review interfaces, with a translated estimate notice in all ten languages.
- Keeps photo-derived portion notes with researched nutrition and preserves drink volumes separately from mass.
- Adds regression coverage for portion scaling, user corrections, piece totals, unknown weights, volume units and compatible vision responses.

### Verification

- All 481 unit tests passed across 61 classes, with no failures, errors or skips.
- Release compilation, lint-vital checks and APK assembly passed.
- The APK signature matches the previous stable release (v2.1.3).
- Photo recognition accuracy was not benchmarked against weighed meals; results remain estimates.

SHA-256: `C090295E48B8DE5BD46E95A134428D8E034D933916A2B7C5E69B66434872F44E`

## Nomi v2.1.3 — 2026-08-30

### Remove Gemini and Assistant logging

- Drops App Functions, deep links, shared-text logging and spoken calorie replies. Gemini cannot call third-party apps from the Connected Apps list, so that path is gone.
- Keeps the launcher long-press shortcuts: photograph a meal, or scan a restaurant menu.

### Verification

- The full Gradle unit test suite ran and passed: 473 tests across 60 classes, with no failures, errors or skips.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `DE135F8E5EB20D6D8AB6D43018A17690014ECA78AFBF79DDC9930604E30AF7FD`

## Nomi v2.1.2 — 2026-08-30

### Gemini can log food in Nomi instead of Google Keep

- Exposes Nomi to Gemini through Android App Functions (`logFood` and `remainingCalories`), so “add a banana in Nomi” is handled by Nomi rather than Keep/Notes.
- Gemini receives the calories left today as the function result after the food is researched and saved.
- Requires Android 16 or newer for Gemini to call the functions. Older versions keep the existing deep links and launcher shortcuts.

### Verification

- The full Gradle unit test suite ran and passed: 487 tests across 63 classes, with no failures, errors or skips.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `51BD4FCA4C0CFBA5F1E94AA5D041A7E750A18E2EE7837DA44EE270447154A85E`

## Nomi v2.1.1 — 2026-08-30

### Log food from Assistant and long-press shortcuts

- Accepts “add a banana in Nomi” (and the same idea in German and the other interface languages) through Assistant App Actions, a `nomi://log` link, shared text, or a Google search action, then runs the existing food-logging pipeline.
- After a voice-originated log saves, Nomi speaks and shows how many calories remain today, or how far over the target the day is.
- Long-pressing the launcher icon offers two shortcuts: photograph a meal, or scan a restaurant menu.
- “How many calories left in Nomi” reads today’s remaining calories without logging anything.

### Verification

- The full Gradle unit test suite ran and passed: 487 tests across 63 classes, with no failures, errors or skips.
- Adds tests covering spoken meal commands, Assistant and deep-link parsing, and remaining-calorie wording.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `A28651F507C7C8B8AB70B3BBC371EAEDE125FF5FE2D1DDF84B3FE64E0A4B8F5F`

## Nomi v2.1 — 2026-08-30

### Export each day's foods, calories, protein and carbs as JSON

- Adds **Settings → Your data → Export diary**, which writes a pretty-printed JSON file of every logged day.
- Each day lists the date, the foods eaten that day with name, brand, amount, unit and meal, and that day's calorie, protein and carbohydrate totals.
- Each food row carries its own kcal, protein and carbohydrate so the day totals can be checked against the items.
- Days with no logs are omitted. Days are ordered by date; foods keep the order they were logged.
- The diary is a readable export, not a restoreable backup: it does not contain API keys, profile data, plans, weights or catalog rows. The existing backup export is unchanged.

### Verification

- The full Gradle unit test suite ran and passed: 473 tests across 60 classes, with no failures, errors or skips.
- Adds three tests covering an empty diary, grouping and summing foods across two days, and a JSON round-trip of the envelope.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `33B30B41EA79393EBBA392A9FFA66E011911745B17A0BC8555001EE0FBFD60D2`

## Nomi v2.0.9 — 2026-08-28

### One failed food no longer fails the whole meal, and says why

- Resolves each logged item independently through grounding, quantity reconciliation, normalization and source verification, instead of aborting the entire analysis at the first item that could not be grounded.
- Retries only the items that failed, once, with their own retrieval and a prompt that names what the first pass was missing; items that already resolved keep their first-pass reading.
- Adds a typed failure cause carried with the failure: no suitable source, source/product identity mismatch, unsupported nutrition values, invalid nutrition basis, missing portion weight, parsing failure, provider timeout, rate limit, unavailable model, and unreachable provider.
- Reports the failing food by name with a cause-specific sentence, translated into every supported language, in place of the single "Nomi couldn't verify nutrition for every product" message.
- Records the typed cause and the per-item detail in the AI debug log, so one bad item in a meal is diagnosable.

### Ordinary foods that could not be logged

- Stops requiring two words of the requested food name to appear in one retrieved document. A preparation word such as "gekocht" or "gebraten" is frequently absent from the nutrition page for the same food, which rejected the request outright and blocked the generic fallback with it. A majority of the request's words is now enough, while the claimed product title, the exact calorie and macro figures, and any requested brand must still match.
- Decides branded versus generic from the request and from any package size the reading claims, not from the research model's brand field. A model writing a word such as "Generic" into that field no longer blocks the generic path, and its unverified brand and package claims are dropped rather than published.
- Accepts a generic reading on a printed per-serving basis as well as per 100 g and per 100 ml, provided the reading is one the deterministic normalizer can scale.
- Refuses any generic reading whose own basis text contradicts the basis it declared, so a per-100 table can never be republished as a whole-portion total through the estimate path.
- Asks research for the weight of a counted portion, or for a source whose own basis is per item, when the logged unit is a count and the basis is per 100 g or per 100 ml.

### Clearer provider and estimate reporting

- Distinguishes a retried rate limit from an outage, which previously shared one "temporarily unavailable" sentence.
- Reads an explicitly labelled estimate as ESTIMATED rather than UNKNOWN. UNKNOWN now means a reading that claims to be verified and cites nothing.
- Splits an incompatible serving into two causes: a counted logged amount with no weight, which entering grams settles, and a source basis that cannot be converted into a real mass or volume.
- Extracts the catalogue upgrade rule into one tested decision: verified data replaces a stored estimate, a fresh estimate never overwrites anything, and a food the user created is never rewritten by research.

### Verification

- The full Gradle unit test suite ran and passed: 470 tests across 59 classes, with no failures, errors or skips.
- Adds 27 regression tests covering a generic single food at arbitrary gram amounts, a generic multi-item meal, a branded product with valid manufacturer evidence, a branded product with mismatching evidence, one failed item among several valid ones with its narrowed retry, search and extraction timeouts, per-100 scaling at 1 g, 7.5 g, 42 g, 137 g, 250 g and 999 g, per-100-ml scaling that never becomes grams, and the cache rules that keep a stale estimate from outliving verified product data.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `BADDA6D489C0A54F479708014E69FAB6FE38915BC8EF38F88BB8AD9C9309E63C`

## Nomi v2.0.8 — 2026-08-28

### Generic foods log again at any amount

- Restores a research path for foods with no brand, package or barcode identity, which v2.0.7 removed when it gated the last estimate fallback behind a whole-serving basis equal to the logged amount.
- A generic food logged at any amount other than exactly 100 g failed outright, because at 100 g the per-100 table is the answer and grounding succeeds without a fallback.
- Accepts a generic reading as an explicit estimate only when it claims no brand and no source package size, declares a genuine self-contained per-100 basis, and at least one retrieved document is a nutrition page about the food that was requested.
- Keeps the researched per-100 basis untouched on that path so the deterministic normalizer scales it to the logged amount; it is never rewritten into a whole-portion total.
- Drops the citation and product name for an ungrounded generic result and marks it an estimate, so nothing unverified is presented as verified.
- Leaves branded, packaged and barcode products under the existing rule that one source must support the complete reading.
- Adds the matching generic-food instruction to the research prompt, which previously only asked for an exact product identity.

### Verification

- The full Gradle unit test suite ran and passed: 443 tests across 56 classes.
- Adds eight regression scenarios covering generic foods at arbitrary gram amounts, per-100 basis preservation, source citation, physical plausibility, and continued rejection of unsupported branded and package claims.
- Scaling is pinned across 1 g, 37 g, 99 g, 100 g, 276 g, 501.5 g and 1234 g.
- Release compilation, lint-vital analysis, signing and APK assembly passed.
- APK SHA-256: `8F7E7B8D674D49891B36257C82175E17E43DE075B46C5D47B014674644A9FF32`

## Nomi v2.0.7 — 2026-08-28

### Reliable nutrition quantity scaling

- Makes the quantity entered by the user authoritative throughout parsing, research, normalization, persistence and display.
- Keeps per-100-g, per-100-ml and per-serving nutrition bases distinct, scaling calories, macros and optional nutrients through one shared normalization path.
- Removes food-, brand- and quantity-specific fallbacks, including implicit mass/volume conversions that lacked an explicit serving equivalence.
- Prioritizes grounded manufacturer or package nutrition over unrelated generic estimates and prevents evidence from separate documents from being combined into a verified result.
- Refreshes estimated barcode cache entries when product-specific data is available and records verification metadata with persisted nutrition sources.
- Invalidates cached research from the previous normalization contract.

### Verification

- All 100 focused regression tests passed across normalization, quantity resolution, prompting and both research-provider paths.
- Coverage includes different quantities, mass and volume units, serving counts, all nutrition fields, ambiguous unit bridges and manufacturer-versus-generic evidence.
- Release compilation, lint-vital analysis, signing and APK assembly passed. The full Gradle test task was not run for this release. The reason recorded here originally, that this host blocks the loopback sockets used by Gradle test workers, was a misdiagnosis: the host's default temp directory rejects the AF_UNIX socket the JDK opens for NIO selector pipes. Pointing `jdk.net.unixdomain.tmpdir` at a directory that accepts it lets the task run normally, for the daemon and for forked test workers alike.
- APK SHA-256: `F59FFF43748CB4C143700DB6935A5ED5E6BB6B7BB8A6C49E48A21A3EA082C5C4`

## Nomi v2.0.6 — 2026-08-26

### Home-screen widgets

- Adds two home-screen widgets: a 2x2 showing today's calories against the target, and a 4x2 adding protein, carbohydrate and fat progress.
- Reads today's totals and the active nutrition plan from the local database; both widgets open Nomi when tapped and show a setup hint until onboarding finishes.
- Refreshes on data changes while the app runs, on the system widget update broadcast, on an inexact midnight alarm, and on date, time-zone, boot and package-replaced broadcasts. updatePeriodMillis stays 0 so the OS never wakes the process to redraw unchanged numbers.
- Skips all work when no plan exists and no widget is placed, arming only the midnight rollover.
- Localizes every widget string across all nine supported languages, and names the two widgets separately in the picker instead of listing "Nomi" twice.

### Widget layout corrections

- Fixes the calorie figure being cut off along its lower edge: autosizing text inside a wrap_content height measures the view for the previous text size, so grouped numbers such as "1,240" lost their descenders. Both hero numerals now use a fixed height.
- Fixes the fat bar missing from the 4x2 widget: stacked macro rows needed roughly 190dp while a 4x2 cell offers about 140dp. Protein, carbohydrates and fat now sit in three side-by-side columns that fit, and the content is centred vertically.
- Applies Material 3 Expressive weighting: a heavier hero numeral, a larger 28dp surface radius, and thicker fully rounded progress bars.

### Verification

- All 437 unit tests, Android lint, the release build, APK version, and APK v2 signature verification passed.
- Both widgets were placed and confirmed on a Pixel 10 Pro XL emulator running API 37.1.
- APK SHA-256: `AECD5481D8D434ED5627EA0AEB851ECA65E74C5AE0641AD17F77B0923AA31307`

## Nomi v2.0.5 — 2026-08-25

### Correct nutrition totals for every logged portion

- Scales per-100-g and per-100-ml research values to the user's authoritative logged amount across calories, macros, and optional nutrients.
- Separates the research basis from the requested portion so provider responses cannot silently label per-100 values as full-portion totals.
- Grounds the Exa/Gemini basis against exact text from the selected source and rejects contradictory basis classifications instead of reusing them as estimates.
- Preserves values that a source genuinely publishes for the complete serving, preventing double scaling.
- Invalidates older persistent research-cache entries from the previous basis contract and deterministically rescales reusable per-100 food data for new portions.
- Adds developer diagnostics for requested amount, research basis, raw values, normalized per-100 values, factor, and final stored portion values, including cache hits.
- Adds regressions for 50 g, 100 g, 400 g, complete-portion values, cached per-100 data, provider response variants, micronutrients, and basis contradictions.

### Verification

- All 430 unit tests, Android lint, the release build, APK version, and APK v2 signature verification passed.
- APK SHA-256: `6036A779DAD5A8899DFA630BD90D364D3C6A5EED0C704947C5838E20F7B76E7E`

## Nomi v2.0.4 — 2026-08-20

### Health Connect sync restored and backfilled

- Syncs every granted Health Connect category independently, so a missing nutrition or weight permission no longer blocks steps and weight reads.
- Starts Health Connect reads only while Nomi is in the foreground and coalesces overlapping refresh requests instead of dropping them.
- Imports all accessible weight history with paginated reads and requests extended-history access on supported providers.
- Retries older local and onboarding weights with stable record IDs, and imports corrections to existing Health Connect weights idempotently.
- Backfills the complete food journal, safely repairs missing remote nutrition records, and retries interrupted rewrites without losing deletion state.
- Preserves valid same-day activity after a transient provider error without showing yesterday's values after midnight.
- Keeps Sync now available with partial access and lets users request missing optional permissions later.

### Verification

- Unit tests, Android lint, the release build, APK version, and APK v2 signature verification passed.
- APK SHA-256: `6DB7941C405944177BE24E42E0572BAC10C7255C17723BB0CB608EE6C00B859B`

## Nomi v2.0.3 — 2026-08-16

### The burned calories are no longer cut off

- Writes "kcal" once for the pair in the Today action bar instead of after each number, so the burned figure fits beside the eaten one on a normal phone screen.
- Drops the approximation sign from the walking estimate in the bar and sets both numbers in the same type and colour, so eaten and burned read as one pair.
- Lets the pair wrap onto a second line on narrow screens or at large font sizes, so the burned calories move instead of being clipped to an ellipsis.
- Keeps "kcal" on the eaten number when there is no activity figure beside it.
- Gives both icons the same size and one shared centre line.
- Leaves the goals sheet and the Health Connect screen unchanged, where the estimate keeps its "≈" and its "from steps" wording.
- Names the eaten figure for screen readers in all ten supported interface languages.

## Nomi v2.0.2 — 2026-08-16

### Polished Material UI and personal step calories

- Includes the complete Beta 1 UI refresh: the warmer Material palette, clearer typography, crisper cards, quieter outlines and smoother motion remain intact.
- Estimates active walking calories from today's steps, the latest logged weight and the saved height when available.
- Uses the newest weight entry first and falls back to the onboarding weight, so the estimate follows the user's current profile without changing stored goals.
- Shows the estimate as an approximate value in the existing Today calorie pill, both goal-card styles and the Health Connect detail screen.
- Keeps Health Connect total active calories separate and never adds the two figures together or changes calories left for the day.
- Preserves a missing Health Connect calorie record as missing instead of silently treating it as a real zero.
- Keeps the calculation local and labels the estimate across all ten supported interface languages.

### Accuracy note

- This release combines the visual refresh with the new step-calorie estimate. Walking pace, incline, running, terrain and step-count accuracy can make actual energy use differ.

### Verification

- The signed stable APK assembled successfully and its APK v2 signature was verified.
- APK SHA-256: `8D9A9AC053FDF2002FB04ACA7F9C409FDADEE97C6AFECF6E1F90F674A3C4784B`

## Nomi v2.0.2 Beta 1 — 2026-08-16

### A calmer, more cohesive Material finish

- Refined Nomi's fallback palette around warm fox orange, soft sage and muted gold while preserving Android dynamic color.
- Strengthened the Material type hierarchy without replacing Android's system font or changing screen layouts.
- Made cards crisp and opaque across light, dark and pitch-black themes, with quieter outlines and one shared surface treatment.
- Added subtle destination tones to Progress, Settings and the food library while keeping every control in its familiar place.
- Replaced bouncy press and navigation springs with the active standard Material motion scheme and added directional date movement.
- Smoothed the complete input → research → preview flow on Today and tied its completion shimmer to the active Material palette.
- Polished the weight chart with a restrained animated area fill and a clearer dashed goal line.
- Made food-library categories visibly selectable and horizontally scrollable for long translations.
- Kept status- and navigation-bar icon contrast in sync with Nomi's own Light, Dark and System setting.
- Corrected picker error colors and preserved crisp field boundaries on true-black OLED themes.

### Beta note

- This prerelease is a visual and interaction preview. It does not migrate or change saved nutrition data, AI providers or research behaviour.

### Verification

- 397 unit tests passed with no failures, errors or skipped tests.
- Android lint and the signed prerelease build passed.
- APK SHA-256: `4EE7E47FD1E6219217318E36F2F7AE0E30E51E162FE527EE968FF922F9F8C153`

## Nomi v2.0.1 — 2026-08-15

### Rewrite complete grouped meals

- Tapping the name of a grouped meal now opens it for inline editing, just like a single food; calories still open nutrition details.
- Nomi stores the exact typed or dictated sentence behind new entries, so a meal such as `Protein Wrap, Thunfisch, Mozzarella und Tomate, Frito` reopens with those words intact.
- Older grouped meals remain editable by rebuilding a sentence from every stored item and amount.
- Saving a rewritten group replaces all of its previous items, preventing stale ingredients from remaining in the day.
- The original meal category is preserved while rewriting.
- Backups now carry the original input, and database migration 5→6 preserves all existing history.

### Verification

- 397 unit tests passed with no failures, errors or skipped tests.
- Android lint and the signed stable build passed.
- APK SHA-256: `895E7E6A7E5B4A4B20DF88D7211BE0B38174801263F7EE0854D3D44FA31E9588`

## Nomi v2.0 — 2026-08-15

### A more responsive, polished Nomi

- Promoted the complete Nomi 1.9 beta experience to the stable 2.0 release.
- Refreshed Today with a soft dynamic-colour header, a subtle fox halo and an elevated floating action dock.
- Food quick actions now float beside the entry that was held instead of against the screen edge.
- Added meaningful haptic feedback and press animations across the app's most important interactions.
- Multi-item inputs name the actual researched foods: `250g tenderloin 120g pommes und ein red bull` appears as `Tenderloin mit Pommes und Red Bull`.
- Corrected item names, localized conjunctions and punctuation make grouped meals easier to read while preserving individual amounts and nutrition details.

### Verification

- 395 unit tests passed with no failures, errors or skipped tests.
- Android lint and the signed stable build passed.
- APK SHA-256: `D5FBC66B31B8D22FFB093104105FEB60D8AE5A1BBA40B7951410E3D9EBD5E9AE`

## Nomi v1.9 Beta 2 — 2026-08-15

### Meal titles say what you logged

- Multi-item inputs now keep the actual researched foods in the Today title instead of collapsing them into a generic menu name.
- For example, `250g tenderloin 120g pommes und ein red bull` appears as `Tenderloin mit Pommes und Red Bull`.
- Item names use the provider's corrected spelling and are joined with localized words and punctuation.
- Amounts, nutrition and sources remain attached to each individual item in the meal details.
- The visual and interaction refinements from Beta 1 remain included.

### Verification

- 395 unit tests passed with no failures, errors or skipped tests.
- Android lint and the signed prerelease build passed.
- APK SHA-256: `69641F93F12B33DC25902A792B8F0567E51469DFA95A96D618A5332BCA480DD4`

## Nomi v1.9 Beta 1 — 2026-08-15

### A calmer, more distinct Today page

- Refreshed the Today header with a soft dynamic-colour wash that follows Nomi's current state without judging the day.
- Gave the Nomi fox a subtle matching halo and strengthened the wordmark while keeping the header compact.
- Turned the bottom actions into one elevated floating dock, preserving the familiar calorie, voice, camera and library controls.
- Moved food quick actions away from the screen's left edge: the rounded menu now floats beside the entry that was held.
- Kept the existing notes-first layout, gestures, source states, dynamic colour, dark theme and pitch-black adaptation intact.

### Beta note

- This prerelease is intentionally a visual and interaction preview. It does not change saved nutrition data or provider behaviour.

### Verification

- 393 unit tests, Android lint and the signed prerelease build passed.
- APK SHA-256: `CDA2E2E5B1C0B10A52B86782A3F43DEDA246B88871DD930DDA63C506862430F7`

## Nomi v1.8 — 2026-08-15

### Nomi feels more responsive

- Added meaningful haptic feedback across navigation, date changes, settings, capture actions, submitting, saving, errors, swipe-to-delete, Undo and quick actions.
- Frequently used circular actions now press inward and spring back, while the selected destination icon responds with a small expressive lift.
- Barcode recognition now confirms itself with haptic feedback and a green scan frame that remains visible briefly before the amount sheet opens.
- Holding a food on Today opens quick actions to duplicate it, change its amount, save it as a favorite or delete it.
- Food analysis now shows the current step — understanding the meal, finding nutrition, checking portions or putting the result together — with live progress and source icons.
- Compact Today actions now explain themselves with tooltips.
- Empty days now offer a friendly, concrete logging example in every supported language.

### Verification

- 393 unit tests passed with no failures, errors or skipped tests.
- Android lint and the signed release build passed.
- APK SHA-256: `D619B6A40750C3FD7606433DBB5808E27A3CE5B66C324EA9940A83F8CAE9A179`

## Nomi v1.7.1 — 2026-08-13

### "Complete permissions" works again

- The button asked Health Connect only for the four categories Nomi wanted before v1.7, all of which were already granted — so Health Connect returned at once and nothing appeared to happen, while the missing nutrition permission kept the connection incomplete.
- The request now always asks for exactly the categories the connection status is judged against, so the two cannot drift apart again.

## Nomi v1.7 — 2026-08-13

### Your food reaches Health Connect

- Nomi now writes what you eat to Health Connect: the calories, protein, carbohydrates and fat of every logged portion.
- Fibre, sugar, saturated fat and sodium travel with the entry whenever the food reports them.
- Each entry keeps its name, its brand and its meal, so breakfast arrives as breakfast.
- Correcting a portion updates the matching Health Connect entry, and deleting food removes it.
- The last 30 days are covered, which is the same window Nomi already reads weights from.
- Only what changed is sent, so opening Nomi with nothing new logged asks Health Connect for nothing.
- Entries keep the time zone they were logged in, so a travel day reads the same in both apps.
- The Health Connect page counts the food entries Nomi is currently sharing.

### Note

- Health Connect asks for one new permission, "write nutrition". Until you approve it, Nomi reports the connection as incomplete and shares nothing new.

## Nomi v1.6.1 — 2026-08-12

### The keyboard steps aside for the camera

- Opening the camera now puts the keyboard away instead of leaving it in front of the viewfinder.
- This covers every way in: the Today action bar, the barcode scanner, the nutrition-label shot, and "Add another page" while searching a scanned menu.
- Typed text is kept — only the caret and the keyboard go, and the entry waits below the camera.
- After the camera closes, the page stays with the shot instead of jumping back to where writing left off.

## Nomi v1.6 — 2026-08-12

### Calories burned

- The Today action bar now shows the calories movement burned today beside the calories eaten.
- The Goals sheet gained a second bar for burned calories, in both the ring and the bar layout.
- The burned bar shares the calorie target as its scale, so equal lengths mean equal calories.
- Steps are shown underneath the burned figure.
- Nothing is subtracted from the day's intake; the eaten figure stays the eaten figure.
- Burned calories and steps appear only on today, and only once Health Connect has reported them.

### Drawn icons

- Added Nomi's own flame and running-figure icons, replacing the stock ones.
- Both are single-colour shapes that take their colour from the active scheme, including dynamic colour.

### Fixes

- The barcode scanner's "Scanning…" label no longer renders as mojibake and is translated again.
- The calorie estimate bias slider now saves the stop it was released on instead of the previous one.

## Nomi v1.5.3 — 2026-08-12

- Shortened the swipe-to-delete Undo window from three seconds to two seconds.
- Kept the red inline Undo row exclusively for right-to-left swipe deletion.
- Clearing all text from an opened food entry now deletes it immediately without showing Undo.

## Nomi v1.5.2 — 2026-08-12

- Removed the send button from typed food logging and its keyboard action.
- Moved the animated typing dots into the food line, where the finished entry shows its calories.
- Kept the calorie summary and add-method action bar stable while typing.
- Food research still starts automatically after 1.5 seconds without further input.

## Nomi v1.5.1 — 2026-08-12

- Food descriptions now start researching automatically after 1.5 seconds without further typing.
- Added a three-dot typing animation in place of the calorie total while composing.
- Logged entries can now be deleted like a line in a notes app by opening and clearing their text.
- Kept swipe-to-delete and its inline Undo flow alongside keyboard deletion.
- Added more tactile feedback when opening, editing, submitting, and deleting entries or choosing capture actions.

## Nomi v1.5 — 2026-08-12

- Added a compact Today action bar with calories consumed, microphone, camera, and add actions.
- Added small animated Material menus for photo capture, barcode scanning, menu scanning, gallery import, recent foods, favorites, and saved meals.
- Photo, nutrition-label, barcode, and restaurant-menu capture now open inline instead of taking over the entire app.
- Redesigned scanned-menu results with a centered action bar, search, grouped dishes, compact selection cards, and a live selected-item count.
- Reworked page, date, onboarding, and progress transitions with shorter non-bouncy motion for smoother navigation.
- Preserved destination state while switching between Today, Progress, and Settings.

## Nomi 1.4.5 — 2026-08-12

- The goals sheet header and content now use one continuous Material You background color.
- Removed the remaining grey outlines and elevation frames from goal and Settings cards.
- Completed localization of onboarding, plan results, provider credentials, backups, and app messages in all ten supported languages.
- Added UTF-8 safeguards so umlauts and accented language names render correctly without mojibake.

## Nomi 1.4.4 — 2026-08-12

- Removed the grey outlines and shadows around bar-style goal cards.
- Goal cards now use clean, flat grey-white surfaces without a surrounding frame.

## Nomi 1.4.3 — 2026-08-12

- The Settings header and content now share one consistent Material You background color.
- Bar-style goal cards now use uniform opaque grey-white Nomi surfaces.
- Removed the contrasting inner-panel effect from calorie, macro, and micronutrient goal cards.

## Nomi 1.4.2 — 2026-08-12

- Meal and item detail cards now respect the micronutrient tracking preferences.
- Disabled micronutrients, such as sodium, are no longer shown in nutrition grids.
- Macronutrients remain visible regardless of micronutrient tracking choices.

## Nomi 1.4.1 — 2026-08-12

- Grouped meal items now expand directly inside the meal details page.
- Each item shows its calories, portion, macros, and available micronutrients in a compact Nomi-style card.
- Opening an item no longer navigates to a separate detail page.

## Nomi v1.4 — 2026-08-12

- Multiple dictated foods are grouped into one meal with a combined calorie total.
- The meal detail page lists every item and opens its full nutrition details individually.
- Protein, carbohydrates, fat, sugar, and other available micronutrients are displayed.
- The AI provides a short, clear explanation of the main calorie sources for every product.
- Meal groups remain intact when deleting an entry or undoing a deletion.
- On-device dictation now follows the language selected in Nomi, including German recognition.
- Added the PolyForm Noncommercial license and GitHub release badge.
