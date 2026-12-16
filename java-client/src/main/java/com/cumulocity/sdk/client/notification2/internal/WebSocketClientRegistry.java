package com.cumulocity.sdk.client.notification2.internal;

import com.cumulocity.sdk.client.notification2.Notifications2Api;
import com.cumulocity.sdk.client.notification2.Subscription;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the {@link WebSocketClient} of every active subscription.
 * <br/><br/>
 * A {@link Notifications2Api} instance can be discarded while its clients keep running, for example when the
 * microservice tenant scope expires. All instances use {@link #shared()}, so they find and stop those clients.
 */
class WebSocketClientRegistry {
    private static final WebSocketClientRegistry SHARED = new WebSocketClientRegistry();

    private final Map<Key, WebSocketClient> clients = new ConcurrentHashMap<>();

    static WebSocketClientRegistry shared() {
        return SHARED;
    }

    WebSocketClient get(String websocketUrl, String tenantId, Subscription.ID subscriptionId) {
        return clients.get(new Key(websocketUrl, tenantId, subscriptionId));
    }

    /**
     * @return the client that was registered before, or null
     */
    WebSocketClient put(String websocketUrl, String tenantId, Subscription.ID subscriptionId, WebSocketClient client) {
        return clients.put(new Key(websocketUrl, tenantId, subscriptionId), client);
    }

    WebSocketClient remove(String websocketUrl, String tenantId, Subscription.ID subscriptionId) {
        return clients.remove(new Key(websocketUrl, tenantId, subscriptionId));
    }

    private record Key(String websocketUrl, String tenantId, Subscription.ID subscriptionId) {
    }
}
