package com.example.outboxdemo;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** With the rabbitmq profile Boot creates a RabbitTemplate - and the RabbitMQ-specific beans follow it. */
@ActiveProfiles( "rabbitmq" )
@Import( RabbitContainerConfiguration.class )
class RabbitModeTest extends AbstractIntegrationTest {

    @Autowired ApplicationContext context;

    @Test
    void theRabbitTemplateExistsAndTheEventsExchangeFollowsIt() {
        assertThat( context.getBeanNamesForType( RabbitTemplate.class ) ).hasSize( 1 );
        assertThat( context.getBean( TopicExchange.class ).getName() ).isEqualTo( "domain.events" );
    }

}
