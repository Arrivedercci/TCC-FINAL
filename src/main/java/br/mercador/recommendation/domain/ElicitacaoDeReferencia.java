package br.mercador.recommendation.domain;

/**
 * A elicitação de pesos que o sistema adota como referência.
 *
 * <p>Esta classe guarda as <b>respostas</b>, não os pesos. Os pesos saem delas
 * pelo {@link PesosPorBwm}, toda vez que forem pedidos. É de propósito: um
 * vetor escrito à mão no código ou no YAML não diz de onde veio nem permite
 * recalculá-lo se o método mudar, e os pesos são a parte do trabalho que mais
 * precisa de procedência. Aqui qualquer pessoa confere o caminho inteiro, da
 * pergunta ao número.
 *
 * <h2>Procedência</h2>
 *
 * <ul>
 *   <li><b>Instrumento:</b> BWM, modelo linear (Rezaei, 2016, Omega 64),
 *       escala verbal de Saaty de 1 a 9;</li>
 *   <li><b>Respondente:</b> o autor (camada 1 da metodologia de pesos);</li>
 *   <li><b>Data:</b> 15/10/2026;</li>
 *   <li><b>Mais importante:</b> completude. <b>Menos importante:</b>
 *       distância. Logo o preço é o critério do meio;</li>
 *   <li><b>Respostas:</b> completude sobre preço = 3 (moderado), completude
 *       sobre distância = 5 (forte), preço sobre distância = 3 (moderado).</li>
 * </ul>
 *
 * <h2>O que sai disso</h2>
 *
 * <p>completude 0,6444 · preço 0,2444 · distância 0,1111, com ξ = 0,0889 e a
 * ordem declarada preservada.
 *
 * <p>As respostas não são perfeitamente consistentes: 3 × 3 = 9, contra o 5
 * declarado para completude sobre distância. Isso é esperado e é informação —
 * o ξ existe justamente para medi-lo. As respostas <b>não</b> foram ajustadas
 * para zerar o ξ; fazê-lo seria fabricar o dado. O que importa verificar é a
 * ordem, e ela se manteve (ver {@link ResultadoBwm#mereceRevisao()}).
 *
 * <h2>Relação com o YAML</h2>
 *
 * <p>Quem manda em produção é {@code mercador.recomendacao.peso-*}, porque os
 * pesos têm de ser ajustáveis sem recompilar. Os números de lá são os desta
 * elicitação, e {@code ElicitacaoDeReferenciaTest} falha se os dois
 * divergirem.
 *
 * <h2>Camadas 2 e 3</h2>
 *
 * <p>O painel formado pelo uso do app e o questionário com 20 a 30 pessoas
 * agregam-se por {@link PesosAgregados}, e dependem de consentimento e de
 * parecer do CEP antes de virarem dado de pesquisa. Enquanto isso, esta é a
 * única elicitação do sistema.
 */
public final class ElicitacaoDeReferencia {

    private ElicitacaoDeReferencia() {
    }

    /** As respostas, verbatim. */
    public static final ComparacoesBwm COMPARACOES = new ComparacoesBwm(
            Criterio.COMPLETUDE,
            Criterio.DISTANCIA,
            3,
            5,
            3);

    /** Os pesos com o ξ e o diagnóstico de ordem. */
    public static ResultadoBwm resultado() {
        return PesosPorBwm.resolver(COMPARACOES);
    }

    /** Só os pesos, para quem não precisa dos diagnósticos. */
    public static Pesos pesos() {
        return resultado().pesos();
    }
}
