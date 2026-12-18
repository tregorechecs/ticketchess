package com.github.gcolin.school;

import com.github.gcolin.platform.AbstractDao;
import com.github.gcolin.platform.Db;
import java.time.LocalDateTime;

public class LicenceSchoolDao extends AbstractDao<LicenceSchool> {

    public LicenceSchoolDao() {
        super(LicenceSchool.class, "licence_school", "nr_ffe");
    }

    public LicenceSchool findByNrffe(String nrffe) {
        if (nrffe == null || nrffe.isBlank()) {
            return null;
        }
        return first(select("SELECT * FROM licence_school WHERE nr_ffe = ?", nrffe.trim()));
    }

    public void upsert(String nrffe, Integer schoolId) {
        if (nrffe == null || nrffe.isBlank() || schoolId == null) {
            throw new IllegalArgumentException("nrffe and schoolId are required");
        }
        LocalDateTime now = LocalDateTime.now();
        LicenceSchool existing = findByNrffe(nrffe.trim());
        if (existing == null) {
            Db.update(
                    "INSERT INTO licence_school (nr_ffe, school_id, updated_at) VALUES (?, ?, ?)",
                    nrffe.trim(),
                    schoolId,
                    now);
        } else {
            Db.update(
                    "UPDATE licence_school SET school_id = ?, updated_at = ? WHERE nr_ffe = ?",
                    schoolId,
                    now,
                    nrffe.trim());
        }
    }

    @Override
    public void persist(LicenceSchool entity) {
        upsert(entity.getNrFfe(), entity.getSchoolId());
    }

    @Override
    public LicenceSchool merge(LicenceSchool entity) {
        persist(entity);
        return entity;
    }
}
