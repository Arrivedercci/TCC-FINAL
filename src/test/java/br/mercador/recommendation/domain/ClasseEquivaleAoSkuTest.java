package br.mercador.recommendation.domain;

import br.mercador.basket.domain.ChaveDeItem;
import br.mercador.basket.domain.ItemDaLista;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * O teste que prova que o algoritmo e um so (ADR-013 4).
 *
 * <p>A ADR-013 afirma que o montador de candidatos nao precisa saber se a chave
 * e um SKU ou uma classe: imputacao, completude e faltantes sao o mesmo
 * algoritmo, e so muda quem preenche o mapa de precos. Uma classe com UM GTIN
 * aceito e o modo SKU escrito de outra forma — se os dois caminhos produzirem o
 * mesmo candidato, a afirmacao vale; se divergirem, a abstracao esta errada e o
 * experimento da secao 9 comparava duas implementacoes, nao duas politicas.
 *
 * <p>A unica coisa que difere de propósito e a IDENTIDADE do item: o id de um
 * SKU e o GTIN em texto, o de uma classe e o slug. Identidade nao e algoritmo.
 */
@DisplayName("classe de um GTIN equivale ao SKU")
class ClasseEquivaleAoSkuTest {

    private static final long GTIN = 7898403782387L;
    private static final String SLUG = "leite-uht-integral-1l";

    private static final ItemDaLista SKU = ItemDaLista.porGtin(GTIN, 2);
    private static final ItemDaLista CLASSE = new ItemDaLista(
            new ChaveDeItem.Classe((short) 1, SLUG, Set.of(GTIN)), 2);

    private static CandidatoMercado montar(ItemDaLista item,
                                           Map<String, OfertaLocal> ofertas,
                                           Map<String, BigDecimal> medianas) {
        return MontadorDeCandidato.montar("12345678000190", "Mercado", "Imbui", 1.5,
                List.of(item), ofertas,
                new CatalogoDaConsulta(medianas, Map.of(item.id(), "Leite UHT integral 1 L")));
    }

    @Test
    @DisplayName("com preco local: mesmo custo, mesma completude, mesma linha da cesta")
    void comPrecoLocal() {
        var oferta = new OfertaLocal(GTIN, "Betania", new BigDecimal("7.49"));

        CandidatoMercado porSku = montar(SKU, Map.of(SKU.id(), oferta), Map.of());
        CandidatoMercado porClasse = montar(CLASSE, Map.of(CLASSE.id(), oferta), Map.of());

        assertThat(porClasse.custoCesta()).isEqualByComparingTo(porSku.custoCesta());
        assertThat(porClasse.custoCesta()).isEqualByComparingTo(new BigDecimal("14.98"));
        assertThat(porClasse.completude()).isEqualTo(porSku.completude()).isEqualTo(1.0);
        assertThat(porClasse.itensFaltantes()).isEmpty();
        assertThat(porSku.itensFaltantes()).isEmpty();

        ItemDaCesta linhaSku = porSku.itens().get(0);
        ItemDaCesta linhaClasse = porClasse.itens().get(0);
        assertThat(linhaClasse.origem()).isEqualTo(linhaSku.origem()).isEqualTo(ItemDaCesta.Origem.LOCAL);
        assertThat(linhaClasse.gtinEscolhido()).isEqualTo(linhaSku.gtinEscolhido()).isEqualTo(GTIN);
        assertThat(linhaClasse.marcaEscolhida()).isEqualTo(linhaSku.marcaEscolhida());
        assertThat(linhaClasse.precoUnitario()).isEqualByComparingTo(linhaSku.precoUnitario());
        assertThat(linhaClasse.subtotal()).isEqualByComparingTo(linhaSku.subtotal());
        assertThat(linhaClasse.quantidade()).isEqualTo(linhaSku.quantidade());

        // So a identidade difere, e e o que deve diferir.
        assertThat(linhaSku.chaveId()).isEqualTo(Long.toString(GTIN));
        assertThat(linhaClasse.chaveId()).isEqualTo(SLUG);
    }

