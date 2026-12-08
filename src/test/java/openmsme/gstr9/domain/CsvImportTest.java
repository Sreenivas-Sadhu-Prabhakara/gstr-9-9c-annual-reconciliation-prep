package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.YearMonth;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvImportTest {

    private static Workbook wb() {
        return new Workbook("W1", "29AAAAA0000A1Z5", "Test", new FinancialYear(2025));
    }

    @Test
    void importsReturnsWithQuotedGroupedAmounts() {
        Workbook w = wb();
        CsvImport.Report r = CsvImport.returns(w, "form,month,line,value,igst,cgst,sgst,cess\r\n"
                + "GSTR-1,2025-04,B2B,\"1,00,000.00\",0,9000,9000,0\r\n"
                + "GSTR-3B,Apr-2025,3.1(a),100000,,9000,9000,\r\n"
                + "GSTR-3B,04/2025,4A5,,1800,,,\r\n"
                + "gstr2b,April 2025,ITC,,1800,0,0,0\r\n");
        assertTrue(r.ok(), r.errors().toString());
        assertEquals(4, r.rows());
        YearMonth apr = YearMonth.of(2025, 4);
        assertEquals(new Amount(1_00_000_00L, 0, 9_000_00, 9_000_00, 0), w.get(Line.B2B, apr));
        assertEquals(new Amount(1_00_000_00L, 0, 9_000_00, 9_000_00, 0), w.get(Line.T31A, apr));
        assertEquals(Amount.ofTax(1_800_00, 0, 0, 0), w.get(Line.T4A5, apr));
        assertEquals(Amount.ofTax(1_800_00, 0, 0, 0), w.get(Line.ITC_2B, apr));
    }

    @Test
    void addsRowsForTheSameLineAndReplacesOnReimport() {
        Workbook w = wb();
        String csv = "GSTR-1,2025-05,B2C,1000,0,90,90,0\nGSTR-1,2025-05,B2C,500,0,45,45,0\n";
        assertTrue(CsvImport.returns(w, csv).ok());
        assertTrue(CsvImport.returns(w, csv).ok());
        assertEquals(new Amount(1_500_00, 0, 135_00, 135_00, 0), w.get(Line.B2C, YearMonth.of(2025, 5)));
        assertTrue(CsvImport.returns(w, "GSTR-1,2025-06,B2C,10,0,0.90,0.90,0\n").ok());
        assertEquals(new Amount(1_500_00, 0, 135_00, 135_00, 0), w.get(Line.B2C, YearMonth.of(2025, 5)), "other months untouched");
    }

    @Test
    void refusesTheWholeFileAndListsEveryBadRow() {
        Workbook w = wb();
        CsvImport.Report r = CsvImport.returns(w, "GSTR-1,2025-04,B2B,100,0,9,9,0\n"
                + "GSTR-1,2026-04,B2B,100,0,9,9,0\n"
                + "GSTR-1,2025-05,EXEMPT,100,0,9,9,0\n"
                + "GSTR-3B,2025-05,4A5,100,0,9,9,0\n"
                + "GSTR-9,2025-05,B2B,1,0,0,0,0\n"
                + "GSTR-1,2025-05,3.1a,1,0,0,0,0\n"
                + "GSTR-1,2025-05,B2B,1.234,0,0,0,0\n");
        assertFalse(r.ok());
        assertEquals(6, r.errors().size(), r.errors().toString());
        assertTrue(r.errors().get(0).startsWith("row 2: 2026-04 is outside 2025-26"));
        assertTrue(r.errors().get(1).contains("value only"));
        assertTrue(r.errors().get(2).contains("tax only"));
        assertTrue(r.errors().get(3).contains("GSTR-1, GSTR-3B or GSTR-2B"));
        assertTrue(r.errors().get(4).contains("unknown GSTR-1 line"));
        assertTrue(r.errors().get(5).contains("more than two decimals"));
        assertTrue(w.entries().isEmpty(), "nothing imported from a refused file");
    }

    @Test
    void readsTheTrialBalanceAndGuessesRoles() {
        Workbook w = wb();
        CsvImport.Report r = CsvImport.trialBalance(w, "Account,Debit,Credit\n"
                + "Sales Account,0,\"10,00,000\"\n"
                + "Sales Returns,\"50,000\",0\n"
                + "Input CGST,\"45,000\",0\n"
                + "Input SGST,\"45,000\",0\n"
                + "Input IGST A/c,\"9,000\",\"1,000\"\n"
                + "Output CGST,0,\"90,000\"\n"
                + "Purchases,\"5,00,000\",0\n"
                + "\"Revenue from operations, services\",0,\"2,00,000\",TURNOVER\n");
        assertTrue(r.ok(), r.errors().toString());
        assertEquals(8, w.trialBalance().size());
        assertEquals(11_50_000_00L, w.tbTotal(TbAccount.Role.TURNOVER));
        assertEquals(45_000_00L, w.tbTotal(TbAccount.Role.ITC_CGST));
        assertEquals(8_000_00L, w.tbTotal(TbAccount.Role.ITC_IGST));
        assertEquals(TbAccount.Role.NONE, w.trialBalance().get(5).role());
        assertEquals(TbAccount.Role.NONE, w.trialBalance().get(6).role());
        w.setRole("Purchases", TbAccount.Role.ITC_CESS);
        assertEquals(5_00_000_00L, w.tbTotal(TbAccount.Role.ITC_CESS));
    }

    @Test
    void refusesADuplicateAccountAndKeepsTheOldTrialBalance() {
        Workbook w = wb();
        assertTrue(CsvImport.trialBalance(w, "Sales,0,100\n").ok());
        CsvImport.Report r = CsvImport.trialBalance(w, "Sales,0,100\nSales,0,200\nBad,-1,0\n");
        assertEquals(2, r.errors().size());
        assertEquals(List.of("Sales"), w.trialBalance().stream().map(TbAccount::name).toList());
    }

    @Test
    void parsesCsvQuotingRules() {
        List<List<String>> rows = CsvImport.parse("﻿a,\"b,c\",\"say \"\"hi\"\"\"\nx,,\n");
        assertEquals(List.of("a", "b,c", "say \"hi\""), rows.get(0));
        assertEquals(List.of("x", "", ""), rows.get(1));
    }

    @Test
    void readsMonthsInTheUsualSpellings() {
        YearMonth sep = YearMonth.of(2025, 9);
        for (String s : new String[] {"2025-09", "2025/9", "09-2025", "Sep-2025", "Sept 2025", "September 2025", "Sep-25", "sep'25"}) {
            assertEquals(sep, CsvImport.month(s), s);
        }
    }
}
