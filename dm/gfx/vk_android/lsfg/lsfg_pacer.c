// SPDX-FileCopyrightText: Copyright 2026 Eden Emulator Project
// SPDX-License-Identifier: GPL-3.0-or-later

// Ported to C for Banana Native from Eden's src/video_core/renderer_vulkan/present/frame_gen_pacer.cpp: how many frames to generate for each game frame. With a fixed
// multiplier, multiplier - 1 once the game's frame rate is steady; with a target rate, as many as hold that output rate, probing one more at a time and rolling a step back
// when it lowers the game's own rate. Times are seconds on CLOCK_MONOTONIC (0 = unset)
#include "lsfg.h"
#include <math.h>
#include <string.h>

#define INTERVAL_SMOOTHING 0.25f
#define MINIMUM_BASE_RATE 10.0f
#define BURST_CADENCE_RATIO 3.0f
#define BURST_TARGET_RATIO 2.0f
#define PROBE_THROUGHPUT_TOLERANCE 0.95f
#define PROBE_BASE_COLLAPSE_RATIO 0.70f
#define PROBE_MARGINAL_GAIN 1.15f
#define TARGET_SATISFIED_RATIO 0.95f
#define UNLOADED_BASE_RETENTION 0.75f
// PEANUTS(upstream-candidate): with a fixed multiplier generated frames must not slow the game: most Switch games tie their clock to the frame rate (Duet Plus 1.2.1,
// Fire Emblem: Three Houses at 60 fps in handheld on the AYN Thor: 60 without generation, 52-57 with 3x, the GPU at 95-98 %), so a slower game is slow motion
#define FIXED_UNLOADED_BASE_RETENTION 0.95f
#define CREDIT_EPSILON 1.0e-4f
#define MAX_PROBE_FAILURES 4u
#define STABILIZATION_DURATION 1.0
#define PROBE_DURATION 1.0
#define DEFICIT_DURATION 1.0
#define PROBE_STEP_DELAY 0.25

static double probe_backoff(uint32_t failures) { return failures == 1 ? 5 : failures == 2 ? 15 : failures == 3 ? 30 : 60; }
static size_t zmin(size_t a, size_t b) { return a < b ? a : b; }
static float fmin_(float a, float b) { return a < b ? a : b; }

void lsfg_pacer_reset(lsfg_pacer *p) { memset(p, 0, sizeof *p); }

static void stabilize(lsfg_pacer *p, double now) {
    p->stable_until = now + STABILIZATION_DURATION; p->probe_until = 0; p->deficit_since = 0; p->slowed_since = 0;   // PEANUTS(upstream-candidate): slowed_since
    p->smoothed_interval = 0; p->output_credit = 0;
}
static void defer_evaluations(lsfg_pacer *p, double amount) {
    if (p->stable_until) p->stable_until += amount;
    if (p->probe_until) p->probe_until += amount;
    if (p->next_probe) p->next_probe += amount;
    p->deficit_since = 0; p->slowed_since = 0;   // PEANUTS(upstream-candidate): slowed_since
}

