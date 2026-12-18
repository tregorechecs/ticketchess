package com.github.gcolin.school;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SchoolImportServiceTest {

    @Test
    void importCsvUpsertsOpenSchoolsOnly() throws Exception {
        SchoolDao schoolDao = mock(SchoolDao.class);
        SchoolImportService service = new SchoolImportService();
        service.setSchoolDao(schoolDao);

        String csv = ""
                + "identifiant_de_l_etablissement;nom_etablissement;nom_commune;code_departement;type_etablissement;etat\n"
                + "0341234A;Ecole Test;Montpellier;034;Ecole;OUVERT\n"
                + "0349999B;College Ferme;Montpellier;034;College;FERME\n"
                + "0345555C;College Open;Lattes;34;Collège;OUVERT\n";

        int imported = service.importCsv(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        assertEquals(2, imported);

        ArgumentCaptor<School> captor = ArgumentCaptor.forClass(School.class);
        verify(schoolDao, times(2)).upsertByUai(captor.capture());
        School first = captor.getAllValues().get(0);
        assertEquals("0341234A", first.getUai());
        assertEquals("Ecole", first.getTypeEtablissement());
        assertEquals("034", first.getCodeDepartement());
        School second = captor.getAllValues().get(1);
        assertEquals("0345555C", second.getUai());
        assertEquals("College", second.getTypeEtablissement());
        assertEquals("034", second.getCodeDepartement());
        verify(schoolDao, times(2)).upsertByUai(any());
    }

    @Test
    void openDataCsvUrlFiltersByDepartment() {
        String url = SchoolImportService.openDataCsvUrl("34");
        assertTrue(url.contains("where="));
        assertTrue(url.contains("034") || url.contains("%22034%22") || url.contains("code_departement"));
        assertEquals(SchoolImportService.OPEN_DATA_CSV_URL, SchoolImportService.openDataCsvUrl(null));
    }

    @Test
    void importFileDetectsXlsxAndImportsOpenSchools() throws Exception {
        SchoolDao schoolDao = mock(SchoolDao.class);
        SchoolImportService service = new SchoolImportService();
        service.setSchoolDao(schoolDao);

        byte[] xlsx;
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet();
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("identifiant_de_l_etablissement");
            header.createCell(1).setCellValue("nom_etablissement");
            header.createCell(2).setCellValue("nom_commune");
            header.createCell(3).setCellValue("code_departement");
            header.createCell(4).setCellValue("type_etablissement");
            header.createCell(5).setCellValue("etat");

            Row open = sheet.createRow(1);
            open.createCell(0).setCellValue("0750001A");
            open.createCell(1).setCellValue("Lycee Test");
            open.createCell(2).setCellValue("Paris");
            open.createCell(3).setCellValue(75);
            open.createCell(4).setCellValue("Lycée");
            open.createCell(5).setCellValue("OUVERT");

            Row closed = sheet.createRow(2);
            closed.createCell(0).setCellValue("0750002B");
            closed.createCell(1).setCellValue("Lycee Ferme");
            closed.createCell(2).setCellValue("Paris");
            closed.createCell(3).setCellValue("075");
            closed.createCell(4).setCellValue("Lycee");
            closed.createCell(5).setCellValue("FERME");

            workbook.write(out);
            xlsx = out.toByteArray();
        }

        int imported = service.importFile(new ByteArrayInputStream(xlsx));
        assertEquals(1, imported);

        ArgumentCaptor<School> captor = ArgumentCaptor.forClass(School.class);
        verify(schoolDao, times(1)).upsertByUai(captor.capture());
        School school = captor.getValue();
        assertEquals("0750001A", school.getUai());
        assertEquals("Lycee", school.getTypeEtablissement());
        assertEquals("075", school.getCodeDepartement());
    }
}
