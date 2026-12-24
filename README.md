# Viva, an on-device health app for WHOOP straps (Android)

Viva connects to a WHOOP MG, 5.0, or 4.0 strap over Bluetooth and turns its raw sensor data into Sleep, Recovery,
Strain, and Stress scores. All of the work happens **on your phone**. Viva has no account, no server, and no cloud.
Your data stays on the phone unless you turn on an export yourself.

The project rebuilds the scoring of a commercial wearable from its raw signals. Each score is checked day by day
against the official WHOOP app on the same wrist.

<p align="center">
  <img src="docs/screenshots/home.png" width="19%" alt="Home: sleep, recovery and strain rings, battery and today's activities" />
  <img src="docs/screenshots/sleep.png" width="19%" alt="Last night's sleep: heart rate through the night and time in each stage" />
  <img src="docs/screenshots/health-monitor.png" width="19%" alt="Health Monitor: live heart rate and five vitals against their normal ranges" />
  <img src="docs/screenshots/stress-monitor-and-strain-recovery.png" width="19%" alt="Stress Monitor graph and the weekly Strain and Recovery chart" />
  <img src="docs/screenshots/viva-age.png" width="19%" alt="Viva Age: the age in a glowing orb coloured by the Pace of Aging, with the habits behind it" />
</p>
<p align="center"><sub>Screenshots were taken on different days and during testing, some with sample data, so their numbers don't line up with each other.</sub></p>

## What Viva does

- **Reads the strap itself.** Viva downloads heart rate (once per second), beat-to-beat intervals, motion, skin
  temperature, and the strap's own sleep state. It stores them in a database on the phone.
- **Scores your day.** You get Sleep Performance, sleep need and debt, Recovery, Day Strain, heart-rate zones, and
  Stress. The vitals are HRV, resting heart rate, breathing rate, blood oxygen, skin temperature, and VO₂ max.
- **Counts lifting.** Heart rate misses most of the work in a weights session, so a session saved as weightlifting
  or strength adds strain for its length.
- **Logs activities.** Viva detects walks, runs, workouts, and sauna sessions from heart rate, motion, and skin
  temperature. It can't recognise lifting, so you label those sessions yourself.
- **Estimates a Viva Age.** Nine sleep, activity, and fitness habits are compared with healthy benchmarks to
  estimate how old your body acts. Pace of Aging shows how your last 30 days are moving that age.
- **Looks familiar.** The Home dashboard, detail screens, Health Monitor, Stress Monitor, trends, Sleep Planner with
  a smart alarm, and journal follow the layout of the WHOOP app.

## How close Viva lands to WHOOP

The table shows Viva's average distance from WHOOP's own number for the same night or day.

| Score or vital | Average miss | Compared on |
|---|---|---|
| Day Strain (0 to 21) | 0.40 | 39 days |
| Sleep Performance (0 to 100) | 4.7 points | 19 nights |
| Recovery (0 to 100) | 5.3 points | 18 nights |
| HRV | 1.4 ms | 38 nights |
| Breathing rate | 0.3 per minute | 5 nights |
| Skin temperature | 0.12 °C | 38 nights |

All of these numbers come from **one wearer**, so your results may differ. The weakest score is Recovery. Given
WHOOP's own measurements, Viva's Recovery formula still misses by 3.6 points. The other 1.7 points come from
measuring the night independently.

<p align="center"><img src="docs/formula-comparison.svg" width="90%" alt="How far each Viva score lands from WHOOP, against other formulas" /></p>

Other open formulas start from the numbers WHOOP exports. Viva works out those numbers itself from the strap's raw
signals. [Where Viva stands out](VIVA-FORMULAS.md#where-viva-stands-out) compares the two approaches.

## How the scores were built

[VIVA-FORMULAS.md](VIVA-FORMULAS.md) lists every formula with its constants, a worked example, and its accuracy.
Each formula went through the same four steps:

1. **Collect paired days.** Wear one strap, read it with both apps, and export WHOOP's scores.
2. **Match the inputs first.** A score can only be as close as the HRV, resting heart rate, and sleep times behind it.
3. **Test on days the formula has not seen.** A candidate is judged on its average miss and on how many days it
   misses badly. One good night proves nothing.
4. **Keep only what holds up.** A change that improves one score and worsens another is dropped.

## Tech

- **App:** Kotlin, Jetpack Compose, and Room. Viva runs on Android 8.0 (API 26) and later, and targets API 34.
- **Bluetooth:** an Android GATT client that checks the CRC of every frame and resumes interrupted downloads.
- **Analytics:** pure Kotlin for signal processing, sleep staging, and scoring. The unit tests run without a phone or
  a strap.
- **Build flavors:** `full` connects to a real strap, and `demo` shows sample data.

## Credits and license

Viva is built on **NOOP**, an open-source, offline companion app for WHOOP straps. It also relies on the community
reverse-engineering work credited in [ATTRIBUTION.md](ATTRIBUTION.md). Several scoring formulas adapt published
work, and [VIVA-FORMULAS.md](VIVA-FORMULAS.md) credits each one next to its formula.

Viva is licensed under the **PolyForm Noncommercial License 1.0.0**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Viva is independent and unofficial. It is not affiliated with or endorsed by WHOOP, Inc., and the name "WHOOP" only
identifies the hardware Viva works with. Viva is not a medical device. See [DISCLAIMER.md](DISCLAIMER.md).
