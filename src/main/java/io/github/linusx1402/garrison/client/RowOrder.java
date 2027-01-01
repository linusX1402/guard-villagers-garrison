package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.client.orders.PlaceOrder;
import java.util.Comparator;

/**
 * The order of guard rows inside a list section: A to Z by the name shown, ignoring case; an unnamed guard ("Guard 12") sorts by
 * its number, so 2 comes before 12. A camel pair is sorted by its front rider's name. Pure, shared by both guard screens.
 */
public final class RowOrder {
    private RowOrder() {}

    public static final Comparator<String> COMPARATOR = PlaceOrder.INSTANCE;
}
