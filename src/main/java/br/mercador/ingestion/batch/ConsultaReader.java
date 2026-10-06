package br.mercador.ingestion.batch;

import br.mercador.ingestion.ConsultaPrecos;
import org.springframework.batch.item.ExecutionContext;
import org.springframework.batch.item.ItemStreamException;
import org.springframework.batch.item.ItemStreamReader;

import java.util.List;

/**
 * Percorre o plano de varredura: cada item e uma consulta
 * {@code (ponto, termo, pagina)}.
 *
 * <p>Implementa {@code ItemStream} para guardar o indice no contexto de
 * execucao. Isso e o que torna o job <b>retomavel</b>: um ciclo de horas que cai
 * na metade recomeca de onde parou, em vez de refazer milhares de requisicoes
 * ja atendidas - e de bater de novo numa fonte publica sem necessidade.
 */
public class ConsultaReader implements ItemStreamReader<ConsultaPrecos> {

    private static final String CHAVE_INDICE = "coleta.indice";

    private final List<ConsultaPrecos> plano;
    private int indice;

    public ConsultaReader(List<ConsultaPrecos> plano) {
        this.plano = List.copyOf(plano);
    }

    @Override
    public void open(ExecutionContext contexto) throws ItemStreamException {
        this.indice = contexto.containsKey(CHAVE_INDICE) ? contexto.getInt(CHAVE_INDICE) : 0;
    }

    @Override
    public ConsultaPrecos read() {
        if (indice >= plano.size()) {
            return null; // fim do chunk-oriented step
        }
        return plano.get(indice++);
    }

    @Override
    public void update(ExecutionContext contexto) throws ItemStreamException {
        contexto.putInt(CHAVE_INDICE, indice);
    }

    @Override
    public void close() throws ItemStreamException {
        // nada a liberar
    }

    public int tamanhoDoPlano() {
        return plano.size();
    }
}
