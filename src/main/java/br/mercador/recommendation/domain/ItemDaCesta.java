package br.mercador.recommendation.domain;

import br.mercador.basket.domain.ChaveDeItem;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Um item da lista, como ele saiu na conta DESTE mercado.
 *
 * <p>Existe para a tela de detalhe responder "de onde veio este total". Sem
 * ela, o usuario ve um numero e aceita ou nao — e um trabalho sobre decisao que
 * esconde a conta nao mostra o que promete.
 *
 * <h2>Os tres estados</h2>
 *
 * <ul>
 *   <li><b>{@code LOCAL}</b> — o mercado vende, e {@code gtinEscolhido} diz
 *       QUAL marca foi contada. Com classe de 4 marcas, o mesmo item pode ser
 *       Betania num mercado e Piracanjuba no outro; somar isso e mostrar so o
 *       total esconderia do usuario uma substituicao que ele talvez nao aceite
 *       (ADR-013 4.2);</li>
 *   <li><b>{@code IMPUTADO}</b> — nenhuma marca aceita existe aqui, e o item
 *       entrou pela mediana (ADR-007). Conta no custo e desconta na completude.
 *       {@code gtinEscolhido} e {@code marcaEscolhida} ficam nulos: nao houve
 *       escolha, e preencher com o GTIN pedido diria que o mercado o vende;</li>
 *   <li><b>{@code SEM_REFERENCIA}</b> — nao ha preco nem aqui nem na mediana.
 *       Fica fora do custo E da completude, para nao punir o mercado por uma
 *       lacuna da base. A tela precisa dizer isso, senao o item some da cesta
 *       sem explicacao.</li>
 * </ul>
 *
 * <p>ESTE RECORD CRESCEU (ADR-013 4.1), em vez de dar lugar a um
 * {@code ItemAvaliado} novo. A 4.1 propunha {@code Origem { LOCAL, IMPUTADO }},
 * com dois estados; aqui ja havia tres, e o terceiro nao e detalhe: item sem
 * preco em lugar nenhum sai do numerador E do denominador da completude, e
 * adotar o enum de dois valores mudaria a completude medida.
 *
 * <p>Guarda a {@link ChaveDeItem} inteira, e nao so o {@code chaveId} de texto
 * que a 4.1 pedia. E o que permite a API continuar publicando {@code gtin} em
 * modo SKU mesmo quando o item foi imputado — ali o GTIN e conhecido, porque o
 * conjunto aceito tem um elemento so.
 *
 * @param subtotal {@code precoUnitario × quantidade}, JA ARREDONDADO a dois
 *                 decimais. O arredondamento e por item e nao no total de
 *                 proposito: assim a soma da coluna na tela bate com o total
 *                 exibido. Arredondar so no fim pode deixar a tabela um centavo
 *                 fora da soma, e uma tabela que nao fecha destroi a confianca
 *                 na conta inteira.
 */
public record ItemDaCesta(
        ChaveDeItem chave,
        String rotulo,
        Long gtinEscolhido,
        String marcaEscolhida,
        int quantidade,
        BigDecimal precoUnitario,
        BigDecimal subtotal,
        Origem origem
) {
    public enum Origem { LOCAL, IMPUTADO, SEM_REFERENCIA }

    public ItemDaCesta {
        Objects.requireNonNull(chave, "chave");
        Objects.requireNonNull(origem, "origem");
        if (quantidade <= 0) {
            throw new IllegalArgumentException("quantidade deve ser positiva: " + quantidade);
        }
        if (origem == Origem.SEM_REFERENCIA) {
            if (precoUnitario != null || subtotal != null) {
                throw new IllegalArgumentException(
                        "item sem referencia nao pode ter preco: " + chave.id());
            }
        } else {
            Objects.requireNonNull(precoUnitario, "precoUnitario");
            Objects.requireNonNull(subtotal, "subtotal");
            if (precoUnitario.signum() < 0 || subtotal.signum() < 0) {
                throw new IllegalArgumentException("preco negativo em " + chave.id());
            }
        }
        if (origem == Origem.LOCAL && gtinEscolhido == null) {
            // Preco local sem marca identificada seria perder a unica
            // informacao que a 4.2 exige mostrar.
            throw new IllegalArgumentException(
                    "item local sem gtin escolhido: " + chave.id());
        }
        if (origem != Origem.LOCAL && gtinEscolhido != null) {
            throw new IllegalArgumentException(
                    "so item local tem gtin escolhido: " + chave.id());
        }
    }

    /** Identidade do item na requisicao: o GTIN em texto, ou o slug da classe. */
    public String chaveId() {
        return chave.id();
    }

    public boolean imputado() {
        return origem == Origem.IMPUTADO;
    }

    /** Nao ha preco deste item em lugar nenhum da base. */
    public boolean semReferencia() {
        return origem == Origem.SEM_REFERENCIA;
    }

    /** Entra no custo e no denominador da completude. */
    public boolean comparavel() {
        return origem != Origem.SEM_REFERENCIA;
    }
}
