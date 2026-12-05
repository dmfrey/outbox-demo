package com.example.outboxdemo.events;

import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Everything RabbitMQ-specific, active ONLY when a {@link RabbitTemplate} bean exists.
 *
 * <p>By default there is none (see {@code application.yaml}), so events travel purely in-process through
 * Spring's {@code ApplicationEventPublisher} and Modulith's event publication registry. Activate the
 * {@code rabbitmq} profile - or define your own {@code RabbitTemplate} - and these beans appear and
 * {@code @Externalized} events are also forwarded to the broker.
 *
 * <p>It is an <em>auto-configuration</em> (registered in {@code META-INF/spring/...AutoConfiguration.imports})
 * and ordered {@code after} Boot's Rabbit configuration on purpose: {@code @ConditionalOnBean} only works
 * reliably in auto-configurations, because a plain {@code @Configuration} is evaluated before Boot has
 * created the {@code RabbitTemplate} and would wrongly conclude it is missing.
 */
@AutoConfiguration( after = RabbitAutoConfiguration.class )
@ConditionalOnBean( RabbitTemplate.class )
public class EventsRabbitAutoConfiguration {

    /** Target of every {@code @Externalized( "domain.events::..." )} event. */
    @Bean
    TopicExchange domainEventsExchange() {
        return ExchangeBuilder.topicExchange( "domain.events" ).durable( true ).build();
    }

    /** Externalised events leave as JSON rather than Java-serialised bytes. */
    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

}
