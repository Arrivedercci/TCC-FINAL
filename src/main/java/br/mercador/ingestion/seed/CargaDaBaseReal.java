package br.mercador.ingestion.seed;

import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.persistence.IngestaoRepository;
import br.mercador.pricing.persistence.ProjecoesService;
import br.mercador.shared.csv.Csv;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Carrega no banco a base coletada manualmente por GTIN (raio 3 km, 72 h).
 *
 * <p>NAO passa pelo job de coleta de proposito. O job simula a fonte real, que
 * consulta por TERMO; esta base foi coletada por GTIN justamente porque a
 * consulta por termo gasta o teto de 100 registros em produtos diferentes do
 * mesmo mercado, em vez de mercados diferentes do mesmo produto. Reproduzir a
 * varredura por termo aqui imporia ao experimento o vies do instrumento que a
 * coleta decidiu nao usar.
 *
 * <p>Idempotente: {@code chave_origem} recebe o {@code cod_nfce} da nota, e o
 * indice {@code uq_observacao_origem} descarta a repeticao. Rodar duas vezes
 * grava zero na segunda.
 *
 * <p>Uso: {@code --spring.profiles.active=carga}
 *
 * <p>O arquivo e a fonte sao configuraveis, porque existe mais de uma base
 * manual: a de 22/09 traz o {@code cod_nfce} de cada nota, e a do censo por
 * GTIN de 30/09 traz uma chave sintetica {@code censo30set-<gtin>-<cnpj>}
 * (ADR-015 e Achado 60 - o censo devolve uma linha por CNPJ, logo o par ja e
 * unico). Gravar as duas sob a mesma {@code fonte} apagaria essa distincao:
 *
 * <pre>
 * --spring.profiles.active=carga \
 *   --mercador.carga.arquivo=seed/observacoes-censo-30set.csv \
 *   --mercador.carga.fonte=censo-manual-gtin-30set
 * </pre>
 *
 * <p>O censo por GTIN de 10/11 segue o mesmo modelo, com chave
 * {@code censo10nov-<gtin>-<cnpj>} e fonte {@code censo-manual-gtin-10nov}.
 * Cada censo tem um perfil de conveniencia que fixa arquivo e fonte:
 * {@code carga,carga-censo} (30/09) e {@code carga,carga-censo-nov} (10/11).
 */
