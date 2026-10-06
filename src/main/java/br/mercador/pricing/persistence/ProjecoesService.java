package br.mercador.pricing.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Refresca as views materializadas derivadas.
 *
 * <p>Duas armadilhas tratadas aqui:
 *
 * <ol>
 *   <li>{@code REFRESH MATERIALIZED VIEW CONCURRENTLY} <b>nao pode rodar dentro
 *       de um bloco de transacao</b>. Por isso este servico usa JdbcTemplate em
 *       autocommit e NAO e anotado com {@code @Transactional}.</li>
 *   <li>Ha <b>ordem de dependencia</b>: {@code preco_mediano_regional} le de
 *       {@code preco_vigente}. Refrescar na ordem errada produz medianas de um
 *       ciclo atras, e a imputacao do ADR-007 fica silenciosamente defasada.</li>
 * </ol>
 *
 * <p>Sem esta chamada ao fim da coleta, o job roda e a recomendacao continua
 * vendo os dados do ciclo anterior.
 */
@Service
public class ProjecoesService {

    private static final Logger log = LoggerFactory.getLogger(ProjecoesService.class);

    private final JdbcTemplate jdbc;

    public ProjecoesService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void refrescarTudo() {
        long inicio = System.currentTimeMillis();

        // Ordem importa: preco_vigente primeiro, mediana depois.
        refrescar("preco_vigente");
        refrescar("descricao_canonica");
        refrescar("preco_mediano_regional");

        log.info("Projecoes refrescadas em {} ms", System.currentTimeMillis() - inicio);
    }

    private void refrescar(String view) {
        try {
            jdbc.execute("REFRESH MATERIALIZED VIEW CONCURRENTLY " + view);
        } catch (RuntimeException e) {
            // CONCURRENTLY exige indice unico E que a view ja tenha sido
            // populada ao menos uma vez. No primeiro ciclo, cai aqui.
            log.warn("Refresh concorrente de {} falhou ({}); tentando bloqueante",
                    view, e.getMessage());
            jdbc.execute("REFRESH MATERIALIZED VIEW " + view);
        }
    }
}
