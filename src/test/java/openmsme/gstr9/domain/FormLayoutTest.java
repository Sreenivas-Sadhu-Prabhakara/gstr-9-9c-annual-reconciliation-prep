package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

import openmsme.gstr9.domain.Difference.Severity;

/** The rows and formulas that changed with the form: FY 2023-24 is the last year of the old 8B, FY 2024-25 the first of the new. */
class FormLayoutTest {

    private static Workbook wb(int year) {
        return new Workbook("W1", "29AAAAA0000A1Z5", "Test", new FinancialYear(year));
    }

    private static YearMonth may(Workbook w) {
        return YearMonth.of(w.fy().startYear(), 5);
    }

    private static Amount igst(long rupees) {
        return Amount.ofTax(rupees * 100, 0, 0, 0);
    }

    private static List<Difference> diffs(Workbook w, String ref) {
        return Reconciler.run(w).differences().stream().filter(d -> d.ref().equals(ref)).toList();
    }

    private static boolean has(Sheet s, String ref) {
        return s.rows().stream().anyMatch(r -> r.ref().equals(ref));
    }

    @Test
    void eachYearKeepsTheLayoutItWasNotifiedWith() {
        assertEquals(FormLayout.ORIGINAL, FormLayout.of(new FinancialYear(2022)));
        assertEquals(FormLayout.ECO_ROWS, FormLayout.of(new FinancialYear(2023)));
        assertEquals(FormLayout.CURRENT_YEAR_ITC, FormLayout.of(new FinancialYear(2024)));
        assertEquals(FormLayout.CURRENT_YEAR_ITC, FormLayout.of(new FinancialYear(2025)));
        Sheet y22 = Gstr9.compute(wb(2022));
        Sheet y23 = Gstr9.compute(wb(2023));
        Sheet y24 = Gstr9.compute(wb(2024));
        for (String ref : List.of("4G1", "5C1")) {
            assertFalse(has(y22, ref), ref);
            assertTrue(has(y23, ref) && has(y24, ref), ref);
        }
        for (String ref : List.of("6A1", "6A2", "7A1", "7A2", "8H1")) {
            assertFalse(has(y22, ref) || has(y23, ref), ref);
            assertTrue(has(y24, ref), ref);
        }
        assertFalse(has(Gstr9c.compute(wb(2023), y23), "7D1"));
        assertTrue(has(Gstr9c.compute(wb(2024), y24), "7D1"));
    }

    @Test
    void reclaimedCreditCountsIn8bOnlyUpTo2023() {
        for (int year : new int[] {2022, 2023, 2024, 2025}) {
            Workbook w = wb(year);
            w.put(Line.T4A5, may(w), igst(1_000));
            w.put(Line.ITC_2B, may(w), igst(900));
            w.setInput(Input.ITC_RECLAIMED, igst(100)); // rule 37: 2B showed it in an earlier year
            Sheet s = Gstr9.compute(w);
            assertEquals(igst(900), s.get("6B"));
            assertEquals(igst(1_000), s.get("7J"), "a reclaim is credit of the year it is reclaimed in");
            boolean old = year < 2024;
            assertEquals(igst(old ? 1_000 : 900), s.get("8B"), "FY " + year);
            assertEquals(igst(old ? -100 : 0), s.get("8D"), "FY " + year);
            assertEquals(old ? 1 : 0, diffs(w, "8D").size(), "FY " + year);
            assertFalse(diffs(w, "8D").stream().anyMatch(d -> d.detail().contains("reverse what")), "never tells anyone to reverse good credit");
        }
    }

