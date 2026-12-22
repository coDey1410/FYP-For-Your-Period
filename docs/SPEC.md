# ---

**Master Build Prompt: Soothing, Privacy-First Women's Cycle & Wellness App**

## **1\. Role & Product Vision**

Act as a Principal Mobile Product Designer and Senior Mobile Systems Architect. Build a **local-first, zero-knowledge, all-in-one period tracker and daily cycle-care app** designed for Gen Z and modern women.  
The app must solve three core goals simultaneously:

> 1. **Clinical-Grade Adaptability:** Accurate period and ovulation tracking that works seamlessly for both regular and irregular cycles (PCOS, endometriosis, PMDD, perimenopause) using manual date logs alone—with optional wearables and biomarkers.  
> 2. **Active Daily Care:** Goes beyond passive calendar dates by offering instant pain-relief tools, cycle-synced food suggestions and lightweight meal/trigger tracking, and guided exercise sessions featuring a looping animated avatar with live time capture and session recording.  
> 3. **Absolute Privacy & Zero-Bloat Architecture:** 100% functional offline with no mandatory account creation, encrypted local storage, zero ad-tech SDKs, and near-zero backend operating cost.

## ---

**2\. Aesthetic Direction, Mood & Soothing Color System**

### **Visual Philosophy: *"Warm Botanical Calm & Soft Editorial Wellness"***

Reject stereotypical neon pink, harsh clinical white, childish florals, and cluttered dashboards. The UI must feel like a **warm cup of herbal tea, soft linen sheets, and a calm candlelit room**—immediately lowering visual stress, especially when the user is dealing with cramps, migraines, or PMS fatigue.

> * **Surface Feel:** Generous negative space, soft diffused ambient aura gradients (blurred organic blobs behind the cycle ring), subtle frosted glass cards (8–12% opacity fills with hairline borders), and pillowy corner radii (24dp–28dp for cards, full pills for buttons and bottom nav).  
> * **Motion & Pacing:** Slow, organic easing curves (400–600ms transitions), gentle breathing pulse animations on the cycle orb, and subtle soft haptics on log confirmation. Never use jarring flashes, loud reds, or aggressive alert badges.  
> * **Copywriting Tone:** Warm, calm, modern, and non-judgmental—like a grounded best friend who happens to know clinical science. Use gentle, concise phrasing (e.g., *"day 2 · slow it down today"*, *"cramps hitting hard? try a 5-min melt"*). Never sound robotic, preachy, or patronizing.

### **Core Color Palette (Light & Low-Glare Dark Mode)**

