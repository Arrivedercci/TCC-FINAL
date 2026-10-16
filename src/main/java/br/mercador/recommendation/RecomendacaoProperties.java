package br.mercador.recommendation;

import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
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

    /**
     * Os pesos do sistema.
     *
     * <p>A fonte e {@link ElicitacaoDeReferencia} — as respostas do BWM, de
     * onde os pesos sao recalculados. O YAML e apenas override: se
     * {@code mercador.recomendacao.peso-*} nao estiver configurado, os tres
     * chegam aqui como zero e a elicitacao prevalece.
     *
     * <p>Os pesos NAO vivem nos dois lugares de proposito. Um vetor escrito a
     * mao no YAML ao lado das respostas em Java poderia divergir delas sem que
     * nada reclamasse, e ai o numero que o sistema usa deixaria de ter
     * procedencia.
     *
     * <p>Zero nos tres e a unica coisa que dispara o fallback, porque nao
     * existe vetor de pesos valido todo zero. Qualquer outra combinacao e
     * tratada como override deliberado e passa pela invariante de
     * {@link Pesos}: um override que nao soma 1 falha alto, como deve.
     */
    public Pesos pesosPadrao() {
        boolean semOverride = pesoPreco == 0 && pesoDistancia == 0 && pesoCompletude == 0;
        return semOverride
                ? ElicitacaoDeReferencia.pesos()
                : new Pesos(pesoPreco, pesoDistancia, pesoCompletude);
    }
}