    @Test
    void lastYearsCreditStaysOutOfThisYearsRows() {
        Workbook w = wb(2025);
        // 4(A)(5) 1,000: 850 this year, 100 on March 2025 invoices, 50 reclaimed under rule 37A. 4(A)(1) 500: 30 on last year's imports.
        w.put(Line.T4A5, may(w), igst(1_000));
        w.put(Line.T4A1, may(w), igst(500));
        // This year's 2B lists last year's 100; next year's 2B lists 40 of this year's, taken next year.
        w.put(Line.ITC_2B, may(w), igst(950));
        w.setInput(Input.ITC_PREV_FY, igst(100));
        w.setInput(Input.ITC_PREV_FY_IMPORTS, igst(30));
        w.setInput(Input.ITC_RECLAIMED, igst(50));
        w.setInput(Input.ITC_2B_LAST_YEAR, igst(100));
        w.setInput(Input.ITC_2B_NEXT_YEAR, igst(40));
        w.setInput(Input.ITC_NEXT_FY, igst(40));
        w.setInput(Input.IGST_IMPORTS_PAID, igst(490));
        w.setInput(Input.IMPORT_NEXT_FY, igst(20));
        Sheet s = Gstr9.compute(w);
        assertEquals(igst(1_500), s.get("6A"));
        assertEquals(igst(130), s.get("6A1"));
        assertEquals(igst(1_370), s.get("6A2"));
        assertEquals(igst(850), s.get("6B"));
        assertEquals(igst(470), s.get("6E"));
        assertEquals(igst(50), s.get("6H"));
        assertEquals(s.get("6A2"), s.get("6I"));
        assertTrue(s.get("6J").isZero());
        assertEquals(igst(1_370), s.get("7J"), "this year's credit only");
        assertEquals(igst(890), s.get("8A"));
        assertEquals(igst(850), s.get("8B"));
        assertTrue(s.get("8D").isZero());
        assertTrue(s.get("8I").isZero(), "490 - (470 + 20)");
        assertEquals(List.of(), diffs(w, "8D"));
        assertEquals(List.of(), diffs(w, "8I"));
    }

    @Test
    void lastYearsCreditCannotExceedTheReturnLineItIsIn() {
        Workbook w = wb(2024);
        w.put(Line.T4A5, may(w), igst(100));
        w.setInput(Input.ITC_PREV_FY, igst(80));
        w.setInput(Input.ITC_RECLAIMED, igst(30));
        w.setInput(Input.ITC_PREV_FY_IMPORTS, igst(5));
        List<Difference> d = diffs(w, "6A1");
        assertEquals(2, d.size());
        assertEquals(igst(-10), d.get(0).amount());
        assertEquals(igst(-5), d.get(1).amount());
    }

    @Test
    void reversalsUnderRules37aAnd38HaveTheirOwnRows() {
        Workbook w = wb(2024);
        w.setInput(Input.REV_RULE37, igst(1));
        w.setInput(Input.REV_RULE37A, igst(10));
        w.setInput(Input.REV_RULE38, igst(100));
        Sheet s = Gstr9.compute(w);
        assertEquals(igst(10), s.get("7A1"));
        assertEquals(igst(100), s.get("7A2"));
        assertEquals(igst(111), s.get("7I"));
    }

    @Test
    void suppliesUnderSection9_5() {
        for (int year : new int[] {2023, 2024}) {
            Workbook w = wb(year);
            YearMonth m = may(w);
            CsvImport.Report r = CsvImport.returns(w, "GSTR-1," + m + ",B2B,1000,180,0,0,0\nGSTR-1," + m + ",ECO_OUT,300,,,,\n"
                    + "GSTR-3B," + m + ",3.1a,1000,180,0,0,0\nGSTR-3B," + m + ",3.1.1(i),200,10,0,0,0\n");
            assertTrue(r.ok(), r.errors().toString());
            w.putAccount(new TbAccount("Sales", 0, 1_300_00, TbAccount.Role.TURNOVER));
            Sheet s = Gstr9.compute(w);
            assertEquals(new Amount(200_00, 10_00, 0, 0, 0), s.get("4G1"));
            assertEquals(new Amount(1_200_00, 190_00, 0, 0, 0), s.get("4N"));
            assertEquals(Amount.ofValue(300_00), s.get("5C1"));
            assertEquals(Amount.ofValue(1_300_00), s.get("5N"), "4N + 5M - 4G - 4G1");
            Sheet c = Gstr9c.compute(w, s);
            assertTrue(c.get("5R").isZero());
            // the 9C of FY 2023-24 had no row for them, so 7G shows operator's 200 less supplier's 300
            assertEquals(Amount.ofValue(year == 2023 ? -100_00 : 0), c.get("7G"), "FY " + year);
            assertEquals(year == 2023, diffs(w, "9C 7G").stream().anyMatch(d -> d.detail().contains("section 9(5)")));
        }
    }