    @Test
    @DisplayName("imputado: mesmo custo, mesma completude, mesma marca ausente")
    void imputado() {
        Map<String, BigDecimal> medianaSku = Map.of(SKU.id(), new BigDecimal("7.495"));
        Map<String, BigDecimal> medianaClasse = Map.of(CLASSE.id(), new BigDecimal("7.495"));

        CandidatoMercado porSku = montar(SKU, Map.of(), medianaSku);
        CandidatoMercado porClasse = montar(CLASSE, Map.of(), medianaClasse);

        // 7,495 arredonda para 7,50 ANTES de multiplicar: a linha da tela fecha.
        assertThat(porSku.custoCesta()).isEqualByComparingTo(new BigDecimal("15.00"));
        assertThat(porClasse.custoCesta()).isEqualByComparingTo(porSku.custoCesta());
        assertThat(porClasse.completude()).isEqualTo(porSku.completude()).isEqualTo(0.0);

        ItemDaCesta linha = porClasse.itens().get(0);
        assertThat(linha.origem()).isEqualTo(ItemDaCesta.Origem.IMPUTADO);
        // Nao houve escolha de marca, e preencher diria que o mercado vende.
        assertThat(linha.gtinEscolhido()).isNull();
        assertThat(linha.marcaEscolhida()).isNull();
        assertThat(porClasse.itensFaltantes()).containsExactly(SLUG);
        assertThat(porSku.itensFaltantes()).containsExactly(Long.toString(GTIN));
    }

    @Test
    @DisplayName("sem referencia: fora do custo E do denominador da completude")
    void semReferencia() {
        CandidatoMercado porSku = montar(SKU, Map.of(), Map.of());
        CandidatoMercado porClasse = montar(CLASSE, Map.of(), Map.of());

        assertThat(porSku.custoCesta()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(porClasse.custoCesta()).isEqualByComparingTo(BigDecimal.ZERO);
        // Zero itens comparaveis: a completude nao e 0/1, e 0 por convencao, e o
        // mercado nao e punido por uma lacuna da base.
        assertThat(porClasse.completude()).isEqualTo(porSku.completude()).isEqualTo(0.0);
        assertThat(porClasse.itensSemReferencia()).containsExactly(SLUG);
        assertThat(porClasse.itensFaltantes()).isEmpty();
    }

    @Test
    @DisplayName("a marca mais barata do conjunto aceito e a que entra na conta")
    void marcaMaisBarataVence() {
        long betania = GTIN;
        long piracanjuba = 7898215151708L;
        var classe = new ItemDaLista(new ChaveDeItem.Classe(
                (short) 1, SLUG, Set.of(betania, piracanjuba)), 1);

        // Quem escolheu foi o leitor de precos; aqui chega uma oferta so, ja
        // resolvida. E exatamente por isso que o montador nao ramifica.
        var maisBarata = new OfertaLocal(piracanjuba, "Piracanjuba", new BigDecimal("6.99"));
        CandidatoMercado candidato = MontadorDeCandidato.montar(
                "12345678000190", "Mercado", "Imbui", 1.5, List.of(classe),
                Map.of(classe.id(), maisBarata), CatalogoDaConsulta.vazio());

        ItemDaCesta linha = candidato.itens().get(0);
        assertThat(linha.gtinEscolhido()).isEqualTo(piracanjuba);
        assertThat(linha.marcaEscolhida()).isEqualTo("Piracanjuba");
        assertThat(candidato.custoCesta()).isEqualByComparingTo(new BigDecimal("6.99"));
        // Sem rotulo no catalogo, o id serve de rotulo: melhor que nulo na tela.
        assertThat(linha.rotulo()).isEqualTo(SLUG);
    }

    @Test
    @DisplayName("custo e completude seguem os itens, nao o que o chamador informou")
    void custoECompletudeSaoDerivados() {
        var oferta = new OfertaLocal(GTIN, "Betania", new BigDecimal("10.00"));
        var itens = montar(SKU, Map.of(SKU.id(), oferta), Map.of()).itens();

        // Valores absurdos nos componentes: a lista e que manda (ADR-013 4.1).
        var candidato = new CandidatoMercado("c", "N", "B",
                new BigDecimal("999.99"), 1.0, 0.123, itens);

        assertThat(candidato.custoCesta()).isEqualByComparingTo(new BigDecimal("20.00"));
        assertThat(candidato.completude()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("candidato sintetico preserva o que foi informado: os baselines dependem disso")
    void sinteticoPreserva() {
        var candidato = CandidatoMercado.sintetico("c", "N", "B",
                new BigDecimal("50.00"), 2.0, 0.75);

        assertThat(candidato.custoCesta()).isEqualByComparingTo(new BigDecimal("50.00"));
        assertThat(candidato.completude()).isEqualTo(0.75);
        assertThat(candidato.itens()).isEmpty();
    }
}
