package challenge.concurrency;

import java.util.ArrayList;
import java.util.List;

public record Cart(String user, List<String> items) {

    public Cart {
        items = List.copyOf(items); // guarantees unmodifiable defensive copy
    }

    public Cart(String user) {
        this(user, List.of());
    }

    public Cart withItem(String item) {
        List<String> updated = new ArrayList<>(items);
        updated.add(item);
        return new Cart(user, updated);
    }

    public Cart withoutItem(String item) {
        List<String> updated = new ArrayList<>(items);
        updated.remove(item);
        return new Cart(user, updated);
    }
}