    @Test
    void aFigureTheYearsFormHasNoRowForIsRefusedNotDropped() {
        Workbook w = wb(2023);
        assertThrows(IllegalArgumentException.class, () -> w.setInput(Input.ITC_PREV_FY, igst(1)));
        w.setInput(Input.ITC_PREV_FY, Amount.ZERO); // the form may send a blank
        CsvImport.Report r = CsvImport.returns(wb(2022), "GSTR-3B,2022-09,3.1.1(i),200,10,0,0,0\n");
        assertTrue(r.errors().get(0).contains("the row exists from 2023-24"), r.errors().toString());
        Workbook x = wb(2024);
        x.setInput(Input.REV_RULE37A, igst(1));
        assertThrows(IllegalStateException.class, () -> x.setHeader("29AAAAA0000A1Z5", "Test", new FinancialYear(2023)));
        assertEquals(2024, x.fy().startYear());
    }

    @Test
    void earlierYearsCreditInTheBooksNeitherReadsAsAnErrorNorHidesOne() {
        for (int year : new int[] {2023, 2024}) {
            Workbook w = wb(year);
            w.put(Line.T4A5, may(w), igst(1_000)); // 100 of it is last year's
            w.setInput(Input.ITC_EARLIER_FY, igst(100));
            if (year == 2024) {
                w.setInput(Input.ITC_PREV_FY, igst(100));
            }
            w.putAccount(new TbAccount("Input IGST", 900_00, 0, TbAccount.Role.ITC_IGST));
            Amount f = Reconciler.run(w).gstr9c().get("12F");
            List<Difference> d = diffs(w, "9C 12F");
            if (year == 2023) {
                assertTrue(f.isZero());
                assertEquals(List.of(), d);
                continue;
            }
            assertEquals(igst(-100), f);
            assertEquals(Severity.EXPLAIN, d.get(0).severity());
            assertTrue(d.get(0).detail().contains("Nothing else is un-reconciled"));
            // 100 claimed without support in the books brings 12F to zero; it must still be an action
            w.put(Line.T4A5, may(w), igst(1_100));
            assertTrue(Reconciler.run(w).gstr9c().get("12F").isZero());
            assertEquals(Severity.ACTION, diffs(w, "9C 12F").get(0).severity());
        }
    }

    @Test
    void aNewWorkbookWithNoCreditOfLastYearSaysSo() {
        for (int year : new int[] {2023, 2024, 2025}) {
            Workbook w = wb(year);
            assertEquals(List.of(), diffs(w, "6A1"), "nothing imported yet");
            w.put(Line.T4A5, may(w), igst(1_000));
            w.put(Line.ITC_2B, may(w), igst(1_000)); // both hold last year's 100, so 8D alone reads clean
            assertEquals(List.of(), diffs(w, "8D"));
            assertEquals(year == 2023 ? 0 : 1, diffs(w, "6A1").size(), "FY " + year);
            if (year == 2025) {
                assertEquals(Severity.CHECK, diffs(w, "6A1").get(0).severity());
                assertTrue(diffs(w, "6A1").get(0).title().contains("2024-25"));
                w.setInput(Input.ITC_PREV_FY, igst(100));
                assertEquals(List.of(), diffs(w, "6A1"));
            }
        }
    }

    @Test
    void table7AsksForReversalsOfThisYearsCreditOnly() {
        FinancialYear old = new FinancialYear(2023);
        FinancialYear now = new FinancialYear(2024);
        for (Input in : Input.values()) {
            if (in.form().equals("9") && in.ref().startsWith("7")) {
                assertTrue(in.label(now).endsWith("This year's credit only: leave out a reversal of last year's"), in.name());
                assertFalse(in.label(old).contains("This year's credit only"), in.name());
            }
        }
        // splitting all of 4(B), last year's reversals included, is not what the difference asks for
        Workbook w = wb(2024);
        w.put(Line.T4B2, may(w), igst(100));
        assertFalse(diffs(w, "7I").get(0).detail().contains("every 3B reversal"));
    }

