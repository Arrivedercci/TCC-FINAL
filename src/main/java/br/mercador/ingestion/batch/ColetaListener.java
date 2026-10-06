package br.mercador.ingestion.batch;

import br.mercador.pricing.persistence.ProjecoesService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobExecutionListener;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;

/** Abre e fecha o diario da execucao, e refresca as projecoes ao final. */
public class ColetaListener implements JobExecutionListener {

    private static final Logger log = LoggerFactory.getLogger(ColetaListener.class);

    private final JdbcTemplate jdbc;
    private final MetricasDeColeta metricas;
    private final ProjecoesService projecoes;
    private final String fonte;

    private Long execucaoId;

    public ColetaListener(JdbcTemplate jdbc, MetricasDeColeta metricas,
                          ProjecoesService projecoes, String fonte) {
        this.jdbc = jdbc;
        this.metricas = metricas;
        this.projecoes = projecoes;
        this.fonte = fonte;
    }

    @Override
    public void beforeJob(JobExecution execucao) {
        execucaoId = jdbc.queryForObject("""
                INSERT INTO execucao_coleta (iniciada_em, fonte)
                VALUES (?, ?)
                RETURNING id
                """, Long.class, Timestamp.from(Instant.now()), fonte);

        log.info("Coleta iniciada (execucao {}) usando a fonte '{}'", execucaoId, fonte);
    }

    @Override
    public void afterJob(JobExecution execucao) {
        jdbc.update("""
                UPDATE execucao_coleta SET
                    finalizada_em          = ?,
                    consultas_executadas   = ?,
                    consultas_com_erro     = ?,
                    registros_recebidos    = ?,
                    descartados_sem_gtin   = ?,
                    descartados_geo        = ?,
                    observacoes_gravadas   = ?,
                    observacoes_duplicadas = ?
                WHERE id = ?
                """,
                Timestamp.from(Instant.now()),
                metricas.getConsultasExecutadas(),
                metricas.getConsultasComErro(),
                metricas.getRegistrosRecebidos(),
                metricas.getDescartadosSemGtin(),
                metricas.getDescartadosGeo(),
                metricas.getObservacoesGravadas(),
                metricas.getObservacoesDuplicadas(),
                execucaoId);

        log.info("Coleta finalizada ({}): {}", execucao.getStatus(), metricas);

        if (execucao.getStatus() == BatchStatus.COMPLETED) {
            // Sem este refresh, a coleta roda e a recomendacao continua
            // enxergando os dados do ciclo anterior.
            projecoes.refrescarTudo();
        } else {
            log.warn("Projecoes NAO refrescadas: o job terminou como {}", execucao.getStatus());
        }
    }
}
