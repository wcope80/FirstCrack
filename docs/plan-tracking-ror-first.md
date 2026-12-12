# Feature Plan: ROR-First Plan Tracking

**Status:** Implemented (Phase A/B/C: status model, smoothing, live card)  
**Created:** 2026-12-06  
**Depends on:** Phase 1 target power curve, Phase 2 per-roast curve exponent

## Problem

The live Plan Tracking card currently uses **absolute temperature difference** as its
main signal:

```text
Plan Tracking
65.3°F below plan
ROR now: 71.2°F/min  •  Plan ROR: 65.4°F/min
```

That example is misleading. The roast is below the plan temperature, but its ROR is
higher than planned, so the temperature gap is closing. The card calls this “below
plan” even though the roast is actually catching up.

In `RoastPlan.feedback()`, `withinTolerance` is calculated only from the temperature
delta. ROR is displayed but does not affect the status.

## Goal

Make the live card prioritize **ROR and trend**, while keeping absolute temperature as
supporting context.

The card should answer:

- Is the roast on the planned ROR?
- If not, is the temperature gap closing or growing?
- Is the roast still going to hit the target?

## Principles

1. **ROR is the primary live control signal.** It is leading; temperature is lagging.
2. **Absolute temperature still matters.** It defines the target and milestone context.
3. **Never judge from one noisy interval.** Smooth ROR before classifying.
4. **Use both signals for status.** ROR alone can say “on ROR” while the roast is
   permanently offset; temperature alone says “below plan” while the roast is catching up.
5. **No new required roast inputs.**
6. **No target-curve math changes.** This feature only changes feedback interpretation.

## Proposed Card

```text
Plan Tracking
Catching up

ROR: 71.2°F/min  •  Plan: 65.4°F/min  (+5.8)
Temp: 65.3°F below plan
```

On-plan example:

```text
Plan Tracking
On plan

ROR: 64.1°F/min  •  Plan: 65.4°F/min  (-1.3)
Temp: 4.2°F below plan
```

First reading / not enough ROR data:

```text
Plan Tracking
At turning point
Record another temperature to start ROR tracking.
```

## Status Model

### Inputs

- `tempDeltaF = actualTempF - planTempF`
- `planRorFPerMin = plan.rorAt(timeSec)`
- `actualRorFPerMin` = smoothed actual ROR
- `rorDelta = actualRorFPerMin - planRorFPerMin`
- `gapRate = rorDelta` — the rate at which the temperature gap is closing or growing
- `tempToleranceF = plannedRiseF * temperatureToleranceFraction` (existing setting)
- `rorToleranceFPerMin = max(2.0, abs(planRorFPerMin) * 0.15)`
- `trendThresholdFPerMin = max(1.0, abs(planRorFPerMin) * 0.03)`

### Decision Order

```text
if actualRor is null:
    INSUFFICIENT_DATA

else if temp within tolerance and ror within tolerance:
    ON_PLAN

else if temp within tolerance:
    if rorDelta > rorTolerance: ROR_HIGH
    else: ROR_LOW

else if tempDelta < 0:                    // below plan
    if rorDelta > trendThreshold: CATCHING_UP
    else if rorDelta < -trendThreshold: FALLING_BEHIND
    else: HOLDING_BELOW

else:                                    // above plan
    if rorDelta < -trendThreshold: COOLING_BACK
    else if rorDelta > trendThreshold: RUNNING_HOT
    else: HOLDING_ABOVE
```

### Status Labels and Colors

| Status | Headline | Meaning | Suggested color |
|---|---|---|---|
| `ON_PLAN` | On plan | Temp and ROR both in tolerance | tertiary / green |
| `CATCHING_UP` | Catching up | Below temp, closing the gap | primary / blue |
| `COOLING_BACK` | Cooling back | Above temp, coming back toward plan | primary / blue |
| `HOLDING_BELOW` | Holding below plan | Below temp, gap not closing | onSurfaceVariant / neutral |
| `HOLDING_ABOVE` | Holding above plan | Above temp, gap not growing | onSurfaceVariant / neutral |
| `FALLING_BEHIND` | Falling behind | Below temp and losing ground | error / orange-red |
| `RUNNING_HOT` | Running hot | Above temp and pulling farther away | error / orange-red |
| `ROR_HIGH` | ROR high | Temp on plan, ROR above target | error / orange-red |
| `ROR_LOW` | ROR low | Temp on plan, ROR below target | primary or warning |
| `INSUFFICIENT_DATA` | At turning point | Need another reading | onSurfaceVariant |

## ROR Smoothing

Do not use a single two-reading interval for the live status.

Proposed:

- Use the slope across the **last 3 readings**:
  `(latestTemp - oldestTemp) / (latestTime - oldestTime) * 60`
- If fewer than 3 readings, fall back to the last interval.
- If timestamps are duplicated or the span is invalid, fall back to the previous valid
  interval or return `null`.
- Optional later refinement: time-weighted regression or exponential smoothing if the
  three-reading slope still feels noisy.

The raw last-interval ROR may still be shown in a details/debug view later, but the card
should use the smoothed value.

## Proposed API Changes

### `RoastPlan`

Extend `Feedback`:

```kotlin
enum class PlanStatus {
    ON_PLAN,
    CATCHING_UP,
    COOLING_BACK,
    HOLDING_BELOW,
    HOLDING_ABOVE,
    FALLING_BEHIND,
    RUNNING_HOT,
    ROR_HIGH,
    ROR_LOW,
    INSUFFICIENT_DATA
}

data class Feedback(
    val status: PlanStatus,
    val tempDeltaF: Double,
    val actualRorFPerMin: Double?,
    val planRorFPerMin: Double,
    val rorDeltaFPerMin: Double?,
    val tempWithinTolerance: Boolean,
    val rorWithinTolerance: Boolean,
    val gapRateFPerMin: Double?
)
```

