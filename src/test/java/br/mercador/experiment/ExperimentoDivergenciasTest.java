package br.mercador.experiment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A guarda que impede uma rodada de sensibilidade de apagar a canonica.
 *
 * <p>Existe por causa de um erro real: uma rodada foi lancada com
 * {@code -Dmercador.recomendacao.completude-minima=0.0} na linha do {@code mvn},
 * que define a propriedade na JVM do Maven e nao chega na aplicacao bifurcada
 * pelo {@code spring-boot:run}. O experimento rodou, escreveu artefatos e
 * parecia resultado. Os canonicos sobreviveram POR ACIDENTE — a configuracao
 * acabou sendo a mesma, logo nada se perdeu. Na proxima vez, com o override
 * correto, teriam sido apagados.
 */
class ExperimentoDivergenciasTest {

    private static final List<String> CANONICA = List.of(
            "parametro,valor",
            "bracos,seed/experimento-conjunto-aceito-10nov.csv",
            "raio-km,3.000",
            "completude-minima,0.5000",
            "max-candidatos,500");

    @Test
    @DisplayName("configuracoes iguais nao divergem")
    void iguaisNaoDivergem() {
        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, CANONICA)).isEmpty();
    }

    @Test
    @DisplayName("o cabecalho do CSV nao conta como parametro")
    void cabecalhoNaoConta() {
        List<String> semCabecalho = CANONICA.subList(1, CANONICA.size());

        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, semCabecalho)).isEmpty();
    }

    @Test
    @DisplayName("o piso diferente aparece nomeado, com os dois valores")
    void pisoDiferenteAparece() {
        List<String> comPisoZero = CANONICA.stream()
                .map(l -> l.startsWith("completude-minima,") ? "completude-minima,0.0000" : l)
                .toList();

        // A mensagem tem de dizer QUAL parametro e QUE valores, senao quem
        // levou o erro na cara nao sabe se a rodada dele e a nova ou a antiga.
        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, comPisoZero))
                .containsExactly("completude-minima: 0.5000 -> 0.0000");
    }

    @Test
    @DisplayName("parametro que passou a existir aparece como ausente antes")
    void parametroNovo() {
        List<String> comNovo = new java.util.ArrayList<>(CANONICA);
        comNovo.add("semente-smaa,20261110");

        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, comNovo))
                .containsExactly("semente-smaa: (ausente) -> 20261110");
    }

    @Test
    @DisplayName("parametro que deixou de existir aparece como ausente agora")
    void parametroRemovido() {
        List<String> semBracos = CANONICA.stream()
                .filter(l -> !l.startsWith("bracos,"))
                .toList();

        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, semBracos))
                .containsExactly(
                        "bracos: seed/experimento-conjunto-aceito-10nov.csv -> (ausente)");
    }

    @Test
    @DisplayName("varias divergencias saem todas, nao so a primeira")
    void variasDivergencias() {
        List<String> outra = List.of(
                "parametro,valor",
                "bracos,seed/experimento-conjunto-aceito.csv",
                "raio-km,3.000",
                "completude-minima,0.0000",
                "max-candidatos,500");

        // Quem trocou duas coisas precisa ver as duas: corrigir uma e rodar de
        // novo para descobrir a outra e o tipo de ciclo que esta guarda existe
        // para evitar.
        assertThat(ExperimentoClasseVsSku.divergencias(CANONICA, outra)).hasSize(2);
    }
}
