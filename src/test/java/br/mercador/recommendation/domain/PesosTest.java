package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PesosTest {

    @Test
    @DisplayName("os pesos padrao somam 1")
    void padrao_soma_um() {
        Pesos p = Pesos.padrao();
        assertThat(p.preco() + p.distancia() + p.completude()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    @DisplayName("rejeita pesos que nao somam 1")
    void rejeita_soma_diferente_de_um() {
        assertThatThrownBy(() -> new Pesos(0.5, 0.5, 0.5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("somar 1.0");
    }

    @Test
    @DisplayName("rejeita peso negativo")
    void rejeita_peso_negativo() {
        assertThatThrownBy(() -> new Pesos(1.2, -0.2, 0.0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negativos");
    }

    @Test
    @DisplayName("aceita peso zero em um criterio")
    void aceita_peso_zero() {
        assertThat(new Pesos(1.0, 0.0, 0.0).preco()).isEqualTo(1.0);
    }
}
