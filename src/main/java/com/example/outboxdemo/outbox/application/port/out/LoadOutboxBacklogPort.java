package com.example.outboxdemo.outbox.application.port.out;

import com.example.outboxdemo.outbox.application.domain.model.OutboxBacklog;

public interface LoadOutboxBacklogPort {

    OutboxBacklog loadBacklog();

}
