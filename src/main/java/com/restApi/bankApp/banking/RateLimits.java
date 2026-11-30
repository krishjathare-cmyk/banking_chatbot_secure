package com.restApi.bankApp.banking;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class RateLimits {
    private record Window(long start, int count) {}
    private final Map<String,Window> windows=new LinkedHashMap<>();
    private final boolean enabled;
    public RateLimits(@Value("${app.security.rate-limit-enabled:true}") boolean enabled) { this.enabled=enabled; }
    public synchronized boolean allow(String key, int limit) {
        if (!enabled) return true;
        long now=Instant.now().getEpochSecond();
        if (windows.size()>10000) windows.entrySet().removeIf(e -> now-e.getValue().start()>=60);
        if (!windows.containsKey(key) && windows.size()>=20000) return false;
        Window window=windows.get(key);
        if (window==null || now-window.start()>=60) window=new Window(now,0);
        if (window.count()>=limit) return false;
        windows.put(key,new Window(window.start(),window.count()+1));
        return true;
    }
}
