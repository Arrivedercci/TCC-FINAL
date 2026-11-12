package br.mercador.basket;

import br.mercador.basket.application.ItemSolicitado;
import br.mercador.basket.application.ResolvedorDeItens;
import br.mercador.basket.domain.ChaveDeItem;
import br.mercador.catalog.persistence.CatalogoReader;
import br.mercador.catalog.persistence.CatalogoReader.ClasseDoCatalogo;
import br.mercador.catalog.persistence.CatalogoReader.Membro;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * As validacoes da ADR-013 5, que decidem o que e 400 e o que passa.
 *
 * <p>A regra que mais importa: GTIN que nao pertence a classe e recusado, nunca
 * ignorado. Ignorar mudaria o conjunto aceito sem o usuario saber, e o preco
 * voltaria de uma marca que ele recusou — o tipo de erro que nao aparece em
 * lugar nenhum e sai no resultado.
 */
@DisplayName("resolucao de itens da lista")
class ResolvedorDeItensTest {

    private static final long BETANIA = 7898403782387L;
    private static final long PIRACANJUBA = 7898215151708L;
    private static final long CAFE = 7891021006071L;

    private static final ClasseDoCatalogo LEITE = new ClasseDoCatalogo(
            (short) 1, "leite-uht-integral-1l", "Leite UHT integral 1 L", "L",
            new BigDecimal("1.000"),
            List.of(new Membro(BETANIA, "Betania", "integral 1 L com tampa"),
                    new Membro(PIRACANJUBA, "Piracanjuba", "integral 1 L")));

    private CatalogoReader catalogo;
    private ResolvedorDeItens resolvedor;

    @BeforeEach
    void preparar() {
        catalogo = mock(CatalogoReader.class);
        when(catalogo.porSlugs(any())).thenReturn(Map.of(LEITE.slug(), LEITE));
        when(catalogo.descricoes(any())).thenReturn(Map.of(CAFE, "CAFE MELITTA 250G"));
        resolvedor = new ResolvedorDeItens(catalogo);
    }

    @Test
    @DisplayName("classe sem gtinsAceitos expande para a classe inteira")
    void classeCheiaExpande() {
        var resolvida = resolvedor.resolver(List.of(
                ItemSolicitado.porClasse(LEITE.slug(), 2)));

        assertThat(resolvida.itens()).hasSize(1);
        ChaveDeItem chave = resolvida.itens().get(0).chave();
        assertThat(chave).isInstanceOf(ChaveDeItem.Classe.class);
        // Nunca chega vazio ao dominio: "todas" e expandido aqui.
        assertThat(chave.gtinsAceitos()).containsExactlyInAnyOrder(BETANIA, PIRACANJUBA);
        assertThat(resolvida.rotulos()).containsEntry(LEITE.slug(), "Leite UHT integral 1 L");
    }

    @Test
    @DisplayName("gtin cru vira Sku e ganha a descricao canonica como rotulo")
    void gtinViraSku() {
        var resolvida = resolvedor.resolver(List.of(ItemSolicitado.porGtin(CAFE, 1)));

        assertThat(resolvida.itens().get(0).chave()).isEqualTo(new ChaveDeItem.Sku(CAFE));
        assertThat(resolvida.rotulos()).containsEntry(Long.toString(CAFE), "CAFE MELITTA 250G");
    }

    @Test
    @DisplayName("GTIN fora da classe e recusado, nomeando o GTIN e a classe")
    void gtinForaDaClasse() {
        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                ItemSolicitado.porClasse(LEITE.slug(), Set.of(CAFE), 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(Long.toString(CAFE))
                .hasMessageContaining(LEITE.slug());
    }

    @Test
    @DisplayName("gtin e classe juntos sao recusados")
    void gtinEClasseJuntos() {
        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                new ItemSolicitado(CAFE, LEITE.slug(), null, 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exatamente um");
    }

    @Test
    @DisplayName("nem gtin nem classe e recusado")
    void nenhumDosDois() {
        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                new ItemSolicitado(null, null, null, 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("exatamente um");
    }

    @Test
    @DisplayName("gtinsAceitos com gtin cru e recusado")
    void aceitosComGtinCru() {
        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                new ItemSolicitado(CAFE, null, Set.of(CAFE), 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'gtinsAceitos' so faz sentido com 'classe'");
    }

    @Test
    @DisplayName("classe desconhecida e recusada")
    void classeDesconhecida() {
        when(catalogo.porSlugs(any())).thenReturn(Map.of());

        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                ItemSolicitado.porClasse("nao-existe", 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("classe desconhecida");
    }

    @Test
    @DisplayName("classe sem nenhum membro com preco e recusada")
    void classeSemMembros() {
        var vazia = new ClasseDoCatalogo((short) 9, "vazia", "Vazia", "KG",
                BigDecimal.ONE, List.of());
        when(catalogo.porSlugs(any())).thenReturn(Map.of("vazia", vazia));

        assertThatThrownBy(() -> resolvedor.resolver(List.of(
                ItemSolicitado.porClasse("vazia", 1))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("nenhum membro");
    }

    @Test
    @DisplayName("a mesma chave duas vezes soma as quantidades em vez de duplicar o item")
    void deduplicaPorId() {
        var resolvida = resolvedor.resolver(List.of(
                ItemSolicitado.porGtin(CAFE, 2),
                ItemSolicitado.porGtin(CAFE, 3)));

        // Duas linhas da mesma chave fariam o produto ser contado duas vezes na
        // completude, e o mapa de precos so tem uma entrada por id.
        assertThat(resolvida.itens()).hasSize(1);
        assertThat(resolvida.itens().get(0).quantidade()).isEqualTo(5);
    }

    @Test
    @DisplayName("modos misturados na mesma lista: fixa o cafe, aceita substituicao no leite")
    void modosMisturados() {
        var resolvida = resolvedor.resolver(List.of(
                ItemSolicitado.porGtin(CAFE, 1),
                ItemSolicitado.porClasse(LEITE.slug(), Set.of(BETANIA), 2)));

        assertThat(resolvida.itens()).hasSize(2);
        assertThat(resolvida.itens()).anySatisfy(i ->
                assertThat(i.chave()).isInstanceOf(ChaveDeItem.Sku.class));
        assertThat(resolvida.itens()).anySatisfy(i -> {
            assertThat(i.chave()).isInstanceOf(ChaveDeItem.Classe.class);
            assertThat(i.chave().gtinsAceitos()).containsExactly(BETANIA);
        });
    }

    @Test
    @DisplayName("lista vazia e recusada")
    void listaVazia() {
        assertThatThrownBy(() -> resolvedor.resolver(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
