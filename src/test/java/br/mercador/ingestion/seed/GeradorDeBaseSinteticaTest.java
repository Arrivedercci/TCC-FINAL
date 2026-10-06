package br.mercador.ingestion.seed;

import br.mercador.shared.csv.Csv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A base sintetica precisa ter ESTRUTURA, nao so numeros.
 *
 * <p>Se os precos fossem sorteados independentemente, nao haveria nada para um
 * algoritmo de recomendacao descobrir - o ranking viraria ruido e o capitulo de
 * resultados nao diria nada. Estes testes verificam que o sinal existe.
 */
class GeradorDeBaseSinteticaTest {

    private static final GeradorDeBaseSintetica.Parametros PADRAO =
            GeradorDeBaseSintetica.Parametros.padrao();

    /**
     * Instante de referencia fixo.
     *
     * <p>As datas de venda sao contadas para tras a partir dele. Sem fixa-lo,
     * cada chamada ao gerador leria o relogio por conta propria e nenhuma
     * comparacao entre duas bases seria possivel - foi assim que
     * {@link #determinismo()} ficou reprovando.
     */
    private static final Instant REFERENCIA = Instant.parse("2026-01-15T12:00:00Z");

    /** Indice de {@code data_venda} no cabecalho do CSV. */
    private static final int COLUNA_DATA_VENDA = 6;

    @Test
    @DisplayName("a mesma semente produz exatamente a mesma base")
    void determinismo() {
        var a = GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);
        var b = GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);

        // Sem isso, nenhum experimento da monografia seria reproduzivel.
        assertThat(a).isEqualTo(b);
    }

    @Test
    @DisplayName("sementes diferentes produzem bases diferentes")
    void sementes_diferentes() {
        var outra = new GeradorDeBaseSintetica.Parametros(60, 0.72, 0.10, 0.05, 99L);

        assertThat(GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, outra, REFERENCIA))
                .isNotEqualTo(GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA));
    }

    @Test
    @DisplayName("o relogio e uma entrada declarada: so desloca a data de venda")
    void relogio_e_entrada_explicita() {
        var agora = GeradorDeBaseSintetica.gerarCsv(
                GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);
        var depois = GeradorDeBaseSintetica.gerarCsv(
                GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA.plus(30, ChronoUnit.DAYS));

        assertThat(depois).hasSameSizeAs(agora).isNotEqualTo(agora);

        // Mudar o instante nao pode mexer em preco, mercado nem cobertura: se
        // mexesse, o relogio estaria contaminando o sorteio.
        for (int i = 1; i < agora.size(); i++) {
            var a = new java.util.ArrayList<>(Csv.dividir(agora.get(i)));
            var b = new java.util.ArrayList<>(Csv.dividir(depois.get(i)));
            a.remove(COLUNA_DATA_VENDA);
            b.remove(COLUNA_DATA_VENDA);
            assertThat(b).as("linha %d", i).isEqualTo(a);
        }
    }

    @Test
    @DisplayName("o CSV gerado e relido sem deslocar colunas")
    void csv_bem_formado() {
        var linhas = GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);

        assertThat(linhas).hasSizeGreaterThan(100);
        for (String linha : linhas) {
            assertThat(Csv.dividir(linha))
                    .as("linha com numero errado de colunas: %s", linha)
                    .hasSize(14);
        }
    }

    @Test
    @DisplayName("SINAL: mercados tem niveis de preco distintos")
    void mercados_tem_niveis_de_preco_diferentes() {
        Map<String, List<Double>> razoesPorMercado = razoesEmRelacaoAMediana();

        var medias = razoesPorMercado.values().stream()
                .map(v -> v.stream().mapToDouble(Double::doubleValue).average().orElse(1))
                .toList();

        double min = medias.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        double max = medias.stream().mapToDouble(Double::doubleValue).max().orElseThrow();

        // Sem dispersao de nivel, o criterio de preco nao teria o que ordenar.
        assertThat(max - min).isGreaterThan(0.20);
    }

    @Test
    @DisplayName("SINAL: a completude varia entre mercados")
    void completude_varia() {
        Map<String, Integer> itensPorMercado = new HashMap<>();
        var linhas = GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);

        for (String linha : linhas.subList(1, linhas.size())) {
            String cnpj = Csv.dividir(linha).get(7);
            itensPorMercado.merge(cnpj, 1, Integer::sum);
        }

        int total = GeradorDeBaseSintetica.CESTA_BASICA.size();
        int min = itensPorMercado.values().stream().mapToInt(Integer::intValue).min().orElseThrow();
        int max = itensPorMercado.values().stream().mapToInt(Integer::intValue).max().orElseThrow();

        assertThat(max).isLessThanOrEqualTo(total);
        assertThat((double) (max - min) / total).isGreaterThan(0.3);
    }

    private static Map<String, List<Double>> razoesEmRelacaoAMediana() {
        var linhas = GeradorDeBaseSintetica.gerarCsv(GeradorDeBaseSintetica.CESTA_BASICA, PADRAO, REFERENCIA);

        Map<Long, List<Double>> precosPorGtin = new HashMap<>();
        for (String linha : linhas.subList(1, linhas.size())) {
            var c = Csv.dividir(linha);
            precosPorGtin.computeIfAbsent(Long.parseLong(c.get(0)), g -> new java.util.ArrayList<>())
                    .add(Double.parseDouble(c.get(5)));
        }

        Map<Long, Double> medianas = new HashMap<>();
        precosPorGtin.forEach((gtin, precos) -> {
            var ordenados = precos.stream().sorted().toList();
            medianas.put(gtin, ordenados.get(ordenados.size() / 2));
        });

        Map<String, List<Double>> razoes = new HashMap<>();
        for (String linha : linhas.subList(1, linhas.size())) {
            var c = Csv.dividir(linha);
            long gtin = Long.parseLong(c.get(0));
            double preco = Double.parseDouble(c.get(5));
            razoes.computeIfAbsent(c.get(7), m -> new java.util.ArrayList<>())
                    .add(preco / medianas.get(gtin));
        }
        return razoes;
    }
}
