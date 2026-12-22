package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

import openmsme.gstr9.domain.Difference.Severity;

class ReconcilerTest {

    private static Workbook wb() {
        return new Workbook("W1", "29AAAAA0000A1Z5", "Test", new FinancialYear(2025));
    }

    private static List<String> refs(Reconciler.Result r, Severity s) {
        return r.differences().stream().filter(d -> d.severity() == s).map(Difference::ref).toList();
    }

    private static Difference find(Reconciler.Result r, String ref) {
        return r.differences().stream().filter(d -> d.ref().equals(ref)).findFirst().orElseThrow(() -> new AssertionError("no " + ref));
    }

    @Test
    void theWorkedExampleFindsExactlyItsPlantedGaps() {
        Reconciler.Result r = Reconciler.run(Sample.load(new Book()));
        assertEquals(List.of("1 vs 3B 2025-10", "1 vs 3B 2026-02", "1 vs 3B year", "8D", "4N vs 9", "9C 5R", "9C 7G"), refs(r, Severity.ACTION));
        assertEquals(List.of("1 vs 3B 2026-01"), refs(r, Severity.EXPLAIN));
        assertEquals(List.of("6A1", "2B vs 3B 2025-12"), refs(r, Severity.CHECK));

        // October's missed invoice, caught up in January; February's never paid.
        assertEquals(new Amount(1_00_000_00L, 0, 9_000_00, 9_000_00, 0), find(r, "1 vs 3B 2025-10").amount());
        assertEquals(new Amount(-1_00_000_00L, 0, -9_000_00, -9_000_00, 0), find(r, "1 vs 3B 2026-01").amount());
        assertEquals(new Amount(2_00_000_00L, 0, 18_000_00, 18_000_00, 0), find(r, "1 vs 3B year").amount());
        assertEquals(Amount.ofTax(0, 18_000_00, 18_000_00, 0), find(r, "4N vs 9").amount());
        assertEquals(Amount.ofTax(0, -20_000_00, -20_000_00, 0), find(r, "8D").amount());
        assertEquals(Amount.ofValue(-75_000_00), find(r, "9C 5R").amount());
        assertEquals(Amount.ofValue(-75_000_00), find(r, "9C 7G").amount());

        Sheet g9 = r.gstr9();
        assertEquals(6_55_20_000_00L, g9.get("5N").value());
        assertEquals(32_68_000_00L, g9.get("7J").cgst());
        assertTrue(r.gstr9c().get("12F").isZero(), "March ITC booked but claimed next year is explained by 12C");
        assertTrue(r.applicability().gstr9Mandatory());
        assertTrue(r.applicability().gstr9cRequired());
    }

    @Test
    void cleanYearHasNoActionOrExplain() {
        Workbook w = wb();
        for (YearMonth m : w.months()) {
            w.put(Line.B2B, m, new Amount(10_000_00, 0, 900_00, 900_00, 0));
            w.put(Line.T31A, m, new Amount(10_000_00, 0, 900_00, 900_00, 0));
            w.put(Line.T4A5, m, Amount.ofTax(0, 500_00, 500_00, 0));
            w.put(Line.ITC_2B, m, Amount.ofTax(0, 500_00, 500_00, 0));
            w.put(Line.PAYABLE, m, Amount.ofTax(0, 900_00, 900_00, 0));
            w.put(Line.PAID_ITC, m, Amount.ofTax(0, 500_00, 500_00, 0));
            w.put(Line.PAID_CASH, m, Amount.ofTax(0, 400_00, 400_00, 0));
        }
        w.putAccount(new TbAccount("Sales", 0, 1_20_000_00L, null));
        w.putAccount(new TbAccount("Input CGST", 6_000_00, 0, null));
        w.putAccount(new TbAccount("Input SGST", 6_000_00, 0, null));
        w.putAccount(new TbAccount("Other", 1_08_000_00L, 0, null));
        Reconciler.Result r = Reconciler.run(w);
        assertEquals(List.of(), refs(r, Severity.ACTION));
        assertEquals(List.of(), refs(r, Severity.EXPLAIN));
        assertEquals(List.of("6A1"), refs(r, Severity.CHECK), "only the question whether any credit is last year's");
        assertFalse(r.applicability().gstr9Mandatory());
        assertFalse(r.applicability().gstr9cRequired());
    }

    @Test
    void differencesWithinTheToleranceAreIgnored() {
        Workbook w = wb();
        YearMonth apr = YearMonth.of(2025, 4);
        w.put(Line.B2B, apr, new Amount(10_000_00, 0, 900_00, 900_00, 0));
        w.put(Line.T31A, apr, new Amount(10_000_00, 0, 900_50, 900_00, 0));
        assertFalse(Reconciler.run(w).differences().stream().anyMatch(d -> d.ref().startsWith("1 vs 3B")));
        w.setSettings(0, Workbook.DEFAULT_GSTR9_THRESHOLD, Workbook.DEFAULT_GSTR9C_THRESHOLD, -1);
        Difference d = find(Reconciler.run(w), "1 vs 3B 2025-04");
        assertEquals(Severity.EXPLAIN, d.severity(), "3B above GSTR-1 is to be explained, not a short payment");
    }

