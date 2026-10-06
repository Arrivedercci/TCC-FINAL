package br.mercador.ingestion.seed;

import br.mercador.shared.csv.Csv;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Gera a base sintetica que sustenta o desenvolvimento e os experimentos
 * enquanto nao ha autorizacao da SEFAZ-BA (ADR-010).
 *
 * <h2>Por que os dados nao sao aleatorios uniformes</h2>
 *
 * <p>Uma base onde todo preco e sorteado independentemente nao tem ESTRUTURA -
 * e nenhum algoritmo de recomendacao tem o que descobrir nela. O ranking vira
 * ruido, e o capitulo de resultados nao diz nada.
 *
 * <p>Por isso o modelo tem dois niveis:
 *
 * <ul>
 *   <li><b>Fator do mercado</b> - cada estabelecimento tem um nivel de preco
 *       proprio e persistente: atacadistas sao sistematicamente mais baratos,
 *       conveniencias sistematicamente mais caras. E o sinal que o criterio de
 *       preco deve encontrar.</li>
 *   <li><b>Ruido do produto</b> - variacao item a item em torno daquele nivel,
 *       menor que o fator do mercado. E o que impede que "mais barato num item"
 *       implique trivialmente "mais barato em tudo".</li>
 * </ul>
 *
 * <p>A completude tambem varia por mercado, e de proposito ela NAO se
 * correlaciona com o preco: e isso que cria o trade-off real entre ir ao mais
 * barato e ir ao que tem tudo. Sem essa independencia, o problema multicriterio
 * se degenera num problema de um criterio so.
 *
 * <h2>Calibracao</h2>
 *
 * <p>Os precos-base abaixo sao <b>placeholders plausiveis</b>, nao medidos.
 * Devem ser substituidos pelos valores da amostra manual coletada no portal -
 * so depois disso os resultados dos experimentos podem ser lidos como
 * aproximacao da realidade de Salvador. A ESTRUTURA do modelo (os dois niveis
 * de variacao) continua valida de qualquer forma.
 *
 * <p>Determinista por semente: a mesma semente produz a mesma base, e os
 * experimentos ficam reproduziveis pela banca.
 */
public final class GeradorDeBaseSintetica {

    public record ProdutoBase(long gtin, String descricao, int ncm, String categoria,
                              String unidade, double precoBaseReais) {
    }

    public record Parametros(
            int quantidadeDeMercados,
            double coberturaMedia,
            double dispersaoEntreMercados,
            double dispersaoDoProduto,
            long semente) {

        public static Parametros padrao() {
            return new Parametros(60, 0.72, 0.10, 0.05, 42L);
        }
    }

    /** Cesta de referencia. PRECOS A CALIBRAR com a amostra manual. */
    public static final List<ProdutoBase> CESTA_BASICA = List.of(
            new ProdutoBase(7896006711018L, "ARROZ BRANCO TIPO 1 5KG", 10063021, "ARROZ", "UN", 27.90),
            new ProdutoBase(7896292303386L, "FEIJAO CARIOCA 1KG", 7133200, "OUTROS ALIMENTOS", "UN", 8.49),
            new ProdutoBase(7891000100103L, "LEITE INTEGRAL UHT 1L", 4012010, "LEITES E DERIVADOS", "UN", 5.29),
            new ProdutoBase(7896005800119L, "ACUCAR REFINADO 1KG", 17019900, "ACUCARES E DERIVADOS", "UN", 4.79),
            new ProdutoBase(7896089012347L, "CAFE TORRADO MOIDO 500G", 9012100, "OUTROS ALIMENTOS", "UN", 18.90),
            new ProdutoBase(7891107101010L, "OLEO DE SOJA 900ML", 15071000, "OUTROS ALIMENTOS", "UN", 7.39),
            new ProdutoBase(7896019600118L, "MACARRAO ESPAGUETE 500G", 19021900, "FARINHAS, FECULAS E MASSAS", "UN", 4.29),
            new ProdutoBase(7896036090114L, "FARINHA DE TRIGO 1KG", 11010010, "FARINHAS, FECULAS E MASSAS", "UN", 5.19),
            new ProdutoBase(7896102500110L, "SAL REFINADO 1KG", 25010020, "OUTROS ALIMENTOS", "UN", 2.29),
            new ProdutoBase(7891000053508L, "MANTEIGA COM SAL 200G", 4051000, "LEITES E DERIVADOS", "UN", 12.90),
            new ProdutoBase(7894900011517L, "REFRIGERANTE COLA 2L", 22021000, "BEBIDAS NAO ALCOOLICAS", "UN", 9.49),
            new ProdutoBase(7896004400112L, "BISCOITO CREAM CRACKER 400G", 19053100, "OUTROS ALIMENTOS", "UN", 5.99));

    private static final String[] BAIRROS = {
            "PITUBA", "BROTAS", "ITAPUA", "CABULA", "LIBERDADE", "BARRA", "RIO VERMELHO",
            "SAO CAETANO", "PERIPERI", "CAJAZEIRAS", "STELLA MARIS", "FEDERACAO",
            "NAZARE", "BONFIM", "PAU DA LIMA", "IMBUI", "COSTA AZUL", "CANELA"};

    private static final String[] PREFIXOS = {
            "MERCADO", "SUPERMERCADO", "MERCEARIA", "ATACADO", "MINIMERCADO", "EMPORIO"};

