package com.example.outboxdemo;

import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** With the rabbitmq profile Boot creates a RabbitTemplate - and every RabbitMQ adapter follows it. */
@ActiveProfiles( "rabbitmq" )
@Import( RabbitContainerConfiguration.class )
class RabbitModeTest extends AbstractIntegrationTest {

    @Autowired ApplicationContext context;
    @Autowired PublishOutboxMessagesPort publisher;

    @Test
    void theRelayPublishesToTheBrokerAndTheTopologyIsDeclared() {
        assertThat( context.getBeanNamesForType( RabbitTemplate.class ) ).hasSize( 1 );
        assertThat( publisher.getClass().getSimpleName() ).isEqualTo( "RabbitOutboxPublisherAdapter" );
        // outbox + order + inventory + notification
        assertThat( context.getBeansOfType( Declarables.class ) ).hasSize( 4 );
    }

}
