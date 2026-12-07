package com.example.outboxdemo.outbox.application.domain.service;

import com.example.outboxdemo.outbox.application.domain.model.OutboxBacklog;
import com.example.outboxdemo.outbox.application.port.in.GetOutboxBacklogUseCase;
import com.example.outboxdemo.outbox.application.port.out.LoadOutboxBacklogPort;
import org.springframework.stereotype.Service;

@Service
class GetOutboxBacklogService implements GetOutboxBacklogUseCase {

    private final LoadOutboxBacklogPort loadOutboxBacklogPort;

    GetOutboxBacklogService( LoadOutboxBacklogPort loadOutboxBacklogPort ) {
        this.loadOutboxBacklogPort = loadOutboxBacklogPort;
    }

    @Override
    public OutboxBacklog execute() {
        return loadOutboxBacklogPort.loadBacklog();
    }

}
