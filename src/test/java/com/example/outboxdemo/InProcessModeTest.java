package com.example.outboxdemo;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.amqp.core.TopicExchange;

import static org.assertj.core.api.Assertions.assertThat;

/** The default: no profile, no RabbitMQ container - and no RabbitMQ anything in the application context. */
class InProcessModeTest extends AbstractIntegrationTest {

    @Autowired ApplicationContext context;

    @Test
    void thereIsNoRabbitTemplateAndNothingThatDependsOnOne() {
        assertThat( context.getBeanNamesForType( RabbitTemplate.class ) ).isEmpty();
        assertThat( context.getBeanNamesForType( TopicExchange.class ) ).isEmpty();
        assertThat( context.containsBean( "jsonMessageConverter" ) ).isFalse();
    }

}
