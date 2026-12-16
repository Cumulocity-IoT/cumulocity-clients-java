package com.cumulocity.sdk.client.notification2.internal;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;

public class TooTallNateWebSocketConnector implements WebSocketConnector {
    private String uri;

    private volatile WebSocketClient client;

    @Override
    public void setUri(String uri) {
        this.uri = uri;
    }

    /**
     * Every call opens a new connection. The previous connection is closed and its events are no longer reported,
     * so a reconnect never leaves two open connections behind.
     */
    @Override
    public void connect(WebSocketConnectorListener listener) {
        WebSocketClient previous = client;
        client = new WebSocketClient(URI.create(uri), new Draft_6455(), null, 10000) {
            @Override
            public void onOpen(ServerHandshake serverHandshake) {
                if (isSuperseded()) {
                    // close() has no effect before the connection is established, so a superseded connection is closed here
                    close();
                    return;
                }
                listener.onWebsocketOpen();
            }

            @Override
            public void onMessage(String s) {
                if (!isSuperseded()) {
                    listener.onWebsocketMessage(s);
                }
            }

            @Override
            public void onClose(int i, String s, boolean b) {
                if (!isSuperseded()) {
                    listener.onWebsocketClosed(i, s);
                }
            }

            @Override
            public void onError(Exception e) {
                if (!isSuperseded()) {
                    listener.onWebsocketError(e);
                }
            }

            private boolean isSuperseded() {
                return TooTallNateWebSocketConnector.this.client != this;
            }
        };
        if (previous != null) {
            previous.close();
        }
        client.connect();
    }

    @Override
    public void close(int status, String message) {
        if (client != null) {
            client.close(status, message);
        }
    }

    @Override
    public void send(String message) {
        client.send(message);
    }

    @Override
    public Object getRawSocket() {
        return client.getConnection();
    }
}
