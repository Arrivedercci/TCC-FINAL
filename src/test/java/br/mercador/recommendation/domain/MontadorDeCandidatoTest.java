package br.mercador.recommendation.domain;

import br.mercador.basket.domain.ItemDaLista;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A imputacao de faltantes (ADR-007), caso a caso.
 *
 * <p>PORTADO em 04/11 para a API da ADR-013. Os oito casos continuam os mesmos e
 * testam a mesma coisa; o que mudou foi a forma de alimentar o montador:
 *
 * <ul>
 *   <li>{@code new ItemDaLista(1L, 1)} virou {@link ItemDaLista#porGtin};</li>
 *   <li>o mapa de precos passou de {@code Map<Long, BigDecimal>} para
 *       {@code Map<String, OfertaLocal>} indexado pelo {@code id()} do item —
 *       que no modo SKU e o GTIN em texto;</li>
 *   <li>as medianas entraram no {@link CatalogoDaConsulta}, tambem por id;</li>
 *   <li>{@code itensFaltantes()} devolve chaveId e nao GTIN, porque classe nao
 *       tem GTIN para devolver.</li>
 * </ul>
 *
 * <p>Que estes casos tenham sobrevivido a troca sem mudar de valor esperado e
 * evidencia a favor da ADR-013 4: o algoritmo nao mudou, so quem preenche o
 * mapa.
 */
class MontadorDeCandidatoTest {

    private static final List<ItemDaLista> LISTA =
            List.of(ItemDaLista.porGtin(1L, 1), ItemDaLista.porGtin(2L, 1));

    private static final CatalogoDaConsulta MEDIANAS = medianas(Map.of(
            "1", new BigDecimal("10.00"),
            "2", new BigDecimal("50.00")));

    private static CatalogoDaConsulta medianas(Map<String, BigDecimal> porId) {
        return new CatalogoDaConsulta(porId, Map.of());
    }

    /** Uma oferta local, indexada pelo id do item. */
    private static Map<String, OfertaLocal> oferta(long gtin, String valor) {
        return Map.of(Long.toString(gtin),
                new OfertaLocal(gtin, "Marca " + gtin, new BigDecimal(valor)));
    }

    private static Map<String, OfertaLocal> ofertas(long g1, String v1, long g2, String v2) {
        return Map.of(
                Long.toString(g1), new OfertaLocal(g1, "Marca " + g1, new BigDecimal(v1)),
                Long.toString(g2), new OfertaLocal(g2, "Marca " + g2, new BigDecimal(v2)));
    }

    @Test
    @DisplayName("A ARMADILHA: sem imputacao, um mercado incompleto pareceria mais barato")
    void imputacao_impede_vies_a_favor_do_incompleto() {
        var completo = MontadorDeCandidato.montar("A", "Completo", "Centro", 1.0, LISTA,
                ofertas(1L, "10.00", 2L, "48.00"), MEDIANAS);

        // So tem o item barato. Sem imputacao, sua cesta custaria R$ 9,00 e "ganharia".
        var incompleto = MontadorDeCandidato.montar("B", "Incompleto", "Centro", 1.0, LISTA,
                oferta(1L, "9.00"), MEDIANAS);

        assertThat(completo.custoCesta()).isEqualByComparingTo("58.00");
        assertThat(incompleto.custoCesta()).isEqualByComparingTo("59.00"); // 9 + 50 imputado
        assertThat(completo.custoCesta()).isLessThan(incompleto.custoCesta());
    }

    @Test
    @DisplayName("completude e a fracao de itens realmente disponiveis")
    void calcula_completude() {
        var c = MontadorDeCandidato.montar("B", "Incompleto", "Centro", 1.0, LISTA,
                oferta(1L, "9.00"), MEDIANAS);

        assertThat(c.completude()).isEqualTo(0.5);
        assertThat(c.itensFaltantes()).containsExactly("2");
    }

    @Test
    @DisplayName("respeita a quantidade de cada item")
    void multiplica_pela_quantidade() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0,
                List.of(ItemDaLista.porGtin(1L, 3)),
                oferta(1L, "10.00"), MEDIANAS);

        assertThat(c.custoCesta()).isEqualByComparingTo("30.00");
    }

    @Test
    @DisplayName("item sem preco em lugar nenhum sai do numerador e do denominador")
    void item_sem_referencia_e_ignorado() {
        var lista = List.of(ItemDaLista.porGtin(1L, 1), ItemDaLista.porGtin(99L, 1));

        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, lista,
                oferta(1L, "10.00"),
                medianas(Map.of("1", new BigDecimal("10.00")))); // 99 nao tem mediana

        assertThat(c.custoCesta()).isEqualByComparingTo("10.00");
        // 1 de 1 comparavel: o item 99 nao penaliza o mercado
        assertThat(c.completude()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("a conta item a item fecha com o total")
    void a_tabela_soma_o_total() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0,
                List.of(ItemDaLista.porGtin(1L, 3), ItemDaLista.porGtin(2L, 2)),
                oferta(1L, "10.00"), MEDIANAS);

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
                    // chaveId e nao gtinEscolhido: o imputado nao tem GTIN
                    // escolhido, e a descricao da falha nao pode ser "null".
                    .as("linha do item %s", item.chaveId())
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
                List.of(ItemDaLista.porGtin(2L, 2)),
                Map.of(),
                medianas(Map.of("2", new BigDecimal("5.495"))));

        ItemDaCesta item = c.itens().get(0);
        assertThat(item.precoUnitario()).isEqualByComparingTo("5.50");
        assertThat(item.subtotal()).isEqualByComparingTo("11.00");
        assertThat(c.custoCesta()).isEqualByComparingTo("11.00");
    }

    @Test
    @DisplayName("os tres estados de um item aparecem na cesta")
    void os_tres_estados() {
        var lista = List.of(
                ItemDaLista.porGtin(1L, 1),   // o mercado vende
                ItemDaLista.porGtin(2L, 1),   // so tem mediana: imputado
                ItemDaLista.porGtin(99L, 1)); // nao tem preco em lugar nenhum

        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, lista,
                oferta(1L, "10.00"), MEDIANAS);

        assertThat(c.itens()).hasSize(3);
        assertThat(c.itens().get(0).origem()).isEqualTo(ItemDaCesta.Origem.LOCAL);
        assertThat(c.itens().get(1).origem()).isEqualTo(ItemDaCesta.Origem.IMPUTADO);
        assertThat(c.itens().get(2).origem()).isEqualTo(ItemDaCesta.Origem.SEM_REFERENCIA);

        // A marca contada so existe no item local (ADR-013 4.2).
        assertThat(c.itens().get(0).gtinEscolhido()).isEqualTo(1L);
        assertThat(c.itens().get(1).gtinEscolhido()).isNull();

        // Os derivados saem dos itens, nao de campo proprio.
        assertThat(c.itensFaltantes()).containsExactly("2");
        assertThat(c.itensSemReferencia()).containsExactly("99");

        // O item sem referencia fica fora do custo E da completude.
        assertThat(c.custoCesta()).isEqualByComparingTo("60.00");
        assertThat(c.completude()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("mercado sem nenhum item comparavel tem completude zero")
    void mercado_vazio() {
        var c = MontadorDeCandidato.montar("A", "M", "Centro", 1.0, LISTA,
                Map.of(), CatalogoDaConsulta.vazio());
        assertThat(c.completude()).isEqualTo(0.0);
        assertThat(c.custoCesta()).isEqualByComparingTo("0.00");
    }
}
