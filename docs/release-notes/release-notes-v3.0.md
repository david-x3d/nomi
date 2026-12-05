### A redesigned Nomi

Nomi 3.0 brings together the native Android redesign and the food research and performance upgrade. Phone and Wear OS APKs are attached below.

### Today and food entries

- **A simpler journal.** Today lists the newest entries first, without grouping foods by meal. Open Progress and Settings directly from the header, or open History beside the food log.
- **A compact bottom bar.** Tap the nutrition pill to see calories and macro goals. The mint **+** opens one menu for typing, dictation, meal photos, photo import, barcodes, nutrition labels, restaurant menus, recent foods, favorites, and saved meals.
- **A gentler summary animation.** Your original sentence fades as the cleaned-up wording appears. The color stays inside the letters, and the new entry stays where it was written until the reveal finishes. With Android animations disabled, the summary appears immediately.
- **Clearer entry actions.** Tap a food to view nutrition details, edit its wording, duplicate it, favorite it, or delete it. Tapping the calorie count still opens nutrition details directly. The details put calories, macros, and the confidence score, when available, above the source breakdown.
- **Feedback when changes succeed.** Food saves, favorite changes, and weight saves show a short toast with haptic confirmation.

### Capture and manual logging

- **One amount prompt for barcode and label scans.** Nomi prefills the package serving when it can read one, shows grams or millilitres for items measured by weight or volume, and adds the food once you confirm the amount.
- **Updated camera screens.** Meal photos, nutrition labels, and restaurant menus have different framing guidance and clearer capture and gallery buttons. If the camera is unavailable, you can still choose a photo or open manual food entry.
- **Easier menu selection.** Search extracted dish names and ingredients, scan additional pages, and add selected dishes using a persistent button that shows the selection count.
- **Less typing for manual entries.** Enter the food, amount, and nutrition values. Nomi assigns the meal category automatically.

### Progress, history, and settings

- **Progress starts with weight.** See your current weight, trend, and target together, with streak, consistency, and nutrition summaries below.
- **History and Food Library match the journal.** Day totals and library categories are easier to scan, and the existing copy, add, and saved-meal actions remain available.
- **Settings and its subpages share the same design.** Profile, nutrition targets, micronutrients, Health Connect, AI provider setup, and Usage & cost use matching headers and cards. Choice sheets and reminder dialogs use the same Material 3 Expressive styling.
- **Redesigned onboarding and provider choice.** Setup walks through your profile, targets, and plan in the same Material 3 Expressive style, and lets you connect either OpenRouter (one API key) or Gemini + Exa (for nutrition research) right during onboarding.
- **In-app release updates.** Check for new GitHub Releases from Settings, download the signed phone APK in the app, and confirm the installation in Android after package, version, and signing checks pass.

### Faster research and more reliable logging

- **More requests can stay local.** Expanded text parsing and cache reuse handle more familiar foods and straightforward quantities without a provider round trip.
- **Improved provider options.** Exa + OpenAI is available alongside the existing provider choices. The performance update improves GPT-6 Luna and Exa research, including product matching, locale handling, and reuse of search results.
- **Better handling of photos and barcodes.** Capture uses image preprocessing suited to meal photos or text documents. Open Food Facts lookups reuse recent results and retry eligible transient failures.
- **Less waiting in the background queue.** Independent queued meals can process in parallel, so a slow request or retry does not hold up the whole queue.

### Technical changes

- **Research pipeline.** `LocalFoodIntentParser` resolves more quantities locally, including fractions of a package and several foods in one sentence. The Exa pipeline deduplicates in-flight searches by query and caches results in a bounded TTL cache. The extraction step validates source evidence before applying deterministic serving scaling, including checks for kcal and kJ mix-ups and per-100 g versus per-100 mL values.
- **Network and queue.** OpenAI-compatible requests reuse the app's HTTP client. Open Food Facts caches successful barcode matches for 30 minutes and misses for 5 minutes. The pending food queue bounds concurrency with a semaphore so independent meals can complete while another is retrying.
- **Capture.** The photo pipeline uses different preprocessing for meal photos and text-heavy captures. Barcode and label logging apply the confirmed portion before writing the food entry.
- **Compose UI.** The journal, food details, and settings use shared Material 3 Expressive components. The summary animation draws the gradient inside the text and defers the journal reorder until the reveal finishes. It follows Android's animator duration setting.

[Performance changes (#8)](https://github.com/david-x3d/nomi/pull/8) · [Android redesign (#9)](https://github.com/david-x3d/nomi/pull/9)
