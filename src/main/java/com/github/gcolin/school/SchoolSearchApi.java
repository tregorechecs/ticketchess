package com.github.gcolin.school;

import com.github.gcolin.auth.LoggedOnly;
import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import com.github.gcolin.platform.RequestContext;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Path("school")
public class SchoolSearchApi {

    private static final Logger logger = LoggerFactory.getLogger(SchoolSearchApi.class);

    @GET
    @Path("search")
    @LoggedOnly
    @Produces(MediaType.APPLICATION_JSON + ";charset=UTF-8")
    public String search(
            @QueryParam("q") String query,
            @QueryParam("department") String department,
            @QueryParam("type") String type,
            @QueryParam("limit") Integer limit) {
        List<School> schools = RequestContext.require()
                .schoolDao()
                .search(department, type, query, limit == null ? 20 : limit);
        JSONArray rows = new JSONArray();
        for (School school : schools) {
            rows.put(toJson(school));
        }
        return rows.toString();
    }

    /**
     * Ensures schools for a department are present locally. Downloads from open data when empty
     * (or when force=true).
     */
    @POST
    @Path("ensure-department")
    @RequireRole(RoleCode.ARBITRE)
    @Produces(MediaType.APPLICATION_JSON + ";charset=UTF-8")
    public String ensureDepartment(
            @QueryParam("department") String department,
            @QueryParam("force") @DefaultValue("false") boolean force) {
        try {
            SchoolImportService.EnsureResult result =
                    RequestContext.require().schoolImportService().ensureDepartment(department, force);
            return new JSONObject()
                    .put("department", result.department())
                    .put("imported", result.imported())
                    .put("total", result.total())
                    .put("fetched", result.fetched())
                    .toString();
        } catch (IllegalArgumentException e) {
            throw new WebApplicationException(e.getMessage(), Response.Status.BAD_REQUEST);
        } catch (Exception e) {
            logger.error("Cannot ensure schools for department {}", department, e);
            throw new WebApplicationException("school ensure failed", Response.Status.INTERNAL_SERVER_ERROR);
        }
    }

    private static JSONObject toJson(School school) {
        return new JSONObject()
                .put("id", school.getId())
                .put("uai", school.getUai())
                .put("name", school.getName())
                .put("commune", school.getCommune())
                .put("codeDepartement", school.getCodeDepartement())
                .put("typeEtablissement", school.getTypeEtablissement())
                .put("label", school.displayLabel());
    }
}