`feedback()` should accept:

- `actualRorFPerMin` (smoothed)
- existing `toleranceFraction` for the temperature band
- new `rorToleranceFraction` and `rorToleranceFloorFPerMin` with defaults
- new `trendThreshold` default

Keep a compatibility `withinTolerance` property only if other callers still need it;
otherwise remove it and update tests/UI.

### `ActiveRoastViewModel`

- Add a helper to compute smoothed ROR from the last 3 readings.
- Pass the smoothed ROR into `RoastPlan.feedback()`.
- Extend `RoastFeedbackUi` with status, ROR delta, and temp/ROR tolerance flags.
- Recompute feedback when:
  - a reading is recorded
  - the turning point is marked
  - the roast is finished
  - the curve exponent changes
  - plan tolerance changes

### `ActiveRoastScreen`

Redesign `RoastFeedbackCard`:

- Headline = status label, not raw temperature delta.
- Second line = actual ROR, plan ROR, and signed ROR difference.
- Third line = temperature gap in the active unit.
- Keep the existing unit conversion behavior.
- Add an icon or small arrow if useful:
  - check = on plan
  - up arrow = catching up / running hot
  - down arrow = cooling back / falling behind

## Files Likely to Change

- `app/src/main/kotlin/com/example/firstcracks/domain/roast/RoastPlan.kt`
- `app/src/main/kotlin/com/example/firstcracks/ui/roast/ActiveRoastViewModel.kt`
- `app/src/main/kotlin/com/example/firstcracks/ui/roast/ActiveRoastScreen.kt`
- `app/src/test/kotlin/com/example/firstcracks/domain/roast/RoastPlanTest.kt`
- `app/src/test/kotlin/com/example/firstcracks/ui/roast/ActiveRoastViewModelTest.kt`

Optional later:

- `app/src/main/kotlin/com/example/firstcracks/ui/settings/SettingsScreen.kt`
- `app/src/main/kotlin/com/example/firstcracks/data/AppPreferences.kt`
  - Add a configurable ROR tolerance if the derived tolerance is not enough.

No database migration is required for the core feature.

## Test Plan

### Domain tests

Cover the full status matrix:

- On plan: temp and ROR both inside tolerance.
- Below temp + above-plan ROR → `CATCHING_UP`.
- Below temp + below-plan ROR → `FALLING_BEHIND`.
- Below temp + nearly equal ROR → `HOLDING_BELOW`.
- Above temp + below-plan ROR → `COOLING_BACK`.
- Above temp + above-plan ROR → `RUNNING_HOT`.
- Above temp + nearly equal ROR → `HOLDING_ABOVE`.
- Temp on plan + high ROR → `ROR_HIGH`.
- Temp on plan + low ROR → `ROR_LOW`.
- First reading / null ROR → `INSUFFICIENT_DATA`.
- Tolerance boundary cases.
- ROR and temperature gaps are calculated in °F internally regardless of display unit.

### ViewModel tests

- Smoothed ROR uses the last 3 readings when available.
- Smoothed ROR falls back to the last interval with only 2 readings.
- Duplicate timestamps do not crash or produce infinite ROR.
- Recording another reading updates the status.
- Changing the curve exponent recomputes feedback.
- Changing plan tolerance recomputes feedback.
- No targets → no feedback card.
- First reading → insufficient-data state.

### Manual verification

1. Reproduce the screenshot case: temp about 65°F below plan and ROR about 6°F/min
   above plan. The card should say **Catching up**, not orange “below plan.”
2. Confirm on-plan roasts show **On plan**.
3. Confirm a high ROR near the target shows **ROR high**.
4. Confirm Celsius mode converts both ROR values and temp gap correctly.
5. Confirm the card does not flicker excessively while recording readings.

## Edge Cases

- Plan invalid or target fields missing → no card.
- Only the turning point recorded → insufficient-data state.
- Negative actual ROR → likely `FALLING_BEHIND` or `COOLING_BACK`, depending on side.
- Very low plan ROR near drop → use the absolute ROR tolerance floor so tiny gaps are
  not over-interpreted.
- Sparse readings → fall back to the last valid interval.
- Duplicate timestamps → ignore invalid interval.
- Temperature unit changes → recompute display conversions; internal math stays in °F.

## Rollout

1. **Domain status model** — add `PlanStatus`, extend `Feedback`, add classification and tests.
2. **ViewModel smoothing** — compute smoothed ROR and pass it through; add tests.
3. **Card redesign** — status headline, ROR line, temp context line.
4. **Manual verification** — reproduce the screenshot scenario and normal roast flows.
5. **Optional settings** — expose ROR tolerance if derived values feel wrong.
6. **Optional follow-up** — add an ROR curve or ROR trend marker to the detail chart.

## Open Decisions

1. **On plan** requires both temp and ROR to be within tolerance. (Confirmed: yes.)
2. Status labels follow the table above; adjust later from real-use feedback.
3. ROR tolerance = `max(2°F/min, 15% of plan ROR)`. (Confirmed.)
4. ROR smoothing uses a 3-reading slope with a last-interval fallback. (Confirmed.)
5. ROR tolerance stays derived for now; expose it in Settings only if needed later.
6. The card stays descriptive for now; no action hint.

## Acceptance Criteria

- The screenshot scenario displays **Catching up** with a positive ROR gap.
- “On plan” requires both temperature and ROR to be acceptable.
- First reading shows an explicit “At turning point” state.
- ROR is smoothed enough that a single noisy reading does not flip the status.
- Existing target-curve behavior and per-roast exponent behavior are unchanged.
- Unit tests, migration tests, and emulator deployment still pass.