    @Test
    void anEarlierYearsCreditReclaimedUnderRule37In12bIsNotSentTo6a1() {
        Workbook w = wb(2025);
        w.put(Line.T4A5, may(w), igst(1_100)); // 100 of it is last year's credit reclaimed on paying the supplier (rule 37)
        w.setInput(Input.ITC_RECLAIMED, igst(100));
        w.setInput(Input.ITC_EARLIER_FY, igst(100)); // the books carried it from last year
        w.putAccount(new TbAccount("Input IGST", 1_000_00, 0, TbAccount.Role.ITC_IGST));
        assertTrue(Reconciler.run(w).gstr9c().get("12F").isZero(), "6H keeps it in 7J, so 12F reconciles");
        assertEquals(List.of(), diffs(w, "9C 12F"), "no action, and no advice to move a rule 37 reclaim into 6A1");
        // with last year's credit as well, only the 6A1 part is the expected shortfall
        w.put(Line.T4A5, may(w), igst(1_200));
        w.setInput(Input.ITC_PREV_FY, igst(100));
        w.setInput(Input.ITC_EARLIER_FY, igst(200));
        assertEquals(igst(-100), Reconciler.run(w).gstr9c().get("12F"));
        Difference d = diffs(w, "9C 12F").get(0);
        assertEquals(Severity.EXPLAIN, d.severity());
        assertTrue(d.detail().contains("12B adds 100.00") && d.detail().contains("Nothing else is un-reconciled"), d.detail());
    }

    @Test
    void creditIn12bButNotIn6a1IsSentTo6a1NotCalledUnsupported() {
        Workbook w = wb(2025);
        w.put(Line.T4A5, may(w), igst(1_000)); // 100 of it is last year's, booked last year
        w.setInput(Input.ITC_EARLIER_FY, igst(100));
        w.putAccount(new TbAccount("Input IGST", 900_00, 0, TbAccount.Role.ITC_IGST));
        String s = diffs(w, "9C 12F").get(0).detail();
        assertTrue(s.contains("Enter it in 6A1") && s.contains("100.00"), s);
        assertFalse(s.contains("liable to be reversed"), s);
        w.setInput(Input.ITC_PREV_FY, igst(100));
        assertTrue(diffs(w, "9C 12F").get(0).detail().contains("Nothing else is un-reconciled"));
    }

    @Test
    void table8aHoldsThisYearsInvoicesOnlyFrom2023() {
        for (int year : new int[] {2022, 2023, 2024}) {
            Workbook w = wb(year);
            w.put(Line.ITC_2B, may(w), igst(1_000));
            if (year == 2022) {
                assertThrows(IllegalArgumentException.class, () -> w.setInput(Input.ITC_2B_LAST_YEAR, igst(100)));
                continue;
            }
            w.setInput(Input.ITC_2B_LAST_YEAR, igst(100));
            w.setInput(Input.ITC_2B_NEXT_YEAR, igst(40));
            assertEquals(igst(940), Gstr9.compute(w).get("8A"), "FY " + year);
        }
    }

    @Test
    void figuresSavedForAnEarlierLayoutAreNamedUntilLookedAtAgain() {
        Workbook w = wb(2023);
        w.setInput(Input.ITC_RECLAIMED, igst(100));
        assertEquals(List.of(), diffs(w, "Form"));
        w.setHeader("29AAAAA0000A1Z5", "Test", new FinancialYear(2024));
        assertTrue(diffs(w, "Form").get(0).detail().contains("6H 100.00"));
        assertEquals(Severity.ACTION, diffs(w, "Form").get(0).severity());
        assertEquals(igst(100), w.input(Input.ITC_RECLAIMED));
        w.setInputsReviewed(true);
        assertEquals(List.of(), diffs(w, "Form"));
    }
}
