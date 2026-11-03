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
        var completo = MontadorDeCandidato.montar("A", "Completo", "Centro", 1.0, LISTA,
                Map.of(1L, new BigDecimal("10.00"), 2L, new BigDecimal("48.00")), MEDIANAS);

        // So tem o item barato. Sem imputacao, sua cesta custaria R$ 9,00 e "ganharia".
        var incompleto = MontadorDeCandidato.montar("B", "Incompleto", "Centro", 1.0, LISTA,
                Map.of(1L, new BigDecimal("9.00")), MEDIANAS);

        assertThat(completo.custoCesta()).isEqualByComparingTo("58.00");
        assertThat(incompleto.custoCesta()).isEqualByComparingTo("59.00"); // 9 + 50 imputado
        assertThat(completo.custoCesta()).isLessThan(incompleto.custoCesta());
    }

    @Test
    @DisplayName("completude e a fracao de itens realmente disponiveis")
    void calcula_completude() {
        var c = MontadorDeCandidato.montar("B", "Incompleto", "Centro", 1.0, LISTA,
                Map.of(1L, new BigDecimal("9.00")), MEDIANAS);

        assertThat(c.completude()).isEqualTo(0.5);
        assertThat(c.itensFaltantes()).containsExactly(2L);
    }

    @Test
    @DisplayName("respeita a quantidade de cada item")
    void multiplica_pela_quantidade() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0,
                List.of(new ItemDaLista(1L, 3)),
                Map.of(1L, new BigDecimal("10.00")), MEDIANAS);

        assertThat(c.custoCesta()).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("item sem preco em lugar nenhum sai do numerador e do denominador")
    void item_sem_referencia_e_ignorado() {
        var lista = List.of(new ItemDaLista(1L, 1), new ItemDaLista(99L, 1));

        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, lista,
                Map.of(1L, new BigDecimal("10.00")),
                Map.of(1L, new BigDecimal("10.00"))); // 99 nao tem mediana

        assertThat(c.custoCesta()).isEqualByComparingTo("10.00");
        // 1 de 1 comparavel: o item 99 nao penaliza o mercado
        assertThat(c.completude()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("a conta item a item fecha com o total")
    void a_tabela_soma_o_total() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0,
                List.of(new ItemDaLista(1L, 3), new ItemDaLista(2L, 2)),
                Map.of(1L, new BigDecimal("10.00")), MEDIANAS);

        // A propriedade que o usuario confere no olho: somar a coluna da tela
        // tem de dar o total da tela.
        BigDecimal somaDaColuna = c.itens().stream()
                .map(ItemDaCesta::subtotal)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(somaDaColuna).isEqualByComparingTo(c.custoCesta());

        // E cada linha fecha sozinha: preco x quantidade = subtotal, exato.
        for (ItemDaCesta item : c.itens()) {
            if (item.semReferencia()) continue;
            assertThat(item.precoUnitario().multiply(BigDecimal.valueOf(item.quantidade())))
                    .as("linha do gtin %s", item.gtin())
                    .isEqualByComparingTo(item.subtotal());
        }
    }

    @Test
    @DisplayName("A ARMADILHA DA MEDIANA: tres casas decimais nao quebram a soma")
    void mediana_com_tres_casas_ainda_fecha() {
        // A mediana regional sai de um percentil sobre valores de duas casas:
        // com contagem par ela interpola e pode ter tres. Arredondar so na
        // exibicao faria a linha nao fechar.
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0,
                List.of(new ItemDaLista(2L, 2)),
                Map.of(),
                Map.of(2L, new BigDecimal("5.495")));

        ItemDaCesta item = c.itens().get(0);
        assertThat(item.precoUnitario()).isEqualByComparingTo("5.50");
        assertThat(item.subtotal()).isEqualByComparingTo("11.00");
        assertThat(c.custoCesta()).isEqualByComparingTo("11.00");
    }

    @Test
    @DisplayName("os tres estados de um item aparecem na cesta")
    void os_tres_estados() {
        var lista = List.of(
                new ItemDaLista(1L, 1),   // o mercado vende
                new ItemDaLista(2L, 1),   // so tem mediana: imputado
                new ItemDaLista(99L, 1)); // nao tem preco em lugar nenhum

        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, lista,
                Map.of(1L, new BigDecimal("10.00")), MEDIANAS);

        assertThat(c.itens()).hasSize(3);
        assertThat(c.itens().get(0).imputado()).isFalse();
        assertThat(c.itens().get(0).semReferencia()).isFalse();
        assertThat(c.itens().get(1).imputado()).isTrue();
        assertThat(c.itens().get(2).semReferencia()).isTrue();

        // Os derivados saem dos itens, nao de campo proprio.
        assertThat(c.itensFaltantes()).containsExactly(2L);
        assertThat(c.itensSemReferencia()).containsExactly(99L);

        // O item sem referencia fica fora do custo E da completude.
        assertThat(c.custoCesta()).isEqualByComparingTo("60.00");
        assertThat(c.completude()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("mercado sem nenhum item comparavel tem completude zero")
    void mercado_vazio() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, LISTA, Map.of(), Map.of());
        assertThat(c.completude()).isEqualTo(0.0);
        assertThat(c.custoCesta()).isEqualByComparingTo("0.00");
    }
}
