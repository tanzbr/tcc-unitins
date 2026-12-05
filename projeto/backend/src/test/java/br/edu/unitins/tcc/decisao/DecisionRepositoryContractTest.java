package br.edu.unitins.tcc.decisao;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Method;
import java.util.List;

import org.junit.jupiter.api.Test;

class DecisionRepositoryContractTest {

    @Test
    void repositoryDoesNotExposeUpdateOperations() {
        boolean exposesUpdate = List.of(DecisionRepository.class.getMethods()).stream()
                .map(Method::getName)
                .anyMatch("update"::equals);

        assertFalse(exposesUpdate);
    }
}
