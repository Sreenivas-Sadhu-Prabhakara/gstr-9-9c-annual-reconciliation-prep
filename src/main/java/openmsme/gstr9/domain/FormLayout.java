package openmsme.gstr9.domain;

/**
 * Which rows and formulas GSTR-9 and GSTR-9C have for a financial year. The forms
 * were revised twice since the first years of GST, and a year keeps the layout it
 * was notified with, so everything that depends on the year asks here.
 */
public enum FormLayout {

    ORIGINAL(2017, "CGST Rules, rule 80", "The layout before supplies under section 9(5) had their own rows. 8B is 6B + 6H."),

    /** Inserts 4G1 and 5C1; 5N becomes 4N + 5M - 4G - 4G1; 8A holds this year's invoices only. */
    ECO_ROWS(2023, "Notification 12/2024-Central Tax, 10 July 2024, para 39",
            "Rows 4G1 and 5C1 hold supplies on which an e-commerce operator pays tax under section 9(5). "
                    + "8A holds this year's invoices only: take last year's out through the year inputs. 8B is still 6B + 6H."),

    /** Inserts 6A1, 6A2, 7A1, 7A2, 8H1 and 9C 7D1; 6J = 6I - 6A2; 8B = 6B; 8I = G - (H + H1). */
    CURRENT_YEAR_ITC(2024, "Notification 13/2025-Central Tax, 17 September 2025, paras 9 and 10",
            "Last year's credit goes in 6A1 and stays out of 6B to 6H, 7J and 8B. 8B is 6B only, so credit reclaimed in 6H does not "
                    + "count against GSTR-2B. Table 7 holds reversals of this year's credit only. "
                    + "GSTR-9C table 17 (late fee) is worked out by the portal and is not in this tool.");

    private final int firstYear;
    private final String source;
    private final String note;

    FormLayout(int firstYear, String source, String note) {
        this.firstYear = firstYear;
        this.source = source;
        this.note = note;
    }

    public static FormLayout of(FinancialYear fy) {
        FormLayout found = ORIGINAL;
        for (FormLayout l : values()) {
            if (fy.startYear() >= l.firstYear) {
                found = l;
            }
        }
        return found;
    }

    /** True if a year with this layout has the rows that {@code other} brought in. */
    public boolean has(FormLayout other) {
        return compareTo(other) >= 0;
    }

    public FinancialYear firstYear() {
        return new FinancialYear(firstYear);
    }

    public String source() {
        return source;
    }

    public String note() {
        return note;
    }
}
