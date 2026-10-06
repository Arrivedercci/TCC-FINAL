package br.mercador.ingestion.adapter.precodahora;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * O limiar de desconto e provisorio (Achado 68), mas a REGRA nao e: o filtro
 * incide sobre o desconto e nunca sobre o preco. Estes testes fixam essa
 * propriedade, que e o que impede a regra de virar um piso de preco disfarcado.
 */
class PoliticaDeSaneamentoTest {

    private static final PoliticaDeSaneamento PADRAO = PoliticaDeSaneamento.padrao();

    private static BigDecimal r(String valor) {
        return new BigDecimal(valor);
    }

    @Test
    @DisplayName("o caso real da base: arroz de R$ 4,39 por R$ 0,97 e 78% de desconto")
    void descarta_o_caso_patologico_real() {
        assertThat(PADRAO.descontoImplausivel(r("4.39"), r("0.97"))).isTrue();
        assertThat(PoliticaDeSaneamento.descontoRelativo(r("4.39"), r("0.97")))
                .isEqualByComparingTo("0.7790");
    }

    @Test
    @DisplayName("promocao legitima passa: 8% de desconto no cafe da fixture")
    void aceita_desconto_plausivel() {
        assertThat(PADRAO.descontoImplausivel(r("14.19"), r("12.99"))).isFalse();
    }

    @Test
    @DisplayName("preco baixo SEM desconto passa: o filtro e sobre o desconto, nao sobre o preco")
    void nao_e_piso_de_preco() {
        // Mesmo preco final do caso patologico, mas sem desconto nenhum.
        assertThat(PADRAO.descontoImplausivel(r("0.97"), r("0.97"))).isFalse();
        // E um produto barato de verdade tambem passa.
        assertThat(PADRAO.descontoImplausivel(r("2.49"), r("2.49"))).isFalse();
    }

    @Test
    @DisplayName("no limiar nao descarta; um centesimo acima descarta")
    void limiar_e_exclusivo() {
        // 40% exatos: 10,00 -> 6,00.
        assertThat(PADRAO.descontoImplausivel(r("10.00"), r("6.00"))).isFalse();
        // 40,1%: 10,00 -> 5,99.
        assertThat(PADRAO.descontoImplausivel(r("10.00"), r("5.99"))).isTrue();
    }

    @Test
    @DisplayName("sem preco unitario a regra nao se aplica - o descarte cabe a regra de completude")
    void nao_se_aplica_sem_preco_unitario() {
        assertThat(PADRAO.descontoImplausivel(null, r("0.97"))).isFalse();
        assertThat(PADRAO.descontoImplausivel(r("0.00"), r("0.97"))).isFalse();
        assertThat(PADRAO.descontoImplausivel(r("4.39"), null)).isFalse();
    }

    @Test
    @DisplayName("preco efetivo acima do unitario nao e desconto e nao e descartado aqui")
    void efetivo_maior_que_unitario_passa() {
        assertThat(PADRAO.descontoImplausivel(r("4.39"), r("5.00"))).isFalse();
    }

    @Test
    @DisplayName("limiar 1.0 desativa a regra")
    void limiar_um_desativa() {
        var semRegra = new PoliticaDeSaneamento(
                PoliticaDeSaneamento.TENTATIVA_MAXIMA_PADRAO, BigDecimal.ONE);
        assertThat(semRegra.descontoImplausivel(r("4.39"), r("0.01"))).isFalse();
    }

    @Test
    @DisplayName("limiar fora de (0, 1] e erro de configuracao, nao comportamento silencioso")
    void rejeita_limiar_invalido() {
        assertThatThrownBy(() -> new PoliticaDeSaneamento(3.0, r("0")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PoliticaDeSaneamento(3.0, r("1.5")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PoliticaDeSaneamento(0.0, r("0.40")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PoliticaDeSaneamento(3.0, null))
                .isInstanceOf(NullPointerException.class);
    }
}
