package com.example.outboxdemo.outbox.application.domain.model;

/**
 * Published as a plain Spring application event when the relay forwards a message WITHOUT a broker
 * (the in-process transport). It carries exactly what a RabbitMQ delivery would: the outbox row id
 * (the idempotency key), the event type (the routing key) and the JSON payload.
 */
public record OutboxMessageRelayed( OutboxMessage message ) {
}
