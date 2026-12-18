package com.github.gcolin.event;

import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.registration.PlayerSubscriptionStatus;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared PAPI generate + FFE upload used by the event API and the daily cron. */
public class FfePapiPublishService {

    private static final Logger logger = LoggerFactory.getLogger(FfePapiPublishService.class);

    public enum PublishOutcome {
        SKIPPED_NO_CREDENTIALS,
        SKIPPED_UNCHANGED,
        UPLOADED
    }

    public record PublishResult(PublishOutcome outcome, String message) {}

    public List<DisplayPlayer> activePlayers(EventCache cache) {
        if (cache == null || cache.players == null) {
            return List.of();
        }
        return cache.players.stream()
                .filter(player -> player.getStatus() != PlayerSubscriptionStatus.CANCELLED)
                .toList();
    }

    public String fingerprint(List<DisplayPlayer> players) {
        List<String> lines = new ArrayList<>();
        for (DisplayPlayer player : players) {
            String ref = player.getNrffe();
            if (ref == null || ref.isBlank()) {
                ref = player.getLicence();
            }
            if (ref == null) {
                ref = "";
            }
            String status = player.getStatus() == null ? "" : player.getStatus().name();
            lines.add(ref.trim() + "|" + status);
        }
        lines.sort(Comparator.naturalOrder());
        String payload = String.join("\n", lines);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Uploads the PAPI file when credentials exist and the fingerprint differs from the stored one.
     * When {@code force} is true, uploads even if the fingerprint is unchanged (manual upload).
     */
    public PublishResult publishIfNeeded(Integer eventId, boolean force) throws IOException, InterruptedException {
        EventCache cache = RequestContext.require().eventDao().buildCache(eventId);
        List<DisplayPlayer> players = activePlayers(cache);

        String login = optionValue(eventId, EventOptionType.FFE_ID);
        String password = optionValue(eventId, EventOptionType.FFE_PASSWORD);
        if (login == null || login.isBlank() || password == null || password.isBlank()) {
            return new PublishResult(PublishOutcome.SKIPPED_NO_CREDENTIALS, "FFE credentials missing");
        }

        String current = fingerprint(players);
        String previous = optionValue(eventId, EventOptionType.PAPI_FINGERPRINT);
        if (!force && current.equals(previous)) {
            return new PublishResult(PublishOutcome.SKIPPED_UNCHANGED, "No changes since last upload");
        }

        File file = RequestContext.require().papiService().generatePapiFile(cache.event, players);
        try {
            RequestContext.require().papiUlploadService().upload(login, password, file.toPath());
            RequestContext.require().eventOptionDao().setOption(eventId, EventOptionType.PAPI_FINGERPRINT, current);
            return new PublishResult(PublishOutcome.UPLOADED, "Upload PAPI termine");
        } finally {
            if (!file.delete()) {
                logger.warn("Could not delete temp PAPI file {}", file);
            }
        }
    }

    public Response uploadToFfeResponse(Integer eventId) {
        try {
            PublishResult result = publishIfNeeded(eventId, true);
            if (result.outcome() == PublishOutcome.SKIPPED_NO_CREDENTIALS) {
                return Response.status(Response.Status.BAD_REQUEST)
                        .entity("FFE_ID ou FFE_PASSWORD manquant dans les options de l'evenement")
                        .type("text/plain")
                        .build();
            }
            return Response.ok(result.message()).type("text/plain").build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.error(e.toString(), e);
            return Response.status(Response.Status.BAD_GATEWAY)
                    .entity("Upload PAPI interrompu")
                    .type("text/plain")
                    .build();
        } catch (IOException | WebApplicationException e) {
            logger.error(e.toString(), e);
            String message = e.getMessage() == null || e.getMessage().isBlank() ? "Echec upload PAPI" : e.getMessage();
            return Response.status(Response.Status.BAD_GATEWAY).entity(message).type("text/plain").build();
        }
    }

    private static String optionValue(Integer eventId, EventOptionType type) {
        EventOption option = RequestContext.require().eventOptionDao().findByEventIdAndOptionType(eventId, type);
        return option == null ? null : option.getValue();
    }
}
