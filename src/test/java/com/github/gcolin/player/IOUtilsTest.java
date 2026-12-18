package com.github.gcolin.player;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IOUtilsTest {

    @TempDir
    Path tempDir;

    @Test
    void unzipExtractsNestedFiles() throws IOException {
        Path zip = tempDir.resolve("archive.zip");
        zip(zip, new Entry("club/info.txt", "hello"));
        Path destination = tempDir.resolve("out");

        IOUtils.unzip(zip.toString(), destination.toString());

        Assertions.assertEquals(
                "hello", Files.readString(destination.resolve("club").resolve("info.txt"), StandardCharsets.UTF_8));
    }

    @Test
    void downloadAndUnzipStreamsFromFileUrl() throws IOException {
        Path zip = tempDir.resolve("archive.zip");
        zip(zip, new Entry("Data.mdb", "mdb-bytes"));
        Path destination = tempDir.resolve("out");

        IOUtils.downloadAndUnzip(zip.toUri().toString(), destination.toString());

        Assertions.assertEquals(
                "mdb-bytes", Files.readString(destination.resolve("Data.mdb"), StandardCharsets.UTF_8));
    }

    @Test
    void downloadAndUnzipConditionalReturnsNotModifiedOn304() throws Exception {
        Path zip = tempDir.resolve("archive.zip");
        zip(zip, new Entry("Data.mdb", "mdb-bytes"));
        byte[] body = Files.readAllBytes(zip);
        AtomicInteger downloads = new AtomicInteger();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/PapiData.zip", exchange -> {
            Headers req = exchange.getRequestHeaders();
            String inm = req.getFirst("If-None-Match");
            if ("\"abc\"".equals(inm)) {
                Headers res = exchange.getResponseHeaders();
                res.set("ETag", "\"abc\"");
                res.set("Last-Modified", "Fri, 11 Dec 2026 09:38:02 GMT");
                exchange.sendResponseHeaders(304, -1);
                exchange.close();
                return;
            }
            downloads.incrementAndGet();
            Headers res = exchange.getResponseHeaders();
            res.set("ETag", "\"abc\"");
            res.set("Last-Modified", "Fri, 11 Dec 2026 09:38:02 GMT");
            res.set("Content-Type", "application/zip");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.setExecutor(Executors.newSingleThreadExecutor());
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/PapiData.zip";
            Path destination = tempDir.resolve("out304");
            Files.createDirectories(destination);
            Files.writeString(destination.resolve("Data.mdb"), "keep-me", StandardCharsets.UTF_8);

            ConditionalDownloadResult result =
                    IOUtils.downloadAndUnzipConditional(url, destination.toString(), "\"abc\"", null);

            Assertions.assertEquals(ConditionalDownloadResult.Status.NOT_MODIFIED, result.status());
            Assertions.assertEquals(0, downloads.get());
            Assertions.assertEquals(
                    "keep-me", Files.readString(destination.resolve("Data.mdb"), StandardCharsets.UTF_8));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void downloadAndUnzipConditionalDownloadsOn200AndReturnsHeaders() throws Exception {
        Path zip = tempDir.resolve("archive200.zip");
        zip(zip, new Entry("Data.mdb", "fresh-mdb"));
        byte[] body = Files.readAllBytes(zip);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/PapiData.zip", exchange -> {
            Headers res = exchange.getResponseHeaders();
            res.set("ETag", "\"new-etag\"");
            res.set("Last-Modified", "Sat, 12 Dec 2026 10:00:00 GMT");
            res.set("Content-Type", "application/zip");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.setExecutor(Executors.newSingleThreadExecutor());
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/PapiData.zip";
            Path destination = tempDir.resolve("out200");

            ConditionalDownloadResult result =
                    IOUtils.downloadAndUnzipConditional(url, destination.toString(), "\"old\"", null);

            Assertions.assertTrue(result.downloaded());
            Assertions.assertEquals("\"new-etag\"", result.etag());
            Assertions.assertEquals("Sat, 12 Dec 2026 10:00:00 GMT", result.lastModified());
            Assertions.assertEquals(
                    "fresh-mdb", Files.readString(destination.resolve("Data.mdb"), StandardCharsets.UTF_8));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void unzipRejectsZipSlipEntries() throws IOException {
        Path zip = tempDir.resolve("archive.zip");
        zip(zip, new Entry("../escape.txt", "bad"));
        Path destination = tempDir.resolve("out");

        IOException error = Assertions.assertThrows(IOException.class, () -> IOUtils.unzip(zip.toString(), destination.toString()));

        Assertions.assertTrue(error.getMessage().contains("Entry en dehors du dossier cible"));
        Assertions.assertFalse(Files.exists(tempDir.resolve("escape.txt")));
    }

    @Test
    void deleteDirectoryDeletesRecursivelyAndIgnoresMissingPaths() throws IOException {
        Path directory = tempDir.resolve("to-delete");
        Files.createDirectories(directory.resolve("nested"));
        Files.writeString(directory.resolve("nested").resolve("file.txt"), "data", StandardCharsets.UTF_8);

        IOUtils.deleteDirectory(directory);
        IOUtils.deleteDirectory(directory);

        Assertions.assertFalse(Files.exists(directory));
    }

    private void zip(Path zip, Entry... entries) throws IOException {
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Entry entry : entries) {
                output.putNextEntry(new ZipEntry(entry.name()));
                output.write(entry.content().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
    }

    private record Entry(String name, String content) {}
}
