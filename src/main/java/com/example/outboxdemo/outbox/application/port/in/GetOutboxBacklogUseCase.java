package com.example.outboxdemo.outbox.application.port.in;

import com.example.outboxdemo.outbox.application.domain.model.OutboxBacklog;

/**
 * "How far behind is the outbox?" - the one question an operator needs answered. A relay that has silently
 * stopped looks perfectly healthy from the outside: requests succeed and nothing errors. The backlog shows it.
 */
public interface GetOutboxBacklogUseCase {

    OutboxBacklog execute();

}
