package br.mercador.recommendation.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Trava a elicitação que o sistema adota. Não é um teste de cálculo — o
 * cálculo é testado em {@link PesosPorBwmTest} — é um teste de registro: se
 * alguém mexer nas respostas, no solver ou na escala, este teste diz que o
 * vetor publicado no trabalho deixou de ser o vetor que o sistema usa.
 */
class ElicitacaoDeReferenciaTest {

    @Test
    @DisplayName("As respostas registradas são as que foram dadas")
    void as_respostas_sao_as_que_foram_dadas() {
        var c = ElicitacaoDeReferencia.COMPARACOES;

        assertThat(c.melhor()).isEqualTo(Criterio.COMPLETUDE);
        assertThat(c.pior()).isEqualTo(Criterio.DISTANCIA);
        assertThat(c.medio()).isEqualTo(Criterio.PRECO);
        assertThat(c.melhorSobreMedio()).isEqualTo(3);
        assertThat(c.melhorSobrePior()).isEqualTo(5);
        assertThat(c.medioSobrePior()).isEqualTo(3);
    }

    @Test
    @DisplayName("O vetor é completude 0,6444 / preço 0,2444 / distância 0,1111")
    void o_vetor_e_o_publicado() {
        var pesos = ElicitacaoDeReferencia.pesos();

        // Fracoes exatas: 29/45, 11/45, 1/9. Somam 45/45.
        assertThat(pesos.completude()).isCloseTo(29.0 / 45, within(1e-9));
        assertThat(pesos.preco()).isCloseTo(11.0 / 45, within(1e-9));
        assertThat(pesos.distancia()).isCloseTo(1.0 / 9, within(1e-9));
    }

    @Test
    @DisplayName("A completude pesa mais que preço e distância somados")
    void a_completude_domina() {
        var pesos = ElicitacaoDeReferencia.pesos();

        // Consequencia da elicitacao que mais muda o ranking em relacao ao
        // chute anterior (preco 0,50): nenhuma combinacao de preco e distancia
        // compensa perder completude.
        assertThat(pesos.completude()).isGreaterThan(pesos.preco() + pesos.distancia());
    }

    @Test
    @DisplayName("As respostas são inconsistentes, e isso é registrado em vez de corrigido")
    void a_inconsistencia_e_registrada() {
        var c = ElicitacaoDeReferencia.COMPARACOES;
        var r = ElicitacaoDeReferencia.resultado();

        // 3 x 3 = 9, contra o 5 declarado.
        assertThat(c.perfeitamenteConsistentes()).isFalse();
        assertThat(c.melhorSobreMedio() * c.medioSobrePior())
                .isGreaterThan(c.melhorSobrePior());
        assertThat(r.xi()).isCloseTo(0.0888888889, within(1e-9));
    }

    @Test
    @DisplayName("Mesmo inconsistente, a ordem declarada se manteve — nada a revisar")
    void a_ordem_se_manteve() {
        var r = ElicitacaoDeReferencia.resultado();

        assertThat(r.ordemPreservada()).isTrue();
        assertThat(r.mereceRevisao()).isFalse();
        assertThat(r.pesos().completude()).isGreaterThan(r.pesos().preco());
        assertThat(r.pesos().preco()).isGreaterThan(r.pesos().distancia());
    }
}
