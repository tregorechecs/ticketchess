package com.github.gcolin.player;

import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.platform.AppContext;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.player.LuceneDb;
import com.github.gcolin.player.ManualPlayerEntry;
import com.github.gcolin.player.Player;
import com.github.gcolin.platform.Config;
import com.github.gcolin.platform.ServiceUtils;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.ModelUtils;

@Path("database")
public class DatabaseApi {

    private static Logger logger = LoggerFactory.getLogger(DatabaseApi.class);

    @GET
    @RequireRole(RoleCode.ADMIN)
    public MustacheHtml page(@QueryParam("status") String status) {
        Map<String, Object> model = new HashMap<>();
        model.put("excludeAffTypeN", Boolean.parseBoolean(AppContext.get().config().getProperty("ffe.excludeAffTypeN", "false")));
        model.put("status", status);
        return new MustacheHtml(model, "player/database.mustache");
    }

    @POST
    @Path("ffe/settings")
    @RequireRole(RoleCode.ADMIN)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response saveFfeSettings(@FormParam("ffe.excludeAffTypeN") String excludeAffTypeN) {
        try {
            Map<String, String> updates = new LinkedHashMap<>();
            updates.put(
                    "ffe.excludeAffTypeN",
                    excludeAffTypeN != null && !excludeAffTypeN.isBlank() && !"false".equalsIgnoreCase(excludeAffTypeN)
                            ? "true"
                            : "false");
            AppContext.get().config().updateProperties(updates);
            return redirectToDatabase("settingsSaved");
        } catch (IOException e) {
            logger.error("cannot save FFE settings", e);
            return redirectToDatabase("settingsError");
        }
    }

