package openmsme.gstr9.domain;

/**
 * Year-level figures that the monthly returns do not carry and the preparer
 * must supply: the ITC break-ups GSTR-9 asks for, reversals by reason, the
 * GSTR-2B and import figures for table 8, and the GSTR-9C adjustments that take
 * books turnover and books ITC to the return.
 *
 * <p>{@code sign} is how the line enters its total: +1 adds, -1 subtracts,
 * 0 means the preparer enters it with its own sign (a ± adjustment). {@code since}
 * is the form layout that brought the row in; {@code revised} is the wording from
 * FY 2024-25, where the row's meaning changed.
 */
public enum Input {

    // GSTR-9 table 6
    ITC_PREV_FY("9", "6A1", "Of 3B 4(A)(5): last year's ITC taken this year, first time or reclaimed (not reclaims under rule 37 or 37A)", 1),
    ITC_PREV_FY_IMPORTS("9", "6A1", "Of 3B 4(A)(1): last year's import IGST credit taken this year", 1),
    ITC_CAPITAL_GOODS("9", "6B", "Of table 6B: ITC on capital goods", Shape.TAX, 1),
    ITC_INPUT_SERVICES("9", "6B", "Of table 6B: ITC on input services", Shape.TAX, 1),
    ITC_RCM_UNREGISTERED("9", "6C", "Of 3B 4(A)(3): reverse-charge ITC on supplies from unregistered persons", Shape.TAX, 1),
    ITC_RECLAIMED("9", "6H", "ITC reclaimed (reversed earlier, re-availed this year) included in 3B 4(A)(5)", Shape.TAX, 1,
            "ITC reclaimed this year, included in 3B 4(A)(5): this year's credit, or any year's under rule 37 or 37A. Other reclaims of last year's credit go in 6A1"),
    ITC_OTHER("9", "6M", "Any other ITC availed (not in 3B table 4A)", Shape.TAX, 1,
            "ITC availed through FORM ITC-01, ITC-02 or ITC-02A (not in 3B table 4A)"),
    // GSTR-9 table 7
    REV_RULE37("9", "7A", "ITC reversed under rule 37 (supplier not paid within 180 days)", Shape.TAX, 1),
    REV_RULE37A("9", "7A1", "ITC reversed under rule 37A (supplier did not file GSTR-3B)", 1),
    REV_RULE38("9", "7A2", "ITC reversed under rule 38 (banks and financial institutions)", 1),
    REV_RULE39("9", "7B", "ITC reversed under rule 39 (ISD)", Shape.TAX, 1),
    REV_RULE42("9", "7C", "ITC reversed under rule 42 (inputs/services used for exempt supplies)", Shape.TAX, 1),
    REV_RULE43("9", "7D", "ITC reversed under rule 43 (capital goods used for exempt supplies)", Shape.TAX, 1),
    REV_17_5("9", "7E", "ITC reversed under section 17(5) (blocked credits)", Shape.TAX, 1),
    REV_OTHER("9", "7H", "Other reversals", Shape.TAX, 1, "Other reversals (not rule 37A or 38)"),
    // GSTR-9 table 8
    ITC_2B_LAST_YEAR("9", "8A", "In this year's GSTR-2B: ITC on last year's invoices (taken out of 8A)", Shape.TAX, -1, FormLayout.ECO_ROWS),
    ITC_2B_NEXT_YEAR("9", "8A", "In next year's GSTR-2B, April to October: ITC on this year's invoices (added to 8A)", Shape.TAX, 1, FormLayout.ECO_ROWS),
    ITC_NEXT_FY("9", "8C", "ITC on this year's inward supplies availed in the next year's returns", Shape.TAX, 1,
            "ITC on this year's inward supplies availed for the first time in the next year's returns (not credit claimed and reversed this year, then reclaimed)"),
    ITC_NOT_AVAILED("9", "8E", "ITC available but not availed", Shape.TAX, 1),
    ITC_INELIGIBLE("9", "8F", "ITC available but ineligible", Shape.TAX, 1),
    IGST_IMPORTS_PAID("9", "8G", "IGST paid on import of goods (bill of entry / ICEGATE)", Shape.TAX, 1),
    IMPORT_NEXT_FY("9", "8H1", "Of 8G: IGST credit on this year's imports availed in the next year", 1),
    IMPORT_NOT_AVAILED("9", "8J", "IGST on import of goods available but not availed", Shape.TAX, 1),

