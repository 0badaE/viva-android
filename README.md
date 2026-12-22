# Viva — an on-device health app for WHOOP straps (Android)

Viva reads a WHOOP MG / 5.0 / 4.0 strap directly over Bluetooth and turns its raw sensor streams into
Sleep, Recovery, Strain and Stress, **entirely on the phone**. There's no
account, server or cloud, and nothing leaves the device.

The goal was to rebuild the scoring of a commercial wearable from first principles. That meant decoding the
strap's streams, re-deriving each score, and checking every formula night by night against the official app
on the same wrist.

<p align="center">
  <img src="docs/screenshots/home.png" width="19%" alt="Home: sleep, recovery and strain rings, battery and today's activities" />
  <img src="docs/screenshots/sleep.png" width="19%" alt="Last night's sleep: heart rate through the night and time in each stage" />
  <img src="docs/screenshots/health-monitor.png" width="19%" alt="Health Monitor: live heart rate and five vitals against their normal ranges" />
  <img src="docs/screenshots/stress-monitor-and-strain-recovery.png" width="19%" alt="Stress Monitor graph and the weekly Strain and Recovery chart" />
  <img src="docs/screenshots/viva-age.png" width="19%" alt="Viva Age: the age in a glowing orb coloured by the Pace of Aging, with the habits behind it" />
</p>
<p align="center"><sub>Screenshots were taken on different days and during testing, some with sample data, so their numbers don't line up with each other.</sub></p>

## What it does

- **Reads the strap itself.** 1 Hz heart rate, beat-to-beat RR intervals, motion, skin temperature and the
  strap's own sleep state, offloaded over BLE and stored in an on-device SQLite (Room) database.
- **Scores like the reference app.** Sleep Performance, sleep need and debt, Recovery, Day Strain, heart-rate
  zones, Stress (0–3), HRV, resting HR, breathing rate, SpO2, skin temperature and VO2 max.
- **Shows a Viva Age.** Nine habits (sleep, activity and fitness) are weighed against healthy benchmarks to
  estimate how old your body acts, and Pace of Aging shows how fast your last 30 days are moving it.
- **Logs activities automatically.** Walks, runs, workouts and sauna are detected from heart rate, motion
  and skin temperature.
- **Has a WHOOP-style interface.** Home dashboard, pillar detail screens, Health Monitor, Stress Monitor,
  trend views, Sleep Planner with a smart alarm, and a journal with behavior insights.

## How the scores were built

Every formula, its constants and how close it lands to the official app are in
**[VIVA-FORMULAS.md](VIVA-FORMULAS.md)**. The approach:

1. **Collect paired nights.** Wear one strap, read it with both apps, and export the official scores.
2. **Find each input first.** HRV, resting HR, time asleep, sleep need and consistency are matched one at a
   time, since a score can only be as close as its inputs.
3. **Test formulas on held-out nights.** Candidates (several open-source re-derivations included) are judged
   by leave-one-out error and by how many nights miss by 8+ points, not by a single good night.
4. **Keep only what holds up.** A change that improves one score but worsens another isn't kept.
  

Current state on one wearer: Sleep Performance within ~2–4 points on typical nights, Day Strain within 0.74,
HRV within ~1.3 ms, breathing rate within 0.3/min. Recovery is ~5 points off. Even the official app's own
inputs can't get closer with any formula tested, which is written up as an open problem.

<p align="center"><img src="docs/formula-comparison.svg" width="90%" alt="How far each Viva score lands from WHOOP, against other formulas" /></p>

**Where it stands out:** the open formulas it builds on are fitted on WHOOP's own exported numbers. Viva
measures those numbers itself from the strap's raw signals (HRV within 1.3 ms, breathing within 0.3/min,
skin temperature within 0.12 °C) and still lands within 0.3 points of the formulas' own best on recovery.
Details in [Where Viva stands out](VIVA-FORMULAS.md#where-viva-stands-out).

## Tech

- **Kotlin, Jetpack Compose, Room**, Android 8.0+ (API 26), targets API 34
- **BLE**: Android GATT client, CRC-checked frames, historical offload with resume
- **Analytics**: pure Kotlin (signal processing, sleep staging, spectral breathing rate), covered by JVM
  unit tests that run without a phone or strap
- Two build flavors: `full` (real strap) and `demo` (seeded sample data)

Build instructions: **[BUILDING.md](BUILDING.md)**.

## Credits and license

Viva is built on **NOOP**, an open-source, offline companion app for WHOOP straps, and on the community
reverse-engineering work credited in [ATTRIBUTION.md](ATTRIBUTION.md). Several scoring formulas adapt
published re-derivations (credited inline in [VIVA-FORMULAS.md](VIVA-FORMULAS.md)).

Licensed under the **PolyForm Noncommercial License 1.0.0**: see [LICENSE](LICENSE) and [NOTICE](NOTICE).

Independent and unofficial: not affiliated with or endorsed by WHOOP, Inc. "WHOOP" only identifies the
hardware it works with. Not a medical device. See [DISCLAIMER.md](DISCLAIMER.md).
