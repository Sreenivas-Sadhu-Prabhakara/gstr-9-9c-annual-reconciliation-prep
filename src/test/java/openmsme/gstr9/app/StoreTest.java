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
