package com.example.outboxdemo.inventory.application.domain.model;

/** One line of a stock reservation: how many units of which SKU. Shared by the use case and the output port. */
public record ReservationLine( String sku, int quantity ) {
}
