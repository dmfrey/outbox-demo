package com.example.outboxdemo;

import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/** The default: no profile, no RabbitMQ container - and no RabbitMQ anything in the application context. */
class InProcessModeTest extends AbstractIntegrationTest {

    @Autowired ApplicationContext context;
    @Autowired PublishOutboxMessagesPort publisher;

    @Test
    void theRelayPublishesInProcessAndNothingRabbitIsConfigured() {
        assertThat( publisher.getClass().getSimpleName() ).isEqualTo( "SpringEventOutboxPublisherAdapter" );
        assertThat( context.getBeanNamesForType( RabbitTemplate.class ) ).isEmpty();
        assertThat( context.getBeansOfType( Declarables.class ) ).isEmpty();
    }

}
