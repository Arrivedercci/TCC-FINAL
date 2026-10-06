package br.mercador.ingestion.batch;

import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.ResultadoMapeamento;
import br.mercador.ingestion.persistence.IngestaoRepository;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;

import java.util.ArrayList;
import java.util.List;

/** Grava um lote de resultados e alimenta os contadores do ciclo. */
public class ColetaWriter implements ItemWriter<ResultadoMapeamento> {

    private final IngestaoRepository repositorio;
    private final MetricasDeColeta metricas;
    private final String fonte;

    public ColetaWriter(IngestaoRepository repositorio, MetricasDeColeta metricas, String fonte) {
        this.repositorio = repositorio;
        this.metricas = metricas;
        this.fonte = fonte;
    }

    @Override
    public void write(Chunk<? extends ResultadoMapeamento> lote) {
        List<ObservacaoBruta> todas = new ArrayList<>();

        for (ResultadoMapeamento resultado : lote) {
            todas.addAll(resultado.observacoes());
            metricas.registrar(
                    resultado.recebidos(),
                    resultado.descartadosSemGtin(),
                    resultado.descartadosGeoDuvidosa(),
                    resultado.descartadosIncompletos(),
                    resultado.descartadosDescontoImplausivel());
        }

        if (todas.isEmpty()) {
            return;
        }

        int gravadas = repositorio.gravar(todas, fonte);
        metricas.gravadas(gravadas, todas.size() - gravadas);
    }
}
