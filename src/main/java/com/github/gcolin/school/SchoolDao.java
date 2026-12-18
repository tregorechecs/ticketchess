package com.github.gcolin.school;

import com.github.gcolin.platform.AbstractDao;
import com.github.gcolin.platform.Db;
import java.util.ArrayList;
import java.util.List;

public class SchoolDao extends AbstractDao<School> {

    public SchoolDao() {
        super(School.class, "school");
    }

    public School findByUai(String uai) {
        if (uai == null || uai.isBlank()) {
            return null;
        }
        return first(select("SELECT * FROM school WHERE uai = ?", uai.trim().toUpperCase()));
    }

    public int countByDepartment(String department) {
        String normalized = normalizeDepartment(department);
        if (normalized == null || normalized.isBlank()) {
            return 0;
        }
        return (int) Db.scalarLongOrZero(
                "SELECT COUNT(*) FROM school WHERE code_departement = ?", normalized);
    }

    public List<School> listByDepartment(String department, int limit) {
        String normalized = normalizeDepartment(department);
        if (normalized == null || normalized.isBlank()) {
            return List.of();
        }
        int capped = Math.max(1, Math.min(limit <= 0 ? 50 : limit, 200));
        return select(
                "SELECT * FROM school WHERE code_departement = ? ORDER BY name ASC, commune ASC LIMIT ?",
                normalized,
                capped);
    }

    public List<School> search(String department, String type, String query, int limit) {
        int capped = Math.max(1, Math.min(limit <= 0 ? 20 : limit, 50));
        StringBuilder sql = new StringBuilder("SELECT * FROM school WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (department != null && !department.isBlank()) {
            sql.append(" AND code_departement = ?");
            args.add(normalizeDepartment(department));
        }
        if (type != null && !type.isBlank()) {
            sql.append(" AND LOWER(type_etablissement) = ?");
            args.add(type.trim().toLowerCase());
        }
        for (String token : searchTokens(query)) {
            // Match each typed word independently (hyphens treated as spaces).
            // For longer tokens, also accept prefix-1 to tolerate typos like savidant/savidan.
            sql.append(" AND (LOWER(REPLACE(name, '-', ' ')) LIKE ? OR LOWER(commune) LIKE ? OR LOWER(uai) LIKE ?");
            String like = "%" + token + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            if (token.length() >= 5) {
                String prefix = "%" + token.substring(0, token.length() - 1) + "%";
                sql.append(" OR LOWER(REPLACE(name, '-', ' ')) LIKE ? OR LOWER(commune) LIKE ?");
                args.add(prefix);
                args.add(prefix);
            }
            sql.append(')');
        }
        sql.append(" ORDER BY name ASC, commune ASC LIMIT ?");
        args.add(capped);
        return select(sql.toString(), args.toArray());
    }

    static List<String> searchTokens(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String normalized = query
                .toLowerCase(java.util.Locale.ROOT)
                .replace('é', 'e')
                .replace('è', 'e')
                .replace('ê', 'e')
                .replace('à', 'a')
                .replace('â', 'a')
                .replace('ù', 'u')
                .replace('û', 'u')
                .replace('î', 'i')
                .replace('ï', 'i')
                .replace('ô', 'o')
                .replace('ç', 'c')
                .replace('-', ' ')
                .replaceAll("[^a-z0-9\\s]", " ");
        List<String> tokens = new ArrayList<>();
        for (String part : normalized.split("\\s+")) {
            if (part.length() >= 2) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    public void upsertByUai(School school) {
        if (school == null || school.getUai() == null || school.getUai().isBlank()) {
            throw new IllegalArgumentException("school.uai is required");
        }
        String uai = school.getUai().trim().toUpperCase();
        school.setUai(uai);
        School existing = findByUai(uai);
        if (existing == null) {
            int id = Db.insertReturningInt(
                    "INSERT INTO school (uai, name, commune, code_departement, type_etablissement)"
                            + " VALUES (?, ?, ?, ?, ?)",
                    school.getUai(),
                    school.getName(),
                    school.getCommune(),
                    normalizeDepartment(school.getCodeDepartement()),
                    school.getTypeEtablissement());
            school.setId(id);
        } else {
            Db.update(
                    "UPDATE school SET name = ?, commune = ?, code_departement = ?, type_etablissement = ?"
                            + " WHERE id = ?",
                    school.getName(),
                    school.getCommune(),
                    normalizeDepartment(school.getCodeDepartement()),
                    school.getTypeEtablissement(),
                    existing.getId());
            school.setId(existing.getId());
        }
    }

    @Override
    public void persist(School school) {
        upsertByUai(school);
    }

    @Override
    public School merge(School school) {
        persist(school);
        return school;
    }

    public static String normalizeDepartment(String department) {
        if (department == null) {
            return null;
        }
        String trimmed = department.trim();
        if (trimmed.isEmpty()) {
            return trimmed;
        }
        String upper = trimmed.toUpperCase();
        if (upper.equals("2A") || upper.equals("2B")) {
            return "0" + upper;
        }
        if (trimmed.length() == 2 && trimmed.chars().allMatch(Character::isDigit)) {
            return "0" + trimmed;
        }
        if (trimmed.length() == 1 && Character.isDigit(trimmed.charAt(0))) {
            return "00" + trimmed;
        }
        return upper;
    }
}
