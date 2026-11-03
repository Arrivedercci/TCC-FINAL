package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Um item da lista, como ele saiu na conta DESTE mercado.
 *
 * <p>Existe para a tela de detalhe responder "de onde veio este total". Sem
 * ela, o usuario ve um numero e aceita ou nao — e um trabalho sobre decisao
 * que esconde a conta nao mostra o que promete.
 *
 * <p>São três estados, e a diferenca entre eles importa:
 *
 * <ul>
 *   <li><b>preço do mercado</b> — {@code imputado} falso e preco presente: o
 *       mercado vende e este e o preco observado;</li>
 *   <li><b>imputado</b> — o mercado NAO vende, e o item entrou pela mediana
 *       regional (ADR-007). Conta no custo e desconta na completude;</li>
 *   <li><b>sem referencia</b> — preco nulo: nao ha preco nem no mercado nem na
 *       mediana. Fica fora do custo E da completude, para nao punir o mercado
 *       por uma lacuna da base. A tela precisa dizer isso, senao o item some
 *       da cesta sem explicacao.</li>
 * </ul>
 *
 * @param subtotal {@code precoUnitario × quantidade}, JA ARREDONDADO a dois
 *                 decimais. O arredondamento e por item e nao no total de
 *                 proposito: assim a soma da coluna na tela bate com o total
 *                 exibido. Arredondar so no fim pode deixar a tabela um centavo
 *                 fora da soma, e uma tabela que nao fecha destroi a confianca
 *                 na conta inteira.
 */
public record ItemDaCesta(
        long gtin,
        int quantidade,
        BigDecimal precoUnitario,
        BigDecimal subtotal,
        boolean imputado
) {
    public ItemDaCesta {
        if (gtin <= 0) {
            throw new IllegalArgumentException("gtin invalido: " + gtin);
        }
        if (quantidade <= 0) {
            throw new IllegalArgumentException("quantidade deve ser positiva: " + quantidade);
        }
        if (precoUnitario == null) {
            if (subtotal != null) {
                throw new IllegalArgumentException(
                        "item sem preco nao pode ter subtotal: gtin " + gtin);
            }
            if (imputado) {
                throw new IllegalArgumentException(
                        "item sem preco nao pode estar imputado: gtin " + gtin);
            }
        } else {
            Objects.requireNonNull(subtotal, "subtotal");
            if (precoUnitario.signum() < 0 || subtotal.signum() < 0) {
                throw new IllegalArgumentException("preco negativo no gtin " + gtin);
            }
        }
    }

    /** Nao ha preco deste item em lugar nenhum da base. */
    public boolean semReferencia() {
        return precoUnitario == null;
    }
}
