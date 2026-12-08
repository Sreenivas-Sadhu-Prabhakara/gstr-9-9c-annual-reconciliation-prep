package openmsme.gstr9.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void parsesIndianAndWesternGrouping() {
        assertEquals(12_345_678_90L, Money.parse("1,23,45,678.90"));
        assertEquals(12_345_678_90L, Money.parse("12,345,678.90"));
        assertEquals(50_00L, Money.parse("50"));
        assertEquals(50_50L, Money.parse("50.5"));
        assertEquals(5L, Money.parse(".05"));
        assertEquals(0L, Money.parse(""));
        assertEquals(0L, Money.parse("  "));
        assertEquals(1_00_000_00L, Money.parse("₹1,00,000"));
    }

    @Test
    void parsesNegativesBothWays() {
        assertEquals(-1_500_00L, Money.parse("-1,500"));
        assertEquals(-1_500_00L, Money.parse("(1,500.00)"));
        assertEquals(1_500_00L, Money.parse("+1500"));
    }

    @Test
    void refusesWhatItCannotStoreExactly() {
        assertThrows(IllegalArgumentException.class, () -> Money.parse("10.005"));
        assertThrows(IllegalArgumentException.class, () -> Money.parse("1e5"));
        assertThrows(IllegalArgumentException.class, () -> Money.parse("12a"));
        assertThrows(IllegalArgumentException.class, () -> Money.parse("99999999999999"));
    }

    @Test
    void formatsInTheIndianGrouping() {
        assertEquals("0.00", Money.format(0));
        assertEquals("999.00", Money.format(999_00));
        assertEquals("1,000.00", Money.format(1_000_00));
        assertEquals("1,00,000.00", Money.format(1_00_000_00L));
        assertEquals("6,55,20,000.00", Money.format(6_55_20_000_00L));
        assertEquals("-12,34,567.89", Money.format(-12_34_567_89L));
        assertEquals("-0.05", Money.format(-5));
    }

    @Test
    void plainIsSpreadsheetFriendlyAndRoundTrips() {
        assertEquals("1234567.89", Money.plain(1_234_567_89L));
        assertEquals("-0.05", Money.plain(-5));
        for (long p : new long[] {0, 1, -1, 99, 1_00_000_00L, -6_55_20_000_07L}) {
            assertEquals(p, Money.parse(Money.format(p)));
            assertEquals(p, Money.parse(Money.plain(p)));
        }
    }

    @Test
    void amountArithmeticIsExact() {
        Amount a = new Amount(100, 18, 9, 9, 1);
        Amount b = new Amount(40, 0, 3, 3, 0);
        assertEquals(new Amount(60, 18, 6, 6, 1), a.minus(b));
        assertEquals(37, a.tax());
        assertEquals(Amount.ofTax(18, 9, 9, 1), a.taxOnly());
        assertEquals(100, a.maxAbs());
        assertEquals(true, new Amount(0, 1, -1, 0, 0).within(1));
        assertThrows(ArithmeticException.class, () -> Amount.ofValue(Long.MAX_VALUE).plus(Amount.ofValue(1)));
    }

    @Test
    void financialYearRunsAprilToMarch() {
        FinancialYear fy = FinancialYear.parse("2025-26");
        assertEquals(fy, FinancialYear.parse("2025/2026"));
        assertEquals(12, fy.months().size());
        assertEquals("2025-04", fy.first().toString());
        assertEquals("2026-03", fy.last().toString());
        assertEquals("2026-12-31", fy.statutoryDueDate().toString());
        assertEquals("2025-26", fy.toString());
        assertEquals("2099-00", new FinancialYear(2099).toString());
        assertThrows(IllegalArgumentException.class, () -> FinancialYear.parse("2025-27"));
        assertThrows(IllegalArgumentException.class, () -> FinancialYear.parse("2016-17"));
        assertThrows(IllegalArgumentException.class, () -> FinancialYear.parse("FY25"));
    }
}
