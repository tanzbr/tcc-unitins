package br.edu.unitins.tcc.acao;

public class UnknownCatalogActionException extends InvalidActionParametersException {

    public UnknownCatalogActionException(String slug) {
        super("A ação não pertence ao catálogo permitido: " + slug);
    }
}
