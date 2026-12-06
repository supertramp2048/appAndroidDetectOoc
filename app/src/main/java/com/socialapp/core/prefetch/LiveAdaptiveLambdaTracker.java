package com.socialapp.core.prefetch;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Tracks real-network viewport-dwell prefetches and foreground PostDetail outcomes
 * so P5 Adaptive Lambda adapts dynamically during live manual browsing, using
 * {@link AdaptiveLambdaController} with a compact 3-sample observation window.
 */
final class LiveAdaptiveLambdaTracker {

    static final AdaptiveLambdaController.Config LIVE_CONFIG =
            new AdaptiveLambdaController.Config(0.000075, 0.000015, 0.004, 3, 3);

    private final AdaptiveLambdaController.Config config;
    private final AdaptiveLambdaController controller;
    private final Map<String, Long> pendingDwelledPosts = new HashMap<>();

    private double lambda;
    private long completedBytes;
    private long resolvedBytes;
    private long wastedBytes;
    private long successfulLoads;
    private long misses;

    private long windowResolvedBytes;
    private long windowWastedBytes;
    private int windowResolvedCount;
    private int windowLoads;
    private int windowMisses;

    private int updates;
    private AdaptiveLambdaController.Reason reason;

    LiveAdaptiveLambdaTracker() {
        this(LIVE_CONFIG);
    }

    LiveAdaptiveLambdaTracker(@NonNull AdaptiveLambdaController.Config config) {
        this.config = config;
        this.controller = new AdaptiveLambdaController(config);
        reset();
    }

    synchronized void reset() {
        pendingDwelledPosts.clear();
        lambda = config.initial;
        completedBytes = 0;
        resolvedBytes = 0;
        wastedBytes = 0;
        successfulLoads = 0;
        misses = 0;
        resetWindow();
        updates = 0;
        reason = AdaptiveLambdaController.Reason.WAITING_FOR_OBSERVATION;
    }

    private void resetWindow() {
        windowResolvedBytes = 0;
        windowWastedBytes = 0;
        windowResolvedCount = 0;
        windowLoads = 0;
        windowMisses = 0;
    }

    synchronized double currentLambda(@Nullable PrefetchEngine.P5Mode mode) {
        if (mode == PrefetchEngine.P5Mode.LEGACY) {
            return P5Experiment.LEGACY_LAMBDA;
        }
        if (mode == PrefetchEngine.P5Mode.FIXED_LAMBDA) {
            return config.initial;
        }
        return lambda;
    }

    @NonNull
    synchronized AdaptiveLambdaController.Reason currentReason(@Nullable PrefetchEngine.P5Mode mode) {
        if (mode == PrefetchEngine.P5Mode.LEGACY) {
            return AdaptiveLambdaController.Reason.LEGACY;
        }
        if (mode == PrefetchEngine.P5Mode.FIXED_LAMBDA) {
            return AdaptiveLambdaController.Reason.FIXED;
        }
        return reason;
    }

    synchronized void onDwelledPrefetchCompleted(@NonNull String contextualKey, long bytes) {
        long safeBytes = Math.max(0L, bytes);
        if (!pendingDwelledPosts.containsKey(contextualKey)) {
            completedBytes += safeBytes;
        }
        pendingDwelledPosts.put(contextualKey, safeBytes);
    }

    /**
     * Resolves any previously dwelled-and-prefetched posts other than {@code currentKey} as wasted,
     * and runs a lambda adaptation step once enough wasted/resolved samples accumulate.
     */
    synchronized boolean onDwellMovedToKey(@NonNull String currentKey, @Nullable PrefetchEngine.P5Mode mode) {
        if (pendingDwelledPosts.isEmpty()) {
            return false;
        }
        Iterator<Map.Entry<String, Long>> iterator = pendingDwelledPosts.entrySet().iterator();
        boolean resolvedAny = false;
        while (iterator.hasNext()) {
            Map.Entry<String, Long> entry = iterator.next();
            if (entry.getKey().equals(currentKey)) {
                continue;
            }
            iterator.remove();
            long bytes = entry.getValue();
            resolvedBytes += bytes;
            wastedBytes += bytes;
            windowResolvedBytes += bytes;
            windowWastedBytes += bytes;
            windowResolvedCount++;
            resolvedAny = true;
        }
        if (!resolvedAny) {
            return false;
        }
        if (mode == PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA && windowResolvedCount >= config.minimumSamples) {
            return evaluateWindow(Math.max(windowLoads, windowResolvedCount));
        }
        return false;
    }

    synchronized boolean onForegroundPostDetailLoad(
            @Nullable String contextualKey,
            @NonNull HitType hitType,
            @Nullable PrefetchEngine.P5Mode mode
    ) {
        Long pendingBytes = contextualKey != null ? pendingDwelledPosts.remove(contextualKey) : null;
        if (pendingBytes != null) {
            resolvedBytes += pendingBytes;
            windowResolvedBytes += pendingBytes;
            windowResolvedCount++;
        }
        successfulLoads++;
        windowLoads++;
        if (hitType == HitType.MISS) {
            misses++;
            windowMisses++;
        }
        if (mode != PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA || windowLoads < config.loadsPerObservation) {
            return false;
        }
        if (windowResolvedCount >= config.minimumSamples) {
            return evaluateWindow(windowLoads);
        }
        boolean changed = false;
        if (windowResolvedCount == 0 && (double) windowMisses / windowLoads > 0.50) {
            double next = Math.max(config.min, lambda * 0.8);
            reason = next < lambda
                    ? AdaptiveLambdaController.Reason.LOW_WASTE_HIGH_MISS
                    : AdaptiveLambdaController.Reason.AT_MINIMUM;
            if (next != lambda) {
                lambda = next;
                updates++;
                changed = true;
            }
        }
        resetWindow();
        return changed;
    }

    private boolean evaluateWindow(int loadsForEval) {
        double old = lambda;
        AdaptiveLambdaController.Decision decision = controller.evaluate(
                lambda,
                windowResolvedBytes,
                windowWastedBytes,
                windowResolvedCount,
                loadsForEval,
                windowMisses
        );
        lambda = decision.lambda;
        reason = decision.reason;
        boolean changed = lambda != old;
        if (changed) {
            updates++;
        }
        resetWindow();
        return changed;
    }

    @NonNull
    synchronized PrefetchEngine.LambdaSnapshot snapshot(@Nullable PrefetchEngine.P5Mode mode) {
        PrefetchEngine.P5Mode effectiveMode = mode != null ? mode : PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA;
        double initial = effectiveMode == PrefetchEngine.P5Mode.LEGACY ? P5Experiment.LEGACY_LAMBDA : config.initial;
        Double wasteRatio = resolvedBytes == 0 ? null : (double) wastedBytes / resolvedBytes;
        Double missRate = successfulLoads == 0 ? null : (double) misses / successfulLoads;
        return new PrefetchEngine.LambdaSnapshot(
                effectiveMode,
                initial,
                currentLambda(effectiveMode),
                updates,
                completedBytes,
                wastedBytes,
                wasteRatio,
                missRate,
                currentReason(effectiveMode)
        );
    }
}
