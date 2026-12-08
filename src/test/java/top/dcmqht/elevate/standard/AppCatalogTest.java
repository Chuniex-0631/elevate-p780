package top.dcmqht.elevate.standard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Plain JVM regression cases for the application's package list. */
public final class AppCatalogTest {
    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"));
        AppCatalog.Entry a = new AppCatalog.Entry("example.notes", "便签", false, null);
        AppCatalog.Entry b = new AppCatalog.Entry("android.info", "INFO", true, null);
        AppCatalog.Entry c = new AppCatalog.Entry("example.info", "INFO", false, null);
        List<AppCatalog.Entry> all = Arrays.asList(a, b, c);
        equal(Arrays.asList(b, c), AppCatalog.filter(all, AppCatalog.ALL, "  info "));
        equal(Collections.singletonList(b), AppCatalog.filter(all, AppCatalog.SYSTEM, "INFO"));
        equal(Collections.singletonList(c), AppCatalog.filter(all, AppCatalog.USER, "example.i"));
        equal(Collections.singletonList(a), AppCatalog.filter(all, AppCatalog.ALL, "便签"));
        equal(Collections.emptyList(), AppCatalog.filter(all, AppCatalog.ALL, "other"));
        equal(all, AppCatalog.filter(all, AppCatalog.ALL, ""));
        List<AppCatalog.Entry> tied = new ArrayList<>(Arrays.asList(c, b));
        AppCatalog.sort(tied);
        equal(Arrays.asList(b, c), tied);
    }
}
