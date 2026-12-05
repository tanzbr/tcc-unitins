package br.edu.unitins.tcc.support;

import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

/** Requisições de mutação como o frontend as envia: cabeçalho X-TCC-Client e Origin permitido. */
public final class Api {

    public static final String ORIGIN = "http://localhost:4200";

    private Api() {
    }

    public static RequestSpecification mutation() {
        return RestAssured.given()
                .contentType(ContentType.JSON)
                .header("X-TCC-Client", "web")
                .header("Origin", ORIGIN);
    }
}
