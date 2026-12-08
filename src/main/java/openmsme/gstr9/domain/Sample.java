package openmsme.gstr9.domain;

import java.time.YearMonth;

/**
 * The worked example: a made-up engineering firm, FY 2025-26, with the kinds of
 * gaps a real year has — an invoice left out of one month's GSTR-3B and caught
 * up later, one never paid, ITC availed ahead of GSTR-2B, scrap sales in the
 * books but not in the returns, and ITC booked in March but claimed in April.
 * Also the format reference for the two import files.
 */
public final class Sample {

    public static final String GSTIN = "29AAAAA0000A1Z5";
    public static final String NAME = "Sample Engineering Works (example data)";
    public static final FinancialYear FY = new FinancialYear(2025);

    private Sample() {
    }

    public static String returnsCsv() {
        StringBuilder b = new StringBuilder("form,month,line,value,igst,cgst,sgst,cess\n");
        for (YearMonth m : FY.months()) {
            int mo = m.getMonthValue();
            long b2b = 50_00_000 + (mo == 10 ? 1_00_000 : 0) + (mo == 2 ? 2_00_000 : 0);
            long b2c = 2_00_000;
            long cn = mo == 11 ? 3_00_000 : 0;
            long exports = (mo == 9 || mo == 12 || mo == 3) ? 10_00_000 : 0;
            long exempt = mo == 6 ? 1_20_000 : 0;
            long rcm = (mo == 6 || mo == 9 || mo == 12 || mo == 3) ? 50_000 : 0;
            // GSTR-1
            row(b, "GSTR-1", m, "B2B", b2b, true);
            row(b, "GSTR-1", m, "B2C", b2c, true);
            if (cn > 0) {
                row(b, "GSTR-1", m, "CN", cn, true);
            }
            if (exports > 0) {
                b.append("GSTR-1,").append(m).append(",EXP_WOPAY,").append(exports).append(",,,,\n");
            }
            if (exempt > 0) {
                b.append("GSTR-1,").append(m).append(",EXEMPT,").append(exempt).append(",,,,\n");
            }
            // GSTR-3B: October leaves out a ₹1 lakh invoice that January catches up; February's ₹2 lakh is never paid.
            long t31a = b2b + b2c - cn - (mo == 10 ? 1_00_000 : 0) + (mo == 1 ? 1_00_000 : 0) - (mo == 2 ? 2_00_000 : 0);
            row(b, "GSTR-3B", m, "3.1a", t31a, true);
            if (exports > 0) {
                b.append("GSTR-3B,").append(m).append(",3.1b,").append(exports).append(",0,0,0,0\n");
            }
            if (exempt > 0) {
                b.append("GSTR-3B,").append(m).append(",3.1c,").append(exempt).append(",,,,\n");
            }
            if (rcm > 0) {
                row(b, "GSTR-3B", m, "3.1d", rcm, true);
                b.append("GSTR-3B,").append(m).append(",4A3,,0,").append(half(rcm)).append(',').append(half(rcm)).append(",0\n");
            }
            long itc = 2_70_000 + (mo == 12 ? 20_000 : 0);
            b.append("GSTR-3B,").append(m).append(",4A5,,0,").append(itc).append(',').append(itc).append(",0\n");
            long blocked = mo == 8 ? 10_000 : 0;
            if (blocked > 0) {
                b.append("GSTR-3B,").append(m).append(",4B1,,0,").append(blocked).append(',').append(blocked).append(",0\n");
            }
            long payable = half(t31a) + half(rcm);
            long viaItc = Math.min(payable, itc + half(rcm) - blocked);
            b.append("GSTR-3B,").append(m).append(",PAYABLE,,0,").append(payable).append(',').append(payable).append(",0\n");
            b.append("GSTR-3B,").append(m).append(",PAID_ITC,,0,").append(viaItc).append(',').append(viaItc).append(",0\n");
            if (payable > viaItc) {
                b.append("GSTR-3B,").append(m).append(",PAID_CASH,,0,").append(payable - viaItc).append(',').append(payable - viaItc).append(",0\n");
            }
            // GSTR-2B: December's extra ₹20,000 is not in 2B; March's 2B has an invoice availed only next April.
            long in2b = 2_70_000 + (mo == 3 ? 15_000 : 0);
            b.append("GSTR-2B,").append(m).append(",ITC,,0,").append(in2b).append(',').append(in2b).append(",0\n");
        }
        return b.toString();
    }

    public static String trialBalanceCsv() {
        // Year's ITC booked in the input ledgers (set-off entries left out); includes March's ₹15,000 claimed next year.
        long itc = 2_70_000L * 12 + 20_000 + 4_500 * 4 + 15_000 - 10_000;
        return "account,debit,credit,role\n"
                + "\"Sales - Domestic (incl. unbilled ₹4,00,000)\",0,\"6,28,00,000.00\",TURNOVER\n"
                + "Sales - Export,0,\"30,00,000.00\",TURNOVER\n"
                + "Sales - Exempt,0,\"1,20,000.00\",TURNOVER\n"
                + "Sales - Scrap,0,\"75,000.00\",TURNOVER\n"
                + "Input CGST,\"" + Money.format(itc * 100) + "\",0,ITC_CGST\n"
                + "Input SGST,\"" + Money.format(itc * 100) + "\",0,ITC_SGST\n"
                + "Purchases,\"3,60,00,000.00\",0,NONE\n"
                + "\"Debtors, bank and other heads (net)\",\"2,34,29,000.00\",0,NONE\n";
    }

    /** Creates the example workbook in the book, with its inputs, ready to look at. */
    public static Workbook load(Book book) {
        Workbook w = book.create(GSTIN, NAME, FY);
        CsvImport.Report r = CsvImport.returns(w, returnsCsv());
        CsvImport.Report t = CsvImport.trialBalance(w, trialBalanceCsv());
        if (!r.ok() || !t.ok()) {
            throw new IllegalStateException("sample data did not import: " + r.errors() + t.errors());
        }
        w.setInput(Input.ITC_CAPITAL_GOODS, Amount.ofTax(0, 1_80_000_00L, 1_80_000_00L, 0));
        w.setInput(Input.ITC_INPUT_SERVICES, Amount.ofTax(0, 60_000_00L, 60_000_00L, 0));
        w.setInput(Input.REV_17_5, Amount.ofTax(0, 10_000_00L, 10_000_00L, 0));
        w.setInput(Input.ITC_NEXT_FY, Amount.ofTax(0, 15_000_00L, 15_000_00L, 0));
        w.setInput(Input.UNBILLED_CLOSE, Amount.ofValue(4_00_000_00L));
        w.setInput(Input.ITC_LATER_FY, Amount.ofTax(0, 15_000_00L, 15_000_00L, 0));
        return w;
    }

    private static void row(StringBuilder b, String form, YearMonth m, String line, long value, boolean intraState18) {
        long t = intraState18 ? half(value) : 0;
        b.append(form).append(',').append(m).append(',').append(line).append(',').append(value).append(",0,")
                .append(t).append(',').append(t).append(",0\n");
    }

    /** 9% of a whole-rupee value: CGST or SGST at 18% intra-state. */
    private static long half(long value) {
        return value * 9 / 100;
    }
}
