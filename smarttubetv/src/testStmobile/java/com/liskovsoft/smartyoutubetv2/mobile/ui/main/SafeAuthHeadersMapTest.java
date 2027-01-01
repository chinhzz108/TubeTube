package com.liskovsoft.smartyoutubetv2.mobile.ui.main;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class SafeAuthHeadersMapTest {

    @Test
    public void ignoresNullKeysAndRemovesOnNullValue() {
        MobileApplication.SafeAuthHeadersMap map = new MobileApplication.SafeAuthHeadersMap();
        assertNull(map.put(null, "Bearer x"));
        assertNull(map.put("Authorization", "Bearer token1"));
        assertEquals("Bearer token1", map.get("Authorization"));

        map.put("Authorization", null);
        assertFalse(map.containsKey("Authorization"));

        Map<String, String> init = new HashMap<>();
        init.put("Authorization", "Bearer init");
        init.put("X-Goog-Pageid", null);
        init.put(null, "ignored");
        MobileApplication.SafeAuthHeadersMap copied = new MobileApplication.SafeAuthHeadersMap(init);
        assertEquals("Bearer init", copied.get("Authorization"));
        assertFalse(copied.containsKey("X-Goog-Pageid"));
    }

    @Test
    public void concurrentReadsAndWritesNeverThrowCme() throws Exception {
        final MobileApplication.SafeAuthHeadersMap map = new MobileApplication.SafeAuthHeadersMap();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        pool.execute(() -> {
            try {
                for (int i = 0; i < 10_000; i++) {
                    map.put("Authorization", "Bearer " + i);
                    if (i % 5 == 0) {
                        map.clear();
                    }
                }
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
            } finally {
                done.countDown();
            }
        });
        pool.execute(() -> {
            try {
                for (int i = 0; i < 10_000; i++) {
                    for (Map.Entry<String, String> e : map.entrySet()) {
                        e.getKey();
                        e.getValue();
                    }
                }
            } catch (Throwable t) {
                failure.compareAndSet(null, t);
            } finally {
                done.countDown();
            }
        });

        done.await(5, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertNull(failure.get());
    }
}
