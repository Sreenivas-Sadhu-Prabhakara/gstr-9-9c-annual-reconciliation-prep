package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class Gstr9Test {

    private static final YearMonth APR = YearMonth.of(2025, 4);
    private static final YearMonth MAR = YearMonth.of(2026, 3);

    private static Workbook wb() {
        return new Workbook("W1", "27AAAAA0000A1Z5", "Test", new FinancialYear(2025));
    }

    @Test
    void table4NetsNotesAndAmendmentsAndAddsReverseCharge() {
        Workbook w = wb();
        w.put(Line.B2B, APR, new Amount(1_000_00, 180_00, 0, 0, 0));
        w.put(Line.B2B, MAR, new Amount(500_00, 0, 45_00, 45_00, 0));
        w.put(Line.B2C, APR, new Amount(200_00, 0, 18_00, 18_00, 0));
        w.put(Line.EXP_WPAY, APR, new Amount(300_00, 54_00, 0, 0, 0));
        w.put(Line.ADV, APR, new Amount(100_00, 18_00, 0, 0, 0));
        w.put(Line.CN, MAR, new Amount(50_00, 9_00, 0, 0, 0));
        w.put(Line.DN, MAR, new Amount(20_00, 3_60, 0, 0, 0));
        w.put(Line.AMD_PLUS, MAR, new Amount(10_00, 1_80, 0, 0, 0));
        w.put(Line.AMD_MINUS, MAR, new Amount(5_00, 90, 0, 0, 0));
        w.put(Line.T31D, APR, new Amount(400_00, 0, 36_00, 36_00, 0));
        Sheet s = Gstr9.compute(w);
        assertEquals(new Amount(1_500_00, 180_00, 45_00, 45_00, 0), s.get("4B"));
        assertEquals(new Amount(2_500_00, 252_00, 99_00, 99_00, 0), s.get("4H"));
        assertEquals(new Amount(-25_00, -4_50, 0, 0, 0), s.get("4M"));
        assertEquals(new Amount(2_475_00, 247_50, 99_00, 99_00, 0), s.get("4N"));
    }

    @Test
    void table5AndTotalTurnoverLeaveOutInwardReverseCharge() {
        Workbook w = wb();
        w.put(Line.B2B, APR, new Amount(1_000_00, 180_00, 0, 0, 0));
        w.put(Line.T31D, APR, new Amount(400_00, 0, 36_00, 36_00, 0));
        w.put(Line.EXP_WOPAY, APR, Amount.ofValue(700_00));
        w.put(Line.SEZ_WOPAY, APR, Amount.ofValue(30_00));
        w.put(Line.RCM_OUT, APR, Amount.ofValue(60_00));
        w.put(Line.EXEMPT, APR, Amount.ofValue(10_00));
        w.put(Line.NIL, APR, Amount.ofValue(20_00));
        w.put(Line.NONGST, APR, Amount.ofValue(40_00));
        w.put(Line.CN_NT, MAR, Amount.ofValue(5_00));
        w.put(Line.DN_NT, MAR, Amount.ofValue(2_00));
        w.put(Line.AMD_NT_PLUS, MAR, Amount.ofValue(1_00));
        w.put(Line.AMD_NT_MINUS, MAR, Amount.ofValue(3_00));
        Sheet s = Gstr9.compute(w);
        assertEquals(Amount.ofValue(860_00), s.get("5G"));
        assertEquals(Amount.ofValue(-5_00), s.get("5L"));
        assertEquals(Amount.ofValue(855_00), s.get("5M"));
        // 4N (1,400 incl. 400 reverse charge) + 5M 855 - 4G 400
        assertEquals(Amount.ofValue(1_855_00), s.get("5N"));
        assertTrue(s.get("5N").taxOnly().isZero(), "5N is a value row");
    }

    @Test
    void itcTablesBreakUpGstr3bAndNetReversals() {
        Workbook w = wb();
        w.put(Line.T4A1, APR, Amount.ofTax(900_00, 0, 0, 0));
        w.put(Line.T4A2, APR, Amount.ofTax(90_00, 0, 0, 0));
        w.put(Line.T4A3, APR, Amount.ofTax(0, 50_00, 50_00, 0));
        w.put(Line.T4A4, APR, Amount.ofTax(0, 10_00, 10_00, 0));
        w.put(Line.T4A5, APR, Amount.ofTax(100_00, 500_00, 500_00, 20_00));
        w.put(Line.ITC_2B, APR, Amount.ofTax(100_00, 520_00, 520_00, 20_00));
        w.setInput(Input.ITC_CAPITAL_GOODS, Amount.ofTax(0, 100_00, 100_00, 0));
        w.setInput(Input.ITC_INPUT_SERVICES, Amount.ofTax(50_00, 0, 0, 0));
        w.setInput(Input.ITC_RCM_UNREGISTERED, Amount.ofTax(0, 20_00, 20_00, 0));
        w.setInput(Input.ITC_RECLAIMED, Amount.ofTax(0, 30_00, 30_00, 0));
        w.setInput(Input.ITC_OTHER, Amount.ofTax(0, 0, 0, 5_00));
        w.setInput(Input.REV_RULE42, Amount.ofTax(0, 40_00, 40_00, 0));
        w.setInput(Input.REV_17_5, Amount.ofTax(0, 10_00, 10_00, 0));
        w.setInput(Input.ITC_NEXT_FY, Amount.ofTax(0, 15_00, 15_00, 0));
        w.setInput(Input.ITC_NOT_AVAILED, Amount.ofTax(0, 5_00, 5_00, 0));
        w.setInput(Input.IGST_IMPORTS_PAID, Amount.ofTax(950_00, 0, 0, 0));
        w.setInput(Input.IMPORT_NOT_AVAILED, Amount.ofTax(50_00, 0, 0, 0));
        Sheet s = Gstr9.compute(w);
        assertEquals(Amount.ofTax(1_090_00, 560_00, 560_00, 20_00), s.get("6A"));
        assertEquals(Amount.ofTax(100_00, 470_00, 470_00, 20_00), s.get("6B"));
        assertEquals(Amount.ofTax(50_00, 370_00, 370_00, 20_00), s.get("6B-I"));
        assertEquals(Amount.ofTax(0, 30_00, 30_00, 0), s.get("6D"));
        assertTrue(s.get("6J").isZero(), "the break-up adds back to 6A");
        assertEquals(Amount.ofTax(1_090_00, 560_00, 560_00, 25_00), s.get("6O"));
        assertEquals(Amount.ofTax(0, 50_00, 50_00, 0), s.get("7I"));
        assertEquals(Amount.ofTax(1_090_00, 510_00, 510_00, 25_00), s.get("7J"));
        assertEquals(Amount.ofTax(100_00, 500_00, 500_00, 20_00), s.get("8B").plus(s.get("6H")), "8B is 6B alone");
        assertEquals(Amount.ofTax(0, 35_00, 35_00, 0), s.get("8D"));
        assertEquals(Amount.ofTax(900_00, 0, 0, 0), s.get("8H"));
        assertEquals(Amount.ofTax(50_00, 0, 0, 0), s.get("8I"));
        assertEquals(Amount.ofTax(50_00, 5_00, 5_00, 0), s.get("8K"));
    }

    @Test
    void table9ComesFromGstr3bPayments() {
        Workbook w = wb();
        w.put(Line.PAYABLE, APR, Amount.ofTax(100_00, 50_00, 50_00, 0));
        w.put(Line.PAID_CASH, APR, Amount.ofTax(40_00, 50_00, 50_00, 0));
        w.put(Line.PAID_ITC, APR, Amount.ofTax(60_00, 0, 0, 0));
        w.put(Line.INTEREST, APR, Amount.ofTax(1_20, 0, 0, 0));
        Sheet s = Gstr9.compute(w);
        assertEquals(s.get("9-PAYABLE"), s.get("9-CASH").plus(s.get("9-ITC")));
        assertEquals(Amount.ofTax(1_20, 0, 0, 0), s.get("9-INTEREST"));
    }

    @Test
    void workbookRefusesFiguresOutsideTheYearOrInTheWrongColumns() {
        Workbook w = wb();
        assertThrows(IllegalArgumentException.class, () -> w.put(Line.B2B, YearMonth.of(2026, 4), Amount.ofValue(1)));
        assertThrows(IllegalArgumentException.class, () -> w.put(Line.NIL, APR, new Amount(1, 1, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> w.put(Line.T4A5, APR, new Amount(1, 1, 0, 0, 0)));
        assertThrows(IllegalArgumentException.class, () -> w.setInput(Input.REV_RULE42, Amount.ofTax(-1, 0, 0, 0)));
        w.setInput(Input.FOREX, Amount.ofValue(-500_00));
        assertEquals(Amount.ofValue(-500_00), w.input(Input.FOREX), "± adjustments keep their sign");
        w.setInput(Input.ITC_OTHER, new Amount(999, 1, 0, 0, 0));
        assertEquals(Amount.ofTax(1, 0, 0, 0), w.input(Input.ITC_OTHER), "a tax input drops a stray value");
        w.put(Line.B2B, APR, Amount.ofValue(1_00));
        assertThrows(IllegalStateException.class, () -> w.setHeader("27AAAAA0000A1Z5", "Test", new FinancialYear(2024)));
        assertThrows(IllegalArgumentException.class, () -> w.setHeader("27AAAAA0000A1Z", "Test", new FinancialYear(2025)));
        w.put(Line.B2B, APR, Amount.ZERO);
        assertTrue(w.entries().isEmpty(), "a zero figure removes the cell");
    }
}
