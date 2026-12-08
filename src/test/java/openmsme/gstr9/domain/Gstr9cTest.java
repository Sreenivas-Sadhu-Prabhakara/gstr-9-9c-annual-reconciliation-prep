package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class Gstr9cTest {

    private static final YearMonth APR = YearMonth.of(2025, 4);

    private static Workbook wb() {
        Workbook w = new Workbook("W1", "27AAAAA0000A1Z5", "Test", new FinancialYear(2025));
        w.put(Line.B2B, APR, new Amount(10_000_00, 0, 900_00, 900_00, 0));
        w.put(Line.EXP_WOPAY, APR, Amount.ofValue(2_000_00));
        w.put(Line.EXEMPT, APR, Amount.ofValue(500_00));
        w.put(Line.RCM_OUT, APR, Amount.ofValue(300_00));
        w.put(Line.T31D, APR, new Amount(1_000_00, 0, 90_00, 90_00, 0));
        w.put(Line.T4A5, APR, Amount.ofTax(0, 400_00, 400_00, 0));
        return w;
    }

    @Test
    void turnoverAdjustmentsTakeTheirSignsFromTheForm() {
        Workbook w = wb();
        w.putAccount(new TbAccount("Sales", 100_00, 13_000_00, TbAccount.Role.TURNOVER));
        w.setInput(Input.UNBILLED_OPEN, Amount.ofValue(400_00));   // +
        w.setInput(Input.ADV_CLOSE, Amount.ofValue(150_00));       // +
        w.setInput(Input.CN_AFTER_FY, Amount.ofValue(50_00));      // -
        w.setInput(Input.UNBILLED_CLOSE, Amount.ofValue(600_00));  // -
        w.setInput(Input.ADV_OPEN, Amount.ofValue(100_00));        // -
        w.setInput(Input.FOREX, Amount.ofValue(-200_00));          // ± as entered
        Sheet s = Gstr9c.compute(w, Gstr9.compute(w));
        assertEquals(Amount.ofValue(12_900_00), s.get("5A"), "credit - debit");
        assertEquals(Amount.ofValue(12_900_00 + 400_00 + 150_00 - 50_00 - 600_00 - 100_00 - 200_00), s.get("5P"));
        // GSTR-9 5N = 4N (11,000 incl. 1,000 RCM inward) + 5M (2,800) - 4G (1,000) = 12,800
        assertEquals(Amount.ofValue(12_800_00), s.get("5Q"));
        assertEquals(Amount.ofValue(12_800_00 - 12_500_00), s.get("5R"));
    }

    @Test
    void taxableTurnoverStripsNonTaxableSupplies() {
        Workbook w = wb();
        w.putAccount(new TbAccount("Sales", 0, 12_800_00, TbAccount.Role.TURNOVER));
        Sheet s = Gstr9c.compute(w, Gstr9.compute(w));
        assertEquals(Amount.ofValue(500_00), s.get("7B"));
        assertEquals(Amount.ofValue(2_000_00), s.get("7C"));
        assertEquals(Amount.ofValue(300_00), s.get("7D"));
        assertEquals(Amount.ofValue(10_000_00), s.get("7E"));
        assertEquals(Amount.ofValue(10_000_00), s.get("7F"), "4N - 4G");
        assertEquals(Amount.ZERO, s.get("7G"));
        assertEquals(Amount.ZERO, s.get("5R"));
    }

    @Test
    void itcReconcilesBooksAcrossYearsToTable7J() {
        Workbook w = wb();
        w.putAccount(new TbAccount("Input CGST", 450_00, 20_00, null));
        w.putAccount(new TbAccount("Input SGST", 430_00, 0, null));
        w.setInput(Input.ITC_EARLIER_FY, Amount.ofTax(0, 10_00, 10_00, 0));
        w.setInput(Input.ITC_LATER_FY, Amount.ofTax(0, 40_00, 40_00, 0));
        Sheet s = Gstr9c.compute(w, Gstr9.compute(w));
        assertEquals(Amount.ofTax(0, 430_00, 430_00, 0), s.get("12A"));
        assertEquals(Amount.ofTax(0, 400_00, 400_00, 0), s.get("12D"));
        assertEquals(Amount.ofTax(0, 400_00, 400_00, 0), s.get("12E"));
        assertEquals(Amount.ZERO, s.get("12F"));
        assertThrows(IllegalArgumentException.class, () -> s.get("13A"));
    }
}
