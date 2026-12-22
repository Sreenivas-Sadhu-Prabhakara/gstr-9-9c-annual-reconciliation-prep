package openmsme.gstr9.domain;

import java.util.Locale;

/**
 * The monthly return figures the tool ingests: one code per line of GSTR-1,
 * GSTR-3B and GSTR-2B that GSTR-9 is built from. Each row of an import is
 * (form, month, line code, value, IGST, CGST, SGST/UTGST, cess).
 */
public enum Line {

    // ---- GSTR-1: outward supplies, as filed (net of amendments shown separately) ----
    B2C(Form.GSTR1, "Supplies to unregistered persons (B2C, large and small)", Kind.SUPPLY),
    B2B(Form.GSTR1, "Supplies to registered persons (B2B)", Kind.SUPPLY),
    EXP_WPAY(Form.GSTR1, "Exports on payment of tax", Kind.SUPPLY),
    SEZ_WPAY(Form.GSTR1, "Supplies to SEZ on payment of tax", Kind.SUPPLY),
    DEEMED(Form.GSTR1, "Deemed exports", Kind.SUPPLY),
    ADV(Form.GSTR1, "Advances on which tax paid, invoice not yet issued (net of adjustments)", Kind.SUPPLY),
    CN(Form.GSTR1, "Credit notes on taxable supplies", Kind.SUPPLY),
    DN(Form.GSTR1, "Debit notes on taxable supplies", Kind.SUPPLY),
    AMD_PLUS(Form.GSTR1, "Amendments to taxable supplies (+)", Kind.SUPPLY),
    AMD_MINUS(Form.GSTR1, "Amendments to taxable supplies (-)", Kind.SUPPLY),
    EXP_WOPAY(Form.GSTR1, "Exports without payment of tax (LUT/bond)", Kind.VALUE),
    SEZ_WOPAY(Form.GSTR1, "Supplies to SEZ without payment of tax", Kind.VALUE),
    RCM_OUT(Form.GSTR1, "Supplies on which the recipient pays tax under reverse charge", Kind.VALUE),
    ECO_OUT(Form.GSTR1, "Supplies through e-commerce operators who pay the tax under section 9(5), tables 14(b) and 14A(b) (FY 2023-24 onwards)",
            Kind.VALUE, FormLayout.ECO_ROWS),
    EXEMPT(Form.GSTR1, "Exempted supplies", Kind.VALUE),
    NIL(Form.GSTR1, "Nil-rated supplies", Kind.VALUE),
    NONGST(Form.GSTR1, "Non-GST supplies", Kind.VALUE),
    CN_NT(Form.GSTR1, "Credit notes on supplies not taxable", Kind.VALUE),
    DN_NT(Form.GSTR1, "Debit notes on supplies not taxable", Kind.VALUE),
    AMD_NT_PLUS(Form.GSTR1, "Amendments to supplies not taxable (+)", Kind.VALUE),
    AMD_NT_MINUS(Form.GSTR1, "Amendments to supplies not taxable (-)", Kind.VALUE),

    // ---- GSTR-3B ----
    T31A(Form.GSTR3B, "3.1(a) Outward taxable supplies (other than zero-rated, nil-rated and exempted)", Kind.SUPPLY),
    T31B(Form.GSTR3B, "3.1(b) Outward taxable supplies (zero-rated)", Kind.SUPPLY),
    T31C(Form.GSTR3B, "3.1(c) Other outward supplies (nil-rated, exempted)", Kind.VALUE),
    T31D(Form.GSTR3B, "3.1(d) Inward supplies liable to reverse charge", Kind.SUPPLY),
    T31E(Form.GSTR3B, "3.1(e) Non-GST outward supplies", Kind.VALUE),
    T311I(Form.GSTR3B, "3.1.1(i) Supplies on which you, the e-commerce operator, pay tax under section 9(5) (FY 2023-24 onwards)",
            Kind.SUPPLY, FormLayout.ECO_ROWS),
    T4A1(Form.GSTR3B, "4(A)(1) ITC: import of goods", Kind.TAX),
    T4A2(Form.GSTR3B, "4(A)(2) ITC: import of services", Kind.TAX),
    T4A3(Form.GSTR3B, "4(A)(3) ITC: inward supplies liable to reverse charge", Kind.TAX),
    T4A4(Form.GSTR3B, "4(A)(4) ITC: inward supplies from ISD", Kind.TAX),
    T4A5(Form.GSTR3B, "4(A)(5) ITC: all other ITC", Kind.TAX),
    T4B1(Form.GSTR3B, "4(B)(1) ITC reversed as per the rules (and s.17(5))", Kind.TAX),
    T4B2(Form.GSTR3B, "4(B)(2) ITC reversed: others", Kind.TAX),
    PAYABLE(Form.GSTR3B, "Tax payable (table 6.1)", Kind.TAX),
    PAID_ITC(Form.GSTR3B, "Tax paid through ITC (table 6.1)", Kind.TAX),
    PAID_CASH(Form.GSTR3B, "Tax paid in cash (table 6.1)", Kind.TAX),
    INTEREST(Form.GSTR3B, "Interest paid", Kind.TAX),
    LATE_FEE(Form.GSTR3B, "Late fee paid", Kind.TAX),

