package br.mercador.ingestion;

import br.mercador.ingestion.adapter.CsvSeedAdapter;
import br.mercador.ingestion.adapter.precodahora.PoliticaDeSaneamento;
import br.mercador.ingestion.adapter.precodahora.PrecoDaHoraAdapter;
import br.mercador.ingestion.adapter.precodahora.PrecoDaHoraClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;

/**
 * Escolhe a implementacao de {@link PriceSourcePort} (ADR-005).
 *
 * <p>O adapter de producao so vira bean com
 * {@code mercador.fonte.preco-da-hora.habilitado=true}. <b>O padrao e false e
 * deve continuar assim ate haver autorizacao da SEFAZ-BA</b> (ADR-010) - os
 * termos de uso da plataforma proibem coleta automatizada.
 *
 * <p>Sem ele, o sistema cai no {@link CsvSeedAdapter} e continua inteiro:
 * ingestao, motor de recomendacao e experimentos rodam sobre a base calibrada.
 */
@Configuration
public class FonteConfig {

    private static final Logger log = LoggerFactory.getLogger(FonteConfig.class);

    @Bean
    @ConditionalOnProperty(prefix = "mercador.fonte.preco-da-hora",
            name = "habilitado", havingValue = "true")
    public PriceSourcePort precoDaHoraSource(
            @Value("${mercador.fonte.preco-da-hora.base-url}") String baseUrl,
            @Value("${mercador.fonte.preco-da-hora.intervalo-entre-requisicoes-ms:1000}") long intervaloMs,
            @Value("${mercador.fonte.preco-da-hora.desconto-maximo-relativo:0.40}")
            BigDecimal descontoMaximoRelativo) {

        log.warn("""
                Fonte Preco da Hora HABILITADA ({}). Confirme que existe                 autorizacao da SEFAZ-BA para acesso automatizado - os termos de                 uso da plataforma nao a permitem por padrao.""", baseUrl);

        var politica = new PoliticaDeSaneamento(
                PoliticaDeSaneamento.TENTATIVA_MAXIMA_PADRAO, descontoMaximoRelativo);

        log.info("Saneamento da fonte: tentativa maxima {}, desconto maximo {}% "
                        + "(LIMIAR PROVISORIO - ver PoliticaDeSaneamento)",
                politica.tentativaMaxima(),
                politica.descontoMaximoRelativo().movePointRight(2));

        return new PrecoDaHoraAdapter(new PrecoDaHoraClient(baseUrl), intervaloMs, politica);
    }

    @Bean
    @ConditionalOnMissingBean(PriceSourcePort.class)
    public PriceSourcePort fonteDeSeed(ResourceLoader carregador,
                                       @Value("${mercador.fonte.seed.arquivo:classpath:seed/observacoes.csv}") String caminho) {
        Resource recurso = carregador.getResource(caminho);
        if (!recurso.exists()) {
            log.warn("Seed '{}' nao encontrado - iniciando com base vazia", caminho);
            return new CsvSeedAdapter(List.of());
        }
        try (InputStream entrada = recurso.getInputStream()) {
            return CsvSeedAdapter.deCsv(entrada);
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao ler o seed " + caminho, e);
        }
    }
}
