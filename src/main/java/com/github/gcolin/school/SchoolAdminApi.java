package com.github.gcolin.school;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.MustacheHtml;
import com.github.gcolin.platform.RequestContext;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("school-admin")
@RequireRole(RoleCode.ARBITRE)
public class SchoolAdminApi {

    private static final Logger logger = LoggerFactory.getLogger(SchoolAdminApi.class);

    @GET
    public MustacheHtml list(
            @QueryParam("imported") Integer imported,
            @QueryParam("error") String error,
            @QueryParam("department") String department) {
        Map<String, Object> model = new HashMap<>();
        String normalized = SchoolDao.normalizeDepartment(department);
        java.util.List<Map<String, String>> departments = SchoolDepartments.options();
        if (normalized != null && !normalized.isBlank()) {
            for (Map<String, String> opt : departments) {
                if (normalized.equals(opt.get("code"))) {
                    opt.put("selected", "true");
                }
            }
            model.put("selectedDepartment", normalized);
            model.put("schoolCount", RequestContext.require().schoolDao().countByDepartment(normalized));
            model.put("schools", RequestContext.require().schoolDao().listByDepartment(normalized, 50));
        } else {
            var page = RequestContext.require().schoolDao().page(0, 50);
            model.put("schoolCount", page.getTotal());
            model.put("schools", page.getElements());
        }
        model.put("departments", departments);
        if (imported != null) {
            if (imported > 0) {
                model.put("imported", imported);
            } else {
                model.put("importEmpty", true);
            }
        }
        if (error != null && !error.isBlank()) {
            model.put("importError", error);
            model.put("importErrorIsMissingColumns", "missingColumns".equals(error));
            model.put("importErrorIsFailed", "failed".equals(error));
        }
        return new MustacheHtml(model, "school/schoolAdmin.mustache");
    }

    @POST
    @Path("import-opendata")
    public Response importOpenData(@QueryParam("department") String department) {
        try {
            int imported = RequestContext.require().schoolImportService().importFromOpenData(department);
            return redirect(department, "imported", String.valueOf(imported));
        } catch (IllegalArgumentException e) {
            logger.warn("Open-data school import rejected: {}", e.getMessage());
            return redirect(department, "error", "missingColumns");
        } catch (Exception e) {
            logger.error("Open-data school import failed", e);
            return redirect(department, "error", "failed");
        }
    }

    @POST
    @Path("import")
    @Consumes({
        "text/csv",
        "application/csv",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-excel",
        "application/octet-stream",
        "*/*"
    })
    public Response importFile(InputStream file) {
        if (file == null) {
            return redirect(null, "error", "failed");
        }
        try {
            int imported = RequestContext.require().schoolImportService().importFile(file);
            return redirect(null, "imported", String.valueOf(imported));
        } catch (IllegalArgumentException e) {
            logger.warn("School import rejected: {}", e.getMessage());
            return redirect(null, "error", "missingColumns");
        } catch (Exception e) {
            logger.error("School import failed", e);
            return redirect(null, "error", "failed");
        }
    }

    private Response redirect(String department, String queryName, String queryValue) {
        var builder = RequestContext.require()
                .uriInfo()
                .getBaseUriBuilder()
                .path("school-admin")
                .queryParam(queryName, queryValue);
        String normalized = SchoolDao.normalizeDepartment(department);
        if (normalized != null && !normalized.isBlank()) {
            builder.queryParam("department", normalized);
        }
        return Response.seeOther(builder.build()).build();
    }
}
