package openmsme.gstr9.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import openmsme.gstr9.domain.Input;
import openmsme.gstr9.domain.Reconciler;
import openmsme.gstr9.domain.Sample;
import openmsme.gstr9.domain.TbAccount;
import openmsme.gstr9.domain.Workbook;

class StoreTest {

    @TempDir
    Path dir;

    @Test
    void startsEmptyAndCreatesNothingUntilTheFirstSave() throws IOException {
        Path f = dir.resolve("sub/data.json");
        Store s = Store.open(f);
        assertEquals(0, (int) s.read(b -> b.workbooks().size()));
        assertFalse(Files.exists(f));
    }

    @Test
    void theWholeWorkbookSurvivesAReload() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        s.write(book -> {
            Workbook w = Sample.load(book);
            w.setRole("Purchases", TbAccount.Role.NONE);
            w.setSettings(500, 1, 2, 3);
            return w.id();
        });
        Store again = Store.open(f);
        String before = s.read(b -> Codec.exportCsv(b.get("W1")));
        String after = again.read(b -> Codec.exportCsv(b.get("W1")));
        assertEquals(before, after);
        assertEquals(500L, (long) again.read(b -> b.get("W1").tolerance()));
        assertEquals(3L, (long) again.read(b -> b.get("W1").aggregateTurnover()));
        assertEquals(Reconciler.run(s.read(b -> b.get("W1"))).differences().size(),
                Reconciler.run(again.read(b -> b.get("W1"))).differences().size());
        assertTrue(Files.readString(f).contains("\"format\": 1"));
        // ids keep counting after a reload
        assertEquals("W2", again.write(b -> b.create("29BBBBB1111B1Z5", "", Sample.FY).id()));
    }

    /** A file written by the version published before 22 December 2026 has no inputsReviewed key. */
    private static final String OLD_FILE = """
            {"format":1,"nextId":3,"workbooks":[
            {"id":"W1","gstin":"29AAAAA0000A1Z5","legalName":"A","fy":"2025-26","tolerance":100,"gstr9Threshold":2000000000,
             "gstr9cThreshold":5000000000,"aggregateTurnover":-1,"entries":[{"igst":100000,"line":"T4A5","month":"2025-05"}],
             "inputs":{"ITC_RECLAIMED":{"igst":10000},"REV_OTHER":{"igst":500}},"trialBalance":[]},
            {"id":"W2","gstin":"29AAAAA0000A1Z5","legalName":"A","fy":"2023-24","tolerance":100,"gstr9Threshold":2000000000,
             "gstr9cThreshold":5000000000,"aggregateTurnover":-1,"entries":[{"igst":100000,"line":"T4A5","month":"2023-05"}],
             "inputs":{"ITC_RECLAIMED":{"igst":10000}},"trialBalance":[]}]}
            """;

    @Test
    void aFileFromThePublishedVersionOpensUnchangedAndNamesWhatToLookAtAgain() throws IOException {
        Path f = dir.resolve("data.json");
        Files.writeString(f, OLD_FILE);
        Store s = Store.open(f);
        for (int turn = 0; turn < 2; turn++) {
            Workbook now = s.read(b -> b.get("W1"));
            assertEquals(100_00, now.input(Input.ITC_RECLAIMED).igst());
            assertEquals(5_00, now.input(Input.REV_OTHER).igst());
            assertTrue(Reconciler.run(now).differences().stream()
                    .anyMatch(d -> d.ref().equals("Form") && d.detail().contains("6H 100.00, 7H 5.00")));
            Workbook before = s.read(b -> b.get("W2"));
            assertEquals(1_000_00, Reconciler.run(before).gstr9().get("8B").igst(), "FY 2023-24 keeps 6B + 6H");
            assertFalse(Reconciler.run(before).differences().stream().anyMatch(d -> d.ref().equals("Form")));
            s.update(b -> b.get("W1").setSettings(200, 1, 2, -1)); // a save that is not a review keeps the notice
            s = Store.open(f);
        }
        s.update(b -> b.get("W1").setInputsReviewed(true));
        assertTrue(Store.open(f).read(b -> b.get("W1")).inputsReviewed());
    }

    @Test
    void aRefusedChangeIsRolledBack() throws IOException {
        Path f = dir.resolve("data.json");
        Store s = Store.open(f);
        s.write(book -> Sample.load(book).id());
        String disk = Files.readString(f);
        assertThrows(IllegalStateException.class, () -> s.update(book -> {
            book.get("W1").clearTrialBalance();
            book.create(Sample.GSTIN, "dup", Sample.FY);
        }));
        assertEquals(8, (int) s.read(b -> b.get("W1").trialBalance().size()), "memory rolled back");
        assertEquals(disk, Files.readString(f), "disk untouched");
    }

    @Test
    void aDamagedFileIsReportedNotOverwritten() throws IOException {
        Path f = dir.resolve("data.json");
        Files.writeString(f, "{\"format\":1,\"workbooks\":[{\"id\":\"W1\",\"gstin\":\"x\"}]}");
        IOException e = assertThrows(IOException.class, () -> Store.open(f));
        assertTrue(e.getMessage().contains("could not be read"));
        Files.writeString(f, "{\"format\":9}");
        assertThrows(IOException.class, () -> Store.open(f));
    }
}
