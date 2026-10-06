package br.mercador.ingestion;

/**
 * Falha transitoria ao consultar a fonte.
 *
 * <p>Separada das demais de proposito: o job de coleta faz retry e, esgotado o
 * retry, PULA a consulta e segue. Uma consulta perdida num ciclo de milhares e
 * ruido; interromper a coleta inteira por causa dela, nao.
 *
 * <p>Erros de formato (JSON que nao casa com o contrato) NAO sao isto - esses
 * indicam que a fonte mudou, e devem quebrar ruidosamente.
 */
public class FonteIndisponivelException extends RuntimeException {

    public FonteIndisponivelException(String mensagem) {
        super(mensagem);
    }

    public FonteIndisponivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
