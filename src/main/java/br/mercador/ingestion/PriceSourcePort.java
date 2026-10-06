package br.mercador.ingestion;

/**
 * Camada anticorrupcao sobre as fontes de preco (ADR-005).
 *
 * <p>O motivo de existir: a fonte de producao e um endpoint nao documentado,
 * cujo uso automatizado depende de autorizacao da SEFAZ-BA (ADR-010). Com esta
 * porta, o desfecho desse pedido vira risco de COMPONENTE, nao de projeto -
 * troca-se a implementacao e o trabalho segue de pe.
 *
 * <p>Implementacoes: {@code PrecoDaHoraAdapter} (producao, se autorizado),
 * {@code CsvSeedAdapter} (base calibrada, offline) e dublês nos testes.
 *
 * <p><b>Contrato:</b> toda observacao devolvida tem GTIN valido, coordenada
 * confiavel e idade calculada corretamente. O saneamento e responsabilidade do
 * adapter (ADR-011), e o {@link ResultadoMapeamento} carrega a contabilidade do
 * que foi descartado - senao uma degradacao da fonte passaria em silencio.
 */
public interface PriceSourcePort {

    /** Nome da fonte, gravado em cada observacao para rastreabilidade. */
    String nomeDaFonte();

    /**
     * Busca observacoes de preco.
     *
     * @throws FonteIndisponivelException falha transitoria (rede, 5xx, limite
     *         de taxa). O job trata como retentavel.
     */
    ResultadoMapeamento buscar(ConsultaPrecos consulta);
}
