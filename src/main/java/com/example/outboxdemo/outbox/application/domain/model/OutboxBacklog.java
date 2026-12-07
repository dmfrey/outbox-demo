package com.example.outboxdemo.outbox.application.domain.model;

import java.time.Duration;

/**
 * How far behind the outbox is.
 *
 * @param pending       messages recorded but not yet published
 * @param oldestPending how long the oldest of them has been waiting ({@link Duration#ZERO} when there are none)
 */
public record OutboxBacklog( long pending, Duration oldestPending ) {
}
