package com.github.gcolin.school;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class SchoolTypeTest {

    @Test
    void fromStoredNormalizesFrenchLabels() {
        assertEquals(SchoolType.ECOLE, SchoolType.fromStored("École"));
        assertEquals(SchoolType.COLLEGE, SchoolType.fromStored("Collège"));
        assertEquals(SchoolType.LYCEE, SchoolType.fromStored("Lycée"));
        assertEquals("Ecole", SchoolType.normalizeStored("ecole"));
        assertNull(SchoolType.fromStored("Unknown"));
    }

    @Test
    void normalizeDepartmentPadsTwoDigits() {
        assertEquals("034", SchoolDao.normalizeDepartment("34"));
        assertEquals("034", SchoolDao.normalizeDepartment("034"));
        assertEquals("02A", SchoolDao.normalizeDepartment("2a"));
        assertEquals("02B", SchoolDao.normalizeDepartment("02b"));
    }

    @Test
    void searchTokensSplitWordsAndHyphens() {
        assertEquals(List.of("morand", "savidant"), SchoolDao.searchTokens("Morand Savidant"));
        assertEquals(List.of("morand", "savidan"), SchoolDao.searchTokens("morand-savidan"));
    }
}
