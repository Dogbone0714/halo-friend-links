package io.github.dogbone0714.friendlinks.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 簡單的記憶體內滑動視窗限流：同一 IP 在視窗內最多提交 N 次。
 */
@Component
public class SubmissionRateLimiter {

    static final int MAX_PER_WINDOW = 3;
    static final Duration WINDOW = Duration.ofMinutes(10);

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    public SubmissionRateLimiter() {
        this(Clock.systemUTC());
    }

    SubmissionRateLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean tryAcquire(String key) {
        var now = clock.instant();
        var cutoff = now.minus(WINDOW);
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    var last = e.getValue().peekLast();
                    return last == null || last.isBefore(cutoff);
                }
            });
        }
        var deque = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst().isBefore(cutoff)) {
                deque.pollFirst();
            }
            if (deque.size() >= MAX_PER_WINDOW) {
                return false;
            }
            deque.addLast(now);
            return true;
        }
    }
}
