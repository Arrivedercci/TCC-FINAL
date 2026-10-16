package br.mercador.recommendation;

import br.mercador.recommendation.domain.ElicitacaoDeReferencia;
import br.mercador.recommendation.domain.Pesos;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class RecomendacaoPropertiesTest {

    /** Os demais campos não participam destes casos; valores quaisquer. */
    private static RecomendacaoProperties comPesos(double preco, double distancia,
                                                   double completude) {
        return new RecomendacaoProperties(
                preco, distancia, completude,
                0.95, 0.5, 3, 2927408, 50, 2160);
    }

    @Test
    @DisplayName("Sem override no YAML, os pesos vêm da elicitação BWM")
    void sem_override_usa_a_elicitacao() {
        // Tres propriedades ausentes chegam ao record como zero.
        var pesos = comPesos(0, 0, 0).pesosPadrao();

        assertThat(pesos.preco())
                .isCloseTo(ElicitacaoDeReferencia.pesos().preco(), within(1e-12));
        assertThat(pesos.distancia())
                .isCloseTo(ElicitacaoDeReferencia.pesos().distancia(), within(1e-12));
        assertThat(pesos.completude())
                .isCloseTo(ElicitacaoDeReferencia.pesos().completude(), within(1e-12));
    }

    @Test
    @DisplayName("Com override, o YAML manda — é assim que se roda um cenário")
    void com_override_o_yaml_manda() {
        var pesos = comPesos(1.0, 0.0, 0.0).pesosPadrao();

        assertThat(pesos).isEqualTo(new Pesos(1.0, 0.0, 0.0));
    }

    @Test
    @DisplayName("Um override que não soma 1 falha alto, em vez de virar fallback")
    void override_invalido_falha_alto() {
        // A armadilha que o fallback poderia criar: um erro de digitacao no
        // YAML passar por "nao configurado" e o sistema rodar com outros pesos
        // sem avisar. So zero nos tres dispara o fallback.
        assertThatThrownBy(() -> comPesos(0.5, 0.2, 0.2).pesosPadrao())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("somar 1.0");
    }
}
