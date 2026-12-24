package io.github.linusx1402.garrison.client.orders;

import java.util.Comparator;
import java.util.Locale;

/**
 * The order of marked places in a list: A to Z by shown name, ignoring case, with runs of digits compared as numbers
 * ("Post 2" before "Post 10"). Names that only differ in case or in leading zeros keep a fixed order, so a list never flickers.
 */
public final class PlaceOrder implements Comparator<String> {
    public static final PlaceOrder INSTANCE = new PlaceOrder();

    private PlaceOrder() {}

    @Override
    public int compare(String a, String b) {
        String x = a.toLowerCase(Locale.ROOT);
        String y = b.toLowerCase(Locale.ROOT);
        int i = 0;
        int j = 0;
        while (i < x.length() && j < y.length()) {
            char cx = x.charAt(i);
            char cy = y.charAt(j);
            if (isDigit(cx) && isDigit(cy)) {
                int ei = end(x, i);
                int ej = end(y, j);
                String nx = strip(x.substring(i, ei));
                String ny = strip(y.substring(j, ej));
                if (nx.length() != ny.length()) return Integer.compare(nx.length(), ny.length());
                int c = nx.compareTo(ny);
                if (c != 0) return c;
                i = ei;
                j = ej;
            } else {
                if (cx != cy) return Character.compare(cx, cy);
                i++;
                j++;
            }
        }
        int rest = Integer.compare(x.length() - i, y.length() - j);
        return rest != 0 ? rest : a.compareTo(b);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static int end(String s, int from) {
        int e = from;
        while (e < s.length() && isDigit(s.charAt(e))) e++;
        return e;
    }

    private static String strip(String digits) {
        int k = 0;
        while (k < digits.length() - 1 && digits.charAt(k) == '0') k++;
        return digits.substring(k);
    }
}
