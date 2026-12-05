package com.example.outboxdemo.events;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The condition itself, with no containers and no application: the Rabbit-specific beans exist if and only if
 * a RabbitTemplate bean is configured.
 */
class EventsRabbitAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration( AutoConfigurations.of( EventsRabbitAutoConfiguration.class ) );

    @Test
    void backsOffWithoutARabbitTemplate() {
        contextRunner.run( context -> {
            assertThat( context ).doesNotHaveBean( TopicExchange.class );
            assertThat( context ).doesNotHaveBean( MessageConverter.class );
        } );
    }

    @Test
    void activatesWhenARabbitTemplateIsConfigured() {
        contextRunner.withBean( RabbitTemplate.class, () -> new RabbitTemplate( new CachingConnectionFactory( "localhost" ) ) ).run( context -> {
            assertThat( context ).hasSingleBean( TopicExchange.class );
            assertThat( context.getBean( TopicExchange.class ).getName() ).isEqualTo( "domain.events" );
            assertThat( context ).hasSingleBean( MessageConverter.class );
        } );
    }

}
