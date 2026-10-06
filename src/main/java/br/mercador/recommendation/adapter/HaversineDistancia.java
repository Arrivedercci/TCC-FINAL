package br.mercador.recommendation.adapter;

import br.mercador.recommendation.domain.DistanciaPort;
import br.mercador.shared.geo.Haversine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Distancia em linha reta - o fallback (ADR-009, fase 1).
 *
 * <p>Usar isto como criterio final tem um custo conhecido: mercados do outro
 * lado da Baia de Todos os Santos aparecem perto. O pre-filtro por municipio
 * mitiga o pior caso, mas a correcao de verdade e o adapter OSRM.
 */
public class HaversineDistancia implements DistanciaPort {

    @Override
    public String nome() {
        return "haversine";
    }

    @Override
    public Map<String, Double> distanciasKm(double latOrigem, double lonOrigem, List<Destino> destinos) {
        Map<String, Double> saida = new HashMap<>();
        for (Destino destino : destinos) {
            saida.put(destino.id(),
                    Haversine.distanciaKm(latOrigem, lonOrigem, destino.latitude(), destino.longitude()));
        }
        return Map.copyOf(saida);
    }
}
