package dev.motdev.inbox;

/** The event as the broker delivers it. messageId is assigned once by the producer and never changes on retry. */
public record OrderPaid(String messageId, long userId, long points) {}
