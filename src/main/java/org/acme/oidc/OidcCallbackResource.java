package org.acme.oidc;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.util.LinkedHashMap;
import java.util.Map;

@Path("/oidc/callback")
public class OidcCallbackResource {

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> callback(
            @QueryParam("code") String code,
            @QueryParam("state") String state,
            @QueryParam("session_state") String sessionState,
            @QueryParam("error") String error,
            @QueryParam("error_description") String errorDescription
    ) {
        Map<String, Object> response = new LinkedHashMap<>();

        if (error != null) {
            response.put("status", "error");
            response.put("error", error);
            response.put("error_description", errorDescription);
            return response;
        }

        response.put("status", "ok");
        response.put("message", "Authorization callback received.");
        response.put("code", code);
        response.put("state", state);
        response.put("session_state", sessionState);
        response.put("next_step", "Exchange 'code' at /realms/my/protocol/openid-connect/token with grant_type=authorization_code and redirect_uri=http://localhost:8081/oidc/callback");
        return response;
    }
}

