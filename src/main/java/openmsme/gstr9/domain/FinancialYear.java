package openmsme.gstr9.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** An Indian financial year, April to March, written "2025-26". */
public record FinancialYear(int startYear) {

    public FinancialYear {
        if (startYear < 2017 || startYear > 2100) {
            throw new IllegalArgumentException("financial year must start between 2017 (GST began July 2017) and 2100");
        }
    }

    public static FinancialYear parse(String raw) {
        String s = raw == null ? "" : raw.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{4})\\s*[-/–]\\s*(\\d{2}|\\d{4})").matcher(s);
        if (!m.matches()) {
            throw new IllegalArgumentException("financial year \"" + s + "\" should look like 2025-26");
        }
        int start = Integer.parseInt(m.group(1));
        int end = Integer.parseInt(m.group(2));
        int expected = m.group(2).length() == 2 ? (start + 1) % 100 : start + 1;
        if (end != expected) {
            throw new IllegalArgumentException("financial year \"" + s + "\" must run April " + start + " to March " + (start + 1));
        }
        return new FinancialYear(start);
    }

    public YearMonth first() {
        return YearMonth.of(startYear, 4);
    }

    public YearMonth last() {
        return YearMonth.of(startYear + 1, 3);
    }

    public boolean contains(YearMonth m) {
        return !m.isBefore(first()) && !m.isAfter(last());
    }

    public List<YearMonth> months() {
        List<YearMonth> out = new ArrayList<>();
        for (YearMonth m = first(); !m.isAfter(last()); m = m.plusMonths(1)) {
            out.add(m);
        }
        return out;
    }

    /** CGST Act s.44: the annual return is due by 31 December following the end of the year (extensions are by notification). */
    public LocalDate statutoryDueDate() {
        return LocalDate.of(startYear + 1, 12, 31);
    }

    @Override
    public String toString() {
        return startYear + "-" + String.format("%02d", (startYear + 1) % 100);
    }
}
