package br.mercador.recommendation;

import br.mercador.recommendation.domain.Pesos;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mercador.recomendacao")
public record RecomendacaoProperties(
        double pesoPreco,
        double pesoDistancia,
        double pesoCompletude,
        double percentilCorte,
        double completudeMinima,
        double raioBuscaKmPadrao,
        int municipioIbgePadrao,
        int maxCandidatos,
        double idadeMaximaHoras
) {
    public RecomendacaoProperties {
        percentilCorte = percentilCorte <= 0 || percentilCorte > 1 ? 0.95 : percentilCorte;
        raioBuscaKmPadrao = raioBuscaKmPadrao <= 0 ? 10 : raioBuscaKmPadrao;
        municipioIbgePadrao = municipioIbgePadrao <= 0 ? 2927408 : municipioIbgePadrao; // Salvador
        maxCandidatos = maxCandidatos <= 0 ? 50 : maxCandidatos;
        // Alem disso, o preco observado vira ruido com cara de informacao.
        idadeMaximaHoras = idadeMaximaHoras <= 0 ? 72 : idadeMaximaHoras;
    }

    public Pesos pesosPadrao() {
        return new Pesos(pesoPreco, pesoDistancia, pesoCompletude);
    }
}
