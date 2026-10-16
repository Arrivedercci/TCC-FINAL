package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class PesosAgregadosTest {

    private static final double TOLERANCIA = 1e-9;

    @Test
    @DisplayName("Um respondente só devolve o próprio vetor")
    void um_respondente_devolve_o_proprio_vetor() {
        var um = new Pesos(0.6, 0.3, 0.1);

        var agregado = PesosAgregados.mediaGeometrica(List.of(um));

        assertThat(agregado.preco()).isCloseTo(0.6, within(TOLERANCIA));
        assertThat(agregado.distancia()).isCloseTo(0.3, within(TOLERANCIA));
        assertThat(agregado.completude()).isCloseTo(0.1, within(TOLERANCIA));
    }

    @Test
    @DisplayName("Respondentes idênticos devolvem o vetor deles, sem deriva")
    void respondentes_identicos_nao_derivam() {
        var um = new Pesos(0.5, 0.2, 0.3);

        var agregado = PesosAgregados.mediaGeometrica(List.of(um, um, um, um, um));

        assertThat(agregado.preco()).isCloseTo(0.5, within(TOLERANCIA));
        assertThat(agregado.distancia()).isCloseTo(0.2, within(TOLERANCIA));
        assertThat(agregado.completude()).isCloseTo(0.3, within(TOLERANCIA));
    }

    @Test
    @DisplayName("A RAZÃO DA GEOMÉTRICA: dois extremos opostos não achatam o critério do meio")
    void a_geometrica_nao_achata_o_criterio_do_meio() {
        // Um respondente põe quase tudo em preço, o outro quase tudo em
        // completude, e ambos desprezam a distância na mesma medida.
        var a = new Pesos(0.8, 0.1, 0.1);
        var b = new Pesos(0.1, 0.1, 0.8);

        var agregado = PesosAgregados.mediaGeometrica(List.of(a, b));

        // A simetria tem de sobreviver: preço e completude saem iguais.
        assertThat(agregado.preco()).isCloseTo(agregado.completude(), within(TOLERANCIA));

        // E aqui as duas médias divergem. A aritmética devolveria distância
        // 0,100: ela mede o desacordo somando, e quem foi disputado fica com a
        // soma dos dois lados. A geométrica devolve 0,150, porque mede o
        // desacordo multiplicando — quando dois respondentes se contradizem
        // num critério, o acordo que eles têm no terceiro pesa mais. O número
        // exato: dist = 0,1 / (2*sqrt(0,08) + 0,1).
        double esperado = 0.1 / (2 * Math.sqrt(0.08) + 0.1);
        assertThat(agregado.distancia()).isCloseTo(esperado, within(TOLERANCIA));
        assertThat(agregado.distancia()).isGreaterThan(0.10);
    }

    @Test
    @DisplayName("A ordem dos respondentes não altera o resultado")
    void a_ordem_dos_respondentes_nao_importa() {
        var a = new Pesos(0.6, 0.3, 0.1);
        var b = new Pesos(0.2, 0.5, 0.3);
        var c = new Pesos(0.34, 0.33, 0.33);

        var umaOrdem = PesosAgregados.mediaGeometrica(List.of(a, b, c));
        var outraOrdem = PesosAgregados.mediaGeometrica(List.of(c, a, b));

        assertThat(umaOrdem.preco()).isCloseTo(outraOrdem.preco(), within(TOLERANCIA));
        assertThat(umaOrdem.distancia()).isCloseTo(outraOrdem.distancia(), within(TOLERANCIA));
        assertThat(umaOrdem.completude()).isCloseTo(outraOrdem.completude(), within(TOLERANCIA));
    }

    @Test
    @DisplayName("O resultado é um Pesos válido: soma exatamente 1")
    void o_resultado_soma_um() {
        var agregado = PesosAgregados.mediaGeometrica(List.of(
                new Pesos(0.7, 0.2, 0.1),
                new Pesos(0.1, 0.1, 0.8),
                new Pesos(0.33, 0.34, 0.33)));

        assertThat(agregado.preco() + agregado.distancia() + agregado.completude())
                .isCloseTo(1.0, within(1e-12));
    }

    @Test
    @DisplayName("Agrega os vetores que o proprio BWM produz")
    void agrega_vetores_vindos_do_bwm() {
        var primeiro = PesosPorBwm.resolver(
                new ComparacoesBwm(Criterio.PRECO, Criterio.COMPLETUDE, 2, 6, 3)).pesos();
        var segundo = PesosPorBwm.resolver(
                new ComparacoesBwm(Criterio.DISTANCIA, Criterio.PRECO, 3, 9, 3)).pesos();

        var agregado = PesosAgregados.mediaGeometrica(List.of(primeiro, segundo));

        assertThat(agregado.preco()).isPositive();
        assertThat(agregado.distancia()).isPositive();
        assertThat(agregado.completude()).isPositive();
    }

    @Test
    @DisplayName("Lista vazia é rejeitada")
    void lista_vazia_e_rejeitada() {
        assertThatThrownBy(() -> PesosAgregados.mediaGeometrica(List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lista vazia");
    }

    @Test
    @DisplayName("Peso zero é rejeitado: anularia o critério para o grupo inteiro")
    void peso_zero_e_rejeitado() {
        assertThatThrownBy(() -> PesosAgregados.mediaGeometrica(List.of(
                new Pesos(0.5, 0.2, 0.3),
                new Pesos(0.5, 0.5, 0.0))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("COMPLETUDE");
    }
}
