package com.github.gcolin.school;

import com.github.gcolin.event.Event;
import com.github.gcolin.event.EventOptionType;
import com.github.gcolin.event.EventType;
import com.github.gcolin.platform.RequestContext;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

public final class SchoolRegistrationSupport {

    private SchoolRegistrationSupport() {}

    public static Integer requireValidSchoolId(Event event, Integer schoolId) {
        if (event == null || event.getEventType() != EventType.SCOLAIRE) {
            return schoolId;
        }
        if (schoolId == null) {
            throw new WebApplicationException("schoolId is required for scolaire events", Response.Status.BAD_REQUEST);
        }
        School school = RequestContext.require().schoolDao().find(schoolId);
        if (school == null) {
            throw new WebApplicationException("unknown school", Response.Status.BAD_REQUEST);
        }
        String department = RequestContext.require()
                .eventOptionDao()
                .findOptionValue(event.getId(), EventOptionType.SCHOOL_DEPARTMENT);
        if (department != null && !department.isBlank()) {
            String expected = SchoolDao.normalizeDepartment(department);
            String actual = SchoolDao.normalizeDepartment(school.getCodeDepartement());
            if (expected != null && !expected.equalsIgnoreCase(actual)) {
                throw new WebApplicationException("school outside event department", Response.Status.BAD_REQUEST);
            }
        }
        String type = RequestContext.require()
                .eventOptionDao()
                .findOptionValue(event.getId(), EventOptionType.SCHOOL_TYPE);
        if (type != null && !type.isBlank()) {
            String expected = SchoolType.normalizeStored(type);
            String actual = SchoolType.normalizeStored(school.getTypeEtablissement());
            if (expected != null && actual != null && !expected.equalsIgnoreCase(actual)) {
                throw new WebApplicationException("school type mismatch", Response.Status.BAD_REQUEST);
            }
        }
        return schoolId;
    }
}
