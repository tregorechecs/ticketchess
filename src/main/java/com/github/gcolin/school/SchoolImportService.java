package com.github.gcolin.school;

import com.github.gcolin.player.IOUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Imports French schools from the education.gouv CSV/XLSX export (or a compatible subset). */
public class SchoolImportService {

    private static final Logger logger = LoggerFactory.getLogger(SchoolImportService.class);

    /** Official open-data CSV export of the national schools directory (~68k rows). */
    public static final String OPEN_DATA_CSV_URL =
            "https://data.education.gouv.fr/api/explore/v2.1/catalog/datasets/fr-en-annuaire-education/exports/csv?delimiter=%3B";

    private SchoolDao schoolDao;

    public void setSchoolDao(SchoolDao schoolDao) {
        this.schoolDao = schoolDao;
    }

    /** Downloads the official fr-en-annuaire-education CSV and imports it. */
    public int importFromOpenData() throws IOException {
        return importFromOpenData(null);
    }

    /**
     * Downloads schools from open data. When {@code department} is set, only that department is
     * fetched (fast). Otherwise the full national directory is imported.
     */
    public int importFromOpenData(String department) throws IOException {
        String url = openDataCsvUrl(department);
        logger.info("Downloading schools directory from {}", url);
        try (InputStream in = IOUtils.openDownloadStream(url)) {
            int imported = importCsv(in);
            logger.info(
                    "Open-data school import finished{}: {} rows upserted",
                    department == null || department.isBlank() ? "" : " for " + SchoolDao.normalizeDepartment(department),
                    imported);
            return imported;
        }
    }

    /**
     * Ensures schools for a department exist locally. Imports from open data when the local count is
     * 0, or when {@code force} is true.
     */
    public EnsureResult ensureDepartment(String department, boolean force) throws IOException {
        String normalized = SchoolDao.normalizeDepartment(department);
        if (normalized == null || normalized.isBlank()) {
            throw new IllegalArgumentException("department is required");
        }
        int before = schoolDao.countByDepartment(normalized);
        int imported = 0;
        if (force || before == 0) {
            imported = importFromOpenData(normalized);
        }
        int total = schoolDao.countByDepartment(normalized);
        return new EnsureResult(normalized, imported, total, before == 0 || force);
    }

    static String openDataCsvUrl(String department) {
        String normalized = SchoolDao.normalizeDepartment(department);
        if (normalized == null || normalized.isBlank()) {
            return OPEN_DATA_CSV_URL;
        }
        String where = "code_departement=\"" + normalized + "\"";
        return OPEN_DATA_CSV_URL + "&where=" + URLEncoder.encode(where, StandardCharsets.UTF_8);
    }

    public record EnsureResult(String department, int imported, int total, boolean fetched) {}

    /** Detects CSV vs XLSX from magic bytes, then imports. */
    public int importFile(InputStream in) throws IOException {
        PushbackInputStream pin = new PushbackInputStream(in, 4);
        byte[] magic = new byte[4];
        int read = pin.read(magic);
        if (read > 0) {
            pin.unread(magic, 0, read);
        }
        if (read >= 2 && magic[0] == 'P' && magic[1] == 'K') {
            return importXlsx(pin);
        }
        return importCsv(pin);
    }

