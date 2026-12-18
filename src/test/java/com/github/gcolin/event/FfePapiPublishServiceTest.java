package com.github.gcolin.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.gcolin.event.FfePapiPublishService.PublishOutcome;
import com.github.gcolin.platform.TestContext;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class FfePapiPublishServiceTest {

    @Test
    void fingerprintChangesWhenPlayerListChanges() {
        FfePapiPublishService service = new FfePapiPublishService();
        DisplayPlayer a = player("A1", PlayerSubscriptionStatus.PAID);
        DisplayPlayer b = player("B2", PlayerSubscriptionStatus.PAID);
        String first = service.fingerprint(List.of(a, b));
        String same = service.fingerprint(List.of(b, a));
        assertEquals(first, same);
        String different = service.fingerprint(List.of(a));
        assertNotEquals(first, different);
    }

    @Test
    void publishSkipsWithoutCredentials() throws Exception {
        FfePapiPublishService service = new FfePapiPublishService();
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao optionDao = mock(EventOptionDao.class);
        EventCache cache = new EventCache();
        cache.event = new Event();
        cache.players = List.of();
        when(eventDao.buildCache(1)).thenReturn(cache);
        when(optionDao.findByEventIdAndOptionType(1, EventOptionType.FFE_ID)).thenReturn(null);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(optionDao);
        })) {
            assertEquals(
                    PublishOutcome.SKIPPED_NO_CREDENTIALS,
                    service.publishIfNeeded(1, false).outcome());
        }
    }

    @Test
    void publishSkipsWhenFingerprintUnchanged() throws Exception {
        FfePapiPublishService service = new FfePapiPublishService();
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao optionDao = mock(EventOptionDao.class);
        PapiService papiService = mock(PapiService.class);
        PapiUlploadService uploadService = mock(PapiUlploadService.class);

        DisplayPlayer player = player("A1", PlayerSubscriptionStatus.PAID);
        EventCache cache = new EventCache();
        cache.event = new Event();
        cache.players = List.of(player);
        String fingerprint = service.fingerprint(List.of(player));

        when(eventDao.buildCache(2)).thenReturn(cache);
        when(optionDao.findByEventIdAndOptionType(2, EventOptionType.FFE_ID)).thenReturn(option(EventOptionType.FFE_ID, "login"));
        when(optionDao.findByEventIdAndOptionType(2, EventOptionType.FFE_PASSWORD))
                .thenReturn(option(EventOptionType.FFE_PASSWORD, "pwd"));
        when(optionDao.findByEventIdAndOptionType(2, EventOptionType.PAPI_FINGERPRINT))
                .thenReturn(option(EventOptionType.PAPI_FINGERPRINT, fingerprint));

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(optionDao);
            ctx.setPapiService(papiService);
            ctx.setPapiUlploadService(uploadService);
        })) {
            assertEquals(PublishOutcome.SKIPPED_UNCHANGED, service.publishIfNeeded(2, false).outcome());
            verify(uploadService, never()).upload(any(), any(), any(Path.class));
        }
    }

    @Test
    void publishUploadsAndStoresFingerprint() throws Exception {
        FfePapiPublishService service = new FfePapiPublishService();
        EventDao eventDao = mock(EventDao.class);
        EventOptionDao optionDao = mock(EventOptionDao.class);
        PapiService papiService = mock(PapiService.class);
        PapiUlploadService uploadService = mock(PapiUlploadService.class);

        DisplayPlayer player = player("A1", PlayerSubscriptionStatus.PAID);
        Event event = new Event();
        event.setId(3);
        event.setName("T");
        EventCache cache = new EventCache();
        cache.event = event;
        cache.players = List.of(player);
        String fingerprint = service.fingerprint(List.of(player));

        File temp = File.createTempFile("papi", ".papi");
        temp.deleteOnExit();

        when(eventDao.buildCache(3)).thenReturn(cache);
        when(optionDao.findByEventIdAndOptionType(3, EventOptionType.FFE_ID)).thenReturn(option(EventOptionType.FFE_ID, "login"));
        when(optionDao.findByEventIdAndOptionType(3, EventOptionType.FFE_PASSWORD))
                .thenReturn(option(EventOptionType.FFE_PASSWORD, "pwd"));
        when(optionDao.findByEventIdAndOptionType(3, EventOptionType.PAPI_FINGERPRINT)).thenReturn(null);
        when(papiService.generatePapiFile(eq(event), any())).thenReturn(temp);
        when(uploadService.upload(eq("login"), eq("pwd"), any(Path.class))).thenReturn(true);

        try (TestContext tc = TestContext.openRequest(ctx -> {
            ctx.setEventDao(eventDao);
            ctx.setEventOptionDao(optionDao);
            ctx.setPapiService(papiService);
            ctx.setPapiUlploadService(uploadService);
        })) {
            assertEquals(PublishOutcome.UPLOADED, service.publishIfNeeded(3, false).outcome());
            verify(optionDao).setOption(3, EventOptionType.PAPI_FINGERPRINT, fingerprint);
        }
    }

    private static DisplayPlayer player(String nrffe, PlayerSubscriptionStatus status) {
        DisplayPlayer player = new DisplayPlayer();
        player.setNrffe(nrffe);
        player.setStatus(status);
        return player;
    }

    private static EventOption option(EventOptionType type, String value) {
        EventOption option = new EventOption();
        option.setOptionType(type);
        option.setValue(value);
        return option;
    }
}
