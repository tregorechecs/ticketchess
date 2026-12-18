package com.github.gcolin.school;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventType;
import jakarta.ws.rs.WebApplicationException;
import org.junit.jupiter.api.Test;

class SchoolRegistrationSupportTest {

    @Test
    void nonScolaireKeepsSchoolOptional() {
        Event event = new Event();
        event.setEventType(EventType.RAPID);
        assertNull(SchoolRegistrationSupport.requireValidSchoolId(event, null));
        assertEquals(12, SchoolRegistrationSupport.requireValidSchoolId(event, 12));
    }

    @Test
    void scolaireRequiresSchoolId() {
        Event event = new Event();
        event.setId(1);
        event.setEventType(EventType.SCOLAIRE);
        assertThrows(WebApplicationException.class, () -> SchoolRegistrationSupport.requireValidSchoolId(event, null));
    }
}