    public int importCsv(InputStream in) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                return 0;
            }
            if (headerLine.startsWith("\uFEFF")) {
                headerLine = headerLine.substring(1);
            }
            char separator = headerLine.indexOf(';') >= 0 ? ';' : ',';
            String[] headers = splitCsvLine(headerLine, separator);
            ColumnIndex columns = ColumnIndex.fromHeaders(headers);

            int imported = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                if (importRow(columns, splitCsvLine(line, separator))) {
                    imported++;
                    logProgress(imported);
                }
            }
            logger.info("School CSV import finished: {} rows upserted", imported);
            return imported;
        }
    }

    public int importXlsx(InputStream in) throws IOException {
        DataFormatter formatter = new DataFormatter();
        try (Workbook workbook = WorkbookFactory.create(in)) {
            Sheet sheet = workbook.getNumberOfSheets() > 0 ? workbook.getSheetAt(0) : null;
            if (sheet == null) {
                return 0;
            }
            Row headerRow = sheet.getRow(sheet.getFirstRowNum());
            if (headerRow == null) {
                return 0;
            }
            int lastCell = headerRow.getLastCellNum();
            String[] headers = new String[Math.max(lastCell, 0)];
            for (int i = 0; i < headers.length; i++) {
                headers[i] = cellString(headerRow.getCell(i), formatter);
            }
            ColumnIndex columns = ColumnIndex.fromHeaders(headers);

            int imported = 0;
            int firstData = sheet.getFirstRowNum() + 1;
            int lastRow = sheet.getLastRowNum();
            for (int r = firstData; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String[] cols = new String[headers.length];
                for (int c = 0; c < headers.length; c++) {
                    cols[c] = cellString(row.getCell(c), formatter);
                }
                if (importRow(columns, cols)) {
                    imported++;
                    logProgress(imported);
                }
            }
            logger.info("School XLSX import finished: {} rows upserted", imported);
            return imported;
        }
    }

    private boolean importRow(ColumnIndex columns, String[] cols) {
        String etat = columns.etatIdx != null ? valueAt(cols, columns.etatIdx) : "OUVERT";
        if (etat != null && !etat.isBlank() && !"OUVERT".equalsIgnoreCase(etat.trim())) {
            return false;
        }
        String typeRaw = valueAt(cols, columns.typeIdx);
        SchoolType schoolType = SchoolType.fromStored(typeRaw);
        if (schoolType == null) {
            return false;
        }
        School school = new School();
        school.setUai(valueAt(cols, columns.uaiIdx));
        school.setName(valueAt(cols, columns.nameIdx));
        school.setCommune(valueAt(cols, columns.communeIdx));
        school.setCodeDepartement(SchoolDao.normalizeDepartment(valueAt(cols, columns.deptIdx)));
        school.setTypeEtablissement(schoolType.storedValue());
        if (school.getUai() == null
                || school.getUai().isBlank()
                || school.getName() == null
                || school.getName().isBlank()) {
            return false;
        }
        schoolDao.upsertByUai(school);
        return true;
    }

    private void logProgress(int imported) {
        if (imported % 5000 == 0) {
            logger.info("Imported {} schools so far", imported);
        }
    }

    private static String cellString(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return null;
        }
        String value = formatter.formatCellValue(cell);
        return value == null ? null : value.trim();
    }

    private static String valueAt(String[] cols, int idx) {
        if (idx < 0 || idx >= cols.length) {
            return null;
        }
        String value = cols[idx];
        return value == null ? null : value.trim();
    }

    static String[] splitCsvLine(String line, char separator) {
        java.util.List<String> values = new java.util.ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == separator && !inQuotes) {
                values.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        values.add(current.toString());
        return values.toArray(String[]::new);
    }

    private static final class ColumnIndex {
        private final int uaiIdx;
        private final int nameIdx;
        private final int communeIdx;
        private final int deptIdx;
        private final int typeIdx;
        private final Integer etatIdx;

        private ColumnIndex(int uaiIdx, int nameIdx, int communeIdx, int deptIdx, int typeIdx, Integer etatIdx) {
            this.uaiIdx = uaiIdx;
            this.nameIdx = nameIdx;
            this.communeIdx = communeIdx;
            this.deptIdx = deptIdx;
            this.typeIdx = typeIdx;
            this.etatIdx = etatIdx;
        }

        static ColumnIndex fromHeaders(String[] headers) {
            Map<String, Integer> index = indexHeaders(headers);
            Integer uaiIdx = firstIndex(index, "identifiant_de_l_etablissement", "uai", "code");
            Integer nameIdx = firstIndex(index, "nom_etablissement", "name", "nom");
            Integer communeIdx = firstIndex(index, "nom_commune", "commune", "city");
            Integer deptIdx = firstIndex(index, "code_departement", "department", "departement");
            Integer typeIdx = firstIndex(index, "type_etablissement", "type");
            Integer etatIdx = firstIndex(index, "etat", "etat_etablissement");
            if (uaiIdx == null || nameIdx == null || communeIdx == null || deptIdx == null || typeIdx == null) {
                throw new IllegalArgumentException(
                        "File must include uai, name, commune, code_departement, type_etablissement columns");
            }
            return new ColumnIndex(uaiIdx, nameIdx, communeIdx, deptIdx, typeIdx, etatIdx);
        }

        private static Map<String, Integer> indexHeaders(String[] headers) {
            Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                String key = headers[i] == null ? "" : headers[i].trim().toLowerCase(Locale.ROOT);
                if (!key.isEmpty()) {
                    index.put(key, i);
                }
            }
            return index;
        }

        private static Integer firstIndex(Map<String, Integer> index, String... keys) {
            for (String key : keys) {
                Integer idx = index.get(key.toLowerCase(Locale.ROOT));
                if (idx != null) {
                    return idx;
                }
            }
            return null;
        }
    }
}
