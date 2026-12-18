package com.github.gcolin.event;

import com.github.gcolin.player.DisplayPlayer;
import com.github.gcolin.school.School;
import com.github.gcolin.school.SchoolDao;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Builds a Sharly Chess {@code .sce} file by filling an empty 5.1.8 template
 * (full schema). Sharly Chess then migrates the file to the installed version.
 */
public final class SharlyChessSceBuilder {

    private static final String TEMPLATE = "template-5.1.8.sce";

    /** One Ticket Chess event exported as a Sharly Chess tournament. */
    public record TournamentSlice(Event event, List<DisplayPlayer> players) {
        public TournamentSlice {
            if (event == null) {
                throw new IllegalArgumentException("event required");
            }
            players = players == null ? List.of() : List.copyOf(players);
        }
    }

    private SharlyChessSceBuilder() {}

    public static File build(Event event, List<DisplayPlayer> players, Map<Integer, School> schoolsById)
            throws IOException {
        return build(
                event == null ? null : event.getName(),
                List.of(new TournamentSlice(event, players)),
                schoolsById);
    }

    public static File build(
            String infoName, List<TournamentSlice> tournaments, Map<Integer, School> schoolsById)
            throws IOException {
        if (tournaments == null || tournaments.isEmpty()) {
            throw new IllegalArgumentException("at least one tournament required");
        }
        String safeName = infoName == null || infoName.isBlank() ? "event" : infoName.replaceAll("[^a-zA-Z0-9]", "_");
        File file = File.createTempFile(safeName + "-", ".sce");
        try (InputStream in = SharlyChessSceBuilder.class.getClassLoader().getResourceAsStream(TEMPLATE)) {
            if (in == null) {
                Files.deleteIfExists(file.toPath());
                throw new IOException("cannot find " + TEMPLATE);
            }
            Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            write(
                    file,
                    nullTo(infoName, "Event"),
                    tournaments,
                    schoolsById == null ? Map.of() : schoolsById);
            return file;
        } catch (SQLException e) {
            Files.deleteIfExists(file.toPath());
            throw new IOException("Failed to build Sharly Chess .sce file", e);
        }
    }

