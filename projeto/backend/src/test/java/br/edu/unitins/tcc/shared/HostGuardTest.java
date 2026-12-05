package br.edu.unitins.tcc.shared;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;

@QuarkusTest
class HostGuardTest {

    @Test
    void hostForaDaListaE400EmQualquerRota() {
        RestAssured.given().header("Host", "evil.example").get("/api/alertas").then().statusCode(400);
        RestAssured.given().header("Host", "evil.example:8081").get("/q/health").then().statusCode(400);
        RestAssured.given().header("Host", "localhost.evil.example").get("/api/alertas").then().statusCode(400);
    }

    @Test
    void loopbackEmQualquerPortaEAceito() {
        RestAssured.given().header("Host", "localhost:9999").get("/api/alertas").then().statusCode(200);
        RestAssured.given().header("Host", "127.0.0.1:14200").get("/q/health").then().statusCode(200);
        RestAssured.given().header("Host", "127.0.0.1").get("/api/alertas").then().statusCode(200);
    }
}
