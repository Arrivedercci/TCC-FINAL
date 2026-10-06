package br.mercador.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

@RestControllerAdvice
public class TratadorDeErros {

    /**
     * Pesos invalidos chegam como {@code IllegalArgumentException} do construtor
     * de {@code Pesos} (a invariante mora no dominio, nao no DTO). Sem este
     * tratador isso viraria 500, quando na verdade e erro do cliente.
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail entradaInvalida(IllegalArgumentException e) {
        ProblemDetail problema = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problema.setTitle("Requisicao invalida");
        problema.setDetail(e.getMessage());
        return problema;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validacao(MethodArgumentNotValidException e) {
        String detalhes = e.getBindingResult().getFieldErrors().stream()
                .map(erro -> erro.getField() + ": " + erro.getDefaultMessage())
                .collect(Collectors.joining("; "));

        ProblemDetail problema = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
        problema.setTitle("Requisicao invalida");
        problema.setDetail(detalhes);
        return problema;
    }
}