    @Test
    void missingReturnsAndMonthsAreReported() {
        Workbook w = wb();
        w.put(Line.B2B, YearMonth.of(2025, 4), new Amount(100_00, 0, 9_00, 9_00, 0));
        Reconciler.Result r = Reconciler.run(w);
        assertTrue(refs(r, Severity.ACTION).contains("GSTR-3B"));
        assertTrue(refs(r, Severity.CHECK).containsAll(List.of("GSTR-1", "GSTR-2B", "9C")));
        assertTrue(find(r, "GSTR-1").detail().startsWith("May 2025, Jun 2025"));
        assertEquals("No GSTR-1 figures for 11 month(s)", find(r, "GSTR-1").title());
    }

    @Test
    void reversalsByReasonMustAddUpToThe3bReversals() {
        Workbook w = wb();
        w.put(Line.T4B1, YearMonth.of(2025, 7), Amount.ofTax(0, 1_000_00, 1_000_00, 0));
        w.setInput(Input.REV_RULE42, Amount.ofTax(0, 600_00, 600_00, 0));
        Difference d = find(Reconciler.run(w), "7I");
        assertEquals(Amount.ofTax(0, -400_00, -400_00, 0), d.amount());
        w.setInput(Input.REV_17_5, Amount.ofTax(0, 400_00, 400_00, 0));
        assertFalse(Reconciler.run(w).differences().stream().anyMatch(x -> x.ref().equals("7I")));
    }

    @Test
    void itcInGstr2bButNotAvailedMustBeAccountedFor() {
        Workbook w = wb();
        YearMonth m = YearMonth.of(2025, 5);
        w.put(Line.ITC_2B, m, Amount.ofTax(1_000_00, 0, 0, 0));
        w.put(Line.T4A5, m, Amount.ofTax(700_00, 0, 0, 0));
        Difference d = find(Reconciler.run(w), "8D");
        assertEquals(Severity.EXPLAIN, d.severity());
        assertTrue(d.detail().contains("300.00"));
        w.setInput(Input.ITC_INELIGIBLE, Amount.ofTax(300_00, 0, 0, 0));
        assertFalse(Reconciler.run(w).differences().stream().anyMatch(x -> x.ref().equals("8D")));
    }

    @Test
    void underpaidTaxAndBreakupsThatOverrunAreActions() {
        Workbook w = wb();
        YearMonth m = YearMonth.of(2025, 5);
        w.put(Line.PAYABLE, m, Amount.ofTax(1_000_00, 0, 0, 0));
        w.put(Line.PAID_ITC, m, Amount.ofTax(600_00, 0, 0, 0));
        w.put(Line.T4A3, m, Amount.ofTax(100_00, 0, 0, 0));
        w.setInput(Input.ITC_RCM_UNREGISTERED, Amount.ofTax(150_00, 0, 0, 0));
        w.setInput(Input.ITC_CAPITAL_GOODS, Amount.ofTax(10_00, 0, 0, 0));
        w.setInput(Input.ITC_RECLAIMED, Amount.ofTax(5_00, 0, 0, 0));
        w.setInput(Input.IGST_IMPORTS_PAID, Amount.ofTax(50_00, 0, 0, 0));
        Reconciler.Result r = Reconciler.run(w);
        assertEquals(Amount.ofTax(400_00, 0, 0, 0), find(r, "9").amount());
        assertEquals(Severity.ACTION, find(r, "9").severity());
        assertEquals(Severity.ACTION, find(r, "6C/6D").severity());
        assertEquals(Severity.ACTION, find(r, "6B").severity());
        assertEquals(Severity.ACTION, find(r, "6H").severity());
        assertEquals(Severity.EXPLAIN, find(r, "8I").severity(), "IGST paid on imports but not availed");
    }

    @Test
    void unequalCgstAndSgstIsFlagged() {
        Workbook w = wb();
        w.put(Line.B2B, YearMonth.of(2025, 4), new Amount(10_000_00, 0, 900_00, 800_00, 0));
        Difference d = find(Reconciler.run(w), "4N");
        assertEquals(Severity.CHECK, d.severity());
        assertEquals(100_00, d.amount().cgst());
    }

    @Test
    void applicabilityUsesTheEnteredAggregateTurnover() {
        Workbook w = wb();
        w.put(Line.B2B, YearMonth.of(2025, 4), Amount.ofValue(1_00_00_000_00L));
        assertFalse(Reconciler.run(w).applicability().gstr9Mandatory());
        w.setSettings(100, Workbook.DEFAULT_GSTR9_THRESHOLD, Workbook.DEFAULT_GSTR9C_THRESHOLD, 6_00_00_000_00L);
        Reconciler.Applicability a = Reconciler.run(w).applicability();
        assertTrue(a.gstr9Mandatory());
        assertTrue(a.gstr9cRequired());
        assertFalse(a.fromReturn());
        // exactly at the threshold is not "above" it
        w.setSettings(100, Workbook.DEFAULT_GSTR9_THRESHOLD, Workbook.DEFAULT_GSTR9C_THRESHOLD, 5_00_00_000_00L);
        assertFalse(Reconciler.run(w).applicability().gstr9cRequired());
    }
}
