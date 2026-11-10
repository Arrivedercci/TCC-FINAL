package br.mercador.api;

import br.mercador.basket.application.ItemSolicitado;
import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.recommendation.application.PedidoDeRecomendacao;
import br.mercador.recommendation.application.RecomendacaoService;
import br.mercador.recommendation.domain.Pesos;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/recomendacoes")
public class RecomendacaoController {

    private final RecomendacaoService servico;
    private final ResolvedorDeItens resolvedor;

    public RecomendacaoController(RecomendacaoService servico, ResolvedorDeItens resolvedor) {
        this.servico = servico;
        this.resolvedor = resolvedor;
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
        // O resolvedor expande classe em conjunto aceito e recusa GTIN que nao
        // pertence a classe pedida — 400, nunca ignorado em silencio
        // (ADR-013 5). Um item que so traz 'gtin' atravessa isso inalterado.
        ResolvedorDeItens.ListaResolvida resolvida = resolvedor.resolver(
                requisicao.itens().stream()
                        .map(i -> new ItemSolicitado(
                                i.gtin(), i.classe(), i.gtinsAceitos(), i.quantidade()))
                        .toList());

        Pesos pesos = requisicao.pesos() == null ? null : new Pesos(
                requisicao.pesos().preco(),
                requisicao.pesos().distancia(),
                requisicao.pesos().completude());

        var pedido = new PedidoDeRecomendacao(
                resolvida.itens(),
                requisicao.latitude(),
                requisicao.longitude(),
                requisicao.raioKm(),
                requisicao.municipioIbge(),
                pesos,
                resolvida.rotulos());

        return ResponseEntity.ok(RecomendacaoResponse.de(servico.recomendar(pedido)));
    }
}
