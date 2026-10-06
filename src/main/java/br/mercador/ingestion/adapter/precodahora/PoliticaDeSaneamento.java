package br.mercador.ingestion.adapter.precodahora;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Limiares do saneamento na fronteira (ADR-011).
 *
 * <p>Existe para separar <b>o que</b> se descarta (regra, no mapper) de
 * <b>onde</b> esta o corte (numero, aqui). Os dois limiares tem naturezas
 * diferentes, e a diferenca justifica o tipo:
 *
 * <ul>
 *   <li>{@code tentativaMaxima} vem da semantica da propria fonte - ela expoe
 *       o numero de tentativas de geocodificacao, e a partir de 3 a coordenada
 *       e reconhecidamente duvidosa. Nao e arbitrario.</li>
 *   <li>{@code descontoMaximoRelativo} e <b>provisorio e arbitrario</b>. Ver
 *       {@link #DESCONTO_MAXIMO_RELATIVO_PADRAO}.</li>
 * </ul>
 *
 * <p>Por isso o segundo e configuravel e o primeiro poderia nao ser: um limiar
 * declarado provisorio tem de ser alteravel sem recompilar, para que o
 * experimento possa ser refeito com outro valor.
 */
public record PoliticaDeSaneamento(
        double tentativaMaxima,
        BigDecimal descontoMaximoRelativo
) {

    /** A partir daqui, a coordenada veio de geocodificacao duvidosa. */
    public static final double TENTATIVA_MAXIMA_PADRAO = 3.0;

    /**
     * <b>LIMIAR PROVISORIO</b> (Achado 68).
     *
     * <p>A base manual de 30/09/2026 tem <i>uma</i> observacao patologica em
     * 806: arroz parboilizado de 1 kg com preco unitario de R$ 4,39, desconto
     * de R$ 3,42 e liquido de R$ 0,97 - contra uma faixa de classe de
     * R$ 4,19 a R$ 6,99. O caso existe e precisa ser tratado, porque uma loja
     * com uma linha dessas vence qualquer ranking de preco.
     *
     * <p>Mas o valor 0,40 <b>nao esta calibrado</b>. Dos 806 registros, so 187
     * tiveram o {@code precoUnitario} transcrito, e neles ha 8 descontos: sete
     * entre 2% e 13%, e um em 78%. <b>Nao existe observacao entre 13% e
     * 78%</b>, logo qualquer limiar entre 20% e 70% produz resultado identico
     * nessa amostra. O 0,40 e o meio de um vazio, nao um ponto de corte
     * medido.
     *
     * <p>Consequencia pratica: cada descarte por esta regra e registrado em
     * log (ver {@code PrecoDaHoraMapper}) para que a distribuicao real possa
     * ser reconstruida quando houver volume, e o limiar recalibrado a partir
     * dela.
     */
    public static final BigDecimal DESCONTO_MAXIMO_RELATIVO_PADRAO = new BigDecimal("0.40");

    /** Escala do desconto relativo: 4 casas bastam para um limiar percentual. */
    private static final int ESCALA = 4;

    public PoliticaDeSaneamento {
        Objects.requireNonNull(descontoMaximoRelativo, "descontoMaximoRelativo");
        if (!(tentativaMaxima > 0)) {
            throw new IllegalArgumentException(
                    "tentativaMaxima deve ser positiva: " + tentativaMaxima);
        }
        if (descontoMaximoRelativo.signum() <= 0
                || descontoMaximoRelativo.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(
                    "descontoMaximoRelativo deve estar em (0, 1]; 1 desativa a regra. Recebido: "
                            + descontoMaximoRelativo);
        }
    }

    public static PoliticaDeSaneamento padrao() {
        return new PoliticaDeSaneamento(
                TENTATIVA_MAXIMA_PADRAO, DESCONTO_MAXIMO_RELATIVO_PADRAO);
    }

    /**
     * O desconto e grande demais para ser promocao?
     *
     * <p>O filtro e sobre o <b>desconto</b>, nao sobre o preco. Um produto
     * barato sem desconto passa intacto - e isso e deliberado: um piso de
     * preco absoluto exigiria calibracao por classe e descartaria promocao
     * legitima, enquanto a razao entre os dois campos da propria nota nao
     * depende de conhecer a faixa da classe.
     *
     * <p>Devolve false quando a regra nao se aplica: sem {@code precoUnitario}
     * nao ha o que comparar, e a observacao segue pela {@code REGRA 1} de
     * completude do mapper.
     */
    public boolean descontoImplausivel(BigDecimal precoUnitario, BigDecimal precoEfetivo) {
        if (precoUnitario == null || precoUnitario.signum() <= 0) {
            return false;
        }
        if (precoEfetivo == null || precoEfetivo.compareTo(precoUnitario) >= 0) {
            return false;
        }
        return descontoRelativo(precoUnitario, precoEfetivo)
                .compareTo(descontoMaximoRelativo) > 0;
    }

    /** Fracao do preco unitario que o desconto consumiu. */
    public static BigDecimal descontoRelativo(BigDecimal precoUnitario, BigDecimal precoEfetivo) {
        return precoUnitario.subtract(precoEfetivo)
                .divide(precoUnitario, ESCALA, RoundingMode.HALF_UP);
    }
}