static void update_limit(lsfg_pacer *p, double now, float base_rate, float target_rate, size_t ceiling) {
    p->limit = zmin(p->limit, ceiling);
    if (p->probe_until) {
        if (now < p->probe_until) return;
        p->probe_until = 0; p->output_credit = 0;
        float previous_output = fmin_(target_rate, p->probe_base_rate * (float)(p->probe_previous_limit + 1));
        float current_output = fmin_(target_rate, base_rate * (float)(p->limit + 1));
        int throughput_regressed = current_output < previous_output * PROBE_THROUGHPUT_TOLERANCE;
        int collapsed_for_marginal_gain = base_rate < p->probe_base_rate * PROBE_BASE_COLLAPSE_RATIO && current_output < previous_output * PROBE_MARGINAL_GAIN;
        // A base slowed by the generation's own GPU work is a loss where the game locks to 60 / 30 (or would run slower). A decoupled game keeps its speed at any
        // rate and uses the whole GPU, so any generation slows it: there the probe is kept while the game stays at min_base or more (DM_LSFG_MIN_FPS) (its controls
        // answer at the base rate) and shows more frames (the two checks above)
        // PEANUTS(upstream-candidate): the share by mode (p->retention), and with a fixed multiplier the rate right before the probe as well: the rate without generation
        // is learned while none runs, so shader-build stalls pull it down (Duet Plus 1.2.2)
        int emulation_slowed = p->decoupled ? base_rate < p->min_base
                                            : (p->unloaded_base_rate > 0 && base_rate < p->unloaded_base_rate * p->retention) ||
                                              (p->retention > UNLOADED_BASE_RETENTION && base_rate < p->probe_base_rate * p->retention);
        if (throughput_regressed || collapsed_for_marginal_gain || emulation_slowed) {
            p->limit = p->probe_previous_limit;
            p->probe_failures = p->probe_failures + 1 < MAX_PROBE_FAILURES ? p->probe_failures + 1 : MAX_PROBE_FAILURES;
            p->next_probe = now + probe_backoff(p->probe_failures);
            p->deficit_since = 0;
            return;
        }
        p->probe_failures = 0;
        p->next_probe = now + PROBE_STEP_DELAY;
    }
    // Decoupled: a scene that grows heavier after a probe was kept (a menu at 60 fps, then the level) can push the base under the floor with the generations in place;
    // probes only ever add, so a generation is taken back once the base stayed under it for DEFICIT_DURATION, and the next probe waits as after a failed one
    if (p->decoupled && p->limit > 0 && base_rate < p->min_base) {
        if (!p->below_since) p->below_since = now;
        else if (now - p->below_since >= DEFICIT_DURATION) {
            p->limit--; p->below_since = 0; p->deficit_since = 0; p->output_credit = 0;
            p->probe_failures = p->probe_failures + 1 < MAX_PROBE_FAILURES ? p->probe_failures + 1 : MAX_PROBE_FAILURES;
            p->next_probe = now + probe_backoff(p->probe_failures);
        }
        return;
    }
    p->below_since = 0;
    // PEANUTS(upstream-candidate) begin: a probe that passed in a light scene keeps no promise for a heavier one (Duet Plus 1.2.2): generation that has held a game
    // whose speed follows its frames under its share of the rate without generation for DEFICIT_DURATION gives a frame back, and comes back only through a probe
    // (Fire Emblem: Three Houses on the AYN Thor, 3x, handheld: battle map 59-60 and Auto-Battle 57-60, was 46-47 and 48-53)
    // (a fixed multiplier only, p->retention above UNLOADED_BASE_RETENTION: a target rate keeps upstream's probes, t_android_fgpace's target 120 recovery)
    if (!p->decoupled && p->retention > UNLOADED_BASE_RETENTION && p->limit > 0 && p->unloaded_base_rate > 0 && base_rate < p->unloaded_base_rate * p->retention) {
        if (!p->slowed_since) p->slowed_since = now;
        else if (now - p->slowed_since >= DEFICIT_DURATION) {
            p->limit--; p->slowed_since = 0; p->deficit_since = 0; p->output_credit = 0;
            p->probe_failures = p->probe_failures + 1 < MAX_PROBE_FAILURES ? p->probe_failures + 1 : MAX_PROBE_FAILURES;
            p->next_probe = now + probe_backoff(p->probe_failures);
        }
        return;
    }
    p->slowed_since = 0;
    // PEANUTS(upstream-candidate) end
    if (base_rate * (float)(p->limit + 1) >= target_rate * TARGET_SATISFIED_RATIO || p->limit >= ceiling) { p->deficit_since = 0; return; }
    if (!p->deficit_since) { p->deficit_since = now; return; }
    if (now - p->deficit_since < DEFICIT_DURATION) return;
    if (p->next_probe && now < p->next_probe) return;
    p->probe_previous_limit = p->limit; p->probe_base_rate = base_rate;
    p->limit++;
    p->probe_until = now + PROBE_DURATION; p->deficit_since = 0; p->output_credit = 0;
}

