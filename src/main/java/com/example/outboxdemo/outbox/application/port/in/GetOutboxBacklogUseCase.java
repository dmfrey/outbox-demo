package com.example.outboxdemo.outbox.application.port.in;

import java.time.Duration;

/**
 * "How far behind is the outbox?" - the one question an operator needs answered. A relay that has silently
 * stopped looks perfectly healthy from the outside: requests succeed and nothing errors. The backlog shows it.
 */
public interface GetOutboxBacklogUseCase {

    OutboxBacklog execute();

    /**
     * @param pending      messages recorded but not yet published
     * @param oldestPending how long the oldest of them has been waiting ({@link Duration#ZERO} when there are none)
     */
    record OutboxBacklog( long pending, Duration oldestPending ) {
    }

}
