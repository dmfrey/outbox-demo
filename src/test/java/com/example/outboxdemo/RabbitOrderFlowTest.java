package com.example.outboxdemo;

import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * The very same end-to-end scenarios as {@link OrderFlowTest}, but with RabbitMQ switched on. Business
 * behaviour must not depend on the transport: orders, stock and emails work in-process (OrderFlowTest) and
 * with the broker also in the loop (this class).
 */
@ActiveProfiles( "rabbitmq" )
@Import( RabbitContainerConfiguration.class )
class RabbitOrderFlowTest extends OrderFlowTest {
}
