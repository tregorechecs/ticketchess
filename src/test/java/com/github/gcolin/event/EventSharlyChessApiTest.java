package com.github.gcolin.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.school.School;
import java.io.File;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class EventSharlyChessApiTest {

    @Test
    void buildSceIncludesFraSchoolAndPlayer() throws Exception {
        Event event = new Event();
        event.setName("Tournoi scolaire test");
        event.setEventType(EventType.SCOLAIRE);
        event.setStartDate(LocalDateTime.of(2026, 3, 14, 9, 0));

        DisplayPlayer player = new DisplayPlayer();
        player.setName("Dupont");
        player.setFirstname("Alice");
        player.setNrffe("A12345");
        player.setRefffe("1234567");
        player.setAffType("B");
        player.setCategory("PouF");
        player.setBirthDate("2015-03-01T00:00:00");
        player.setSchoolId(42);
        player.setSchoolUai("0341234A");
        player.setSchoolName("Ecole Test");
        player.setRapidRating("950E");

        School school = new School();
        school.setId(42);
        school.setUai("0341234A");
        school.setName("Ecole Test");
        school.setCommune("Montpellier");
        school.setCodeDepartement("034");

        File sce = SharlyChessSceBuilder.build(event, List.of(player), Map.of(42, school));
        assertTrue(sce.exists());
        assertTrue(sce.length() > 0);

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + sce.getAbsolutePath())) {
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT version, migration FROM metadata")) {
                assertTrue(rs.next());
                assertEquals("5.1.8", rs.getString(1));
                assertEquals("m106_boards_hide_players", rs.getString(2));
            }
            try (ResultSet rs = conn.createStatement()
                    .executeQuery(
                            "SELECT name FROM sqlite_master WHERE type='table' AND name='team_board'")) {
                assertTrue(rs.next(), "template must include team_board for Sharly Chess migrations");
            }
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT plugin_data, enabled_plugins FROM info")) {
                assertTrue(rs.next());
                JSONObject pluginData = new JSONObject(rs.getString(1));
                assertTrue(pluginData.has("fra_schools"));
                JSONObject schools = pluginData.getJSONObject("fra_schools").getJSONObject("fra_schools_by_id");
                assertEquals(1, schools.length());
                JSONObject schoolJson = schools.getJSONObject("1");
                assertEquals("0341234A", schoolJson.getString("code"));
                assertEquals("34", schoolJson.getString("department"));
                assertEquals("Montpellier", schoolJson.getString("city"));
                assertTrue(rs.getString(2).contains("fra_schools"));
            }
            try (ResultSet rs = conn.createStatement()
                    .executeQuery("SELECT last_name, first_name, gender, plugin_data, check_in FROM player")) {
                assertTrue(rs.next());
                assertEquals("DUPONT", rs.getString(1));
                assertEquals("Alice", rs.getString(2));
                assertEquals("F", rs.getString(3));
                JSONObject pluginData = new JSONObject(rs.getString(4));
                assertEquals(1, pluginData.getJSONObject("fra_schools").getInt("fra_school_id"));
                assertEquals(3, pluginData.getJSONObject("ffe").getInt("ffe_licence"));
                assertEquals("A12345", pluginData.getJSONObject("ffe").getString("ffe_licence_number"));
                assertEquals(0, rs.getInt(5));
            }
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM tournament_player")) {
                assertTrue(rs.next());
                assertEquals(1, rs.getInt(1));
            }
            try (ResultSet rs = conn.createStatement()
                    .executeQuery(
                            "SELECT type, options FROM tie_break ORDER BY \"index\"")) {
                assertTrue(rs.next());
                assertEquals("POINTS", rs.getString(1));
                assertTrue(rs.next());
                assertEquals("ffe-PAPI_BUCHHOLZ", rs.getString(1));
                assertTrue(rs.getString(2).contains("CUT"));
                assertTrue(rs.next());
                assertEquals("ffe-PAPI_BUCHHOLZ", rs.getString(1));
                assertTrue(rs.getString(2).contains("STANDARD"));
                assertTrue(rs.next());
                assertEquals("PROGRESSIVE_SCORES", rs.getString(1));
            }
        } finally {
            Files.deleteIfExists(sce.toPath());
        }
    }

    @Test
    void buildSceMarksCheckedInPlayerFromAttendance() throws Exception {
        Event event = new Event();
        event.setName("Tournoi pointage");
        event.setEventType(EventType.STANDARD);
        event.setStartDate(LocalDateTime.of(2026, 3, 14, 9, 0));

        DisplayPlayer pointed = new DisplayPlayer();
        pointed.setName("Dupont");
        pointed.setFirstname("Alice");
        pointed.setCategory("SenF");
        pointed.setAttendanceAt(LocalDateTime.of(2026, 3, 14, 8, 30));

        DisplayPlayer notPointed = new DisplayPlayer();
        notPointed.setName("Martin");
        notPointed.setFirstname("Bob");
        notPointed.setCategory("SenM");

        File sce = SharlyChessSceBuilder.build(event, List.of(pointed, notPointed), Map.of());
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + sce.getAbsolutePath())) {
            try (ResultSet rs = conn.createStatement()
                    .executeQuery("SELECT last_name, check_in FROM player ORDER BY last_name")) {
                assertTrue(rs.next());
                assertEquals("DUPONT", rs.getString(1));
                assertEquals(1, rs.getInt(2));
                assertTrue(rs.next());
                assertEquals("MARTIN", rs.getString(1));
                assertEquals(0, rs.getInt(2));
            }
        } finally {
            Files.deleteIfExists(sce.toPath());
        }
    }

    @Test
    void sharlyDepartmentStripsLeadingZero() {
        assertEquals("34", SharlyChessSceBuilder.sharlyDepartment("034"));
        assertEquals("2A", SharlyChessSceBuilder.sharlyDepartment("02A"));
        assertEquals("971", SharlyChessSceBuilder.sharlyDepartment("971"));
    }

    @Test
    void buildSceIncludesAllTournamentsFromCollection() throws Exception {
        Event ecole = new Event();
        ecole.setId(1);
        ecole.setName("Ecole");
        ecole.setEventType(EventType.SCOLAIRE);
        ecole.setStartDate(LocalDateTime.of(2026, 3, 14, 9, 0));

        Event college = new Event();
        college.setId(2);
        college.setName("College");
        college.setEventType(EventType.SCOLAIRE);
        college.setStartDate(LocalDateTime.of(2026, 3, 14, 9, 0));

        DisplayPlayer p1 = new DisplayPlayer();
        p1.setName("Dupont");
        p1.setFirstname("Alice");
        p1.setCategory("PouF");
        p1.setSchoolUai("0341234A");
        p1.setSchoolName("Ecole Test");

        DisplayPlayer p2 = new DisplayPlayer();
        p2.setName("Martin");
        p2.setFirstname("Bob");
        p2.setCategory("BenM");
        p2.setSchoolUai("0349999B");
        p2.setSchoolName("College Test");

        School s1 = new School();
        s1.setUai("0341234A");
        s1.setName("Ecole Test");
        s1.setCodeDepartement("034");
        School s2 = new School();
        s2.setUai("0349999B");
        s2.setName("College Test");
        s2.setCodeDepartement("034");

        File sce = SharlyChessSceBuilder.build(
                "Championnat scolaire 34",
                List.of(
                        new SharlyChessSceBuilder.TournamentSlice(ecole, List.of(p1)),
                        new SharlyChessSceBuilder.TournamentSlice(college, List.of(p2))),
                Map.of());
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + sce.getAbsolutePath())) {
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT name FROM info")) {
                assertTrue(rs.next());
                assertEquals("Championnat scolaire 34", rs.getString(1));
            }
            try (ResultSet rs = conn.createStatement()
                    .executeQuery("SELECT name FROM tournament ORDER BY \"index\"")) {
                assertTrue(rs.next());
                assertEquals("Ecole", rs.getString(1));
                assertTrue(rs.next());
                assertEquals("College", rs.getString(1));
            }
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM tournament")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM player")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM tournament_player")) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
        } finally {
            Files.deleteIfExists(sce.toPath());
        }
    }
}
