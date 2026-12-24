# Viva formulas

Every score the Viva Android app shows, as the formula it runs, with a worked example. Everything is
computed on the phone from the strap's raw streams: 1 Hz heart rate, beat-to-beat RR intervals, motion,
skin temperature and the strap's own sleep state.

**Off by** compares Viva with WHOOP's own number for the same night or day on one wearer (WHOOP MG and
5.0, Oct–Dec 2026), as a mean absolute error. One wearer is a small sample, so treat fitted constants as
provisional.

<p align="center"><img src="docs/formula-comparison.svg" width="100%" alt="How far each Viva score lands from WHOOP, against the same formulas fed WHOOP's own inputs and other open formulas" /></p>

**How to read the chart.** A score can miss WHOOP for two reasons: the **measuring** (what is read from the
strap: HRV, resting heart rate, when sleep began) and the **formula** (the maths that turns those readings
into a score). The two Viva dots split them apart:

- **Viva (blue)** is the whole app, end to end: Viva measures every input itself from the strap's raw
  signals, then scores it. This is the number the app shows.
- **Viva's formulas, fed WHOOP's own data (orange)** is not a rival. It is the same Viva maths handed the
  numbers WHOOP measured: the score Viva would give if its measurements matched WHOOP's exactly.
- **The gap between blue and orange** is the whole cost of measuring independently, without WHOOP's
  private processing: 1.7 points on recovery and 2.5 on sleep performance.
- **The other open formulas** land further from WHOOP. Fed the same data as Viva, wearable5.0 is 5.5 % off on
  sleep performance against Viva's 4.7 %. On strain it is 5.8 % off over 21 days, and Viva is 1.9 % off over 39.
  On recovery the other formulas were handed WHOOP's own data, the easier footing, and still miss by 16.8 % and 20.5 %.

## Where Viva stands out

