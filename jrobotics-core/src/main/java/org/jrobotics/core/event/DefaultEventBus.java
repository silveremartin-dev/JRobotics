/*
 * JRobotics v2 - World-Class General Purpose Robotics API
 * 
 * Copyright (c) 2025 Silvère Martin-Michiellot <silvere.martin@gmail.com>
 * Co-authored by Gemini AI Assistant
 * 
 * Licensed under the MIT License.
 * See LICENSE file in the project root for full license information.
 */
package org.jrobotics.core.event;

import org.jrobotics.core.Event;
import org.jrobotics.core.EventBus;
import org.jrobotics.core.Subscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Default implementation of {@link EventBus} using concurrent collections
 * and a dedicated thread pool for async event dispatch.
 * 
 * <p>
 * This implementation is thread-safe and supports priority-based handler
 * ordering.
 * </p>
 * 
 * @author Silvère Martin-Michiellot
 * @author Gemini AI Assistant
 * @version 2.0.0
 * @since 2.0.0
 */
public class DefaultEventBus implements EventBus {

    private static final Logger logger = LoggerFactory.getLogger(DefaultEventBus.class);
    private static final int DEFAULT_SHUTDOWN_TIMEOUT_SECONDS = 10;

    private final Map<Class<? extends Event>, List<HandlerEntry<?>>> handlers;
    private final ExecutorService executor;
    private final boolean ownsExecutor;
    private final AtomicBoolean running;

    /**
     * Constructs a new event bus with default settings.
     */
    public DefaultEventBus() {
        this(Executors.newFixedThreadPool(Math.max(2, Runtime.getRuntime().availableProcessors()), r -> {
            Thread t = new Thread(r, "EventBus-Worker");
            t.setDaemon(true);
            return t;
        }), true);
    }

    /**
     * Constructs a new event bus with a custom executor.
     * 
     * @param executor the executor for async event dispatch
     */
    public DefaultEventBus(ExecutorService executor) {
        this(executor, false);
    }

    private DefaultEventBus(ExecutorService executor, boolean ownsExecutor) {
        this.handlers = new ConcurrentHashMap<>();
        this.executor = Objects.requireNonNull(executor, "executor must not be null");
        this.ownsExecutor = ownsExecutor;
        this.running = new AtomicBoolean(true);
        logger.info("[{}] EventBus initialized", System.currentTimeMillis());
    }

    @Override
    public <T extends Event> Subscription subscribe(Class<T> eventType, Consumer<T> handler) {
        return subscribe(eventType, handler, 0);
    }

    @Override
    public <T extends Event> Subscription subscribe(Class<T> eventType, Consumer<T> handler, int priority) {
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(handler, "handler must not be null");

        HandlerEntry<T> entry = new HandlerEntry<>(eventType, handler, priority);

        List<HandlerEntry<?>> list = handlers.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>());
        synchronized (list) {
            list.add(entry);
            list.sort((a, b) -> Integer.compare(b.priority, a.priority));
        }

        logger.debug("[{}] Subscribed to {} with priority {}",
                System.currentTimeMillis(), eventType.getSimpleName(), priority);

        return new DefaultSubscription(entry, list);
    }

    @Override
    public void publish(Event event) {
        Objects.requireNonNull(event, "event must not be null");
        if (!running.get()) {
            logger.warn("[{}] EventBus is shutdown, ignoring event: {}",
                    System.currentTimeMillis(), event.getEventType());
            return;
        }

        try {
            executor.submit(() -> dispatchEvent(event));
        } catch (RejectedExecutionException e) {
            logger.warn("[{}] EventBus rejected event during shutdown: {}",
                    System.currentTimeMillis(), event.getEventType());
        }
    }

    @Override
    public void publishSync(Event event) {
        Objects.requireNonNull(event, "event must not be null");
        if (!running.get()) {
            logger.warn("[{}] EventBus is shutdown, ignoring event: {}",
                    System.currentTimeMillis(), event.getEventType());
            return;
        }

        dispatchEvent(event);
    }

    @SuppressWarnings("unchecked")
    private void dispatchEvent(Event event) {
        Set<Class<?>> visited = new HashSet<>();
        dispatchHierarchy(event.getClass(), event, visited);
    }

    @SuppressWarnings("unchecked")
    private void dispatchHierarchy(Class<?> type, Event event, Set<Class<?>> visited) {
        if (type == null || !Event.class.isAssignableFrom(type) || !visited.add(type)) {
            return;
        }
        List<HandlerEntry<?>> entryList = handlers.get(type);
        if (entryList != null) {
            for (HandlerEntry<?> entry : entryList) {
                try {
                    if (entry.active.get()) {
                        ((Consumer<Event>) entry.handler).accept(event);
                    }
                } catch (Exception e) {
                    logger.error("[{}] Error dispatching event {} to handler: {}",
                            System.currentTimeMillis(), event.getEventType(), e.getMessage(), e);
                }
            }
        }
        for (Class<?> iface : type.getInterfaces()) {
            dispatchHierarchy(iface, event, visited);
        }
        dispatchHierarchy(type.getSuperclass(), event, visited);
    }

    @Override
    public void clearSubscriptions(Class<? extends Event> eventType) {
        List<HandlerEntry<?>> removed = handlers.remove(eventType);
        if (removed != null) {
            removed.forEach(entry -> entry.active.set(false));
            logger.debug("[{}] Cleared {} subscriptions for {}",
                    System.currentTimeMillis(), removed.size(), eventType.getSimpleName());
        }
    }

    @Override
    public void clearAllSubscriptions() {
        handlers.values().forEach(list -> list.forEach(entry -> entry.active.set(false)));
        handlers.clear();
        logger.info("[{}] Cleared all event subscriptions", System.currentTimeMillis());
    }

    @Override
    public void shutdown() {
        if (running.compareAndSet(true, false)) {
            logger.info("[{}] Shutting down EventBus", System.currentTimeMillis());
            clearAllSubscriptions();

            if (ownsExecutor) {
                executor.shutdown();
                try {
                    if (!executor.awaitTermination(DEFAULT_SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                        executor.shutdownNow();
                        logger.warn("[{}] EventBus executor did not terminate gracefully",
                                System.currentTimeMillis());
                    }
                } catch (InterruptedException e) {
                    executor.shutdownNow();
                    Thread.currentThread().interrupt();
                }
            }

            logger.info("[{}] EventBus shutdown complete", System.currentTimeMillis());
        }
    }

    /**
     * Internal handler entry class.
     */
    private static class HandlerEntry<T extends Event> {
        final Class<T> eventType;
        final Consumer<T> handler;
        final int priority;
        final AtomicBoolean active;

        HandlerEntry(Class<T> eventType, Consumer<T> handler, int priority) {
            this.eventType = eventType;
            this.handler = handler;
            this.priority = priority;
            this.active = new AtomicBoolean(true);
        }
    }

    /**
     * Default subscription implementation.
     */
    private static class DefaultSubscription implements Subscription {
        private final HandlerEntry<?> entry;
        private final List<HandlerEntry<?>> list;

        DefaultSubscription(HandlerEntry<?> entry, List<HandlerEntry<?>> list) {
            this.entry = entry;
            this.list = list;
        }

        @Override
        public void unsubscribe() {
            entry.active.set(false);
            list.remove(entry);
        }

        @Override
        public boolean isActive() {
            return entry.active.get();
        }

        @Override
        public Class<? extends Event> getEventType() {
            return entry.eventType;
        }
    }
}