// PEANUTS(upstream-candidate): accept sample_interval override when display/FIFO backpressure throttles arrival
lsfg_plan lsfg_pacer_plan_paced(lsfg_pacer *p, size_t capacity, int multiplier, int target_rate, double now, float sample_interval) {
    lsfg_plan none = {0, 0};
    if (multiplier < 2) multiplier = 2;
    if (multiplier > 4) multiplier = 4;
    size_t max_gen = target_rate ? 3 : (size_t)(multiplier - 1);   // Settings::FrameGenMaxGenerations
    size_t ceiling = zmin(capacity, max_gen);
    if (!ceiling) { lsfg_pacer_reset(p); return none; }
    size_t previous_generations = p->issued; p->issued = 0;
    if (!p->last_frame) { p->last_frame = now; return none; }
    float raw_interval = (float)(now - p->last_frame);   // PEANUTS(upstream-candidate): wall-clock arrival vs paced sample_interval
    p->last_frame = now;
    if (raw_interval <= 0) { stabilize(p, now); return none; }
    float target = (float)target_rate;
    // PEANUTS(upstream-candidate): a fixed multiplier with the display's refresh known is a ceiling, and the refresh the target: a 30 fps game still gets 3x on a
    // 120 Hz panel, a 60 fps one at most 2x, and none while generating slows the game (Duet Plus 1.2.1). Without a measured refresh the multiplier as before
    int fixed_adaptive = !target_rate && p->panel_hz > 0;   // PEANUTS(upstream-candidate)
    if (fixed_adaptive) target = p->panel_hz;   // PEANUTS(upstream-candidate)
    p->retention = fixed_adaptive ? FIXED_UNLOADED_BASE_RETENTION : UNLOADED_BASE_RETENTION;   // PEANUTS(upstream-candidate)
    float min_interval = 0.0f;
    if (p->smoothed_interval > 0) {
        float burst = BURST_CADENCE_RATIO / p->smoothed_interval;
        if (target > 0 && target * BURST_TARGET_RATIO > burst) burst = target * BURST_TARGET_RATIO;
        // PEANUTS(upstream-candidate): reject short drained-queue bursts (< 5 frames) while allowing sustained rate recoveries, clamped to the burst bound
        if (1.0f / raw_interval > burst) {
            if (++p->burst_streak < 5) { defer_evaluations(p, raw_interval); p->output_credit = 0; return none; }
            min_interval = 1.0f / burst;
        }
    }
    p->burst_streak = 0;
    if (raw_interval > 1.0f / MINIMUM_BASE_RATE) { stabilize(p, now); return none; }
    float interval = sample_interval > 0 ? sample_interval : (min_interval > raw_interval ? min_interval : raw_interval);
    p->smoothed_interval = p->smoothed_interval > 0 ? p->smoothed_interval + (interval - p->smoothed_interval) * INTERVAL_SMOOTHING : interval;
    // PEANUTS(upstream-candidate): learned only while generation is off (limit 0): a frame that generated nothing in the middle of a run (a burst, a skipped output)
    // still runs at the slowed rate, and learning from it walked this down to that rate, so the checks above stopped seeing the slowdown (Duet Plus 1.2.2,
    // Fire Emblem: Three Houses docked at 0.75x on the AYN Thor: 1x generation kept it at 53-55 fps, 56-60 without)
    if (!previous_generations && !p->limit) {   // PEANUTS(upstream-candidate): && !p->limit
        float measured = 1.0f / p->smoothed_interval;
        p->unloaded_base_rate = p->unloaded_base_rate > 0 ? p->unloaded_base_rate + (measured - p->unloaded_base_rate) * INTERVAL_SMOOTHING : measured;
    }
    if (p->stable_until) {
        if (now < p->stable_until) return none;
        p->stable_until = 0;
    }
    if (!target_rate && !fixed_adaptive) {   // PEANUTS(upstream-candidate): && !fixed_adaptive
        p->limit = zmin((size_t)(multiplier - 1), ceiling);   // Settings::FrameGenGenerations
        p->output_credit = 0; p->issued = p->limit;
        return (lsfg_plan){p->limit, p->limit > 0};
    }
    update_limit(p, now, 1.0f / p->smoothed_interval, target, ceiling);
    size_t allowed = zmin(p->limit, ceiling);
    float desired_outputs = p->smoothed_interval * target;
    if (!allowed || desired_outputs <= 1.0f) { p->output_credit = 0; return none; }
    p->output_credit += desired_outputs;
    size_t outputs = (size_t)floorf(p->output_credit + CREDIT_EPSILON); if (outputs < 1) outputs = 1;
    size_t generations = zmin(outputs - 1, allowed);
    p->output_credit -= (float)(generations + 1);
    if (p->output_credit < 0) p->output_credit = 0;
    else if (generations == allowed && p->output_credit >= 1.0f) p->output_credit = fmodf(p->output_credit, 1.0f);
    p->issued = generations;
    return (lsfg_plan){generations, 1};
}

// PEANUTS(upstream-candidate): preserve existing signature for callers without backpressure sensing
lsfg_plan lsfg_pacer_plan(lsfg_pacer *p, size_t capacity, int multiplier, int target_rate, double now) {
    return lsfg_pacer_plan_paced(p, capacity, multiplier, target_rate, now, 0.0f);
}
