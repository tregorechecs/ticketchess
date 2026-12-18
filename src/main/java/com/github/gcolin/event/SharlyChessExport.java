package com.github.gcolin.event;

import com.github.gcolin.platform.RequestContext;
import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.school.School;
import com.github.gcolin.school.SchoolDao;
import jakarta.ws.rs.core.Response;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared helpers for Sharly Chess {@code .sce} downloads. */
final class SharlyChessExport {

    private SharlyChessExport() {}

    static Response exportEventOrCollection(Integer eventId) throws Exception {
        EventDao eventDao = RequestContext.require().eventDao();
        EventCache cache = eventDao.buildCache(eventId);
        Event event = cache.event;
        if (event.getEventCollection() != null && event.getEventCollection().getId() != null) {
            return exportCollection(event.getEventCollection().getId());
        }
        Map<Integer, School> schools = loadSchools(cache.players);
        File sce = SharlyChessSceBuilder.build(event, cache.players, schools);
        return fileResponse(sce, fileName(event.getName()));
    }

    static Response exportCollection(Integer collectionId) throws Exception {
        EventDao eventDao = RequestContext.require().eventDao();
        EventCollectionDao collectionDao = RequestContext.require().eventCollectionDao();
        EventCollection collection = collectionDao.find(collectionId);
        if (collection == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }
        List<Event> events = eventDao.findByCollectionId(collectionId);
        if (events == null || events.isEmpty()) {
            events = List.of();
        }
        List<SharlyChessSceBuilder.TournamentSlice> slices = new ArrayList<>();
        Map<Integer, School> schools = new HashMap<>();
        for (Event event : events) {
            EventCache cache = eventDao.buildCache(event.getId());
            slices.add(new SharlyChessSceBuilder.TournamentSlice(cache.event, cache.players));
            schools.putAll(loadSchools(cache.players));
        }
        if (slices.isEmpty()) {
            Event placeholder = new Event();
            placeholder.setName(collection.getName());
            placeholder.setEventType(EventType.SCOLAIRE);
            slices.add(new SharlyChessSceBuilder.TournamentSlice(placeholder, List.of()));
        }
        File sce = SharlyChessSceBuilder.build(collection.getName(), slices, schools);
        return fileResponse(sce, fileName(collection.getName()));
    }

    private static Map<Integer, School> loadSchools(List<DisplayPlayer> players) {
        Map<Integer, School> schools = new HashMap<>();
        if (players == null || players.isEmpty()) {
            return schools;
        }
        SchoolDao schoolDao;
        try {
            schoolDao = RequestContext.require().schoolDao();
        } catch (IllegalStateException e) {
            return schools;
        }
        for (DisplayPlayer player : players) {
            Integer schoolId = player.getSchoolId();
            if (schoolId == null || schools.containsKey(schoolId)) {
                continue;
            }
            School school = schoolDao.find(schoolId);
            if (school != null) {
                schools.put(schoolId, school);
            }
        }
        return schools;
    }

    private static Response fileResponse(File sce, String filename) {
        return Response.ok(sce)
                .type("application/x-sqlite3")
                .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                .build();
    }

    private static String fileName(String name) {
        return (name == null || name.isBlank() ? "event" : name).replaceAll("[^a-zA-Z0-9]", "_") + ".sce";
    }
}
