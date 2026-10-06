package br.mercador.api;

import br.mercador.basket.domain.ItemDaLista;
import br.mercador.recommendation.application.PedidoDeRecomendacao;
import br.mercador.recommendation.application.RecomendacaoService;
import br.mercador.recommendation.domain.Pesos;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/recomendacoes")
public class RecomendacaoController {

    private final RecomendacaoService servico;

    public RecomendacaoController(RecomendacaoService servico) {
        this.servico = servico;
    }

    /**
     * Recomenda mercados para uma lista de compras.
     *
     * <p>Devolve 200 mesmo quando o ranking vem vazio: "nao achei mercado" e uma
     * resposta valida da consulta, nao um erro do cliente. O campo
     * {@code situacao} diz por que.
     *
     * <p>A localizacao do usuario NAO e persistida em lugar nenhum (ADR-008):
     * vive so no tempo desta requisicao.
     */
    @PostMapping
    public ResponseEntity<RecomendacaoResponse> recomendar(@Valid @RequestBody RecomendacaoRequest requisicao) {
        List<ItemDaLista> itens = requisicao.itens().stream()
                .map(i -> new ItemDaLista(i.gtin(), i.quantidade()))
                .toList();

        Pesos pesos = requisicao.pesos() == null ? null : new Pesos(
                requisicao.pesos().preco(),
                requisicao.pesos().distancia(),
                requisicao.pesos().completude());

        var pedido = new PedidoDeRecomendacao(
                itens,
                requisicao.latitude(),
                requisicao.longitude(),
                requisicao.raioKm(),
                requisicao.municipioIbge(),
                pesos);

        return ResponseEntity.ok(RecomendacaoResponse.de(servico.recomendar(pedido)));
    }
}
