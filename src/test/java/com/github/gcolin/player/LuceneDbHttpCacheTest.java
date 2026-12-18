package com.github.gcolin.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LuceneDbHttpCacheTest {

    @TempDir
    Path tempDir;

    @Test
    void readWriteHttpCacheRoundTrip() throws Exception {
        Path cache = tempDir.resolve("PapiData.http-cache");
        LuceneDb.writeHttpCache(cache, "\"etag-1\"", "Fri, 11 Dec 2026 09:38:02 GMT");

        LuceneDb.HttpCacheValidators validators = LuceneDb.readHttpCache(cache);
        assertEquals("\"etag-1\"", validators.etag());
        assertEquals("Fri, 11 Dec 2026 09:38:02 GMT", validators.lastModified());
    }

    @Test
    void readHttpCacheMissingFileReturnsEmpty() throws Exception {
        LuceneDb.HttpCacheValidators validators = LuceneDb.readHttpCache(tempDir.resolve("missing"));
        assertNull(validators.etag());
        assertNull(validators.lastModified());
    }
}