    @GET
    @Path("ffe")
    @RequireRole(RoleCode.ADMIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String getFfeInfo() {
        File file = AppContext.get().luceneDb().getMdbFile();
        if (file == null || !file.exists()) {
            return "Data.mdb not found";
        }
        Instant instant = Instant.ofEpochMilli(file.lastModified());
        String iso = DateTimeFormatter.ISO_INSTANT.format(instant.atZone(ZoneId.systemDefault()));
        return file.getAbsolutePath() + " - " + iso + " - " + ServiceUtils.readable(file.length());
    }

    @POST
    @Path("ffe/download")
    @RequireRole(RoleCode.ADMIN)
    public Response downloadAndExtractFfeDb() {
        try {
            boolean downloaded = AppContext.get().luceneDb().downloadAndExtractFFeDb();
            if (!downloaded) {
                return Response.ok("PapiData déjà à jour (304 Not Modified)").build();
            }
            AppContext.get().luceneDb().load(true);
            AppContext.get().caches().getEvent().invalidateAll();
            return Response.ok("Téléchargement, extraction et rechargement OK").build();
        } catch (IOException e) {
            logger.error("cannot download FFE db", e);
            return Response.serverError().entity(e.getMessage()).build();
        }
    }

    @GET
    @Path("fide")
    @RequireRole(RoleCode.ADMIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String getFideInfo() {
        File file = AppContext.get().luceneDb().getFideFile();
        if (file == null || !file.exists()) {
            return "Data.mdb not found";
        }
        Instant instant = Instant.ofEpochMilli(file.lastModified());
        String iso = DateTimeFormatter.ISO_INSTANT.format(instant.atZone(ZoneId.systemDefault()));
        return file.getAbsolutePath() + " - " + iso + " - " + ServiceUtils.readable(file.length());
    }

    @POST
    @Path("fide/download")
    @RequireRole(RoleCode.ADMIN)
    public Response downloadAndExtractFideDb() {
        try {
            AppContext.get().luceneDb().downloadFideDB();
            AppContext.get().luceneDb().load(true);
            AppContext.get().caches().getEvent().invalidateAll();
            return Response.ok("Téléchargement et rechargement OK").build();
        } catch (IOException e) {
            logger.error("cannot download FIDE db", e);
            return Response.serverError().entity(e.getMessage()).build();
        }
    }

    @POST
    @Path("reload")
    @RequireRole(RoleCode.ADMIN)
    public Response reload() {
        try {
            AppContext.get().luceneDb().load(true);
            AppContext.get().caches().getEvent().invalidateAll();
            return Response.ok("reload OK").build();
        } catch (IOException e) {
            logger.error("cannot reload db", e);
            return Response.serverError().entity(e.getMessage()).build();
        }
    }

    @GET
    @Path("manual-players")
    @RequireRole(RoleCode.ADMIN)
    public MustacheHtml manualPlayersPage(@QueryParam("status") String status) throws IOException {
        Map<String, Object> model = new HashMap<>();
        model.put("players", AppContext.get().luceneDb().getManualPlayers());
        model.put("manualPlayersFile", AppContext.get().luceneDb().getManualPlayersFile().getAbsolutePath());
        model.put("status", status);
        return new MustacheHtml(model, "player/databasePlayers.mustache");
    }

    @POST
    @Path("manual-players")
    @RequireRole(RoleCode.ADMIN)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response addManualPlayer(
            @FormParam("nrffe") String nrffe,
            @FormParam("fide") String fide,
            @FormParam("name") String name,
            @FormParam("firstname") String firstname,
            @FormParam("birth") String birth,
            @FormParam("category") String category,
            @FormParam("federation") String federation,
            @FormParam("club") String club,
            @FormParam("eloStd") String eloStd,
            @FormParam("eloRapide") String eloRapide,
            @FormParam("eloBlitz") String eloBlitz,
            @FormParam("fideTitre") String fideTitre) {
        try {
            ManualPlayerEntry entry = new ManualPlayerEntry();
            entry.setNrffe(nrffe);
            entry.setFide(fide);
            entry.setName(name);
            entry.setFirstname(firstname);
            entry.setBirth(birth);
            entry.setCategory(category);
            entry.setFederation(federation);
            entry.setClub(club);
            entry.setEloStd(eloStd);
            entry.setEloRapide(eloRapide);
            entry.setEloBlitz(eloBlitz);
            entry.setFideTitre(fideTitre);
            AppContext.get().luceneDb().addManualPlayer(entry);
            return redirectToManualPlayers("added");
        } catch (IllegalArgumentException e) {
            return redirectToManualPlayers("validation");
        } catch (IOException e) {
            logger.error("cannot add manual player", e);
            return redirectToManualPlayers("error");
        }
    }

    @POST
    @Path("manual-players/delete")
    @RequireRole(RoleCode.ADMIN)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response deleteManualPlayer(@FormParam("key") String key) {
        try {
            boolean removed = AppContext.get().luceneDb().removeManualPlayer(key);
            if (removed) {
                AppContext.get().luceneDb().load(true);
            }
            return redirectToManualPlayers(removed ? "deleted" : "missing");
        } catch (IOException e) {
            logger.error("cannot remove manual player {}", key, e);
            return redirectToManualPlayers("error");
        }
    }

    @GET
    @Path("manual-players/prefill")
    @RequireRole(RoleCode.ADMIN)
    @Produces(MediaType.APPLICATION_JSON)
    public String prefillManualPlayer(@QueryParam("nrffe") String nrffe, @QueryParam("fide") String fide) {
        try {
            Player player = null;
            String nrffeValue = com.github.gcolin.platform.ModelUtils.trimToNull(nrffe);
            String fideValue = com.github.gcolin.platform.ModelUtils.trimToNull(fide);

            if (nrffeValue != null) {
                player = AppContext.get().luceneDb().searchJoueurByNrffe(nrffeValue);
            }
            if (player == null && fideValue != null) {
                player = AppContext.get().luceneDb().searchJoueurByFide(fideValue);
            }
            if (player == null) {
                throw new WebApplicationException(Response.Status.NOT_FOUND);
            }
            return new JSONObject(player).toString();
        } catch (IOException e) {
            throw new WebApplicationException(e);
        }
    }

    private Response redirectToDatabase(String status) {
        URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("database")
                .queryParam("status", status)
                .build();
        return Response.seeOther(uri).build();
    }

    private Response redirectToManualPlayers(String status) {
        URI uri = RequestContext.require().uriInfo().getBaseUriBuilder()
                .path("database")
                .path("manual-players")
                .queryParam("status", status)
                .build();
        return Response.seeOther(uri).build();
    }
}
