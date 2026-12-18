package com.github.gcolin.school;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** French department codes used by the national schools directory (3-char education.gouv form). */
public final class SchoolDepartments {

    private SchoolDepartments() {}

    public static List<Map<String, String>> options() {
        List<Map<String, String>> rows = new ArrayList<>();
        for (String code : codes()) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("code", code);
            row.put("label", code + " — " + label(code));
            rows.add(row);
        }
        return rows;
    }

    public static List<String> codes() {
        List<String> codes = new ArrayList<>();
        for (int i = 1; i <= 95; i++) {
            if (i == 20) {
                codes.add("02A");
                codes.add("02B");
                continue;
            }
            codes.add(String.format("%03d", i));
        }
        codes.add("971");
        codes.add("972");
        codes.add("973");
        codes.add("974");
        codes.add("976");
        return codes;
    }

    public static String label(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "001" -> "Ain";
            case "002" -> "Aisne";
            case "003" -> "Allier";
            case "004" -> "Alpes-de-Haute-Provence";
            case "005" -> "Hautes-Alpes";
            case "006" -> "Alpes-Maritimes";
            case "007" -> "Ardèche";
            case "008" -> "Ardennes";
            case "009" -> "Ariège";
            case "010" -> "Aube";
            case "011" -> "Aude";
            case "012" -> "Aveyron";
            case "013" -> "Bouches-du-Rhône";
            case "014" -> "Calvados";
            case "015" -> "Cantal";
            case "016" -> "Charente";
            case "017" -> "Charente-Maritime";
            case "018" -> "Cher";
            case "019" -> "Corrèze";
            case "02A" -> "Corse-du-Sud";
            case "02B" -> "Haute-Corse";
            case "021" -> "Côte-d'Or";
            case "022" -> "Côtes-d'Armor";
            case "023" -> "Creuse";
            case "024" -> "Dordogne";
            case "025" -> "Doubs";
            case "026" -> "Drôme";
            case "027" -> "Eure";
            case "028" -> "Eure-et-Loir";
            case "029" -> "Finistère";
            case "030" -> "Gard";
            case "031" -> "Haute-Garonne";
            case "032" -> "Gers";
            case "033" -> "Gironde";
            case "034" -> "Hérault";
            case "035" -> "Ille-et-Vilaine";
            case "036" -> "Indre";
            case "037" -> "Indre-et-Loire";
            case "038" -> "Isère";
            case "039" -> "Jura";
            case "040" -> "Landes";
            case "041" -> "Loir-et-Cher";
            case "042" -> "Loire";
            case "043" -> "Haute-Loire";
            case "044" -> "Loire-Atlantique";
            case "045" -> "Loiret";
            case "046" -> "Lot";
            case "047" -> "Lot-et-Garonne";
            case "048" -> "Lozère";
            case "049" -> "Maine-et-Loire";
            case "050" -> "Manche";
            case "051" -> "Marne";
            case "052" -> "Haute-Marne";
            case "053" -> "Mayenne";
            case "054" -> "Meurthe-et-Moselle";
            case "055" -> "Meuse";
            case "056" -> "Morbihan";
            case "057" -> "Moselle";
            case "058" -> "Nièvre";
            case "059" -> "Nord";
            case "060" -> "Oise";
            case "061" -> "Orne";
            case "062" -> "Pas-de-Calais";
            case "063" -> "Puy-de-Dôme";
            case "064" -> "Pyrénées-Atlantiques";
            case "065" -> "Hautes-Pyrénées";
            case "066" -> "Pyrénées-Orientales";
            case "067" -> "Bas-Rhin";
            case "068" -> "Haut-Rhin";
            case "069" -> "Rhône";
            case "070" -> "Haute-Saône";
            case "071" -> "Saône-et-Loire";
            case "072" -> "Sarthe";
            case "073" -> "Savoie";
            case "074" -> "Haute-Savoie";
            case "075" -> "Paris";
            case "076" -> "Seine-Maritime";
            case "077" -> "Seine-et-Marne";
            case "078" -> "Yvelines";
            case "079" -> "Deux-Sèvres";
            case "080" -> "Somme";
            case "081" -> "Tarn";
            case "082" -> "Tarn-et-Garonne";
            case "083" -> "Var";
            case "084" -> "Vaucluse";
            case "085" -> "Vendée";
            case "086" -> "Vienne";
            case "087" -> "Haute-Vienne";
            case "088" -> "Vosges";
            case "089" -> "Yonne";
            case "090" -> "Territoire de Belfort";
            case "091" -> "Essonne";
            case "092" -> "Hauts-de-Seine";
            case "093" -> "Seine-Saint-Denis";
            case "094" -> "Val-de-Marne";
            case "095" -> "Val-d'Oise";
            case "971" -> "Guadeloupe";
            case "972" -> "Martinique";
            case "973" -> "Guyane";
            case "974" -> "La Réunion";
            case "976" -> "Mayotte";
            default -> code;
        };
    }
}
