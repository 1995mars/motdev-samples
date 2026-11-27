package dev.motdev.inbox;

import org.springframework.stereotype.Component;

/** Test hook: lets a test make the handler fail after the effect, before commit. */
@Component
public class FaultInjector {
    private volatile boolean failNext;

    public void failNext() { failNext = true; }

    void afterEffect() {
        if (failNext) {
            failNext = false;
            throw new IllegalStateException("simulated crash before commit");
        }
    }
}
