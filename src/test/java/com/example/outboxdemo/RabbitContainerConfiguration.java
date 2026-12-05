package com.example.outboxdemo;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * RabbitMQ as a throwaway container - only when the {@code rabbitmq} profile is active, mirroring the
 * application itself: no profile, no RabbitMQ, no container.
 */
@TestConfiguration( proxyBeanMethods = false )
@Profile( "rabbitmq" )
public class RabbitContainerConfiguration {

    @Bean
    @ServiceConnection
    RabbitMQContainer rabbit() {
        return new RabbitMQContainer( DockerImageName.parse( "rabbitmq:4-management" ) );
    }

}
