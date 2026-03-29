package org.acme.oidc;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
class OidcCallbackResourceTest {

    @Test
    void callbackReturnsCodeStateAndSessionState() {
        given()
                .queryParam("code", "abc")
                .queryParam("state", "s123")
                .queryParam("session_state", "ss1")
                .when().get("/oidc/callback")
                .then()
                .statusCode(200)
                .body("status", equalTo("ok"))
                .body("code", equalTo("abc"))
                .body("state", equalTo("s123"))
                .body("session_state", equalTo("ss1"));
    }

    @Test
    void callbackReturnsErrorWhenProviderSendsError() {
        given()
                .queryParam("error", "access_denied")
                .queryParam("error_description", "user cancelled")
                .when().get("/oidc/callback")
                .then()
                .statusCode(200)
                .body("status", equalTo("error"))
                .body("error", equalTo("access_denied"));
    }
}