    private static final String[] SOBRENOMES = {
            "SAO JORGE", "BOA VIAGEM", "DO POVO", "CENTRAL", "UNIAO", "PROGRESSO",
            "ESTRELA", "PRIMAVERA", "IDEAL", "POPULAR", "REAL", "NOVO HORIZONTE",
            "BAHIA", "DO VALE", "SANTA RITA", "ALIANCA"};

    // Municipio de Salvador.
    private static final double LAT_MIN = -13.00, LAT_MAX = -12.80;
    private static final double LON_MIN = -38.52, LON_MAX = -38.32;
    private static final int MUNICIPIO_SALVADOR = 2927408;

    private GeradorDeBaseSintetica() {
    }

    /**
     * Gera a base usando o relogio do sistema como referencia temporal.
     *
     * <p>Conveniencia para {@link #main(String[])}: o arquivo escrito em disco
     * tem datas de venda recentes em relacao ao momento em que foi gerado.
     * Quem precisa de reprodutibilidade usa a sobrecarga de tres argumentos.
     */
    public static List<String> gerarCsv(List<ProdutoBase> produtos, Parametros parametros) {
        return gerarCsv(produtos, parametros, Instant.now());
    }

    /**
     * Gera a base a partir de uma referencia temporal explicita.
     *
     * <p>A semente fixa tudo que e sorteado, mas as datas de venda sao contadas
     * para tras a partir de um instante de referencia. Enquanto esse instante
     * vinha de {@code Instant.now()} de dentro do metodo, duas chamadas com a
     * mesma semente produziam bases diferentes: identicas em todos os campos,
     * menos nos nanossegundos de cada {@code data_venda}. O relogio era uma
     * entrada do gerador que a assinatura nao declarava - e o que a assinatura
     * nao declara, o chamador nao consegue fixar.
     *
     * <p>Com a referencia como parametro, a reprodutibilidade exigida pelos
     * experimentos da monografia depende de duas coisas visiveis: a semente e o
     * instante.
     */
    public static List<String> gerarCsv(List<ProdutoBase> produtos,
                                        Parametros parametros,
                                        Instant referencia) {
        Random aleatorio = new Random(parametros.semente());

        List<String> linhas = new ArrayList<>();
        linhas.add("gtin,descricao,ncm,categoria,unidade,valor,data_venda,"
                + "cnpj,nome,bairro,municipio_ibge,uf,latitude,longitude");

        for (int m = 0; m < parametros.quantidadeDeMercados(); m++) {
            String cnpj = cnpjSintetico(aleatorio);
            String nome = PREFIXOS[aleatorio.nextInt(PREFIXOS.length)]
                    + " " + SOBRENOMES[aleatorio.nextInt(SOBRENOMES.length)];
            String bairro = BAIRROS[aleatorio.nextInt(BAIRROS.length)];

            double latitude = LAT_MIN + aleatorio.nextDouble() * (LAT_MAX - LAT_MIN);
            double longitude = LON_MIN + aleatorio.nextDouble() * (LON_MAX - LON_MIN);

            // Nivel de preco proprio do mercado: o sinal que o algoritmo procura.
            double fatorDoMercado = Math.exp(aleatorio.nextGaussian() * parametros.dispersaoEntreMercados());

            // Completude propria, INDEPENDENTE do preco - e o que cria o
            // trade-off entre "mais barato" e "tem tudo".
            double coberturaDoMercado = Math.clamp(
                    parametros.coberturaMedia() + aleatorio.nextGaussian() * 0.18, 0.15, 1.0);

            for (ProdutoBase produto : produtos) {
                if (aleatorio.nextDouble() > coberturaDoMercado) {
                    continue; // este mercado nao vende este item
                }

                double ruido = Math.exp(aleatorio.nextGaussian() * parametros.dispersaoDoProduto());
                double valor = produto.precoBaseReais() * fatorDoMercado * ruido;

                Instant dataVenda = referencia.minus(aleatorio.nextInt(72), ChronoUnit.HOURS);

                // Csv.linha escapa os campos: a categoria pode conter virgula.
                linhas.add(Csv.linha(
                        produto.gtin(),
                        produto.descricao(),
                        produto.ncm(),
                        produto.categoria(),
                        produto.unidade(),
                        String.format(Locale.ROOT, "%.2f", valor),
                        dataVenda,
                        cnpj,
                        nome,
                        bairro,
                        MUNICIPIO_SALVADOR,
                        "BA",
                        String.format(Locale.ROOT, "%.6f", latitude),
                        String.format(Locale.ROOT, "%.6f", longitude)));
            }
        }
        return linhas;
    }

    private static String cnpjSintetico(Random aleatorio) {
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 14; i++) {
            sb.append(aleatorio.nextInt(10));
        }
        return sb.toString();
    }

    /** Uso: {@code java ... GeradorDeBaseSintetica <arquivo-de-saida> [semente]} */
    public static void main(String[] argumentos) throws IOException {
        Path destino = Path.of(argumentos.length > 0
                ? argumentos[0]
                : "src/main/resources/seed/observacoes.csv");

        Parametros parametros = argumentos.length > 1
                ? new Parametros(60, 0.72, 0.10, 0.05, Long.parseLong(argumentos[1]))
                : Parametros.padrao();

        List<String> linhas = gerarCsv(CESTA_BASICA, parametros);

        Files.createDirectories(destino.getParent());
        Files.write(destino, linhas, StandardCharsets.UTF_8);

        System.out.printf("Gerados %d registros de %d mercados em %s (semente %d)%n",
                linhas.size() - 1, parametros.quantidadeDeMercados(), destino, parametros.semente());
    }
}
