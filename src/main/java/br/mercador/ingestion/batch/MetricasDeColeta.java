package br.mercador.ingestion.batch;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Contadores de um ciclo de coleta (ADR-011).
 *
 * <p>Sem isto, os descartes do saneamento somem em silencio e uma mudanca no
 * formato da fonte so apareceria semanas depois, como "resultado estranho".
 */
public class MetricasDeColeta {

    private final AtomicInteger consultasExecutadas = new AtomicInteger();
    private final AtomicInteger consultasComErro = new AtomicInteger();
    private final AtomicInteger registrosRecebidos = new AtomicInteger();
    private final AtomicInteger descartadosSemGtin = new AtomicInteger();
    private final AtomicInteger descartadosGeo = new AtomicInteger();
    private final AtomicInteger descartadosIncompletos = new AtomicInteger();
    private final AtomicInteger descartadosDesconto = new AtomicInteger();
    private final AtomicInteger observacoesGravadas = new AtomicInteger();
    private final AtomicInteger observacoesDuplicadas = new AtomicInteger();

    public void consultaExecutada() {
        consultasExecutadas.incrementAndGet();
    }

    public void consultaComErro() {
        consultasComErro.incrementAndGet();
    }

    public void registrar(int recebidos, int semGtin, int geo, int incompletos, int desconto) {
        registrosRecebidos.addAndGet(recebidos);
        descartadosSemGtin.addAndGet(semGtin);
        descartadosGeo.addAndGet(geo);
        descartadosIncompletos.addAndGet(incompletos);
        descartadosDesconto.addAndGet(desconto);
    }

    public void gravadas(int gravadas, int duplicadas) {
        observacoesGravadas.addAndGet(gravadas);
        observacoesDuplicadas.addAndGet(duplicadas);
    }

    public int getConsultasExecutadas() {
        return consultasExecutadas.get();
    }

    public int getConsultasComErro() {
        return consultasComErro.get();
    }

    public int getRegistrosRecebidos() {
        return registrosRecebidos.get();
    }

    public int getDescartadosSemGtin() {
        return descartadosSemGtin.get();
    }

    public int getDescartadosGeo() {
        return descartadosGeo.get();
    }

    public int getDescartadosIncompletos() {
        return descartadosIncompletos.get();
    }

    /**
     * Descartes por desconto implausivel no ciclo (Achado 68).
     *
     * <p>Fica so em memoria, como o de incompletos: a tabela de ciclo persiste
     * apenas semGtin e geo. Cada descarte individual vai para log no mapper, e
     * e de la que a distribuicao sai para recalibrar o limiar provisorio.
     */
    public int getDescartadosDesconto() {
        return descartadosDesconto.get();
    }

    public int getObservacoesGravadas() {
        return observacoesGravadas.get();
    }

    public int getObservacoesDuplicadas() {
        return observacoesDuplicadas.get();
    }

    @Override
    public String toString() {
        return """
                consultas=%d (erros=%d) | recebidos=%d |                 descartes: semGtin=%d geo=%d incompletos=%d desconto=%d |                 gravadas=%d duplicadas=%d"""
                .formatted(getConsultasExecutadas(), getConsultasComErro(),
                        getRegistrosRecebidos(), getDescartadosSemGtin(),
                        getDescartadosGeo(), getDescartadosIncompletos(),
                        getDescartadosDesconto(),
                        getObservacoesGravadas(), getObservacoesDuplicadas());
    }
}
