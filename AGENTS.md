# Agent guide

Metrolist is a YouTube Music client for Android, desktop and iOS.

## One task per PR

- Keep each PR to one task or issue. Include all affected callers and platforms needed to complete it.
- Include necessary strings and documentation, and tests only where [Tests](#tests) allows them. Leave unrelated features, refactors, formatting, dependency updates and opportunistic fixes out.
- Agree on separate changes for independent goals before implementing them. Ask about unclear behavior; do not invent requirements.
- Check `git status` first. Preserve existing work; never stage, revert or format unrelated files.
- Commit, push, open PRs, merge and rewrite branch history as needed to complete the requested task without separate human approval. Follow the review and verification requirements below.
- Do not change `appVersion` unless release work is explicitly authorized.
- Never force push to `main`. On other branches, use `--force-with-lease` when rewriting history requires a force push.
- Prefer a PR over a direct push to the target branch, including when write permissions allow direct pushes. Permission to write is not permission to bypass review.
- Do **not** bump app version
- Build before requesting review; ask humans when requirements are unclear
- Match existing code style; comment only non-obvious logic
- Do **not** use hardcoded English (`"en"`) or country (`"US"`) defaults. Always derive locale from system locale, user settings, or resource directories. Never silently fall back to English.

## Rejected features

Do not propose or implement these additions:

- Liquid Glass UI.
- Other streaming services as music-playback backends.
- Google Play Store publication or distribution support.
- Comment sections.
- YouTube Shorts.
- Music alarms.
- New-music notifications.
- Multiple queues.
- Listen Together profile pictures taken directly from local storage without uploading them.
- Tizen TV support.
- A web/browser client.
- Audio visualizers.
- Custom app icons.

- Keep each PR focused on one problem or feature and inspect the complete diff against the remote base before publication.
- Before starting and before publishing, check the canonical issue and related PRs, including cross-repository references, for assignments and existing efforts. Do not take over assigned work or duplicate an existing implementation; report unclear overlap with links.
- Preserve attribution, provenance, license notices and unrelated changes. Do not alter another contributor's work or issue assignments without authorization.

Explain this policy and ask for a maintainer decision before coding a rejected feature. Do not delete existing functionality. Playlist imports, artwork and scrobbling are separate from streaming backends.

- When a PR fixes an issue, always reference it in the PR body with `fixes: #<issue>` or `resolves: #<issue>`. When an issue is associated with the PR but is not resolved by it, use `related to: #<issue>`.
- Only when pushing without a PR, put the issue reference in the commit message instead, using the same keywords. When there is a PR, keep the reference in the PR body.
- Keep the PR body to a few lines of plain prose, without lists. Answer only what was solved and why, plus any required issue reference. Omit emphatic claims, filler, boilerplate, generic claims, and unnecessary commentary.
- Keep both PR bodies and commit messages clean, factual, and accurate to the actual changes. Never invent work performed, test results, or issue resolutions.
- Never merge a draft PR. Before merging any PR, confirm it is marked ready for review and its author is not still working on it.
- When a commit fixes an issue, reference it with `fixes:`. Use `related to:` for partial fixes and diagnostics.

## Writing to maintainers

- Before opening an issue or PR, check it against [Rejected features](#rejected-features) and search open and closed issues and PRs for the same problem. Do not file duplicates or rejected features.
- Apply [unslop](skills/unslop/SKILL.md) to every issue, PR body, comment and commit message you write, then cut it to the facts a maintainer needs.

## Code quality constraints

- **No hardcoded strings.** Never hardcode user-facing strings or UI text in Kotlin code. Always extract strings into `shared/src/commonMain/composeResources/values/strings.xml` and access them via `stringResource(Res.string.<key>)` or `pluralStringResource(Res.plurals.<key>, ...)`. Translators localize these strings through Crowdin.
- **No hardcoded fallback values.** Never use hardcoded language codes (e.g. `"en"`, `"de"`, `"it"`, `"es"`) as fallbacks or defaults. Derive locale-specific values from resource directories, system locale, or user settings at runtime.
- **No placeholders or workarounds.** Do not introduce placeholder values, hardcoded fallback strings, or workaround hacks. If a value depends on configuration, resolve it properly from settings or resources.
- **No hardcoded lists of supported languages.** Never hardcode `listOf("en", "de", "es", "it")` or similar. Derive bundled languages dynamically from the `composeResources/values*/` directory structure.
- **No inline fully qualified class names.** Always use proper `import` statements. Never write `com.metrolist.shared.viewmodels.UserPlaylist` inline; import it and use `UserPlaylist`.
- **No foreign strings in resource files.** Each `values-XX/strings.xml` must contain only text in language XX. The base `values/strings.xml` must contain only English. Never mix languages across resource files (e.g. no Italian in `values/strings.xml`, no English in `values-it/strings.xml`).
- **Desktop homepage sections:** Do not show library or locally-sourced sections on the desktop home page. Personalized API recommendation sections and Speed Dial are allowed, but filter out all `FEmusic_library*` browse IDs and library/local-only sections.
- **Content language must respect user settings.** When `contentLanguage` or `contentCountry` is set to `SYSTEM`, use the JVM system locale. When set to a specific code, use that code. Never silently fall back to English.
- **Shared strings:** Android and desktop string resources live only in `shared/src/commonMain/composeResources/values*/strings.xml`. Desktop uses `com.metrolist.shared.generated.resources.Res`; Android gets a generated subset containing only the keys it references (see `docs/strings.md`).

## Modules

| Module | Work here for |
| --- | --- |
| `androidApp` | Android UI, lifecycle and playback integration. |
| `desktopApp` | Desktop UI and application integration. Kotlin is in `src/jvmMain/kotlin/`; resources belong in `src/desktopMain/resources/`. |
| `iosApp` | Swift/Xcode host. Shared iOS Kotlin is in `shared/src/iosMain/`. |
| `shared` | Reusable logic and UI in `commonMain`, JVM HTTP/SABR in `jvmSharedMain`, desktop FFmpeg in `desktopMain`. |
| `listenTogetherProto` | JVM protobuf generation. Models and codecs live in `shared`. |
| `metroproto` | Upstream protobuf schema submodule. Do not modify it here. |
| `opusDecoder` | Vendored Media3/libopus JNI decoder. `buildOpusJni` is cacheable and builds ARM ABIs only. |

InnerTubeX is an external dependency maintained in a separate repository.

Use [development.md](docs/development.md) for setup and the code map. Before build, packaging, CI, strings or protocol changes, read the relevant [reference](docs/README.md). Update it when behavior changes.

## Implementation rules

- DEFAULT (Standard) player seek bars must use the stock Material 3 `Slider`; never replace or restyle its thumb or track or change its dimensions. Passing the player palette through `colors` is the only allowed customization.
- Read the connected code and its callers first. Reuse existing components and patterns. Fix shared causes in shared code.
- Match existing style and use imports instead of inline fully qualified class names. Comment only non-obvious reasons.
- Do not add placeholder values, hardcoded fallback strings or workaround hacks. Resolve configuration from settings or resources and preserve validation and error handling.
- Define preference keys in `PreferenceKeys.kt`; access them through `Settings.shared.<name>`.
- Take UI icons from `MetrolistIcons` and `MetrolistIconsBrand` in `shared/src/commonMain/kotlin/com/metrolist/shared/ui/icons/`. Add a missing Material Symbol there with `materialSymbol` instead of adding a vector drawable XML or another icon library. This covers UI icons only: keep drawables that Android needs as resource IDs (notifications, widgets, launcher icons), the desktop window icon, and artwork such as logos and playlist covers.
- On Android, use `stringResource()`, `colorResource()` and `painterResource()`, not `LocalContext.current` for lookups. Use `LocalResources.current` for direct access. Add `ExperimentalMaterial3Api` or `ExperimentalMaterial3ExpressiveApi` opt-ins when required.
- Desktop Home must exclude library/local-only sections and `FEmusic_library*` browse IDs. Personalized API recommendations and Speed Dial are allowed.
- Keep Listen Together's upstream schema, JVM generation, shared models and both codecs synchronized, including `PortableMessageCodec`. Follow [listen-together.md](docs/listen-together.md#protocol). Do not replace shared models with generated JVM types.

## Strings and locale

- Never hardcode user-facing Kotlin text. Add English to `shared/src/commonMain/composeResources/values/strings.xml` and use `stringResource(Res.string.<key>)` or `pluralStringResource(Res.plurals.<key>, ...)`.
- Desktop uses `com.metrolist.shared.generated.resources.Res`; Android generates its referenced subset. Do not create platform-local catalogs.
- Add English only to `values/strings.xml`, including multiplatform-only keys. The shared XML catalogs are the single source of truth; translators maintain `values-*/strings.xml` only through Crowdin as described in [strings.md](docs/strings.md). Missing UI translations fall back to the base English resources at runtime. Do not add translation side tables or copy English into locale catalogs. Never add, remove or rename keys in `values-*/strings.xml`, even to delete a key you removed from the base catalog; Crowdin regenerates locale catalogs and overwrites manual edits.
- Derive locale defaults and fallbacks from system locale, settings or resources. Never silently fall back to English or hardcode language or country defaults. Derive bundled languages from `composeResources/values*/`, never a hardcoded list.
- When `contentLanguage` or `contentCountry` is `SYSTEM`, use the JVM system locale. Otherwise use the selected code.

## Tests

Tests cost CI time and agent context, so the suite is kept small on purpose. A test belongs here only when a silent regression would lose user data or break an external contract that types and review cannot catch:

- Parsers and decoders checked against recorded or reduced fixtures: InnerTube responses, lyrics formats, XML and media containers.
- Database migrations, backup, restore and import.
- Credential and secret storage, crypto, and the Listen Together, Device Connect and cast codecs and protocols.
- The reflection-free server suites in `shared/build.gradle.kts` and the opt-in live and LAN probes.

Do not add a test by default. A bug fix or feature needs no test unless it falls in that list, and the test must fail on a realistic future break of user-visible behavior. Never write tests that:

- Cover view models, UI state, navigation, menus, motion, layout, timing, haptics or polling.
- Mirror the implementation: asserting call order on fakes or mocks, computing the expected value with production code, faking the unit under test, or failing on any refactor that keeps behavior.
- Pin constants, defaults, enum mappings, data classes, string resources or source text.
- Add a new file or regression suite for one fix. Extend the existing test beside the code instead.
- Exist to raise coverage or prove that a change works. Verify on CI and report unverified behavior instead.

If a change breaks an existing test that falls outside the list, delete that test. Do not repair it.

## Verify and report

- Follow [Tests](#tests). Do not add or maintain coded UI tests.
- Build affected code and run relevant [checks](docs/checks.md) before review. Fix failures you introduce; report unrelated blockers without expanding scope.
- After pushing, check the PR's CI jobs. A failing job is a real result: fix it, or report the job, failing step and log excerpt. Do not describe a failing or unfinished job as passing, absent or irrelevant, even when the failure comes from the base branch.
- Format changed Kotlin with `ktlint --format`. Documentation-only edits need link checks and `git diff --check`, not an app rebuild.
- Live YouTube tests are opt-in and never run in CI. Ask for device or emulator testing when backend checks are insufficient.
- Review the final diff for unrelated changes, debug code and secrets. Report actual changes, commands, results and unverified behavior. Never invent verification.

## PRs and commits

- Use Conventional Commits for commits and PR titles, such as `fix(player): preserve queue position`. Name new branches `<type>/<short-kebab-case-description>`.
- Keep PR bodies to a few factual sentences without lists. Describe the actual change; omit filler and invented claims.
- Every PR body must contain a visible `AI usage:` line naming all AI models used to author or modify its code or documentation, including follow-up edits. Include model versions when known; tool names such as Codex or Cursor alone are insufficient. Do not guess model identities. If no AI authored any changes, write `AI usage: No AI was used.`
- Do not approve or merge a PR with a missing or incomplete AI disclosure; ask the author to add it to the PR body. The PR disclosure workflow comments on missing declarations; reviewers must still check that the declared models are specific and accurate.
- Reference a fixed issue in the PR body with `fixes: #<issue>` or `resolves: #<issue>`. Use `related to: #<issue>` when it is not resolved.
- Keep issue references in the PR body, not the commit message. Only when pushing without a PR, put the reference in the commit message using the same keywords.


## K-tune (Metrolist-kosher) — מצב הפרויקט

עודכן: 2026-12-03. ריפו: `super-atar/k-tune` (פורק של Metrolist, לקוח YouTube Music ב-Kotlin Multiplatform). שם האפליקציה: **K-tune**, גרסה **0.8.0-beta** (בטא ציבורית מתוכננת). האפליקציה מנגנת רק זמרים מאושרים.

### ארכיטקטורה שחשוב להכיר
- **סינון מאושרים**: `shared/.../settings/BlockedContent.kt` (snapshot; `isOutsideApprovedArtists`, `filterHomeItems`, `filterAlbumPage`, `filterSongs`). עובד לפי מזהה ערוץ כשקיים, אחרת לפי שם.
- **רשימות מרוחקות** בריפו `super-atar/List-of-Approved-Singers`: `approved-artists.txt` (חרדים בלבד), `approved-artists-dati.txt` (דתיים בלבד, בלי חפיפה עם הקובץ הראשון), `blocked-songs.txt` (שירים חסומים). נטענות מחדש כל 10 דקות דרך `ApprovedArtistsRemote`.
- **קהל (חרדים/דתיים)**: הגדרה `approvedAudience` (`HAREDI` / `BOTH`). ריק = כמו חרדים בלבד. הבחירה חד-פעמית וסופית, בלוח "זמרים מאושרים" בהגדרות (`ApprovedArtistsPanel`). קובץ הדתיים נוסף לרשימה רק אם נבחר BOTH. APK ישן מתעלם מהקובץ.
- **דף הבית**: `HomeViewModel`, `HomeShelfBuilder`, `HomeContent` (`HomeGallery`). שורות שהוספנו: "שירים חדשים" (`ApprovedNewSongs`) ו"בשבילך" (`ApprovedForYou`), רק במצב "רק מאושרים".
- **עברית**: קטלוג ייעודי לפורק `values-b+ary/strings.xml` (תג `ary`, "עברית"), מותאם למונחי YouTube Music (69 מונחים נבחרים).

### מה כבר ב-main
- עברית מלוטשת + מונחי YTM, תיקוני מני ("מראה", "ערכת נושא", "טוקן").
- בדיקות עדכון של Metrolist המקורי כבויות.
- גרסה 0.8.0-beta, שם K-tune.
- מאיר בנאי חסום לגמרי (בריפו הרשימות).
- תיקון אלבום עם שירים חסרים (`filterAlbumPage`: שירים של אלבום מאושר נשארים).
- תיקון שורות ריקות בדף הבית (גובה `HomeGallery` לפי `visibleRows`).
- פיצול חרדים/דתיים (קוד ב-main, קובץ `approved-artists-dati.txt` בריפו הרשימות).
- לשונית "יוטיוב" בחיפוש (אחרי "הכל", בלי ערוצי Topic), וערוצים רשמיים ברשימה (323 נוספו ב-`approved-artists.txt`). הלוח "זמרים מאושרים" מציג כל זמר פעם אחת.
- פודקאסטים מאושרים: קובץ `approved-podcasts.txt` בריפו הרשימות (מזהה ערוץ ושם, 12 ערוצים). נטען ב-`ApprovedArtistsRemote.refreshApprovedPodcasts`, נשמר ב-`remoteApprovedPodcastsJson`, ומיוצג ב-`BlockedContent.approvedPodcasts()`. המזהים נחשבים מאושרים לסינון (שירים, ערוצים, פרקים) לכל קהל, ולא מופיעים ברשימת הזמרים. הלשונית "פודקאסטים" בספרייה מציגה רק אותם ולא את הפודקאסטים השמורים בחשבון (`filterForLibrary`), ולחיצה פותחת את עמוד הערוץ (`routeForMobileItem`, מזהה שמתחיל ב-UC). שירים מהערוצים האלה מתנגנים כשמע בלבד (`isApprovedPodcastSong`, `toAndroidContentHints`, `loadMusicVideoCanvas`). אין תמונות ממוזערות עדיין. רק אנדרואיד נבדק בבנייה.
- צ'יפ "פודקאסטים" בדף הבית הוא צ'יפ משלנו (`ApprovedPodcastsHome.withOwnChip`, נקרא מ-`homeChipsForSelection`; מזהה `FEmusic_podcasts_approved`): כל צ'יפ פודקאסטים של יוטיוב (לפי מזהה או לפי הכותרת) נמחק, וטעינת הצ'יפ לא פונה ליוטיוב. התוכן נבנה מקומית ומיוטיוב הרגיל, לא מיוטיוב מיוזיק: שורות "הושמעו לאחרונה", "פרקים חדשים" (3 סרטונים אחרונים לכל ערוץ מ-`YouTubeRepository.getYoutubeChannelVideos`) והערוצים, בלי תמונות (`ApprovedPodcastsHome.load`, נקרא מ-`HomeViewModel` כש-`browseId.isPodcastBrowseId()`): שורה "הושמעו לאחרונה" (היסטוריה של שירים מערוצי פודקאסט מאושרים) ומתחתיה שורת הערוצים המאושרים. אין יותר "סדרות מומלצות" של יוטיוב. לא נבדק במכשיר.
- עמוד ערוץ של פודקאסט מאושר טוען את כל הסרטונים מיוטיוב הרגיל (`YouTubeRepository.moreChannelVideos`, עד 10 עמודי המשך אחרי הראשון), ערוצים אחרים נשארים עם העמוד הראשון. לא נבדק במכשיר.
- בלי תמונות בפודקאסטים בכל האפליקציה: מסנני התוכן ב-`BlockedContent` מסמנים את התמונה של כל שיר, פרק, פודקאסט וערוץ של ערוץ פודקאסט מאושר ב-`PodcastImages`, ו-`PodcastImageInterceptor` (מחובר ב-`AppImageLoader` של אנדרואיד בלבד) מסרב לטעון תמונות מסומנות. לא מכסה את התראת המדיה ומסך הנעילה (`mediaArtworkUri`), ולא את שולחן העבודה ו-iOS. לא נבדק במכשיר.
- במקום תמונה חסומה של פודקאסט מוצג סמל מיקרופון: `AsyncImage` המשותף בודק `PodcastImages.isMarked(url)` ומצייר `PodcastMicrophone` (רקע surfaceContainerHigh ו-`MetrolistIcons.Rounded.Mic`) בלי לטעון כלום. לא מכסה את התראת המדיה ומסך הנעילה. לא נבדק במכשיר.
- "הצע זמר" (`SuggestArtistPanel`, בעמוד "זמרים מאושרים"): כפתור לטופס גוגל וכפתור ל-Issue בגיטהאב של k-tune. קישור הטופס נקרא מ-`suggest-form-url.txt` בריפו הרשימות (רק קישור forms.gle או docs.google.com/forms); בלי הקובץ מוצג רק כפתור גיטהאב. הצעות אף פעם לא מתווספות אוטומטית.

### סנכרון עם Metrolist המקורי (ענף chore/sync-upstream-2, ממוזג ל-main בגרסה 0.9.44)
- מוזג upstream/main (כ-1460 קומיטים, 51 קבצים בקונפליקט) לענף נפרד. בנייה debug ירוקה (כולל בדיקות היחידה), אבל לא נבדק במכשיר ולא נבנו שולחן עבודה ו-iOS.
- נשמרו: מיתוג K-tune, סינון מאושרים (`BlockedContent`), פודקאסטים בלי תמונות (מיקרופון ב-`AsyncImage`), בלי Wrapped, בלי Listen Together בדף האינטגרציות, עברית ב-`values-b+ary` בלבד.
- שינויים מ-upstream שחשוב להכיר: flavors `standard`/`foss` (משימות `assembleStandardDebug` ודומיהן), `innerTubeXVersion` הוא hash של קומיט, חיפוש משתמש ב-`SearchContinuation`, וכל `Res.string` חדש דורש import מפורש.
- בדיקות של upstream שמניחות שירים בלי זמר מכבות את הסינון עם `BlockedContent.approvedOnlyEnforced = false`.
- לפני מיזוג ל-main: לבדוק במכשיר שהסינון למאושרים עובד, שהעברית וה-RTL תקינים, ושמיקרופון הפודקאסטים מוצג.

### בעבודה
- הכול כבר ב-main: שורת "שירים חדשים" (עוקבים והאזנה קודם, השלמה אקראית), שורת "בשבילך" (רדיו לפי השירים המושמעים ב-90 יום, מסונן למאושרים) והגדרות שטוחות. הקוד עוד לא נבדק במכשיר.
- בנייה סופית אחת של main רצה ונשלחת למני כקישור ישיר ל-APK.

### החלטות פתוחות
- **applicationId**: כיום `com.metrolist.music` (בדיבאג `.debug`). לפרסום ציבורי כנראה צריך מזהה חדש (התקנה נפרדת).
- **חתימה**: workflow ה-release צריך סודות KEYSTORE, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD. אי אפשר לקרוא או להגדיר אותם מכאן. אפשר ליצור keystore ולהדריך את מני.
- **פיצול חרדים/דתיים**: ההקצאה הראשונית (111 דתיים) היא ניחוש. מני יכול להזיז שמות בקובץ הדתיים.
- **ניסוחים**: "תוכן בוטה" מול "תוכן לא מתאים", "קליפ" מול "סרטון מוזיקה", מחרוזת stands_with_palestine.
- **אימות במכשיר**: עברית כברירת מחדל, RTL, תאריכים, ריבוי, עמודי סינגלים, שהשורה של Tuna נעלמה, שטעינה אוטומטית של שירים נשארת במאושרים, ושהאלבום "חום ואהבה" שלם (אם לא, צריך קישור או מזהה UC של הזמר).
- **רעיון עתידי**: רדיו אוטומטי אחרי סוף התור לפי הטעם של מני (רמה 2), בענף נפרד.

### נושאים שהוחלט להפסיק
- חסימת אינטרנט בהצטרפות לקבוצה ("שכח מזה").

### כלי עבודה ומגבלות
- בנייה: `gh workflow run build-android.yml --repo super-atar/k-tune --ref <branch> -f variant=debug`. גרסה ל-Android: versionCode קבוע 155, versionName מ-`gradle.properties`.
- קומפילציה מקומית לא אפשרית, רק ב-CI. `gh` GraphQL חסום (להשתמש ב-REST). תוסף Chrome לא נגיש.
- שמות זמרים: מחרוזות עבריות ב-`values-b+ary` בלבד, עם `'` רגיל.
