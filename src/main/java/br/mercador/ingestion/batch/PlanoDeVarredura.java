package br.mercador.ingestion.batch;

import br.mercador.ingestion.ColetaProperties;
import br.mercador.ingestion.ConsultaPrecos;
import br.mercador.ingestion.grid.GradeDeVarredura;
import br.mercador.ingestion.grid.PontoGeografico;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Monta o produto cartesiano {@code pontos x termos x paginas}.
 *
 * <p>Esse produto cresce rapido e e a variavel que decide se um ciclo de coleta
 * dura uma hora ou um dia. Por isso {@link #duracaoEstimada} existe: e melhor
 * descobrir que o plano leva 9 horas ANTES de disparar o job.
 */
public final class PlanoDeVarredura {

    private PlanoDeVarredura() {
    }

    public static List<ConsultaPrecos> montar(ColetaProperties config) {
        List<PontoGeografico> pontos =
                GradeDeVarredura.gerar(config.caixaDelimitadora(), config.raioKm());

        List<ConsultaPrecos> plano = new ArrayList<>();
        for (PontoGeografico ponto : pontos) {
            for (String termo : config.termos()) {
                for (int pagina = 1; pagina <= config.maxPaginas(); pagina++) {
                    plano.add(new ConsultaPrecos(
                            termo,
                            ponto.latitude(),
                            ponto.longitude(),
                            (int) Math.round(config.raioKm()),
                            config.janelaHoras(),
                            pagina,
                            ConsultaPrecos.Ordenacao.PRECO_ASC));
                }
            }
        }
        return List.copyOf(plano);
    }

    public static Duration duracaoEstimada(int consultas, int intervaloMs) {
        return Duration.ofMillis((long) consultas * intervaloMs);
    }
}
