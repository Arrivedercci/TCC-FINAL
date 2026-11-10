package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * Um mercado ja avaliado contra a lista de compras, pronto para pontuacao.
 *
 * <h2>Uma fonte de verdade (ADR-013 4.1)</h2>
 *
 * <p>Quando {@code itens} nao esta vazia, {@code custoCesta} e
 * {@code completude} sao DERIVADOS dela pelo construtor, e o que quem chamou
 * passou nesses dois componentes e descartado. Use {@link #dosItens} — ele
 * passa zeros explicitos, para nao parecer que o valor informado vale.
 *
 * <p>Era de outro jeito: os tres eram componentes independentes, e o javadoc
 * anterior defendia isso dizendo que os itens eram "EXPLICACAO, nao insumo".
 * O problema e que a mesma verdade existia em tres lugares podendo divergir —
 * um item marcado imputado sem aparecer nos faltantes, uma completude que nao
 * batia com a contagem, e nada reclamava. Agora quem conta e a lista.
 *
 * <h2>Por que ainda existe candidato sem itens</h2>
 *
 * <p>{@link CheapestBaseline}, {@link NearestBaseline} e os testes do motor
 * constroem candidatos a partir de custo e completude diretos, sem lista de
 * compras nenhuma — eles comparam estrategias de pontuacao, nao montam cestas.
 * Derivar de uma lista vazia daria custo 0 e completude 0 e quebraria os
 * baselines, entao lista vazia continua valida e preserva os valores
 * informados. {@link #sintetico} e esse caminho, e o nome diz o que ele e.
 *
 * @param custoCesta  custo total da cesta JA COM IMPUTACAO dos itens faltantes
 *                    (ADR-007). Sem a imputacao, um mercado incompleto parece
 *                    mais barato so por nao ter o que cobrar.
 * @param distanciaKm distancia ao usuario. Deve ser distancia de ROTA quando
 *                    disponivel (ADR-009) - a linha reta e invalida em
 *                    Salvador por causa da Baia de Todos os Santos.
 * @param completude  fracao dos itens COMPARAVEIS disponiveis no mercado, em
 *                    [0,1]. Item sem preco em lugar nenhum nao esta no
 *                    denominador.
 */
public record CandidatoMercado(
        String cnpj,
        String nome,
        String bairro,
        BigDecimal custoCesta,
        double distanciaKm,
        double completude,
        List<ItemDaCesta> itens
) {
    public CandidatoMercado {
        Objects.requireNonNull(cnpj, "cnpj");
        Objects.requireNonNull(nome, "nome");
        itens = itens == null ? List.of() : List.copyOf(itens);

        if (!itens.isEmpty()) {
            custoCesta = somaDe(itens);
            completude = completudeDe(itens);
        }

        Objects.requireNonNull(custoCesta, "custoCesta");
        if (custoCesta.signum() < 0) {
            throw new IllegalArgumentException("custoCesta nao pode ser negativo: " + custoCesta);
        }
        if (distanciaKm < 0 || !Double.isFinite(distanciaKm)) {
            throw new IllegalArgumentException("distanciaKm invalida: " + distanciaKm);
        }
        if (completude < 0 || completude > 1 || !Double.isFinite(completude)) {
            throw new IllegalArgumentException("completude deve estar em [0,1]: " + completude);
        }
    }

    /** O caminho normal: a cesta conta a si mesma. */
    public static CandidatoMercado dosItens(String cnpj, String nome, String bairro,
                                            double distanciaKm, List<ItemDaCesta> itens) {
        return new CandidatoMercado(cnpj, nome, bairro,
                BigDecimal.ZERO, distanciaKm, 0.0, itens);
    }

    /** Candidato sem cesta, para baselines e testes de pontuacao. */
    public static CandidatoMercado sintetico(String cnpj, String nome, String bairro,
                                             BigDecimal custoCesta, double distanciaKm,
                                             double completude) {
        return new CandidatoMercado(cnpj, nome, bairro,
                custoCesta, distanciaKm, completude, List.of());
    }

    /**
     * A soma dos subtotais JA ARREDONDADOS, nao o arredondamento da soma.
     *
     * <p>E o que faz a coluna da tela fechar com o total: cada linha mostra
     * {@code preco × quantidade} com duas casas, e o total e a soma do que esta
     * na tela. Arredondar so no fim deixaria a tabela um centavo fora da soma.
     */
    private static BigDecimal somaDe(List<ItemDaCesta> itens) {
        BigDecimal soma = BigDecimal.ZERO;
        for (ItemDaCesta item : itens) {
            if (item.subtotal() != null) {
                soma = soma.add(item.subtotal());
            }
        }
        return soma.setScale(2, RoundingMode.HALF_UP);
    }

    private static double completudeDe(List<ItemDaCesta> itens) {
        int comparaveis = 0;
        int locais = 0;
        for (ItemDaCesta item : itens) {
            if (item.comparavel()) {
                comparaveis++;
                if (item.origem() == ItemDaCesta.Origem.LOCAL) {
                    locais++;
                }
            }
        }
        return comparaveis == 0 ? 0.0 : (double) locais / comparaveis;
    }

    /**
     * Os itens que este mercado nao vende, cobrados pela mediana.
     *
     * <p>Identificados pelo {@code chaveId}: GTIN em texto no modo SKU, slug da
     * classe no modo classe. Era {@code List<Long>} de GTIN, que nao tem como
     * nomear uma classe.
     */
    public List<String> itensFaltantes() {
        return itens.stream().filter(ItemDaCesta::imputado).map(ItemDaCesta::chaveId).toList();
    }

    /**
     * Itens sem preco em lugar nenhum. Nao entram no custo nem na completude,
     * e por isso precisam ser ditos: senao somem da cesta sem explicacao.
     */
    public List<String> itensSemReferencia() {
        return itens.stream().filter(ItemDaCesta::semReferencia).map(ItemDaCesta::chaveId).toList();
    }
}
