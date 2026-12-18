package com.github.gcolin.platform;

import com.github.gcolin.auth.RequireRole;
import com.github.gcolin.auth.RoleCode;
import jakarta.ws.rs.Path;

@Path("signature")
@RequireRole(RoleCode.TRESORIER)
public class SignatureApi extends AbstractOrgAssetDownloadApi {

    @Override
    protected AbstractOrgImageFileService service() {
        return AppContext.get().signatureService();
    }
}
