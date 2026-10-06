package br.mercador.ingestion.batch;

import br.mercador.ingestion.ColetaProperties;
import br.mercador.ingestion.ConsultaPrecos;
import br.mercador.ingestion.FonteIndisponivelException;
import br.mercador.ingestion.PriceSourcePort;
import br.mercador.ingestion.ResultadoMapeamento;
import br.mercador.ingestion.persistence.IngestaoRepository;
import br.mercador.pricing.persistence.ProjecoesService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.launch.support.RunIdIncrementer;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.batch.item.ItemWriter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.util.List;

/** Job de coleta (ADR-003, ADR-010). */
@Configuration
@EnableConfigurationProperties(ColetaProperties.class)
public class ColetaJobConfig {

    private static final Logger log = LoggerFactory.getLogger(ColetaJobConfig.class);

    /** Acima disso, o plano provavelmente esta mal dimensionado. */
    private static final Duration DURACAO_SUSPEITA = Duration.ofHours(4);

    @Bean
    public MetricasDeColeta metricasDeColeta() {
        return new MetricasDeColeta();
    }

    @Bean
    public ConsultaReader consultaReader(ColetaProperties config) {
        List<ConsultaPrecos> plano = PlanoDeVarredura.montar(config);

        Duration estimativa = PlanoDeVarredura.duracaoEstimada(
                plano.size(), config.intervaloEntreRequisicoesMs());

        log.info("Plano de varredura: {} consultas, duracao estimada {}h{}min",
                plano.size(), estimativa.toHours(), estimativa.toMinutesPart());

        if (plano.isEmpty()) {
            log.warn("Plano vazio - verifique 'mercador.coleta.termos' no application.yml");
        } else if (estimativa.compareTo(DURACAO_SUSPEITA) > 0) {
            // O produto pontos x termos x paginas cresce rapido. Melhor
            // descobrir aqui do que seis horas adentro do ciclo.
            log.warn("""
                    Ciclo estimado em {}h. Para reduzir: aumente o raio (menos                     pontos), corte termos, ou reduzir max-paginas. Lembre que a                     fonte devolve no maximo ~100 registros por consulta de                     qualquer forma.""", estimativa.toHours());
        }
        return new ConsultaReader(plano);
    }

    @Bean
    public ItemProcessor<ConsultaPrecos, ResultadoMapeamento> coletaProcessor(
            PriceSourcePort fonte, MetricasDeColeta metricas) {
        return consulta -> {
            try {
                ResultadoMapeamento resultado = fonte.buscar(consulta);
                metricas.consultaExecutada();
                return resultado;
            } catch (FonteIndisponivelException e) {
                metricas.consultaComErro();
                throw e; // retry/skip cuidam disso no step
            }
        };
    }

    @Bean
    public ItemWriter<ResultadoMapeamento> coletaWriter(
            IngestaoRepository repositorio, MetricasDeColeta metricas, PriceSourcePort fonte) {
        return new ColetaWriter(repositorio, metricas, fonte.nomeDaFonte());
    }

    @Bean
    public ColetaListener coletaListener(JdbcTemplate jdbc, MetricasDeColeta metricas,
                                         ProjecoesService projecoes, PriceSourcePort fonte) {
        return new ColetaListener(jdbc, metricas, projecoes, fonte.nomeDaFonte());
    }

    @Bean
    public Step coletaStep(JobRepository jobRepository,
                           PlatformTransactionManager transacao,
                           ConsultaReader reader,
                           ItemProcessor<ConsultaPrecos, ResultadoMapeamento> processor,
                           ItemWriter<ResultadoMapeamento> writer,
                           ColetaProperties config) {
        return new StepBuilder("coletaStep", jobRepository)
                .<ConsultaPrecos, ResultadoMapeamento>chunk(config.tamanhoDoLote(), transacao)
                .reader(reader)
                .processor(processor)
                .writer(writer)
                .faultTolerant()
                // Falha de rede e transitoria: tenta de novo.
                .retryLimit(3)
                .retry(FonteIndisponivelException.class)
                // Esgotado o retry, PULA a consulta. Uma consulta perdida num
                // ciclo de milhares e ruido; abortar o ciclo inteiro por causa
                // dela desperdicaria horas de trabalho ja feito.
                .skipLimit(200)
                .skip(FonteIndisponivelException.class)
                .build();
    }

    @Bean
    public Job coletaJob(JobRepository jobRepository, Step coletaStep, ColetaListener listener) {
        return new JobBuilder("coletaPrecos", jobRepository)
                .incrementer(new RunIdIncrementer())
                .listener(listener)
                .start(coletaStep)
                .build();
    }
}
