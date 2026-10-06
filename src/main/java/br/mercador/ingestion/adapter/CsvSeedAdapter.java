package br.mercador.ingestion.adapter;

import br.mercador.ingestion.ConsultaPrecos;
import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.PriceSourcePort;
import br.mercador.ingestion.ResultadoMapeamento;
import br.mercador.shared.csv.Csv;
import br.mercador.shared.geo.Haversine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fonte offline: le observacoes de um CSV.
 *
 * <p>E a implementacao que sustenta o projeto enquanto nao ha autorizacao da
 * SEFAZ-BA (ADR-010). Carregado com dados sinteticos CALIBRADOS por amostra
 * manual, permite desenvolver e validar o motor de recomendacao inteiro sem
 * tocar na fonte real.
 *
 * <p>Imita o comportamento da fonte de proposito - filtra por termo e por raio,
 * e aplica o mesmo teto de registros - para que o job de coleta exercite o
 * mesmo caminho que exercitaria em producao.
 */
public class CsvSeedAdapter implements PriceSourcePort {

    private static final Logger log = LoggerFactory.getLogger(CsvSeedAdapter.class);

    /** Teto observado na fonte real: 4 paginas de 25. */
    private static final int TETO_REGISTROS = 100;

    private final List<ObservacaoBruta> base;

    public CsvSeedAdapter(List<ObservacaoBruta> base) {
        this.base = List.copyOf(base);
        log.info("CsvSeedAdapter carregado com {} observacoes", this.base.size());
    }

    @Override
    public String nomeDaFonte() {
        return "csv-seed";
    }

    @Override
    public ResultadoMapeamento buscar(ConsultaPrecos consulta) {
        String termo = normalizar(consulta.termo());

        List<ObservacaoBruta> encontradas = base.stream()
                .filter(o -> o.descricao() != null && normalizar(o.descricao()).contains(termo))
                .filter(o -> Haversine.distanciaKm(
                        consulta.latitude(), consulta.longitude(),
                        o.latitude(), o.longitude()) <= consulta.raioKm())
                .sorted((a, b) -> a.valor().compareTo(b.valor()))
                .skip((long) (consulta.pagina() - 1) * 25)
                .limit(25)
                .toList();

        // Reproduz o teto da fonte: paginas alem do limite vem vazias.
        if ((consulta.pagina() - 1) * 25 >= TETO_REGISTROS) {
            return ResultadoMapeamento.vazio();
        }

        return new ResultadoMapeamento(encontradas, encontradas.size(), 0, 0, 0, 0);
    }

    private static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT)
                .trim();
    }

    /**
     * Carrega de um CSV com cabecalho:
     * {@code gtin,descricao,ncm,categoria,unidade,valor,data_venda,cnpj,nome,bairro,municipio_ibge,uf,latitude,longitude}
     */
    public static CsvSeedAdapter deCsv(InputStream entrada) {
        List<ObservacaoBruta> observacoes = new ArrayList<>();
        Instant agora = Instant.now();

        try (BufferedReader leitor = new BufferedReader(
                new InputStreamReader(entrada, StandardCharsets.UTF_8))) {

            String linha = leitor.readLine(); // cabecalho
            int numeroDaLinha = 1;

            while ((linha = leitor.readLine()) != null) {
                numeroDaLinha++;
                if (linha.isBlank()) {
                    continue;
                }
                // split(",") NAO serve aqui: categorias como
                // "FARINHAS, FECULAS E MASSAS" vem com virgula da fonte.
                List<String> campos = Csv.dividir(linha);
                if (campos.size() < 14) {
                    throw new IllegalArgumentException(
                            "Linha %d tem %d colunas, esperado 14".formatted(numeroDaLinha, campos.size()));
                }
                String[] c = campos.toArray(new String[0]);
                observacoes.add(new ObservacaoBruta(
                        Long.parseLong(c[0].trim()),
                        c[1].trim(),
                        c[2].isBlank() ? null : Integer.parseInt(c[2].trim()),
                        c[3].trim(),
                        c[4].trim(),
                        new BigDecimal(c[5].trim()),
                        Instant.parse(c[6].trim()),
                        agora,
                        "seed-" + numeroDaLinha,
                        c[7].trim(),
                        c[8].trim(),
                        null, null,
                        c[9].trim(),
                        null,
                        null,
                        Integer.parseInt(c[10].trim()),
                        c[11].trim(),
                        Double.parseDouble(c[12].trim()),
                        Double.parseDouble(c[13].trim()),
                        1.0));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Falha ao ler o CSV de seed", e);
        }
        return new CsvSeedAdapter(observacoes);
    }
}
