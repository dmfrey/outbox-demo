package com.example.outboxdemo;

import com.example.outboxdemo.events.OrderPlaced;
import com.example.outboxdemo.events.StockRejected;
import com.example.outboxdemo.events.StockReserved;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;

/**
 * Everything RabbitMQ-specific about this deployment lives here, in the application - not in the
 * shared events library and not in the modules.
 *
 * <p>It is active ONLY when a {@link RabbitTemplate} bean exists. By default there is none (see
 * {@code application.yaml}), so events travel purely in-process. Run with the {@code rabbitmq} profile - or
 * define your own RabbitTemplate - and events are also externalised to the broker.
 *
 * <p>It is an auto-configuration (registered in {@code META-INF/spring/...AutoConfiguration.imports}) ordered
 * after Boot's Rabbit configuration, because {@code @ConditionalOnBean} is only reliable there; and before
 * Modulith's externalisation configuration so our routing replaces its default.
 */
@AutoConfiguration( after = RabbitAutoConfiguration.class,
        beforeName = "org.springframework.modulith.events.config.EventExternalizationAutoConfiguration" )
@ConditionalOnBean( RabbitTemplate.class )
public class MessagingConfiguration {

    static final String EXCHANGE = "domain.events";

    @Bean
    TopicExchange domainEventsExchange() {
        return ExchangeBuilder.topicExchange( EXCHANGE ).durable( true ).build();
    }

    /** Externalised events leave as JSON rather than Java-serialised bytes. */
    @Bean
    MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    /**
     * Which events leave the monolith, and where they go. Because the event records are plain Java
     * (no {@code @Externalized}), the routing is declared here, in code.
     */
    @Bean
    EventExternalizationConfiguration eventExternalization() {
        return EventExternalizationConfiguration.externalizing()
                .selectByPackage( OrderPlaced.class )
                .route( OrderPlaced.class, e -> RoutingTarget.forTarget( EXCHANGE ).andKey( OrderPlaced.ROUTING_KEY ) )
                .route( StockReserved.class, e -> RoutingTarget.forTarget( EXCHANGE ).andKey( StockReserved.ROUTING_KEY ) )
                .route( StockRejected.class, e -> RoutingTarget.forTarget( EXCHANGE ).andKey( StockRejected.ROUTING_KEY ) )
                .build();
    }

}
