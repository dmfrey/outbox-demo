package com.example.outboxdemo;

import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Everything the app needs, as throwaway containers: Postgres and Mailpit (RabbitMQ is separate: see RabbitContainerConfiguration) (a fake SMTP server with a web UI/API). */
@TestConfiguration( proxyBeanMethods = false )
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer( DockerImageName.parse( "postgres:17" ) );
    }

    @Bean
    GenericContainer<?> mailpit() {
        return new GenericContainer<>( DockerImageName.parse( "axllent/mailpit:v1.21" ) ).withExposedPorts( 1025, 8025 );
    }

    @Bean
    DynamicPropertyRegistrar mailProperties( GenericContainer<?> mailpit ) {
        return registry -> {
            registry.add( "spring.mail.host", mailpit::getHost );
            registry.add( "spring.mail.port", () -> mailpit.getMappedPort( 1025 ) );
        };
    }

    /** The containers get random ports; print where they are so a person running `bootTestRun` can look inside. */
    @Bean
    ApplicationRunner containerInfo( PostgreSQLContainer postgres, GenericContainer<?> mailpit ) {
        var log = LoggerFactory.getLogger( TestcontainersConfiguration.class );
        return args -> {
            log.info( "Mailpit (fake SMTP) web UI: http://{}:{}", mailpit.getHost(), mailpit.getMappedPort( 8025 ) );
            log.info( "Postgres: {}  user={} password={}", postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword() );
        };
    }

}
