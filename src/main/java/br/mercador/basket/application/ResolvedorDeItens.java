package br.mercador.basket.application;

import br.mercador.basket.domain.ChaveDeItem;
import br.mercador.basket.domain.ItemDaLista;
import br.mercador.catalog.persistence.CatalogoReader;
import br.mercador.catalog.persistence.CatalogoReader.ClasseDoCatalogo;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Transforma o que o cliente pediu em chaves de dominio, resolvendo classes
 * contra o catalogo.
 *
 * <p>Este e o lugar onde "classe cheia" vira conjunto explicito. O dominio nao
 * aceita conjunto vazio significando "todas" (ADR-013 4): sentinela obriga cada
 * consumidor a lembrar da regra, e quem esquecer compara o mercado contra a
 * classe inteira sem querer.
 *
 * @param itens   as chaves ja resolvidas, deduplicadas por {@code id()}.
 * @param rotulos id -> texto para a tela. Vai junto porque quem resolveu a
 *                classe ja tinha o rotulo na mao; busca-lo de novo mais adiante
 *                custaria duas consultas e abriria espaco para divergir.
 */
@Service
public class ResolvedorDeItens {

    public record ListaResolvida(List<ItemDaLista> itens, Map<String, String> rotulos) {
        public ListaResolvida {
            itens = List.copyOf(itens);
            rotulos = Map.copyOf(rotulos);
        }
    }

    private final CatalogoReader catalogo;

    public ResolvedorDeItens(CatalogoReader catalogo) {
        this.catalogo = catalogo;
    }

    public ListaResolvida resolver(List<ItemSolicitado> solicitados) {
        if (solicitados == null || solicitados.isEmpty()) {
            throw new IllegalArgumentException("a lista de compras nao pode ser vazia");
        }
        solicitados.forEach(ResolvedorDeItens::exigirFormaValida);

        Set<String> slugs = new TreeSet<>();
        for (ItemSolicitado s : solicitados) {
            if (s.classe() != null) {
                slugs.add(s.classe());
            }
        }
        Map<String, ClasseDoCatalogo> classes = catalogo.porSlugs(slugs);
        for (String slug : slugs) {
            if (!classes.containsKey(slug)) {
                throw new IllegalArgumentException("classe desconhecida: " + slug);
            }
        }

        // Dedup por id, somando quantidades. Dois itens com a mesma chave
        // fariam o mesmo produto ser contado duas vezes na completude, e o
        // mapa de precos so tem uma entrada por id de qualquer forma.
        Map<String, ItemDaLista> porId = new LinkedHashMap<>();
        Map<String, String> rotulos = new LinkedHashMap<>();
        Set<Long> gtinsDeSku = new HashSet<>();

        for (ItemSolicitado s : solicitados) {
            ChaveDeItem chave;
            if (s.gtin() != null) {
                chave = new ChaveDeItem.Sku(s.gtin());
                gtinsDeSku.add(s.gtin());
            } else {
                ClasseDoCatalogo c = classes.get(s.classe());
                chave = new ChaveDeItem.Classe(c.id(), c.slug(), aceitosDe(s, c));
                rotulos.put(c.slug(), c.rotulo());
            }
            String id = chave.id();
            ItemDaLista anterior = porId.get(id);
            porId.put(id, anterior == null
                    ? new ItemDaLista(chave, s.quantidade())
                    : new ItemDaLista(chave, anterior.quantidade() + s.quantidade()));
        }

        // Rotulo do modo SKU e a descricao canonica do GTIN. Ausente quando o
        // GTIN nao esta na base: o montador cai no proprio id, que e o GTIN em
        // texto, e a tela mostra isso em vez de um campo vazio.
        catalogo.descricoes(gtinsDeSku).forEach((gtin, descricao) ->
                rotulos.put(Long.toString(gtin), descricao));

        return new ListaResolvida(new ArrayList<>(porId.values()), rotulos);
    }

    /**
     * O conjunto aceito, ja expandido.
     *
     * <p>GTIN que nao pertence a classe e <b>400</b>, nunca ignorado em
     * silencio (ADR-013 5): ignorar mudaria o conjunto aceito sem o usuario
     * saber, e o preco voltaria de uma marca que ele recusou.
     */
    private static Set<Long> aceitosDe(ItemSolicitado s, ClasseDoCatalogo c) {
        Set<Long> membros = c.gtinsDosMembros();
        if (membros.isEmpty()) {
            throw new IllegalArgumentException(
                    "a classe '" + c.slug() + "' nao tem nenhum membro com preco na base");
        }
        if (s.gtinsAceitos() == null || s.gtinsAceitos().isEmpty()) {
            return membros;
        }
        List<Long> forasteiros = s.gtinsAceitos().stream()
                .filter(g -> !membros.contains(g))
                .sorted()
                .toList();
        if (!forasteiros.isEmpty()) {
            throw new IllegalArgumentException(
                    "os GTINs %s nao pertencem a classe '%s'".formatted(forasteiros, c.slug()));
        }
        return Set.copyOf(s.gtinsAceitos());
    }

    /**
     * As regras de forma da ADR-013 5, revalidadas fora do HTTP.
     *
     * <p>O request tem {@code @AssertTrue} para as mesmas regras, e isso nao e
     * duplicacao inutil: a anotacao devolve a mensagem de campo que o cliente
     * precisa, e esta checagem mantem o servico seguro quando quem chama e o
     * runner do experimento, que nao passa por validacao de bean nenhuma.
     */
    private static void exigirFormaValida(ItemSolicitado s) {
        boolean temGtin = s.gtin() != null;
        boolean temClasse = s.classe() != null && !s.classe().isBlank();
        if (temGtin == temClasse) {
            throw new IllegalArgumentException(
                    "informe exatamente um entre 'gtin' e 'classe'");
        }
        if (temGtin && s.gtin() <= 0) {
            throw new IllegalArgumentException("gtin invalido: " + s.gtin());
        }
        if (temGtin && s.gtinsAceitos() != null && !s.gtinsAceitos().isEmpty()) {
            throw new IllegalArgumentException("'gtinsAceitos' so faz sentido com 'classe'");
        }
        if (s.quantidade() <= 0) {
            throw new IllegalArgumentException("quantidade deve ser positiva: " + s.quantidade());
        }
    }
}
