package com.mmbox.xbrowser.bridge;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.function.BiConsumer;

/** Owned by WebSocketWorker. Sending never removes an item before receipt or expiry. */
final class OrderedForwardingQueue {
    static final long TTL_MS = 60_000;
    static final long ACK_TIMEOUT_MS = 2_000;
    static final long HTTP_TIMEOUT_MS = 5_000;
    static final int MAX_ATTEMPTS = 4;

    /** Bounds captures waiting for WebSocketWorker, before they reach the queue. */
    static final class IngressBudget {
        private int count;
        private long bytes;
        synchronized boolean acquire(int size) {
            if (count >= 64 || size > 8 * 1024 * 1024 - bytes) return false;
            count++; bytes += size;
            return true;
        }
        synchronized void release(int size) { count--; bytes -= size; }
    }

    static final class Item {
        final String id, wsFrame, snapshotUri;
        final int bytes;
        long deadline, retryAt;
        int attempts;
        boolean httpOwned;

        Item(String id, String wsFrame, String snapshotUri, long now) {
            this.id = id;
            this.wsFrame = wsFrame;
            this.snapshotUri = snapshotUri;
            bytes = wsFrame.getBytes(StandardCharsets.UTF_8).length;
            deadline = snapshotUri == null ? now + TTL_MS : Long.MAX_VALUE;
        }
    }

    static final class Send {
        final long ticket, timeoutMs;
        final Item item;
        final boolean http;

        Send(long ticket, Item item, boolean http, long timeoutMs) {
            this.ticket = ticket;
            this.item = item;
            this.http = http;
            this.timeoutMs = timeoutMs;
        }
    }

    private final ArrayList<Item> items = new ArrayList<>();
    private final BiConsumer<Item, String> onDrop;
    private long ticket;
    private boolean targetReady, wsReady, plainAccepted;
    Send inFlight;

    OrderedForwardingQueue(BiConsumer<Item, String> onDrop) {
        this.onDrop = onDrop;
    }

    void clear() {
        items.clear();
        inFlight = null;
        targetReady = wsReady = plainAccepted = false;
    }

    void targetReady() { targetReady = true; }
    boolean hasTarget() { return targetReady; }
    int size() { return items.size(); }

    void webSocketReady(boolean ready) {
        wsReady = ready;
        if (!ready && inFlight != null && !inFlight.http) inFlight = null;
    }

    void enqueue(Item item, long now) {
        prune(now);
        if (item.snapshotUri != null) {
            for (int i = items.size() - 1; i >= 0; i--) {
                Item old = items.get(i);
                if (!isSending(old) && item.snapshotUri.equals(old.snapshotUri)) drop(i, "superseded_uri");
            }
        }
        items.add(item);
        boolean snapshot = item.snapshotUri != null;
        int count = 0, bytes = 0;
        for (Item entry : items) {
            if ((entry.snapshotUri != null) == snapshot) { count++; bytes += entry.bytes; }
        }
        int limit = snapshot ? 128 : 576;
        int byteLimit = (snapshot ? 4 : 8) * 1024 * 1024;
        for (int i = 0; (count > limit || bytes > byteLimit) && i < items.size();) {
            Item entry = items.get(i);
            if ((entry.snapshotUri != null) == snapshot && !isSending(entry)) {
                count--; bytes -= entry.bytes; drop(i, "capacity_drop");
            } else i++;
        }
    }

    Send next(long now) {
        prune(now);
        if (inFlight != null || !targetReady || items.isEmpty()) return null;
        Item item = items.get(0);
        if (item.deadline == Long.MAX_VALUE) item.deadline = now + TTL_MS;
        boolean http = item.snapshotUri != null || item.httpOwned || !wsReady;
        if (http && item.retryAt > now) return null;
        if (http) { item.httpOwned = true; item.attempts++; }
        inFlight = new Send(++ticket, item, http,
                Math.min(item.deadline - now, http ? HTTP_TIMEOUT_MS : ACK_TIMEOUT_MS));
        return inFlight;
    }

    boolean acknowledge(String id) {
        if (inFlight == null || inFlight.http || !inFlight.item.id.equals(id)) return false;
        items.remove(0);
        inFlight = null;
        return true;
    }

    void discard(long ticket, String reason) {
        if (inFlight != null && inFlight.ticket == ticket) {
            inFlight = null;
            drop(0, reason);
        }
    }

    boolean httpResult(long ticket, int status, long now) {
        if (inFlight == null || !inFlight.http || inFlight.ticket != ticket) return false;
        Item item = inFlight.item;
        inFlight = null;
        if (status == 200) {
            plainAccepted = true;
            items.remove(0);
        } else if (now >= item.deadline || item.attempts >= MAX_ATTEMPTS) {
            drop(0, now >= item.deadline ? "expired" : "retry_exhausted");
        } else {
            item.retryAt = now + (plainAccepted ? 300L * item.attempts : 1_000L);
        }
        return true;
    }

    long wakeDelay(long now) {
        if (inFlight != null || items.isEmpty()) return -1;
        long at = Long.MAX_VALUE;
        for (Item item : items) at = Math.min(at, item.deadline);
        if (targetReady) at = Math.min(at, Math.max(now, items.get(0).retryAt));
        return at == Long.MAX_VALUE ? -1 : Math.max(1, at - now);
    }

    private boolean isSending(Item item) { return inFlight != null && inFlight.item == item; }

    private void prune(long now) {
        for (int i = items.size() - 1; i >= 0; i--) {
            if (!isSending(items.get(i)) && now >= items.get(i).deadline) drop(i, "expired");
        }
    }

    private void drop(int index, String reason) { onDrop.accept(items.remove(index), reason); }
}
