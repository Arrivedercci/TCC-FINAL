package br.mercador.recommendation.domain;

import java.util.List;
import java.util.Map;

/**
 * Como o sistema mede a distancia ate um mercado (ADR-009).
 *
 * <p>Porta separada porque existem duas respostas com qualidades muito
 * diferentes: linha reta (gratis, instantanea, e ENGANOSA em Salvador) e rota
 * real (exige servico de roteamento, mas e o numero que o usuario vive).
 *
 * <p>A consulta e em LOTE de proposito: um servico de roteamento resolve N
 * destinos numa chamada so. Uma interface ponto-a-ponto forcaria N chamadas e
 * tornaria a fase 2 do ADR-009 cara demais para valer a pena.
 */
public interface DistanciaPort {

    String nome();

    /**
     * Distancias em km, da origem para cada destino.
     *
     * @return mapa {@code id do destino -> distancia em km}. Um destino que o
     *         provedor nao conseguiu resolver fica FORA do mapa - cabe a quem
     *         chama decidir entre descartar ou usar fallback, em vez de receber
     *         um numero inventado.
     */
    Map<String, Double> distanciasKm(double latOrigem, double lonOrigem, List<Destino> destinos);

    record Destino(String id, double latitude, double longitude) {
    }
}
