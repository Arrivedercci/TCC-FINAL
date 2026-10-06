package br.mercador.api;

import br.mercador.catalog.application.BuscaDeProdutos;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/produtos")
@Validated
public class ProdutoController {

    private final BuscaDeProdutos busca;

    public ProdutoController(BuscaDeProdutos busca) {
        this.busca = busca;
    }

    /**
     * Busca produtos por texto livre, para montar a lista de compras.
     *
     * <p>Devolve 200 com lista vazia quando nada casa: "nao encontrei" e
     * resposta valida da consulta, nao erro do cliente - mesmo criterio que
     * {@link RecomendacaoController}.
     *
     * <p>Termo com menos de dois caracteres devolve vazio sem consultar o banco.
     */
    @GetMapping
    public ResponseEntity<List<ProdutoResponse>> buscar(
            @RequestParam String termo,
            @RequestParam(required = false) @DecimalMin("0.0") @DecimalMax("1.0") Double limiar,
            @RequestParam(required = false) @Positive @Max(100) Integer limite) {

        return ResponseEntity.ok(busca.porTermo(termo, limiar, limite).stream()
                .map(ProdutoResponse::de)
                .toList());
    }
}
