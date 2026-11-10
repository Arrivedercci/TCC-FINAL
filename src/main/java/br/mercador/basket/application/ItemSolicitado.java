package br.mercador.basket.application;

import java.util.Set;

/**
 * Um item como o cliente pediu, antes de virar {@link
 * br.mercador.basket.domain.ChaveDeItem}.
 *
 * <p>Forma neutra de proposito: o {@link ResolvedorDeItens} precisa ser
 * chamavel pelo controlador HTTP e pelo runner do experimento, e nenhum dos
 * dois deveria depender do DTO do outro.
 *
 * @param gtin          preenchido no modo SKU; nulo no modo classe.
 * @param classe        slug da classe; nulo no modo SKU.
 * @param gtinsAceitos  subconjunto de marcas aceitas. Nulo ou vazio com
 *                      {@code classe} significa a classe inteira, expandida
 *                      pelo resolvedor. Nunca chega assim ao dominio.
 */
public record ItemSolicitado(Long gtin, String classe, Set<Long> gtinsAceitos, int quantidade) {

    public static ItemSolicitado porGtin(long gtin, int quantidade) {
        return new ItemSolicitado(gtin, null, null, quantidade);
    }

    public static ItemSolicitado porClasse(String classe, int quantidade) {
        return new ItemSolicitado(null, classe, null, quantidade);
    }

    public static ItemSolicitado porClasse(String classe, Set<Long> aceitos, int quantidade) {
        return new ItemSolicitado(null, classe, aceitos, quantidade);
    }
}
