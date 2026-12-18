package com.github.gcolin.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PlayerMustacheEnricher {

    private static final int[] PAGE_SIZES = {10, 25, 50, 100};

    private PlayerMustacheEnricher() {}

    public static void enrichCustomPlayersList(Map<String, Object> model) {
        @SuppressWarnings("unchecked")
        List<CustomPlayer> players = model.get("players") instanceof List<?> list
                ? (List<CustomPlayer>) list
                : List.of();
        int startIndex = model.get("startIndex") instanceof Number n ? n.intValue() : 0;
        int pageSize = model.get("pageSize") instanceof Number n ? n.intValue() : 25;

        List<Map<String, Object>> rows = new ArrayList<>();
        int index = 0;
        for (CustomPlayer player : players) {
            if (player == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rowNumber", startIndex + index + 1);
            row.put("id", player.getId());
            row.put("licence", player.getLicence() != null ? player.getLicence() : "");
            row.put("name", player.getName() != null ? player.getName() : "");
            row.put("firstname", player.getFirstname() != null ? player.getFirstname() : "");
            row.put("birthDate", player.getBirthDate() != null ? player.getBirthDate() : "");
            row.put("rating", player.getRating() != null ? player.getRating() : "");
            rows.add(row);
            index++;
        }
        model.put("playerRows", rows);
        model.put("playersEmpty", rows.isEmpty());

        List<Map<String, Object>> sizeOptions = new ArrayList<>();
        for (int size : PAGE_SIZES) {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("value", size);
            option.put("selected", size == pageSize);
            sizeOptions.add(option);
        }
        model.put("pageSizeOptions", sizeOptions);
    }
}
