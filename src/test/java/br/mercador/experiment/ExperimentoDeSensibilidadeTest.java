package br.mercador.experiment;

import br.mercador.recommendation.domain.RegraDeImputacao;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A leitura dos parametros do experimento de sensibilidade. O resto do runner
 * precisa de banco; esta parte e a que decide QUAIS cenarios rodam, e um
 * cenario de referencia faltando deixaria o τb "contra o padrao" sem padrao.
 */
class ExperimentoDeSensibilidadeTest {

    @Test
    @DisplayName("o percentil de producao entra mesmo quando nao foi pedido")
    void percentilDeProducaoSempreEntra() {
        assertThat(ExperimentoDeSensibilidade.lerPercentis("1.0, 0.90", 0.95))
                .containsExactly(1.0, 0.95, 0.90);
    }

    @Test
    @DisplayName("percentis repetidos nao viram cenarios repetidos")
    void semRepeticao() {
        assertThat(ExperimentoDeSensibilidade.lerPercentis("0.95,0.95,1.0", 0.95))
                .containsExactly(1.0, 0.95);
    }

    @Test
    @DisplayName("percentil fora de (0,1] e recusado")
    void percentilInvalido() {
        assertThatThrownBy(() -> ExperimentoDeSensibilidade.lerPercentis("1.5", 0.95))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a mediana entra sempre, e primeiro")
    void medianaSempreEntra() {
        assertThat(ExperimentoDeSensibilidade.lerRegras("minimo,ZERO"))
                .containsExactly(RegraDeImputacao.MEDIANA, RegraDeImputacao.MINIMO,
                        RegraDeImputacao.ZERO);
    }
}