The open re-derivations of WHOOP's scores ([whoop-formulas](https://github.com/majcheradam/whoop-formulas),
[wearable5.0](https://github.com/LeonardSEO/wearable5.0)) are fitted on **WHOOP's own exported numbers**:
its HRV, resting heart rate, time asleep. Viva uses several of those formulas, so on most of them it does not
beat them; recovery's sleep term is Viva's own refit, 3.6 points off on WHOOP's own inputs where the published
one is 5.3. What Viva adds is **the measurements**: it works out every input itself, from the strap's raw
signals, on the phone, and still lands close to the formulas' own best. Recovery is 5.3 points off WHOOP end to
end, against 3.6 when the same formula is handed WHOOP's own inputs.

The measurement methods Viva developed:

| Measurement | Viva's method | Off WHOOP by | Compared on |
|---|---|---|---|
| HRV | mean RMSSD of the sleep windows, weighted by stage: light 1, deep 1.75, REM 0.3 | **1.4 ms** | 38 nights (RMS) |
| Breathing rate | strongest 9–30 /min rhythm in the beat-to-beat intervals | **0.3 /min** | 5 nights |
| Skin temperature | time-weighted median of the worn, in-sleep readings | **0.12 °C** | 38 nights |
| SpO2 | nightly mean of the strap's blood-oxygen reading | **0.22 %** | 7 nights |
| Auto-logged activities | heart-rate reserve + motion + skin temperature | **21 of 23 caught, 0.4 extra a day** | 23 activities |

---

## Recovery

$$\text{recovery} = \frac{100}{1 + e^{-z}}$$

$$z = 0.852 + 2.96a + 5.13a^2 + 3.87b^2 + 0.513\frac{b}{v} - 1.22\max(b-a,\ 0) - 0.621\ln\frac{v}{0.15} + 0.096q + 0.511\min(q+2,\ 0)$$

- $a$: ln(tonight's HRV ÷ median HRV of the last 7 nights)
- $b$: ln(tonight's HRV ÷ median HRV of the last 30 nights)
- $v$: standard deviation of ln(HRV) over those 30 nights (a jumpy month is trusted less)
- $q$: (minutes asleep ÷ sleep need, at most 1, − 0.85) ÷ 0.1: the night's sleep against its need in steps of
  10 %, costing little down to 65 % of the need and steeply below it
- Needs 10 earlier nights with an HRV

Recovery's sleep input is hours slept against the need, not the sleep performance score: on WHOOP's own data,
bed-time consistency and time awake in bed do not lower recovery.

**Example:** HRV 10 % above both medians, $v$ = 0.15, 7 h asleep against an 8 h need gives **83 %**. The same night
with HRV 10 % *below* both gives **58 %**; with HRV 10 % above but only 4 h 30 min asleep, **69 %**.

Source: the HRV part is [majcheradam/whoop-formulas](https://github.com/majcheradam/whoop-formulas) (MIT); the
sleep part and the constant are fitted by Viva on 35 nights of WHOOP's own data from two accounts.
**Off by** 5.3 over 18 nights with 10 or more earlier nights (4 off by 8 or more), across two accounts; 7.8 over
38 nights counting the first ones, which Viva's own Charge scores until 10 earlier nights exist. Fed WHOOP's own
inputs it is 3.6 off (35 nights, each scored with the constants fitted on the other 34). One point of HRV error
in a hundred moves recovery by about 1.6.

---

## Sleep performance

$$\text{sleep} = \frac{71.0}{1 + e^{-8.35\,(r - 0.449)}} + 0.191c + 0.373f - 33.75$$

- $r$: minutes asleep ÷ sleep need, at most 1
- $c$: sleep consistency in % (80 when unknown)
- $f$: sleep efficiency in % (asleep ÷ in bed)
- Clamped to 0–100

**Example:** 420 minutes asleep against a 480-minute need, 70 % consistency, 92 % efficiency gives **83 %**.

Source: [majcheradam/whoop-formulas](https://github.com/majcheradam/whoop-formulas) (MIT).
**Off by** 1.7 when fed WHOOP's own inputs. On Viva's own inputs the gap is mostly *which stretch counts as the night*.

---

## Sleep need

$$\text{sleep need} = B + \max\!\left(0,\ 1.349\,e^{0.225d} - 1.99\right) + \text{debt} - \text{naps}$$

- Everything is in minutes, except $d$: yesterday's day strain (0–21)
- $B$: the base need. The wearer's own figure when they set one (Settings → Baseline sleep need, e.g. WHOOP's
  "Healthy minimum"); otherwise 456 (7 h 36 min), the average base WHOOP publishes, or 540 (9 h) under 18
- Debt: from the next formula
- Naps: minutes asleep in naps since last night's sleep. Sleep within 15 minutes of the night, before it or
  after waking (including after "End sleep"), is the night running on, not a nap

**Example:** an adult with no figure of their own, day strain 14 and 40 minutes of debt, no naps:
456 + 29.5 + 40 = **526 minutes (8 h 46 min)**.

The strain term matches WHOOP's own published figure: a 15.0 day adds 37 minutes (the formula gives 37.4).

**Off by** 33 minutes on average, median 19 (18 nights, with the wearer's own base). Big misses come from one app
missing a night the other has: two such nights make up half of it.

---

## Sleep debt

$$\text{debt} = \min\!\left(127.8,\ k \cdot (\text{last night's need} - \text{last night's sleep})\right)$$

- $k$ = 9/14 if last night's sleep performance was over 74 %, otherwise 1/2
- 127.8 minutes is WHOOP's exact ceiling (7,668,000 ms)
- A night with no sleep recorded keeps the chain going; a night only an imported history holds counts as recorded

**Example:** last night needed 520 minutes, you slept 440, sleep performance 70 %: ½ × 80 = **40 minutes**.

Sources: [majcheradam/whoop-formulas](https://github.com/majcheradam/whoop-formulas) (k rule),
[LeonardSEO/wearable5.0](https://github.com/LeonardSEO/wearable5.0) (ceiling), both MIT.

---

## Sleep consistency

$$\text{consistency} = \text{mean over previous nights of}\ \frac{\text{overlap}(\text{tonight},\ \text{that night})}{\text{union}(\text{tonight},\ \text{that night})}$$

- Each previous night is shifted by whole days onto tonight before comparing
- Needs at least 2 previous nights

**Example:** tonight 23:00–07:00. One night at 00:00–08:00 overlaps 7 h of a 9 h union (78 %), another at
23:00–07:00 matches fully (100 %): **89 %**.

---

## Strain

$$\text{strain} = 3.76\,(1 - e^{-\text{load}/0.75}) + 8.53\ln(1 + 0.0106 \cdot \text{load})$$

$$\text{load} = s \cdot \text{heart-rate load} + \text{lifting load}$$

$$\text{heart-rate load} = \sum_{\text{minutes}} e^{5.99\,(x - 0.5)} \qquad x = \frac{\text{heart rate} - \text{resting}}{\text{maximum} - \text{resting}}$$

$$\text{lifting load} = 2.9 \cdot \max(0,\ \text{session minutes} - 13)$$

- $s$: 0.8 for a whole day, 1 for a single workout
- $x$: intensity, each minute at its mean heart rate. Only minutes above 0.31 count
- Resting: the night's lowest 5-minute mean heart rate, a few beats under the resting HR that Viva shows
- Session minutes: the whole minutes of a session saved as weightlifting, strength, functional fitness, or CrossFit.
  Every other sport has no lifting load. A session logged by two sources counts once
- No effort scores 0. The first few minutes of effort fill in the 3.76

The lifting load depends on length alone, because heart rate can't see muscular work. WHOOP also
[estimates it from the activity type and duration](https://www.whoop.com/ca/en/thelocker/how-whoop-measures-muscular-load/)
when no exercises are logged.

**Example:** resting 60, maximum 190.

| Effort | Load | Strain |
|---|---|---|
| A 45-minute run at 150 bpm | 142 | **11.6** |
| A whole day with that run as its only effort | 114 | **10.5** |
| 45 minutes of weightlifting at 110 bpm | 23 + 93 | **10.6** |
| 45 minutes of walking at 110 bpm | 23 | **5.6** |

Source: the curve and the heart-rate load are from [majcheradam/whoop-formulas](https://github.com/majcheradam/whoop-formulas)
(MIT). The start at 0, the 0.8, and the lifting load are fitted by Viva.
**Off by** 0.40 for a day (39 days on two accounts, 36 within 1, the worst 2.3), with each day scored on a day share
chosen without it. Lifting sessions are 0.15 off (15 sessions of 12 to 60 minutes, each predicted from the other 14).
For 10 of those sessions, the heart-rate load is estimated from WHOOP's average heart rate.

---

## HR zones

$$\text{zone starts at} = \text{resting} + z \cdot (\text{maximum} - \text{resting})$$

- $z$: 0.4, 0.6, 0.7, 0.8 and 0.9 for zones 1 to 5

**Example:** with resting 60 and maximum 190, the zones start at **112, 138, 151, 164 and 177 bpm**.

**Off by** 5.9 % of workout time in the wrong zone (22 workouts).

---

## Stress

$$\text{stress} = \frac{3}{1 + e^{-\left(0.09\,(\text{HR} - \text{resting} - 23.5) - 1.5\,\ln(\text{RMSSD}/\text{typical HRV})\right)}}$$

- HR: mean heart rate over a 2-minute step
- RMSSD: beat-to-beat variability over the 10 minutes around it (heart rate alone under 60 clean beats)
- Typical HRV: median nightly HRV of the last 14 nights. The log ratio is held to −1.3 … 0.9
- Under 1 is low, 1–2 medium, 2 and up high

**Example:** heart rate 85 with resting 55, RMSSD 30 ms against a typical 45 ms, gives **2.3 (high)**.

---

## Night measurements

$$\text{HRV} = \text{mean RMSSD of the night's 5-minute sleep windows, weighted light 1, deep 1.75, REM 0.3}$$

$$\text{resting HR} = \text{30th percentile of the night's 5-minute mean heart rates}$$

- **When the night starts:** the strap reads "still" for about 12 minutes before it calls you asleep, so Viva
  starts the night where heart rate settles inside that still stretch, not at the strap's flip to asleep
- **Short blocks at night:** a still stretch at night under 3 hours must keep its median heart rate within 1.15× of
  the night's sleeping level, or it is lying awake in bed (on a phone, say), which the strap's own band also reads
  as asleep. Over 26 nights the real nights sat 0.92–1.10× and the two awake blocks 1.20× and 1.25×
- **HRV:** awake windows are left out; the whole-night mean is used when there are fewer than 6 light and deep
  windows. The weights follow WHOOP's night-to-night HRV best: 2.6 % scatter over 34 nights with each night scored
  on weights chosen without it, against 2.9 % for light and deep alone with deep counted twice
- **The night's window matters as much as the method:** where the two apps start the night hours apart, their
  HRV can differ by 10 % whatever the method
- **Breathing rate:** per 5-minute window, the strongest rhythm between 9 and 30 per minute in the beat-to-beat
  intervals (resampled at 4 Hz, Hann window); the night's median
- **Skin temperature:** median of the worn, in-sleep readings (an arm out of the covers drags a mean down), each
  weighted by the time it stands for, at most 15 minutes a side, because the strap sends them in uneven bursts
- **SpO2:** nightly mean of the strap's blood-oxygen reading, kept between 70 and 100 %

**Off by:** HRV 1.4 ms (38 nights), breathing 0.3 per minute, skin temperature 0.12 °C (38 nights), SpO2 0.22 %.

---

## VO₂ max

$$\text{VO}_2\text{max} = 56.36 + 1.921A - 0.381 \cdot \text{age} - 0.754 \cdot \text{BMI} + 10.99 \cdot \text{male}$$

- $A$: activity rating 0–7 from weekly logged activity time (any vigorous time ≥ 10 min/week rates 4–7, otherwise 1–3)
- male: 1 for men, 0 for women
- BMI: from the newest scale weight of the last 90 days (Health Connect or Apple Health), else the profile's weight,
  so gaining or losing weight moves VO₂ max and Viva Age week to week

**Example:** a 30-year-old man, BMI 24, activity rating 3, gives **43.6 ml/kg/min**.

Source: Jackson et al. (1990), non-exercise VO₂ max model. **Off by** under 0.3 on two months.

---

## Viva Age

$$\text{Viva Age} = \text{age} + \sum_{\text{9 metrics}} \text{impact} \qquad \text{pace} = 1 + 0.29 \cdot \sum_{\text{last 30 days}} \text{impact}$$

- Each metric's 6-month average is compared with its benchmark:
  short of it adds `gap × cost` years, past it takes off `gap × credit` years, each capped
- Pace uses the same impacts on the last 30 days' averages, clamped to −1× … 3×
- Daily averages: hours of sleep, consistency, steps, resting HR. Weekly totals: zone and strength time
  from logged activities, per week worn (while the history is shorter than six months, its first part week
  counts as a whole one in the six-month average; the 30-day average spreads it over the days worn). VO₂ max
  and lean mass (100 − the newest body-fat % from a scale, through Health Connect or Apple Health): the newest
  reading, for every week. A metric with no data is left out
- Shown after 21 nights in the last 31 days, updated every Sunday (straight away the week it first unlocks),
  marked as calibrating for the first 90 days, shown as "<18" below 18

| Metric | Benchmark | Cost per unit short | Credit per unit past | Most it takes off | Most it adds |
|---|---|---|---|---|---|
| Sleep consistency | 72 % | 0.07 | 0.02 | 0.3 | 3.0 |
| Hours of sleep | 7.2 h | 0.35 | 0.3 | 0.2 | 2.0 |
| HR zones 1–3 | 1.65 h/week | 0.65 | 0.3 | 0.5 | 1.5 |
| HR zones 4–5 | 0.25 h/week | 0.4 | 0.5 | 0.5 | 0.5 |
| Strength time | 0.68 h/week | 2.0 | 2.0 | 1.5 | 1.5 |
| Steps | 7,315 a day | 0.00053 | 0.00011 | 0.5 | 4.0 |
| VO₂ max | an ordinary peer − 5.2 | 0.3 | 0.3 | 2.0 | 3.0 |
| Resting HR (lower is better) | 60 bpm | 0.1 | 0.1 | 1.0 | 2.0 |
| Lean body mass | 80 % men, 70 % women | 0.07 | 0 | 0 | 1.0 |

- Steps: Viva's step count leaves out arm movement and reads about 5 % under the reference app's over the
  same days, so the benchmark is the reference's 7,700 × 0.95 and each step weighs 1 / 0.95 as much
- VO₂ max benchmark: Nes et al. (2011) for the wearer's age and sex at BMI 25, resting HR 65 and average activity, less 5.2
- The years per step, per bpm of resting HR and per point of VO₂ max agree within 10 % with published
  all-cause-mortality hazard ratios turned into years (risk doubling every 8 years)

**Example:** age 30, sleeping 6.5 h (+0.25), 10,000 steps (−0.28), resting HR 55 (−0.5), everything else on
its benchmark: **Viva Age 29.5**, pace **0.84×**.

**Off by** 0.2 years against the reference app's age for the same week, and 0.1× on pace.

---

## Auto-logged activities

$$\text{active minute} = (x \ge 0.30\ \text{and motion} \ge 0.12)\ \text{or}\ x \ge 0.45$$

- $x$: intensity, as in Strain
- Active minutes with gaps of 3 minutes or less are joined; runs of 15 minutes or more are logged
- Skin above 35.5 °C is a hot shower, not an activity; skin above 33 °C with little motion is a sauna
- Walking and running are told apart by step cadence

**Off by:** caught 21 of WHOOP's 23 logged activities; most extras were real activities WHOOP missed.

---

## Open problems

1. **Recovery on big HRV swings.** Even WHOOP's own inputs miss by 8+ about one night in twelve.
2. **Recovery's first 10 nights.** Until 10 earlier nights with an HRV exist, Viva's own Charge scores recovery and
   misses WHOOP by far more (up to 30 points on a first night).
3. **Restless nights.** WHOOP starts the night at the first still stretch and bridges short wake-ups.
4. **Lifting that isn't labelled.** Viva can't recognise a lifting session by itself, so one saved as another sport
   scores on heart rate alone. A wrong start or end time also moves the score, because the lifting load is all length.
5. **Other muscular work.** The lifting load is measured on weightlifting only. Functional fitness and CrossFit use
   the same numbers untested, and HIIT scores on heart rate alone.
