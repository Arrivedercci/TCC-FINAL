package br.mercador.api;

import br.mercador.catalog.persistence.CatalogoReader.ClasseDoCatalogo;

import java.math.BigDecimal;
import java.util.List;

/**
 * Uma classe de produto com as marcas que o app pode oferecer (ADR-013 5).
 *
 * <p>Separado de {@code /api/produtos} porque as formas diferem; juntar os dois
 * numa lista exigiria discriminador e nao serviria ninguem.
 *
 * <p>O GTIN vai como String, igual a {@code ProdutoResponse}: aqui ele e
 * identificador a ser exibido e devolvido, nao numero para fazer conta, e
 * cliente em JavaScript perde precisao em inteiro de 14 digitos.
 */
public record ClasseResponse(
        String slug,
        String rotulo,
        String unidadeMedida,
        BigDecimal quantidadeEmbalagem,
        List<MembroResponse> membros
) {
    public record MembroResponse(String gtin, String marca) {
    }

    public static ClasseResponse de(ClasseDoCatalogo classe) {
        return new ClasseResponse(
                classe.slug(),
                classe.rotulo(),
                classe.unidadeMedida(),
                classe.quantidadeEmbalagem(),
                classe.membros().stream()
                        .map(m -> new MembroResponse(Long.toString(m.gtin()), m.marca()))
                        .toList());
    }
}
