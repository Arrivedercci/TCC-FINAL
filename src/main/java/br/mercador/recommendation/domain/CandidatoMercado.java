package br.mercador.recommendation.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Um mercado ja avaliado contra a lista de compras, pronto para pontuacao.
 *
 * @param custoCesta  custo total da cesta JA COM IMPUTACAO dos itens faltantes
 *                    ao preco mediano regional (ADR-007). Sem a imputacao,
 *                    um mercado incompleto parece mais barato so por nao ter
 *                    o que cobrar.
 * @param distanciaKm distancia ao usuario. Deve ser distancia de ROTA quando
 *                    disponivel (ADR-009) - a linha reta e invalida em
 *                    Salvador por causa da Baia de Todos os Santos.
 * @param completude  fracao dos itens da lista disponiveis no mercado, em [0,1].
 * @param bairro      como esta gravado no estabelecimento; pode ser nulo.
 * @param itens       a conta item a item. E EXPLICACAO, nao insumo: o custo e a
 *                    completude vem prontos nos campos proprios, porque os
 *                    baselines e os testes do motor constroem candidatos sem
 *                    itens. Lista vazia e valida.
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
        Objects.requireNonNull(custoCesta, "custoCesta");
        itens = itens == null ? List.of() : List.copyOf(itens);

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

    /**
     * Os itens que este mercado nao vende, cobrados pela mediana regional.
     *
     * <p>DERIVADO de {@code itens}, nao guardado. Era componente proprio do
     * record, e aí a mesma verdade existia em dois lugares podendo divergir —
     * um item marcado imputado sem aparecer na lista de faltantes, ou o
     * contrario, e nada reclamaria.
     */
    public List<Long> itensFaltantes() {
        return itens.stream()
                .filter(ItemDaCesta::imputado)
                .map(ItemDaCesta::gtin)
                .toList();
    }

    /**
     * Itens sem preco em lugar nenhum. Nao entram no custo nem na completude,
     * e por isso precisam ser ditos: senao somem da cesta sem explicacao.
     */
    public List<Long> itensSemReferencia() {
        return itens.stream()
                .filter(ItemDaCesta::semReferencia)
                .map(ItemDaCesta::gtin)
                .toList();
    }
}
