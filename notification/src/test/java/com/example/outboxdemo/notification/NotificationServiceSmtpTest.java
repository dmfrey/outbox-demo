package com.example.outboxdemo.notification;

import com.example.outboxdemo.notification.OrderNotification.Kind;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The notification module ALONE against a real SMTP server (Mailpit in a container). The same
 * {@link NotificationService} is used by the monolith and by notification-service.
 */
@Testcontainers
class NotificationServiceSmtpTest {

    @Container
    static final GenericContainer<?> mailpit =
            new GenericContainer<>( DockerImageName.parse( "axllent/mailpit:v1.21" ) ).withExposedPorts( 1025, 8025 );

    @Test
    void theEmailArrivesAtTheSmtpServer() throws Exception {
        var mailSender = new JavaMailSenderImpl();
        mailSender.setHost( mailpit.getHost() );
        mailSender.setPort( mailpit.getMappedPort( 1025 ) );
        var orderId = UUID.randomUUID();

        new NotificationService( mailSender ).send( new OrderNotification( orderId, "grace@example.com", Kind.BACKORDERED ) );

        var request = HttpRequest.newBuilder(
                URI.create( "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort( 8025 ) + "/api/v1/messages" ) ).build();
        var body = HttpClient.newHttpClient().send( request, HttpResponse.BodyHandlers.ofString() ).body();
        assertThat( body ).contains( "grace@example.com" ).contains( "Your order " + orderId + " is backordered" );
    }

}