    // GSTR-9C table 5: books turnover to annual-return turnover
    UNBILLED_OPEN("9C", "5B", "Unbilled revenue at the beginning of the year", Shape.VALUE, 1),
    ADV_CLOSE("9C", "5C", "Unadjusted advances at the end of the year", Shape.VALUE, 1),
    DEEMED_SUPPLY("9C", "5D", "Deemed supply under Schedule I", Shape.VALUE, 1),
    CN_AFTER_FY("9C", "5E", "Credit notes issued after the end of the year but reflected in the annual return", Shape.VALUE, -1),
    TRADE_DISCOUNT("9C", "5F", "Trade discounts in the books but not permissible under GST", Shape.VALUE, 1),
    UNBILLED_CLOSE("9C", "5H", "Unbilled revenue at the end of the year", Shape.VALUE, -1),
    ADV_OPEN("9C", "5I", "Unadjusted advances at the beginning of the year", Shape.VALUE, -1),
    CN_NOT_PERMISSIBLE("9C", "5J", "Credit notes in the books but not permissible under GST", Shape.VALUE, 1),
    SEZ_TO_DTA("9C", "5K", "Adjustment for supply of goods by SEZ units to DTA units", Shape.VALUE, -1),
    COMPOSITION("9C", "5L", "Turnover for the period under the composition scheme", Shape.VALUE, -1),
    SEC15("9C", "5M", "Adjustments in turnover under section 15 and its rules (±)", Shape.VALUE, 0),
    FOREX("9C", "5N", "Adjustments for foreign exchange fluctuations (±)", Shape.VALUE, 0),
    OTHER_TURNOVER("9C", "5O", "Adjustments for reasons not listed above (±)", Shape.VALUE, 0),
    // GSTR-9C table 12: books ITC to annual-return ITC
    ITC_EARLIER_FY("9C", "12B", "ITC booked in earlier years, claimed in this year", Shape.TAX, 1,
            "ITC booked in earlier years, claimed in this year. GSTR-9 7J leaves out its 6A1 part (not reclaims under rule 37 or 37A, which are in 6H), so that part comes up again in 12F, to explain in table 13"),
    ITC_LATER_FY("9C", "12C", "ITC booked in this year, to be claimed in later years", Shape.TAX, -1);

    public enum Shape {
        VALUE, TAX
    }

    private final String form;
    private final String ref;
    private final String label;
    private final Shape shape;
    private final int sign;
    private final FormLayout since;
    private final String revised;

    Input(String form, String ref, String label, Shape shape, int sign) {
        this(form, ref, label, shape, sign, FormLayout.ORIGINAL, label);
    }

    /** A row the form has always had, reworded from FY 2024-25. */
    Input(String form, String ref, String label, Shape shape, int sign, String revised) {
        this(form, ref, label, shape, sign, FormLayout.ORIGINAL, revised);
    }

    /** A tax row that exists from FY 2024-25. */
    Input(String form, String ref, String label, int sign) {
        this(form, ref, label, Shape.TAX, sign, FormLayout.CURRENT_YEAR_ITC, label);
    }

    Input(String form, String ref, String label, Shape shape, int sign, FormLayout since) {
        this(form, ref, label, shape, sign, since, label);
    }

    Input(String form, String ref, String label, Shape shape, int sign, FormLayout since, String revised) {
        this.form = form;
        this.ref = ref;
        this.label = label;
        this.shape = shape;
        this.sign = sign;
        this.since = since;
        this.revised = revised;
    }

    public boolean appliesTo(FinancialYear fy) {
        return FormLayout.of(fy).has(since);
    }

    /** The label as the form for this year means it. */
    public String label(FinancialYear fy) {
        if (!FormLayout.of(fy).has(FormLayout.CURRENT_YEAR_ITC)) {
            return label;
        }
        // A reversal of last year's credit is reported nowhere in this year's form (GSTN FAQ 30). Rule 37A reversals usually are that.
        return form.equals("9") && ref.startsWith("7") ? revised + ". This year's credit only: leave out a reversal of last year's" : revised;
    }

    public String form() {
        return form;
    }

    public String ref() {
        return ref;
    }

    public String label() {
        return label;
    }

    public Shape shape() {
        return shape;
    }

    public int sign() {
        return sign;
    }

    /** Keeps only the fields this input carries, and refuses a negative where the form fixes the sign. */
    public Amount check(Amount a) {
        Amount kept = shape == Shape.VALUE ? a.valueOnly() : a.taxOnly();
        if (sign != 0 && (kept.value() < 0 || kept.igst() < 0 || kept.cgst() < 0 || kept.sgst() < 0 || kept.cess() < 0)) {
            throw new IllegalArgumentException(ref + " " + label + ": enter a positive amount; the form fixes its sign");
        }
        return kept;
    }
}
