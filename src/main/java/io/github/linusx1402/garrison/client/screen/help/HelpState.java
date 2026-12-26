package io.github.linusx1402.garrison.client.screen.help;

import java.util.HashSet;
import java.util.Set;

/** Which help sections are open, by {@link HelpKeys} key. All folded at first; lives as long as the screen that shows the help. */
public final class HelpState {
    private final Set<String> open = new HashSet<>();

    public boolean isOpen(String key) {
        return open.contains(key);
    }

    public void open(String key) {
        open.add(key);
    }

    public void toggle(String key) {
        if (!open.remove(key)) open.add(key);
    }
}