    // ---- GSTR-2B ----
    ITC_2B(Form.GSTR2B, "ITC available as per GSTR-2B (inward supplies other than imports and reverse charge)", Kind.TAX);

    public enum Form {
        GSTR1("GSTR-1"), GSTR3B("GSTR-3B"), GSTR2B("GSTR-2B");

        private final String label;

        Form(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static Form parse(String raw) {
            String s = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replace("-", "").replace(" ", "");
            for (Form f : values()) {
                if (f.name().equals(s)) {
                    return f;
                }
            }
            throw new IllegalArgumentException("form \"" + raw + "\" must be GSTR-1, GSTR-3B or GSTR-2B");
        }
    }

    /** SUPPLY = value and tax; VALUE = a value with no tax; TAX = tax only, no value. */
    public enum Kind {
        SUPPLY, VALUE, TAX
    }

    private final Form form;
    private final String label;
    private final Kind kind;
    private final FormLayout since;

    Line(Form form, String label, Kind kind) {
        this(form, label, kind, FormLayout.ORIGINAL);
    }

    Line(Form form, String label, Kind kind, FormLayout since) {
        this.form = form;
        this.label = label;
        this.kind = kind;
        this.since = since;
    }

    /** Refuses a line whose GSTR-9 row does not exist for the year, so the figure is not dropped in silence. */
    public void checkYear(FinancialYear fy) {
        if (!FormLayout.of(fy).has(since)) {
            throw new IllegalArgumentException(name() + " has no row in the GSTR-9 for " + fy + "; the row exists from " + since.firstYear());
        }
    }

    public Form form() {
        return form;
    }

    public String label() {
        return label;
    }

    public Kind kind() {
        return kind;
    }

    /** The code written in an import file: the enum name, with 3B codes also accepted as "3.1a", "4A5" and so on. */
    public String code() {
        return name();
    }

    public static Line parse(Form form, String raw) {
        String s = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT).replace("(", "").replace(")", "")
                .replace(" ", "").replace(".", "");
        if (form == Form.GSTR3B && s.matches("31[A-E]|311I|4[AB][0-9]")) {
            s = "T" + s;
        }
        if (form == Form.GSTR2B && (s.equals("ITC") || s.isEmpty())) {
            s = "ITC_2B";
        }
        for (Line l : values()) {
            if (l.name().equals(s)) {
                if (l.form != form) {
                    throw new IllegalArgumentException("line " + raw + " belongs to " + l.form.label() + ", not " + form.label());
                }
                return l;
            }
        }
        throw new IllegalArgumentException("unknown " + form.label() + " line \"" + raw + "\"");
    }

    /** Refuses tax on a value-only line, and a value on a tax-only line, so a misplaced column is caught. */
    public Amount check(Amount a) {
        if (kind == Kind.VALUE && !a.taxOnly().isZero()) {
            throw new IllegalArgumentException(name() + " carries a value only; tax columns must be empty");
        }
        if (kind == Kind.TAX && a.value() != 0) {
            throw new IllegalArgumentException(name() + " carries tax only; the value column must be empty");
        }
        return a;
    }
}
