# FYP: For Your Period

> **Copyright (c) 2026 coDey1410. All rights reserved.**
> This code is public to read. It is not open source. You may not copy, reuse, build, modify or publish it,
> in any app store or anywhere else, without written permission. See [LICENSE](LICENSE).

A private, local-first cycle and wellness app for Android. No account, no ads, no analytics.
Everything is stored in an encrypted database on the phone.

## Build and run

For the owner and people with written permission.

Needs JDK 17 and the Android SDK (platform 36). Set `sdk.dir` in `local.properties`.

    ./gradlew :app:installDebug          # install on a connected phone
    ./gradlew testDebugUnitTest          # all unit and screenshot tests
    ./gradlew :app:assembleRelease       # optimised APK, signed with the debug key

`tools/gw` is the same wrapper with a lock, for when several people or agents build at once.

## Layout

| Module | What it holds |
|---|---|
| `core` | Cycle engine (pure Kotlin), encrypted Room database, design system, navigation contract |
| `feature/today` | Cycle orb, daily cards, calendar |
| `feature/log` | Quick log, detailed log, test strip reader |
| `feature/modes` | Life stages, pregnancy tools, fertility chart |
| `feature/care` | Pain relief, heat timer, food ideas, meal log |
| `feature/move` | Animated avatar, routines, workout player, Health Connect |
| `feature/insights` | Patterns, charts, doctor's PDF report, offline library |
| `feature/profile` | Onboarding, app lock, backup, reminders, partner snapshot, widgets |
| `app` | Navigation shell and launcher identities |
| `testkit` | Screenshot tests with seeded data (PNGs land in `snapshots/`) |

`docs/SPEC.md` is the product brief. `docs/CONTRACT.md` is how to build, style and test.

## Privacy model

- SQLCipher database. Its random 256-bit key is wrapped by the Android Keystore; erasing the key makes the data unreadable.
- The PIN is a gate in the interface. It is not what encrypts the data.
- Backups and partner snapshots are files encrypted with a passphrase (Argon2id, AES-256-GCM). There is no server.
- The only network request is the optional Open Food Facts lookup, off by default. It sends a barcode.

## Where it differs from the brief

- The avatar is drawn in code instead of Rive, Lottie or video.
- The strip reader is plain Kotlin instead of OpenCV.
- Partner sharing is a snapshot file or code, not a live link, because there is no server.
- "Ask" searches the offline library. There is no AI service.
- Barcode reading uses ZXing, because ML Kit reports usage to Google.

## Before publishing

- **Have a clinician review the health content**: library, food, exercise, pregnancy and reminder text. It is labelled as unreviewed in the app.
- Try the strip reader on real strips. It has only been tested on synthetic images.
- Replace the debug signing key with your own upload key.
- In Play Console, declare the `specialUse` (heat timer) and `health` (workout) foreground services, and Health Connect access.
- Publish a privacy policy.

Fonts: Fraunces and Plus Jakarta Sans, under the SIL Open Font License (`docs/licenses`).

## Licence

Proprietary, all rights reserved: [LICENSE](LICENSE). Fonts and libraries by others keep their own licences: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