    private static void write(
            File file,
            String infoName,
            List<TournamentSlice> tournaments,
            Map<Integer, School> schoolsById)
            throws SQLException {
        String url = "jdbc:sqlite:" + file.getAbsolutePath();
        try (Connection conn = DriverManager.getConnection(url)) {
            conn.setAutoCommit(false);
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys = OFF");
            }

            Map<String, Integer> schoolIdsByUai = new LinkedHashMap<>();
            JSONObject schoolsByIdJson = new JSONObject();
            int nextSchoolId = 1;
            for (TournamentSlice slice : tournaments) {
                for (DisplayPlayer player : slice.players()) {
                    School school = resolveSchool(player, schoolsById);
                    if (school == null || school.getUai() == null || school.getUai().isBlank()) {
                        continue;
                    }
                    String uai = school.getUai().trim().toUpperCase(Locale.ROOT);
                    if (schoolIdsByUai.containsKey(uai)) {
                        continue;
                    }
                    int sceSchoolId = nextSchoolId++;
                    schoolIdsByUai.put(uai, sceSchoolId);
                    schoolsByIdJson.put(String.valueOf(sceSchoolId), toSchoolJson(sceSchoolId, school));
                }
            }

            boolean anyScolaire = tournaments.stream()
                    .anyMatch(slice -> slice.event().getEventType() == EventType.SCOLAIRE);
            JSONArray enabledPlugins = new JSONArray();
            if (anyScolaire) {
                enabledPlugins.put("fra_schools");
            }
            enabledPlugins.put("ffe");

            JSONObject pluginData = new JSONObject();
            if (anyScolaire) {
                JSONObject fraSchools = new JSONObject();
                fraSchools.put("fra_schools_by_id", schoolsByIdJson);
                pluginData.put("fra_schools", fraSchools);
            }
            pluginData.put("ffe", new JSONObject());
            pluginData.put("chessevent", new JSONObject());

            insertInfo(conn, infoName, enabledPlugins, pluginData);
            Map<String, Integer> usedTournamentNames = new LinkedHashMap<>();
            int tournamentIndex = 0;
            for (TournamentSlice slice : tournaments) {
                Event event = slice.event();
                boolean scolaire = event.getEventType() == EventType.SCOLAIRE;
                int tournamentId = insertTournament(conn, event, tournamentIndex++, usedTournamentNames);
                if (scolaire) {
                    insertScolaireTieBreaks(conn, tournamentId);
                }
                int pairingNumber = 1;
                for (DisplayPlayer player : slice.players()) {
                    int playerId = insertPlayer(conn, player, schoolIdsByUai, schoolsById);
                    insertTournamentPlayer(conn, tournamentId, playerId, pairingNumber++);
                }
            }
            conn.commit();
        }
    }

    private static void insertInfo(
            Connection conn, String infoName, JSONArray enabledPlugins, JSONObject pluginData) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO info(
                  name, public, background_color, timer_colors, timer_delays,
                  message_color, message_background_color, federation, location,
                  player_rating_type, plugin_data, enabled_plugins,
                  age_categories, age_category_change_month,
                  allow_multi_tournament_players, event_type, tag_ids
                ) VALUES (?, 1, ?, ?, ?, ?, ?, 'FRA', ?, ?, ?, ?, '[]', 9, 1, 'INDIVIDUAL', '[]')
                """)) {
            ps.setString(1, nullTo(infoName, "Event"));
            ps.setString(2, "#ffffff");
            ps.setString(3, "{\"1\": \"#00FF00\", \"2\": \"#FF7700\", \"3\": \"#FF0000\"}");
            ps.setString(4, "{\"1\": 15, \"2\": 5, \"3\": 10}");
            ps.setString(5, "#FF0000");
            ps.setString(6, "#FFFF00");
            ps.setString(7, null);
            ps.setInt(8, 3);
            ps.setString(9, pluginData.toString());
            ps.setString(10, enabledPlugins.toString());
            ps.executeUpdate();
        }
    }

    private static int insertTournament(
            Connection conn, Event event, int tournamentIndex, Map<String, Integer> usedTournamentNames)
            throws SQLException {
        String now = OffsetDateTime.now(ZoneOffset.UTC)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSXXX"));
        String start = formatDate(event.getStartDate());
        String stop = formatDate(event.getEndDate() != null ? event.getEndDate() : event.getStartDate());
        int rounds = parseRounds(getOption(event, EventOptionType.ROUNDS));
        int rating = tournamentRatingCode(event.getEventType());
        String tournamentName = uniqueTournamentName(event, usedTournamentNames);

        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO tournament(
                  name, check_in_open, rounds, rating, pairing, pairing_settings,
                  override_unrated_rapid_blitz, dirty, player_rating_type, plugin_data,
                  start_date, stop_date, "index", last_update, last_player_update, last_pairing_update,
                  criteria
                ) VALUES (?, 1, ?, ?, 'SWISS_STANDARD', ?, 1, 1, 3, '{}', ?, ?, ?, ?, ?, ?, '{}')
                """,
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, tournamentName);
            ps.setInt(2, rounds);
            ps.setInt(3, rating);
            ps.setString(4, "{\"COLOR_SEED\": \"B\"}");
            ps.setString(5, start);
            ps.setString(6, stop);
            ps.setInt(7, tournamentIndex);
            ps.setString(8, now);
            ps.setString(9, now);
            ps.setString(10, now);
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No tournament id generated");
                }
                return keys.getInt(1);
            }
        }
    }

    private static String uniqueTournamentName(Event event, Map<String, Integer> usedTournamentNames) {
        String base = sanitizeTournamentName(event.getName());
        int count = usedTournamentNames.merge(base, 1, Integer::sum);
        if (count == 1) {
            return base;
        }
        String withId = event.getId() != null ? base + " (" + event.getId() + ")" : base + " (" + count + ")";
        usedTournamentNames.merge(withId, 1, Integer::sum);
        return withId;
    }

    /**
     * Départages scolaires Bretagne / J03 : Buchholz tronqué, Buchholz, cumulatif
     * (après POINTS), comme dans Sharly Chess / Papi FFE.
     */
    private static void insertScolaireTieBreaks(Connection conn, int tournamentId) throws SQLException {
        insertTieBreak(conn, tournamentId, "POINTS", "{}", 0);
        insertTieBreak(conn, tournamentId, "ffe-PAPI_BUCHHOLZ", "{\"ffe-PAPI_BUCHHOLZ_TYPE\": \"CUT\"}", 1);
        insertTieBreak(
                conn, tournamentId, "ffe-PAPI_BUCHHOLZ", "{\"ffe-PAPI_BUCHHOLZ_TYPE\": \"STANDARD\"}", 2);
        insertTieBreak(conn, tournamentId, "PROGRESSIVE_SCORES", "{\"CUTTER\": \"NO_CUT\"}", 3);
    }

    private static void insertTieBreak(
            Connection conn, int tournamentId, String type, String options, int index) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO tie_break(tournament_id, type, options, "index")
                VALUES (?, ?, ?, ?)
                """)) {
            ps.setInt(1, tournamentId);
            ps.setString(2, type);
            ps.setString(3, options);
            ps.setInt(4, index);
            ps.executeUpdate();
        }
    }

    private static int insertPlayer(
            Connection conn,
            DisplayPlayer player,
            Map<String, Integer> schoolIdsByUai,
            Map<Integer, School> schoolsById)
            throws SQLException {
        JSONObject pluginData = new JSONObject();
        JSONObject ffe = new JSONObject();
        Integer ffeId = parsePositiveInt(player.getRefffe());
        if (ffeId != null) {
            ffe.put("ffe_id", ffeId);
        } else {
            ffe.put("ffe_id", JSONObject.NULL);
        }
        ffe.put("ffe_licence", ffeLicenceCode(player.getAffType()));
        String licence = player.getNrffe();
        if (licence != null && !licence.isBlank() && !licence.startsWith("@")) {
            ffe.put("ffe_licence_number", licence.trim().toUpperCase(Locale.ROOT));
        } else {
            ffe.put("ffe_licence_number", JSONObject.NULL);
        }
        ffe.put("league", JSONObject.NULL);
        pluginData.put("ffe", ffe);

        School school = resolveSchool(player, schoolsById);
        if (school != null && school.getUai() != null) {
            Integer sceSchoolId = schoolIdsByUai.get(school.getUai().trim().toUpperCase(Locale.ROOT));
            if (sceSchoolId != null) {
                JSONObject fra = new JSONObject();
                fra.put("fra_school_id", sceSchoolId);
                pluginData.put("fra_schools", fra);
            }
        }

        String club = player.getClub();
        if ((club == null || club.isBlank()) && school != null) {
            club = school.getName();
        }

        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO player(
                  last_name, first_name, date_of_birth, owed, paid, ratings, fide_id,
                  federation, club, check_in, plugin_data, gender, title, women_title
                ) VALUES (?, ?, ?, 0, 0, ?, ?, ?, ?, ?, ?, ?, '', '')
                """,
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nullTo(player.getName(), "?").toUpperCase(Locale.ROOT));
            ps.setString(2, player.getFirstname());
            ps.setString(3, birthDate(player.getBirthDate()));
            ps.setString(4, ratingsJson(player).toString());
            Integer fideId = parsePositiveInt(
                    player.getFideCode() != null && !player.getFideCode().isBlank()
                            ? player.getFideCode()
                            : player.getFide());
            if (fideId != null) {
                ps.setInt(5, fideId);
            } else {
                ps.setObject(5, null);
            }
            String fed = player.getFederation();
            ps.setString(6, fed == null || fed.isBlank() ? "FRA" : fed.trim().toUpperCase(Locale.ROOT));
            ps.setString(7, club);
            ps.setInt(8, player.getAttendanceAt() != null ? 1 : 0);
            ps.setString(9, pluginData.toString());
            ps.setString(10, gender(player.getCategory()));
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No player id generated");
                }
                return keys.getInt(1);
            }
        }
    }

    private static void insertTournamentPlayer(
            Connection conn, int tournamentId, int playerId, int pairingNumber) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO tournament_player(tournament_id, player_id, pairing_number)
                VALUES (?, ?, ?)
                """)) {
            ps.setInt(1, tournamentId);
            ps.setInt(2, playerId);
            ps.setInt(3, pairingNumber);
            ps.executeUpdate();
        }
    }

    private static School resolveSchool(DisplayPlayer player, Map<Integer, School> schoolsById) {
        if (player.getSchoolId() != null) {
            School school = schoolsById.get(player.getSchoolId());
            if (school != null) {
                return school;
            }
        }
        if (player.getSchoolUai() == null || player.getSchoolUai().isBlank()) {
            return null;
        }
        School school = new School();
        school.setId(player.getSchoolId());
        school.setUai(player.getSchoolUai());
        school.setName(player.getSchoolName());
        return school;
    }

    private static JSONObject toSchoolJson(int sceId, School school) {
        JSONObject json = new JSONObject();
        json.put("id", sceId);
        json.put("code", school.getUai() == null ? "" : school.getUai().trim().toUpperCase(Locale.ROOT));
        json.put("name", nullTo(school.getName(), ""));
        json.put("postal_code", "");
        json.put("department", sharlyDepartment(school.getCodeDepartement()));
        json.put("city", nullTo(school.getCommune(), ""));
        return json;
    }

    static String sharlyDepartment(String code) {
        String normalized = SchoolDao.normalizeDepartment(code);
        if (normalized == null || normalized.isBlank()) {
            return "";
        }
        if (normalized.length() == 3 && normalized.charAt(0) == '0' && normalized.chars().allMatch(Character::isDigit)) {
            return normalized.substring(1);
        }
        if (normalized.startsWith("0")
                && normalized.length() == 3
                && (normalized.endsWith("A") || normalized.endsWith("B"))) {
            return normalized.substring(1);
        }
        return normalized;
    }

    private static JSONObject ratingsJson(DisplayPlayer player) {
        JSONObject ratings = new JSONObject();
        ratings.put(
                "1",
                ratingEntry(
                        player.getStandardRating() != null ? player.getStandardRating() : player.getRating(),
                        player.getCategory(),
                        PapiService.EloCadence.STANDARD));
        ratings.put("2", ratingEntry(player.getRapidRating(), player.getCategory(), PapiService.EloCadence.RAPID));
        ratings.put("3", ratingEntry(player.getBlitzRating(), player.getCategory(), PapiService.EloCadence.BLITZ));
        return ratings;
    }

    private static JSONObject ratingEntry(String rating, String category, PapiService.EloCadence cadence) {
        Integer national = parseElo(rating);
        int estimated = national != null ? national : PapiService.defaultFfeElo(category, cadence);
        JSONObject entry = new JSONObject();
        entry.put("estimated", estimated);
        if (national != null) {
            entry.put("national", national);
        } else {
            entry.put("national", JSONObject.NULL);
        }
        entry.put("fide", JSONObject.NULL);
        return entry;
    }

    private static Integer parseElo(String rating) {
        if (rating == null || rating.isBlank()) {
            return null;
        }
        try {
            String value = rating.trim();
            if (value.length() > 1 && Character.isLetter(value.charAt(value.length() - 1))) {
                value = value.substring(0, value.length() - 1);
            }
            int elo = Integer.parseInt(value);
            return elo > 0 ? elo : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int ffeLicenceCode(String affType) {
        if (affType == null || affType.isBlank()) {
            return 0;
        }
        return switch (affType.trim().toUpperCase(Locale.ROOT)) {
            case "A" -> 2;
            case "B" -> 3;
            case "N" -> 1;
            default -> 0;
        };
    }

    private static String gender(String category) {
        if (category == null || category.isBlank()) {
            return "";
        }
        return category.toUpperCase(Locale.ROOT).endsWith("F") ? "F" : "M";
    }

    private static String birthDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() >= 10) {
            return value.substring(0, 10);
        }
        return value;
    }

    private static Integer parsePositiveInt(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseRounds(String value) {
        if (value == null || value.isBlank()) {
            return 5;
        }
        try {
            int rounds = Integer.parseInt(value.trim());
            return rounds > 0 ? rounds : 5;
        } catch (NumberFormatException e) {
            return 5;
        }
    }

    private static String getOption(Event event, EventOptionType type) {
        if (event.getEventOptions() == null) {
            return null;
        }
        EventOption option = event.getEventOptions().get(type);
        if (option == null || option.getValue() == null || option.getValue().isBlank()) {
            return null;
        }
        return option.getValue();
    }

    private static int tournamentRatingCode(EventType type) {
        if (type == EventType.BLITZ) {
            return 3;
        }
        if (type == EventType.RAPID || type == EventType.SCOLAIRE) {
            return 2;
        }
        return 1;
    }

    private static String formatDate(LocalDateTime value) {
        if (value == null) {
            return LocalDate.now().toString();
        }
        return value.toLocalDate().toString();
    }

    private static String sanitizeTournamentName(String name) {
        if (name == null || name.isBlank()) {
            return "Tournament";
        }
        String cleaned = name.trim().replaceAll("\\s+", " ");
        if (cleaned.length() > 80) {
            cleaned = cleaned.substring(0, 80).trim();
        }
        return cleaned;
    }

    private static String nullTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
