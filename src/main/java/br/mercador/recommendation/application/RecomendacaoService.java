package br.mercador.recommendation.application;

import br.mercador.recommendation.RecomendacaoProperties;
import br.mercador.recommendation.domain.Avaliacao;
import br.mercador.recommendation.domain.CandidatoMercado;
import br.mercador.recommendation.domain.Pesos;
import br.mercador.recommendation.domain.ScoringStrategy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

/** Orquestra a recomendacao: monta os candidatos e aplica a estrategia. */
@Service
public class RecomendacaoService {

    private static final Logger log = LoggerFactory.getLogger(RecomendacaoService.class);

    private final MontadorDeCandidatosService montador;
    private final ScoringStrategy estrategia;
    private final RecomendacaoProperties config;

    public RecomendacaoService(MontadorDeCandidatosService montador,
                               ScoringStrategy estrategia,
                               RecomendacaoProperties config) {
        this.montador = montador;
        this.estrategia = estrategia;
        this.config = config;
    }

    public ResultadoRecomendacao recomendar(PedidoDeRecomendacao pedido) {
        Pesos pesos = pedido.pesos() == null ? config.pesosPadrao() : pedido.pesos();

        List<CandidatoMercado> candidatos = montador.montar(pedido);
        List<Avaliacao> ranking = estrategia.ranquear(candidatos, pesos);

        int eliminados = candidatos.size() - ranking.size();
        if (eliminados > 0) {
            log.debug("{} de {} candidatos eliminados pelo piso de completude",
                    eliminados, candidatos.size());
        }

        return new ResultadoRecomendacao(
                ranking, estrategia.nome(), pesos, candidatos.size(), eliminados);
    }
}