@Component
@Profile("carga")
public class CargaDaBaseReal implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(CargaDaBaseReal.class);

    /** Colunas 15 e 16 estendem o formato do seed: cod_nfce e tentativa. */
    private static final int COLUNAS = 16;

    private final IngestaoRepository ingestao;
    private final ProjecoesService projecoes;
    private final CargaDeClasses classes;
    private final String arquivo;
    private final String fonte;

    public CargaDaBaseReal(IngestaoRepository ingestao,
                           ProjecoesService projecoes,
                           CargaDeClasses classes,
                           @Value("${mercador.carga.arquivo:seed/observacoes-3km.csv}") String arquivo,
                           @Value("${mercador.carga.fonte:coleta-manual-gtin-3km}") String fonte) {
        this.ingestao = ingestao;
        this.projecoes = projecoes;
        this.classes = classes;
        this.arquivo = arquivo;
        this.fonte = fonte;
    }

    @Override
    public void run(String... args) throws IOException {
        // As duas planilhas de classe sao lidas e validadas ANTES de tudo: se um
        // slug nao existir ou um numero nao converter, a carga morre aqui, sem
        // ter escrito observacao nenhuma (ADR-013 6).
        CargaDeClasses.Catalogo catalogo = classes.ler();
        classes.gravarClasses(catalogo);

        List<ObservacaoBruta> observacoes = ler();
        long mercados = observacoes.stream().map(ObservacaoBruta::cnpj).distinct().count();
        long produtos = observacoes.stream().map(ObservacaoBruta::gtin).distinct().count();

        int gravadas = ingestao.gravar(observacoes, fonte);

        // O mapeamento e UPDATE em produto, logo depende das observacoes. E e
        // aqui que o invariante de substituibilidade e conferido: se a view
        // classe_inconsistente nao estiver vazia, a carga falha.
        classes.aplicarMapeamento(catalogo);

        // Sem isto a carga termina e a recomendacao continua vendo um banco
        // vazio: ela le de preco_vigente, que e view materializada.
        projecoes.refrescarTudo();

        log.info("Carga de '{}' (fonte '{}') concluida: {} linhas lidas, "
                        + "{} observacoes gravadas, {} produtos, {} estabelecimentos. "
                        + "{} ja estavam no banco.",
                arquivo, fonte, observacoes.size(), gravadas, produtos, mercados,
                observacoes.size() - gravadas);
    }

    private List<ObservacaoBruta> ler() throws IOException {
        List<ObservacaoBruta> observacoes = new ArrayList<>();
        Instant coletadoEm = Instant.now();

        try (BufferedReader leitor = new BufferedReader(new InputStreamReader(
                new ClassPathResource(arquivo).getInputStream(), StandardCharsets.UTF_8))) {

            leitor.readLine(); // cabecalho
            String linha;
            int numeroDaLinha = 1;

            while ((linha = leitor.readLine()) != null) {
                numeroDaLinha++;
                if (linha.isBlank()) {
                    continue;
                }
                List<String> c = Csv.dividir(linha);
                if (c.size() != COLUNAS) {
                    throw new IllegalArgumentException(
                            "Linha %d tem %d colunas, esperado %d"
                                    .formatted(numeroDaLinha, c.size(), COLUNAS));
                }
                observacoes.add(new ObservacaoBruta(
                        inteiroLongo(c, 0, "gtin", numeroDaLinha),
                        c.get(1).trim(),
                        inteiro(c, 2, "ncm", numeroDaLinha),
                        c.get(3).trim(),
                        c.get(4).trim(),
                        new BigDecimal(c.get(5).trim()),
                        Instant.parse(c.get(6).trim()),
                        coletadoEm,
                        c.get(14).trim(),          // cod_nfce -> chave_origem
                        c.get(7).trim(),
                        c.get(8).trim(),
                        null, null, c.get(9).trim(), null,
                        "SALVADOR",
                        inteiro(c, 10, "municipio_ibge", numeroDaLinha),
                        c.get(11).trim(),
                        decimal(c, 12, "latitude", numeroDaLinha),
                        decimal(c, 13, "longitude", numeroDaLinha),
                        // `tentativa` da fonte: quantas vezes o geocodificador
                        // precisou tentar. Vira confianca_geo (Achado 24).
                        decimal(c, 15, "tentativa", numeroDaLinha)));
            }
        }
        return observacoes;
    }

    /**
     * Converte um campo numerico dizendo QUAL linha e QUAL coluna falhou.
     *
     * <p>Nao e preciosismo: latitude e longitude sao NOT NULL em
     * {@code estabelecimento}, e um campo vazio aqui derruba a carga inteira -
     * nao a linha. Sem o contexto, a mensagem e um
     * {@code NumberFormatException: empty String} sem endereco, num arquivo de
     * centenas de linhas.
     */
    private static double decimal(List<String> campos, int indice, String coluna, int linha) {
        try {
            return Double.parseDouble(campos.get(indice).trim());
        } catch (NumberFormatException e) {
            throw erro(campos, indice, coluna, linha, e);
        }
    }

    private static int inteiro(List<String> campos, int indice, String coluna, int linha) {
        try {
            return Integer.parseInt(campos.get(indice).trim());
        } catch (NumberFormatException e) {
            throw erro(campos, indice, coluna, linha, e);
        }
    }

    private static long inteiroLongo(List<String> campos, int indice, String coluna, int linha) {
        try {
            return Long.parseLong(campos.get(indice).trim());
        } catch (NumberFormatException e) {
            throw erro(campos, indice, coluna, linha, e);
        }
    }

    private static IllegalArgumentException erro(List<String> campos, int indice,
                                                 String coluna, int linha,
                                                 NumberFormatException causa) {
        return new IllegalArgumentException(
                "Linha %d, coluna %d (%s): valor '%s' nao e numero. GTIN da linha: '%s'."
                        .formatted(linha, indice + 1, coluna,
                                campos.get(indice).trim(), campos.get(0).trim()),
                causa);
    }
}
