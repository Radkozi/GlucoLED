package pl.radek.glucoled;

/** Język interfejsu: polski / angielski. */
final class L {
    private L() {}

    static boolean en() {
        return "en".equals(Settings.lang());
    }

    /** Tekst w wybranym języku. */
    static String t(String pl, String en) {
        return en() ? en : pl;
    }
}
