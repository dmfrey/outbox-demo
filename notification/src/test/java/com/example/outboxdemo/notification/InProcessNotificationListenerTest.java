package com.example.outboxdemo.notification;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The switch that makes extraction possible: while notification lives in the monolith the in-process
 * listener is on (by default); once the module runs as its own service it is turned off.
 */
class InProcessNotificationListenerTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean( NotificationService.class, () -> new NotificationService( new JavaMailSenderImpl() ) )
            .withUserConfiguration( InProcessNotificationListener.class );

    @Test
    void isActiveByDefault() {
        contextRunner.run( context -> assertThat( context ).hasSingleBean( InProcessNotificationListener.class ) );
    }

    @Test
    void canBeSwitchedOffForTheExtractedService() {
        contextRunner.withPropertyValues( "notification.in-process.enabled=false" )
                .run( context -> assertThat( context ).doesNotHaveBean( InProcessNotificationListener.class ) );
    }

}
