package dev.motdev.flashsale;

/** One attempt to buy one unit. Returns true when an order row was created. */
public interface Checkout {
    boolean buy(long productId, long userId);
}
