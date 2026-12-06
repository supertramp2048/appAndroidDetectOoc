package com.socialapp.core.prefetch;

import android.os.Bundle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LiveAdaptiveLambdaTest {

    private static final double START = AdaptiveLambdaController.Config.DEFAULT.initial;
    private static final long POST_DETAIL_BYTES = ScreenId.POST_DETAIL.getBaseSizeBytes();
    private static final long WIFI_POST_DETAIL_SAVED_MS = 26L;

    @Test
    public void dwelledAndOpenedReadsKeepInitialLambdaAndAllowWifiPrefetch() {
        LiveAdaptiveLambdaTracker tracker = new LiveAdaptiveLambdaTracker();

        for (int id = 101; id <= 103; id++) {
            String key = "POST_DETAIL:postId=" + id;
            tracker.onDwellMovedToKey(key, PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
            tracker.onDwelledPrefetchCompleted(key, POST_DETAIL_BYTES);
            tracker.onForegroundPostDetailLoad(key, HitType.FULL_HIT, PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
        }

        PrefetchEngine.LambdaSnapshot snapshot = tracker.snapshot(PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
        assertEquals(START, snapshot.current, 1e-12);
        assertEquals(0, snapshot.updates);
        assertEquals(0.0, snapshot.wasteRatio, 1e-12);
        assertEquals(AdaptiveLambdaController.Reason.STABLE, snapshot.reason);
        assertTrue(P5Experiment.utility(0.60, WIFI_POST_DETAIL_SAVED_MS, snapshot.current, POST_DETAIL_BYTES) > 0);
    }

    @Test
    public void skippingThreeDwelledPostsRaisesLambdaAndBrakesWifiPrefetch() {
        PrefetchCache cache = new PrefetchCache();
        try {
            PrefetchEngine engine = new PrefetchEngine(cache, Runnable::run, message -> {}, Runnable::run);
            engine.setSimulationMode(false);
            engine.setCurrentPolicy(PrefetchEngine.Policy.P5_ADAPTIVE_NETWORK);
            engine.setNextP5Mode(PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);

            LiveAdaptiveLambdaTracker tracker = engine.getLiveAdaptiveLambdaTracker();
            for (int id = 201; id <= 203; id++) {
                String key = "POST_DETAIL:postId=" + id;
                assertFalse(tracker.onDwellMovedToKey(key, PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA));
                tracker.onDwelledPrefetchCompleted(key, POST_DETAIL_BYTES);
            }

            assertTrue(tracker.onDwellMovedToKey("POST_DETAIL:postId=204", PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA));

            PrefetchEngine.LambdaSnapshot snapshot = engine.getP5Snapshot();
            assertNotNull(snapshot);
            assertEquals(START * 1.2, snapshot.current, 1e-12);
            assertEquals(1, snapshot.updates);
            assertEquals(1.0, snapshot.wasteRatio, 1e-12);
            assertEquals(AdaptiveLambdaController.Reason.HIGH_WASTE, snapshot.reason);
            assertTrue(P5Experiment.utility(0.60, WIFI_POST_DETAIL_SAVED_MS, snapshot.current, POST_DETAIL_BYTES) <= 0);
        } finally {
            cache.shutdown();
        }
    }

    @Test
    public void threeForegroundMissesAfterBrakeLowerLambdaAndReenableWifiPrefetch() {
        PrefetchCache cache = new PrefetchCache();
        try {
            PrefetchEngine engine = new PrefetchEngine(cache, Runnable::run, message -> {}, Runnable::run);
            engine.setSimulationMode(false);
            engine.setCurrentPolicy(PrefetchEngine.Policy.P5_ADAPTIVE_NETWORK);
            engine.setNextP5Mode(PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);

            LiveAdaptiveLambdaTracker tracker = engine.getLiveAdaptiveLambdaTracker();
            for (int id = 301; id <= 303; id++) {
                String key = "POST_DETAIL:postId=" + id;
                tracker.onDwellMovedToKey(key, PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
                tracker.onDwelledPrefetchCompleted(key, POST_DETAIL_BYTES);
            }
            tracker.onDwellMovedToKey("POST_DETAIL:postId=304", PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
            assertEquals(START * 1.2, engine.getP5Snapshot().current, 1e-12);

            for (int id = 304; id <= 306; id++) {
                Bundle params = new Bundle();
                params.putInt("postId", id);
                engine.onRealForegroundLoad(ScreenId.POST_DETAIL, params, HitType.MISS);
            }

            PrefetchEngine.LambdaSnapshot unlocked = engine.getP5Snapshot();
            assertNotNull(unlocked);
            assertEquals(START * 1.2 * 0.8, unlocked.current, 1e-12);
            assertEquals(2, unlocked.updates);
            assertEquals(AdaptiveLambdaController.Reason.LOW_WASTE_HIGH_MISS, unlocked.reason);
            assertTrue(P5Experiment.utility(0.60, WIFI_POST_DETAIL_SAVED_MS, unlocked.current, POST_DETAIL_BYTES) > 0);
        } finally {
            cache.shutdown();
        }
    }

    @Test
    public void fixedLambdaStaysConstantAndResetRestoresInitial() {
        PrefetchCache cache = new PrefetchCache();
        try {
            PrefetchEngine engine = new PrefetchEngine(cache, Runnable::run, message -> {}, Runnable::run);
            engine.setSimulationMode(false);
            engine.setCurrentPolicy(PrefetchEngine.Policy.P5_ADAPTIVE_NETWORK);
            engine.setNextP5Mode(PrefetchEngine.P5Mode.FIXED_LAMBDA);

            LiveAdaptiveLambdaTracker tracker = engine.getLiveAdaptiveLambdaTracker();
            for (int id = 401; id <= 403; id++) {
                String key = "POST_DETAIL:postId=" + id;
                tracker.onDwellMovedToKey(key, PrefetchEngine.P5Mode.FIXED_LAMBDA);
                tracker.onDwelledPrefetchCompleted(key, POST_DETAIL_BYTES);
            }
            assertFalse(tracker.onDwellMovedToKey("POST_DETAIL:postId=404", PrefetchEngine.P5Mode.FIXED_LAMBDA));
            assertEquals(START, engine.getP5Snapshot().current, 1e-12);
            assertEquals(AdaptiveLambdaController.Reason.FIXED, engine.getP5Snapshot().reason);

            engine.setNextP5Mode(PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
            for (int id = 501; id <= 503; id++) {
                String key = "POST_DETAIL:postId=" + id;
                tracker.onDwellMovedToKey(key, PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
                tracker.onDwelledPrefetchCompleted(key, POST_DETAIL_BYTES);
            }
            tracker.onDwellMovedToKey("POST_DETAIL:postId=504", PrefetchEngine.P5Mode.ADAPTIVE_LAMBDA);
            assertEquals(START * 1.2, engine.getP5Snapshot().current, 1e-12);

            engine.startNewSession();
            PrefetchEngine.LambdaSnapshot resetSnapshot = engine.getP5Snapshot();
            assertEquals(START, resetSnapshot.current, 1e-12);
            assertEquals(0, resetSnapshot.updates);
            assertEquals(AdaptiveLambdaController.Reason.WAITING_FOR_OBSERVATION, resetSnapshot.reason);

            engine.setCurrentPolicy(PrefetchEngine.Policy.P0_NONE);
            assertNull(engine.getP5Snapshot());
        } finally {
            cache.shutdown();
        }
    }
}
