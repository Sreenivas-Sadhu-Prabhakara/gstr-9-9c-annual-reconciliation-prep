package openmsme.gstr9.domain;

/**
 * Rupee amounts as whole paise in a {@code long}: exact, no binary fractions.
 * Parsing accepts Indian or Western digit grouping ("1,23,456.78" or
 * "123,456.78"), a leading minus or accounting brackets, and at most two
 * decimals — a third decimal is refused rather than silently rounded.
 */
public final class Money {

    /** 10^15 paise is ₹10 lakh crore — far above any MSME figure and well inside a long. */
    private static final long LIMIT = 1_000_000_000_000_000L;

    private Money() {
    }

    public static long parse(String raw) {
        String s = raw == null ? "" : raw.trim().replace("₹", "").replace("Rs.", "").replace(" ", "").replace(" ", "");
        if (s.isEmpty() || s.equals("-")) {
            return 0;
        }
        boolean neg = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            neg = true;
            s = s.substring(1, s.length() - 1);
        }
        if (s.startsWith("-")) {
            neg = !neg;
            s = s.substring(1);
        } else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        if (!s.matches("[0-9][0-9,]*(\\.[0-9]*)?|\\.[0-9]+")) {
            throw new IllegalArgumentException("\"" + raw + "\" is not an amount");
        }
        String digits = s.replace(",", "");
        int dot = digits.indexOf('.');
        String whole = dot < 0 ? digits : digits.substring(0, dot);
        String frac = dot < 0 ? "" : digits.substring(dot + 1);
        if (frac.length() > 2) {
            throw new IllegalArgumentException("\"" + raw + "\" has more than two decimals (paise)");
        }
        if (whole.isEmpty()) {
            whole = "0";
        }
        if (whole.length() > 13) {
            throw new IllegalArgumentException("\"" + raw + "\" is too large");
        }
        long paise = Long.parseLong(whole) * 100 + (frac.isEmpty() ? 0 : Long.parseLong((frac + "0").substring(0, 2)));
        if (paise >= LIMIT) {
            throw new IllegalArgumentException("\"" + raw + "\" is too large");
        }
        return neg ? -paise : paise;
    }

    /** "12,34,567.89" in the Indian grouping; negative with a leading minus. */
    public static String format(long paise) {
        boolean neg = paise < 0;
        long abs = Math.abs(paise);
        String whole = Long.toString(abs / 100);
        String frac = String.format("%02d", abs % 100);
        StringBuilder b = new StringBuilder();
        if (whole.length() <= 3) {
            b.append(whole);
        } else {
            String head = whole.substring(0, whole.length() - 3);
            String tail = whole.substring(whole.length() - 3);
            StringBuilder h = new StringBuilder();
            for (int i = 0; i < head.length(); i++) {
                if (i > 0 && (head.length() - i) % 2 == 0) {
                    h.append(',');
                }
                h.append(head.charAt(i));
            }
            b.append(h).append(',').append(tail);
        }
        return (neg ? "-" : "") + b + "." + frac;
    }

    /** Plain "1234567.89" for CSV, so a spreadsheet reads it as a number. */
    public static String plain(long paise) {
        long abs = Math.abs(paise);
        return (paise < 0 ? "-" : "") + abs / 100 + "." + String.format("%02d", abs % 100);
    }
}
