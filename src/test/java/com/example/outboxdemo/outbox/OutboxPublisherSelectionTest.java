package com.example.outboxdemo.outbox;

import com.example.outboxdemo.outbox.adapter.out.inprocess.OutboxInProcessAutoConfiguration;
import com.example.outboxdemo.outbox.adapter.out.messaging.OutboxRabbitAutoConfiguration;
import com.example.outboxdemo.outbox.application.port.out.PublishOutboxMessagesPort;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The selection rule itself, with no containers and no application: the RabbitMQ publisher is used if and only
 * if a RabbitTemplate bean is configured; otherwise the in-process publisher is the fallback.
 */
class OutboxPublisherSelectionTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration( AutoConfigurations.of( OutboxRabbitAutoConfiguration.class, OutboxInProcessAutoConfiguration.class ) );

    @Test
    void usesTheInProcessPublisherWithoutARabbitTemplate() {
        contextRunner.run( context -> {
            assertThat( context ).hasSingleBean( PublishOutboxMessagesPort.class );
            assertThat( context.getBean( PublishOutboxMessagesPort.class ).getClass().getSimpleName() )
                    .isEqualTo( "SpringEventOutboxPublisherAdapter" );
        } );
    }

    @Test
    void usesTheRabbitPublisherWhenARabbitTemplateIsConfigured() {
        contextRunner.withBean( RabbitTemplate.class, () -> new RabbitTemplate( new CachingConnectionFactory( "localhost" ) ) )
                .run( context -> {
                    assertThat( context ).hasSingleBean( PublishOutboxMessagesPort.class );
                    assertThat( context.getBean( PublishOutboxMessagesPort.class ).getClass().getSimpleName() )
                            .isEqualTo( "RabbitOutboxPublisherAdapter" );
                } );
    }

}
