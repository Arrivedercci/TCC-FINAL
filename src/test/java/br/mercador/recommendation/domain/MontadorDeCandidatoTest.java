package br.mercador.recommendation.domain;

import br.mercador.basket.domain.ItemDaLista;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MontadorDeCandidatoTest {

    private static final List<ItemDaLista> LISTA =
            List.of(new ItemDaLista(1L, 1), new ItemDaLista(2L, 1));

    private static final Map<Long, BigDecimal> MEDIANAS = Map.of(
            1L, new BigDecimal("10.00"),
            2L, new BigDecimal("50.00"));

    @Test
    @DisplayName("A ARMADILHA: sem imputacao, um mercado incompleto pareceria mais barato")
    void imputacao_impede_vies_a_favor_do_incompleto() {
        var completo = MontadorDeCandidato.montar("A", "Completo", 1.0, LISTA,
                Map.of(1L, new BigDecimal("10.00"), 2L, new BigDecimal("48.00")), MEDIANAS);

        // So tem o item barato. Sem imputacao, sua cesta custaria R$ 9,00 e "ganharia".
        var incompleto = MontadorDeCandidato.montar("B", "Incompleto", 1.0, LISTA,
                Map.of(1L, new BigDecimal("9.00")), MEDIANAS);

        assertThat(completo.custoCesta()).isEqualByComparingTo("58.00");
        assertThat(incompleto.custoCesta()).isEqualByComparingTo("59.00"); // 9 + 50 imputado
        assertThat(completo.custoCesta()).isLessThan(incompleto.custoCesta());
    }

    @Test
    @DisplayName("completude e a fracao de itens realmente disponiveis")
    void calcula_completude() {
        var c = MontadorDeCandidato.montar("B", "Incompleto", 1.0, LISTA,
                Map.of(1L, new BigDecimal("9.00")), MEDIANAS);

        assertThat(c.completude()).isEqualTo(0.5);
        assertThat(c.itensFaltantes()).containsExactly(2L);
    }

    @Test
    @DisplayName("respeita a quantidade de cada item")
    void multiplica_pela_quantidade() {
        var c = MontadorDeCandidato.montar("A", "M", 1.0,
                List.of(new ItemDaLista(1L, 3)),
                Map.of(1L, new BigDecimal("10.00")), MEDIANAS);

        assertThat(c.custoCesta()).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("item sem preco em lugar nenhum sai do numerador e do denominador")
    void item_sem_referencia_e_ignorado() {
        var lista = List.of(new ItemDaLista(1L, 1), new ItemDaLista(99L, 1));

        var c = MontadorDeCandidato.montar("A", "M", 1.0, lista,
                Map.of(1L, new BigDecimal("10.00")),
                Map.of(1L, new BigDecimal("10.00"))); // 99 nao tem mediana

        assertThat(c.custoCesta()).isEqualByComparingTo("10.00");
        // 1 de 1 comparavel: o item 99 nao penaliza o mercado
        assertThat(c.completude()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("mercado sem nenhum item comparavel tem completude zero")
    void mercado_vazio() {
        var c = MontadorDeCandidato.montar("A", "M", 1.0, LISTA, Map.of(), Map.of());
        assertThat(c.completude()).isEqualTo(0.0);
        assertThat(c.custoCesta()).isEqualByComparingTo("0.00");
    }
}
