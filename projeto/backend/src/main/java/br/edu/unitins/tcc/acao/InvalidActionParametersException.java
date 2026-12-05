package br.edu.unitins.tcc.acao;

import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.core.Response;

public class InvalidActionParametersException extends ClientErrorException {

    public InvalidActionParametersException(String message) {
        super(message, Response.Status.CONFLICT);
    }
}