Design **both** modes with equal care, ensuring Dark Mode ("Dusk & Heating Pad") is genuinely soothing for late-night cramp and migraine sessions (warm deep charcoal-plum, never harsh \#000000 pure black).

| Token | Light Mode ("Warm Linen") | Dark Mode ("Dusk Plum") | Usage |
| :---- | :---- | :---- | :---- |
| **Canvas Background** | \#FAF7F2 (Warm Oat Cream) | \#171419 (Deep Dusk Plum) | Main app background |
| **Elevated Card Surface** | \#FFFFFF (at 82% opacity) | \#221E26 (Soft Twilight) | Bento cards, bottom sheets |
| **Secondary Surface / Input** | \#F2ECE4 (Almond Mist) | \#2C2632 (Muted Fig) | Quick-log chips, search bars |
| **Primary Text** | \#2B2523 (Warm Espresso) | \#F4EFEA (Soft Ivory) | Headings, primary data |
| **Secondary Text** | \#7A706B (Muted Taupe) | \#A89EA6 (Dusty Mauve Gray) | Subtitles, timestamps, hints |
| **Hairline Border** | \#E8E0D6 (Sandstone) | \#352E3B (Plum Slate) | Subtle card dividers |
| **Soft Alert / Heavy Flow** | \#C96A63 (Muted Terracotta Rose) | \#D9827B (Warm Coral Clay) | Period days, pain indicators (never harsh neon red) |

### **Phase-Adaptive Ambient Accents**

Subtly shift the home-screen aura gradient, cycle ring glow, and accent pills to reflect the user's current cycle phase:

| Cycle Phase | Primary Accent | Soft Aura Tint | Emotional Vibe |
| :---- | :---- | :---- | :---- |
| **Menstrual** | \#C87D72 (Dusty Terracotta Clay) | \#F4E1DC / \#382224 | Grounding, warm, cozy, restorative |
| **Follicular** | \#7FA38B (Soft Matcha Sage) | \#E2EFE6 / \#1E2E26 | Fresh, airy, renewing energy |
| **Ovulatory** | \#D99B66 (Warm Honey Apricot) | \#F9EBDC / \#36281C | Soft golden glow, confident, vibrant |
| **Luteal (PMS)** | \#9B8BB4 (Muted Wisteria Lavender) | \#EBE6F4 / \#282236 | Protective, calming, winding down |

*Include user-selectable themes in Settings:* **Botanical Warm (Default)**, **Matcha & Cloud**, **Dusk Lavender**, and **Minimal Monochrome**.

### **Typography System**

> * **Display / Editorial Headings:** Fraunces or Instrument Serif (soft, warm serif for cycle day headers, greeting lines, and phase titles—gives modern Gen Z editorial warmth).  
> * **UI / Body / Data:** Plus Jakarta Sans or DM Sans (crisp geometric sans-serif with tabular numerals for countdowns, BBT charts, and workout timers).

## ---

**3\. Core Functional Modules & Exact Requirements**

### **Module A: Adaptive Cycle Engine & Predictions (Zero Hardware Required)**

> * **First-Month Onboarding:** Ask only for **Last Period Start Date** and **Typical Cycle Length** (default to 28 days if unsure). Compute initial prediction as LastStartDate \+ TypicalCycleLength.  
> * **Adaptive Returning-User Math:** Once 2 or more periods are logged, compute actual cycle lengths (Day 1 to Day 1\) using a **weighted moving average** over the last 3 to 6 cycles (weighing recent cycles higher).  
> * **Irregularity & Outlier Handling:** Allow users to mark atypical cycles (stress, travel, illness, emergency contraception) so extreme outliers are excluded from the forecast average. Calculate cycle variance (standard deviation) to display a realistic **confidence window** (e.g., *"Expected Jan 3 · Jan 2–5"*).  
> * **Luteal-Phase Lock (Optional Boost):** If ovulation is confirmed via LH strip, BBT shift, or fertility signs, anchor the next period forecast to OvulationDate \+ UserAvgLutealLength (typically 12–14 days).  
> * **Dynamic 4-Phase Dashboard:** Hero glowing cycle orb showing current cycle day, phase name, days until next period, a clean estimated hormone curve (estrogen, progesterone, LH, FSH), and a 12-month scrollable planning calendar.  
> * **No-Bleeding Mode:** Option for users on hormonal IUDs, continuous birth control, postpartum, or amenorrhea to track cyclical symptoms without requiring bleeding logs.

### **Module B: Two-Tier Daily Logging (Under 5 Seconds)**

> * **Tier 1 (Quick-Log Floating Sheet):** Instant one-tap pills for Period Start/End, Flow Intensity (spotting, light, medium, heavy, super heavy), Top Pain Level (1–10 slider), Primary Mood, and Daily Water/Nutrient checks.  
> * **Tier 2 (Expandable Clinical Drawers):**  
  * **Bleeding Metrics:** Blood color, clot size/presence, and pad/tampon/cup/disc change count.  
  * **Pain & Physical Symptoms:** Body-location tags (pelvis, lower back, head/migraine, breasts, GI/bloating, joints, acne, fatigue).  
  * **Mood & Mind:** Anxiety, irritability, brain fog, sensitivity, focus, motivation, energy, libido.  
  * **Fertility Biomarkers:** Manual BBT entry (to 0.01°C / 0.02°F) with automated coverline chart, cervical fluid (dry, sticky, creamy, watery, egg-white), and **CameraX/OpenCV LH & hCG test strip scanner** calculating test-to-control line intensity ratios.  
  * **Condition Presets & Journal:** Toggleable symptom packs for **PCOS, Endometriosis, PMDD, Adenomyosis, and Fibroids**, plus unlimited custom tags and free-form encrypted notes.

### **Module C: Adaptive Life-Stage Modes**

Allow seamless switching that restructures dashboard widgets, tone, notifications, and predictions:

> 1. **Cycle & Wellness (Default):** Period/PMS forecasts, pain prep, lifestyle syncing.  
> 2. **Trying to Conceive (TTC):** Conception probability indicator, fertile countdown, BBT \+ LH overlays, Two-Week Wait tracking.  
> 3. **Fertility Awareness (FAM):** Symptothermal chart view (with prominent non-contraceptive medical disclaimer).  
> 4. **Pregnancy Mode:** Pauses period alerts; unlocks week-by-week timeline, kick counter, contraction timer, weight/symptom logs, and postpartum handoff.  
> 5. **Perimenopause & Menopause:** Adapts to skipped/erratic cycles, tracks hot flashes, night sweats, sleep disruption, and 12-month amenorrhea countdown.  
> 6. **Teen / First Period:** Simplified, friendly cycle literacy UI with adult fertility/intimacy modules hidden.

### **Module D: Instant Pain-Relief Toolkit & Effectiveness Tracking**

> * **Smart Trigger:** When a user logs moderate-to-severe cramps, lower-back pain, or migraines (severity 4 or higher), surface a soothing **"Need relief right now?"** card directly on the home screen.  
> * **Built-In Relief Utilities:**  
  * **Breathing Pacer:** Full-screen expanding soft aura circle for diaphragmatic 4-4-6 belly breathing with gentle haptic ticks.  
  * **Heating-Pad Session Timer:** 15/20/30-minute countdown with gentle background reminder so users don't overheat skin.  
  * **Self-Massage & Rest Cards:** Short 60–90 second illustrated guides for gentle abdominal massage and restorative postures (Supported Savasana, elevated legs).  
> * **Effectiveness Feedback Loop:** After any relief or stretch session, prompt a 1-tap check-in (*"How's the pain now?"*) logging pain\_before and pain\_after (1–10). Surface what works best for that user in future cycles.

### **Module E: Cycle-Synced Nutrition ("What to Eat") & Food Tracking**

> * **Phase-Aware Daily Food Cards:** Automatically update suggestions by phase:  
  * *Menstrual:* Iron \+ Vitamin C pairings (spinach, lentils, citrus, berries), magnesium (pumpkin seeds, nuts), omega-3s (flaxseed, walnuts, salmon), warm herbal teas.  
  * *Follicular:* Lean proteins, cruciferous vegetables, complex carbs, fermented gut-friendly foods.  
  * *Ovulatory:* High-fiber veggies, whole grains, healthy fats (avocado, seeds), extra hydration.  
  * *Luteal (PMS):* Complex carbs (sweet potato, oats), calcium, Vitamin D, magnesium snacks (dark chocolate, nuts), gentle nudges to ease up on excess salt, sugar, and caffeine.  
> * **Two-Layer Food Tracking (Zero Diet-Culture Stress):**  
  * **Default 5-Second Daily Checklist:** Tactile tap counters for hydration glasses, phase nutrient hits (Iron, Magnesium, Omega-3, Protein, Fiber), and potential symptom triggers (Caffeine, High Salt, High Sugar, Alcohol). Feed these into the correlation engine.  
  * **Optional Meal & Barcode Log:** Lightweight meal logger with optional packaged-food lookup via the free **Open Food Facts API**, stored strictly locally.

### **Module F: Phase-Matched Exercises & Avatar Video Player with Time Capture**

> * **Curated Exercise Routines:** Organized by cycle phase and symptom goal:  
  * *Cramp & Back Melt (Menstrual):* Cat-Cow, Wide-Legged Child's Pose, Cobra, Seated Forward Fold, Happy Baby, Supine Spinal Twist, Glute Bridge, Legs Up the Wall.  
  * *Energy & Strength (Follicular / Ovulatory):* Low-impact cardio, brisk walks, Pilates flow, full-body strength.  
  * *Gentle Wind-Down (Luteal):* Restorative yoga, mobility, pelvic floor relaxation.  
> * **Lightweight Looping Avatar Player:**  
  * Render a clean, soothing stylized avatar (minimalist 3D character exported as seamless 5–10s compressed WebM/MP4 loops via Blender/Mixamo, OR crisp 2D vector animation via Rive/Lottie) on a calm phase-tinted stage.  
  * Overlay exercise titles, breathing cues, and timers natively in UI text (never burned into the video) for multi-language support and razor-sharp rendering.  
> * **Live Time Capture & Session Recording:**  
  * Guided player tracks active hold/interval countdowns (e.g., 00:45 active → 00:10 transition), total elapsed active time, pause/resume/skip state, and voice/haptic cues so users can stay on their mat without staring at the screen.  
  * Persist execution via a background/foreground timer service so screen-off never loses progress.  
  * Record every finished session locally with timestamp, cycle\_day, cycle\_phase, routine\_id, total\_duration\_seconds, exercises\_completed, pain\_before, and pain\_after.  
  * Write completed workouts back to **Android Health Connect** (ExerciseSessionRecord) or **Apple HealthKit** (HKWorkout).

### **Module G: Correlations, Clinical Reports & Care Ecosystem**

> * **Automated Correlation Engine:** On-device pattern finder surfacing plain-language insights (e.g., *"Cramps dropped from 7/10 to 3/10 after your 10-min Menstrual Melt stretch"* or *"Bloating eased when you cut salty snacks 3 days pre-period"*).  
> * **Red-Flag Anomaly Guardrails:** Quietly note persistent clinical outliers (cycles consistently under 21 or over 35 days, bleeding over 7 days, severe unrelieved pain, frequent mid-cycle bleeding) with a calm prompt to share with an OB-GYN.  
> * **One-Tap OB-GYN PDF Export:** Generate a clean, printable 3-, 6-, or 12-month medical summary PDF locally (cycle averages/variance, flow volume, pain heatmap, BBT curves, active meds, flagged anomalies).  
> * **Multi-Cycle Overlay Charts:** Stack the last 3–6 cycles vertically to compare recurring symptom timing.  
> * **Medication, Contraception & Safety Reminders:** Schedules for pills (with missed-dose medically vetted guide), patch, ring, injection, IUD/implant renewal dates, **tampon/menstrual cup change timers** (TSS safety), supplement reminders, and pre-period supply restock alerts.  
> * **Partner / Caregiver View:** Optional encrypted invite link with granular privacy toggles (share predicted dates and high-level *"Low Energy / Cramp Day"* empathy cues while keeping journals, flow, and intimacy private).  
> * **Offline Clinician-Reviewed Encyclopedia & Opt-In Private AI Q\&A:** Bundled local Markdown/JSON library \+ optional rate-limited privacy-preserving AI Q\&A using anonymized cycle summaries.  
> * **Home-Screen & Lock-Screen Widgets:** Minimal cycle orb countdown and 1-tap quick-log widget.

### **Module H: Zero-Knowledge Privacy & Security Architecture**

> * **100% Local-First Default:** Works completely offline without creating an account or entering an email.  
> * **Encrypted Storage & Sync:** Encrypt local database using **SQLCipher**. Make cloud sync strictly opt-in using **client-side zero-knowledge E2E encryption** (Libsodium XChaCha20-Poly1305 / AES-256-GCM with Argon2id passphrase/recovery key derivation) so servers only ever store unreadable ciphertext.  
> * **Discreet Protection:** Biometric (Face ID / Fingerprint) and PIN lock, selectable neutral app icons and app names (e.g., *"Linen"*, *"Aura"*, *"Daily"*), and discreet lock-screen notifications (*"Your evening check-in is ready"*).  
> * **Full Ownership:** One-tap JSON/CSV export and one-tap cryptographic *"Delete Everything"* wipe. Zero ad-tech SDKs or third-party behavioral trackers.

## ---

**4\. Navigation & Screen Architecture**

Use a floating translucent pill bottom navigation bar with **4 clean tabs** plus a central soft **Quick-Log (+)** button:

> 1. **Today (Sanctuary):** Phase-tinted ambient aura header, glowing interactive cycle ring, 1-tap period log CTA, daily phase insight card, smart pain-relief shortcut (when pain is logged), and quick food/water checklist.  
> 2. **Calendar:** Calm multi-month scrollable calendar with soft terracotta period pills, misty sage/apricot fertile dots, confidence-range shading, and 1-tap day inspection sheet.  
> 3. **Care (Relief · Eat · Move):** Segmented pill switcher for **Pain Relief Toolkit** (breathing pacer, heat timer), **Eat** (phase food cards \+ daily nutrient/trigger tracker \+ optional meal log), and **Move** (avatar workout library → launches full-screen Guided Avatar Workout Player).  
> 4. **Insights:** Correlation cards, multi-cycle overlay timelines, BBT/hormone charts, red-flag check-ins, and the 1-tap OB-GYN PDF report button.  
> 5. **Profile & Privacy Drawer (Top Avatar Icon):** Life-stage mode switcher, contraception/hygiene reminders, theme & discreet icon picker, Health Connect/HealthKit sync, partner sharing, encryption backup, and data export/wipe.

## ---

**5\. Recommended Tech Stack & Dependencies**

*(Target **Native Android with Kotlin \+ Jetpack Compose \+ Material 3** for the leanest solo build, OR **Flutter** for simultaneous Android \+ iOS—keep all logic cleanly separated in MVVM / Clean Architecture layers.)*

> * **Local Encrypted DB:** Room \+ SQLCipher (Android) or Drift \+ SQLCipher (Flutter).  
> * **Cryptography:** Libsodium (Lazysodium / sodium\_libs) or Google Tink for E2E backup encryption.  
> * **Health OS Sync:** Android Health Connect (androidx.health.connect:connect-client) / Apple HealthKit (or Flutter health). *(Optional V2: standard BLE 0x1809/0x2A1C for BBT thermometers.)*  
> * **Avatar Video & Timers:** Media3 / ExoPlayer (Android) or video\_player / rive (Flutter) \+ cached Cloudflare R2 assets \+ Foreground Service for accurate background workout time capture.  
> * **Strip Scanner (Optional Module):** CameraX \+ OpenCV (line intensity ratio calculation).  
> * **Nutrition Lookup:** Bundled local phase-food JSON \+ optional Open Food Facts REST API.  
> * **PDF Export & Encyclopedia:** Native Android PdfDocument / Flutter pdf \+ bundled offline Markdown articles.  
> * **Background Jobs & Notifications:** WorkManager / local notifications (discreet copy by default).

## ---

**6\. Guardrails & Implementation Order**

> * **Medical Safety:** Clearly state in onboarding, FAM mode, and AI Q\&A that the app is a wellness and tracking tool—not a certified contraceptive device or medical diagnostic tool.  
> * **Build Sequence:** Start by scaffolding the design tokens (Light/Dark \+ 4 Phase themes), local encrypted Room/SQLite schema (Cycles, DailyLogs, NutritionLogs, ReliefSessions, WorkoutSessions), and the pure unit-tested Cycle Prediction Engine before wiring UI screens, the Guided Avatar Workout Player, and Health Connect sync.