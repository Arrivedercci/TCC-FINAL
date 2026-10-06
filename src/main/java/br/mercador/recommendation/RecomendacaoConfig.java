package br.mercador.recommendation;

import br.mercador.recommendation.adapter.HaversineDistancia;
import br.mercador.recommendation.domain.DistanciaPort;
import br.mercador.recommendation.domain.ScoringStrategy;
import br.mercador.recommendation.domain.WeightedScoring;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RecomendacaoProperties.class)
public class RecomendacaoConfig {

    /**
     * A estrategia em producao.
     *
     * <p>Os baselines ({@code CheapestBaseline}, {@code NearestBaseline}) e a
     * variante sem piso existem para a bancada de experimentos, nao para servir
     * usuario - por isso nao viram bean.
     */
    @Bean
    public ScoringStrategy scoringStrategy(RecomendacaoProperties config) {
        return new WeightedScoring(config.percentilCorte(), config.completudeMinima());
    }

    /** Fallback enquanto o OSRM nao estiver ligado (ADR-009). */
    @Bean
    @ConditionalOnMissingBean(DistanciaPort.class)
    public DistanciaPort distanciaPort() {
        return new HaversineDistancia();
    }
}
