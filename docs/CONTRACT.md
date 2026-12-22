# Working in this repo

Native Android, Kotlin + Compose, modular. `docs/SPEC.md` is the product brief. This file is how we build it.

- `:core` data (encrypted Room, `FypRepository`), pure cycle engine, design system, navigation contract.
- `:feature:*` one module per area. Features depend on `:core` only, never on each other.
- `:app` navigation shell, launcher identities. `:testkit` screenshot tests with seeded data.

## Rules
1. A feature change stays in its module. Its public composable signatures are fixed; `:app` calls them.
   If `:core` truly lacks something, prefer solving it locally.
2. Get dependencies from `LocalGraph.current` (`.repo`, `.scope`); outside Compose, `AppGraph.get(context)` (off the main thread).
   Navigate with `LocalNavigator.current.go(Dest.X)`.
3. Structure: pure logic (no Android imports, unit-tested) -> small state holder or ViewModel -> stateless composables.
   Derive UI from repo flows (`collectAsStateWithLifecycle`). "Today" is always `repo.today()` or `snapshot.today`, never `LocalDate.now()`.
4. Never write whole rows for a day. Use `repo.updateLog(date) { it.copy(...) }` and `updateNutrition`.
5. Look: `Fyp.colors`, `Type`, `Page`, `SoftCard`, `Pill`, `PillButton`, `Segmented`, `Notice`, `PainSlider`, `Counter`, `Motion.soft()`.
   No raw hex colours, no default Material look. `phase.accent` is decorative; for text use `phase.ink`.
   Compose, not lists of identical boxes: vary scale, use serif headings and generous space. One primary button per view.
   Animations are 400-600ms and must respect `LocalReduceMotion`. Test at 411dp wide; survive 1.3x font scale. Touch targets 48dp.
6. Voice: warm, brief, lower-case friendly, never preachy, no emoji, no exclamation marks. Plain words over jargon.
   Empty states say what will appear and how to get there.
7. Medical honesty: estimates are called estimates. No diagnosis, no contraceptive claims, no invented statistics.
   Say "worth mentioning to your doctor", not "you have". Content is NOT clinician-reviewed yet: never claim that it is.
8. Privacy: no analytics, no network except Open Food Facts lookup when `settings.foodLookupEnabled`. Never log health data to logcat.
   Notifications use discreet copy with no health words. `LifeStage.TEEN` hides fertility and intimacy content (`stage.showsFertility`).
9. Never fake a feature. If something cannot work, leave it out and report it.

## Building and testing
Always through `tools/gw` (serialises builds; may wait for its turn). `-q` means silence is success.

    tools/gw :feature:today:testDebugUnitTest
    tools/gw :feature:today:testDebugUnitTest --tests '*CalendarTest*'

UI tests extend `app.fyp.testkit.SnapTest`: `snap("name", dark = true) { TodayScreen() }` writes `snapshots/<module>/name-dark.png`.
Open the PNG and judge it critically. For content below the fold, scroll first or `@Config(qualifiers = "w411dp-h1800dp-420dpi")`.
Robolectric cannot load SQLCipher, the Android Keystore or camera hardware: keep those behind a seam.
Module manifests are merged; declare your own services, receivers and permissions in your module.
