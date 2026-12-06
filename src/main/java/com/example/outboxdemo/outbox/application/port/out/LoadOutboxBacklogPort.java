package com.example.outboxdemo.outbox.application.port.out;

import com.example.outboxdemo.outbox.application.port.in.GetOutboxBacklogUseCase.OutboxBacklog;

public interface LoadOutboxBacklogPort {

    OutboxBacklog loadBacklog();

}
