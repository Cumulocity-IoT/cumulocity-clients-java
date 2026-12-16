package com.cumulocity.sdk.client.notification2.internal;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TooTallNateWebSocketConnectorTest {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final Set<WebSocket> serverConnections = ConcurrentHashMap.newKeySet();
    private final AtomicInteger acceptedConnections = new AtomicInteger();
    private final CountDownLatch serverStarted = new CountDownLatch(1);
    private final RecordingListener listener = new RecordingListener();
    private final TooTallNateWebSocketConnector connector = new TooTallNateWebSocketConnector();

    private WebSocketServer server;

    @BeforeEach
    public void startServer() throws InterruptedException {
        server = new WebSocketServer(new InetSocketAddress("localhost", 0)) {
            @Override
            public void onOpen(WebSocket connection, ClientHandshake handshake) {
                serverConnections.add(connection);
                acceptedConnections.incrementAndGet();
            }

            @Override
            public void onClose(WebSocket connection, int code, String reason, boolean remote) {
                serverConnections.remove(connection);
            }

            @Override
            public void onMessage(WebSocket connection, String message) {
            }

            @Override
            public void onError(WebSocket connection, Exception e) {
            }

            @Override
            public void onStart() {
                serverStarted.countDown();
            }
        };
        server.setReuseAddr(true);
        server.start();
        assertTrue(serverStarted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
        connector.setUri("ws://localhost:" + server.getPort());
    }

    @AfterEach
    public void stopServer() throws InterruptedException {
        connector.close(1000, "test finished");
        server.stop();
    }

    @Test
    public void shouldCloseThePreviousConnectionOnReconnect() {
        connector.connect(listener);
        await(() -> listener.opened.get() == 1);

        connector.connect(listener);
        await(() -> listener.opened.get() == 2);

        await(() -> serverConnections.size() == 1);
        assertEquals(2, acceptedConnections.get());
    }

    @Test
    public void shouldNotReportEventsOfThePreviousConnection() {
        connector.connect(listener);
        await(() -> listener.opened.get() == 1);

        connector.connect(listener);
        await(() -> listener.opened.get() == 2 && serverConnections.size() == 1);

        assertEquals(0, listener.closed.get());
        assertEquals(0, listener.errors.get());
    }

    @Test
    public void shouldReportCloseOfTheCurrentConnection() {
        connector.connect(listener);
        await(() -> listener.opened.get() == 1);

        connector.close(1000, "Shutdown");

        await(() -> listener.closed.get() == 1 && serverConnections.isEmpty());
    }

    @Test
    public void shouldIgnoreCloseBeforeAnyConnection() {
        assertDoesNotThrow(() -> new TooTallNateWebSocketConnector().close(1000, "Shutdown"));
    }

    private void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "condition not met within " + TIMEOUT);
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    private static class RecordingListener implements WebSocketConnectorListener {
        private final AtomicInteger opened = new AtomicInteger();
        private final AtomicInteger closed = new AtomicInteger();
        private final AtomicInteger errors = new AtomicInteger();

        @Override
        public void onWebsocketOpen() {
            opened.incrementAndGet();
        }

        @Override
        public void onWebsocketError(Throwable t) {
            errors.incrementAndGet();
        }

        @Override
        public void onWebsocketMessage(String message) {
        }

        @Override
        public void onWebsocketClosed(int code, String reason) {
            closed.incrementAndGet();
        }
    }
}
