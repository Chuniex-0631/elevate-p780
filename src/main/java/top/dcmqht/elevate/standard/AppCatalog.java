package top.dcmqht.elevate.standard;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** One snapshot of the packages visible to Android's package manager. */
final class AppCatalog {
    static final int ALL = 0, USER = 1, SYSTEM = 2;

    static final class Entry {
        final UUID storageVolume;
        final String pkg, label;
        final boolean system;
        private final String searchLabel;
        private final String searchPackage;

        Entry(String pkg, String label, boolean system, UUID storageVolume) {
            this.pkg = pkg;
            this.label = label;
            this.system = system;
            this.storageVolume = storageVolume;
            searchLabel = label.toLowerCase(Locale.ROOT);
            searchPackage = pkg.toLowerCase(Locale.ROOT);
        }
    }

    static void sort(List<Entry> entries) {
        Collator order = Collator.getInstance();
        order.setStrength(Collator.PRIMARY);
        entries.sort((a, b) -> {
            int byLabel = order.compare(a.label, b.label);
            return byLabel != 0 ? byLabel : a.pkg.compareTo(b.pkg);
        });
    }

    static List<Entry> filter(List<Entry> entries, int filter, String query) {
        String needle = query.trim().toLowerCase(Locale.ROOT);
        if (filter == ALL && needle.isEmpty()) return entries;
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if ((filter == SYSTEM && !entry.system) || (filter == USER && entry.system)) continue;
            if (entry.searchLabel.contains(needle) || entry.searchPackage.contains(needle)) {
                result.add(entry);
            }
        }
        return result;
    }
}
