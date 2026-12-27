package dev.tatutoriku.flashbackpov;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PovExportTest {
    @TempDir Path root;

    @Test void exportsOffThreadAtomicallyAndAvoidsNameCollision() throws Exception {
        Path folderA = Files.createDirectory(root.resolve("recA"));
        Path folderB = Files.createDirectory(root.resolve("recB"));
        Path out = root.resolve("replay.zip");
        CountDownLatch startedA = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        List<Path> saved = new CopyOnWriteArrayList<>();

        Path targetA = PovExport.submit(folderA, out, null, (folder, part, name) -> {
            assertTrue(part.getFileName().toString().endsWith(".zip.part"));
            startedA.countDown();
            try {
                assertTrue(releaseA.await(5, TimeUnit.SECONDS));
                Files.writeString(part, "zipA");
            } catch (Exception e) { throw new AssertionError(e); }
            PovExport.markZipClosed();
        }, (folder, target) -> {
            saved.add(target);
            done.countDown();
        }, msg -> {});

        assertTrue(startedA.await(5, TimeUnit.SECONDS));
        assertFalse(Files.exists(out));

        Path targetB = PovExport.submit(folderB, out, null, (folder, part, name) -> {
            try { Files.writeString(part, "zipB"); }
            catch (IOException e) { throw new AssertionError(e); }
            PovExport.markZipClosed();
        }, (folder, target) -> {
            saved.add(target);
            done.countDown();
        }, msg -> {});

        assertEquals(out.toAbsolutePath().normalize(), targetA);
        assertNotEquals(targetA, targetB);
        releaseA.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals("zipA", Files.readString(targetA));
        assertEquals("zipB", Files.readString(targetB));
        assertEquals(List.of(targetA, targetB), new ArrayList<>(saved));
        assertFalse(Files.exists(root.resolve("replay.zip.part")));
    }

    @Test void deletesPartialFileWhenExportDoesNotCloseZip() throws Exception {
        Path folder = Files.createDirectory(root.resolve("recFail"));
        Path out = root.resolve("failed.zip");
        Path part = root.resolve("failed.zip.part");
        CountDownLatch finished = new CountDownLatch(1);
        List<String> messages = new CopyOnWriteArrayList<>();

        PovExport.submit(folder, out, null, (src, dst, name) -> {
            try { Files.writeString(dst, "partial"); }
            catch (IOException e) { throw new AssertionError(e); }
            // Intentionally do not call markZipClosed() to simulate a caught IOException inside ReplayExporter.
        }, (src, dst) -> fail("onSaved must not run for failed export"), msg -> {
            messages.add(msg.getString());
            if (messages.size() == 2) finished.countDown();
        });

        assertTrue(finished.await(5, TimeUnit.SECONDS));
        // Wait briefly for finally block cleanup after notification.
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (Files.exists(part) && System.nanoTime() < deadline) Thread.sleep(10);
        assertFalse(Files.exists(part));
        assertFalse(Files.exists(out));
        assertTrue(Files.isDirectory(folder));
    }
}
