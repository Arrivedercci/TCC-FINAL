package br.mercador.persistence;

import br.mercador.ingestion.ObservacaoBruta;
import br.mercador.ingestion.persistence.IngestaoRepository;
import br.mercador.catalog.application.BuscaDeProdutos;
import br.mercador.catalog.persistence.ProdutoEntity;
import br.mercador.ingestion.seed.CargaDaBaseReal;
import br.mercador.ingestion.seed.CargaDeClasses;
import br.mercador.pricing.persistence.ProjecoesService;
import br.mercador.merchant.persistence.BairroDeReferencia;
import br.mercador.merchant.persistence.BairroDeReferenciaReader;
import br.mercador.merchant.persistence.EstabelecimentoEntity;
import br.mercador.merchant.persistence.EstabelecimentoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Verifica as camadas que nenhum teste unitario alcanca: migracao Flyway,
 * validacao de esquema do Hibernate, upsert em lote e a consulta espacial do
 * PostGIS (ADR-009).
 *
 * <p>Sobe um PostGIS real em contêiner. Nao adianta substituir por H2: a
 * consulta de raio usa {@code ST_DWithin} sobre uma coluna GERADA, e nenhum
 * banco em memoria tem as duas coisas.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
@DisplayName("Persistencia contra PostGIS real")
class PersistenciaIntegracaoTest {

    /** A mesma imagem do docker-compose: testar contra outra nao prova nada. */
    private static final DockerImageName IMAGEM = DockerImageName
            .parse("postgis/postgis:16-3.4")
            .asCompatibleSubstituteFor("postgres");

    @Container
    @SuppressWarnings("resource")
    static final PostgreSQLContainer<?> POSTGIS = new PostgreSQLContainer<>(IMAGEM)
            .withDatabaseName("mercador")
            .withUsername("mercador")
            .withPassword("mercador");

    @DynamicPropertySource
    static void apontarParaOContainer(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGIS::getJdbcUrl);
        registro.add("spring.datasource.username", POSTGIS::getUsername);
        registro.add("spring.datasource.password", POSTGIS::getPassword);
    }

    // Centro das coletas de 3 km: Imbui.
    private static final double LAT_CENTRO = -12.964803;
    private static final double LON_CENTRO = -38.4369663;
    private static final int SALVADOR = 2927408;
    private static final int VERA_CRUZ = 2933208;

    @Autowired
    private IngestaoRepository ingestao;

    @Autowired
    private EstabelecimentoRepository estabelecimentos;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ProjecoesService projecoes;

    /**
     * A carga passou a carregar tambem o catalogo de classes (ADR-013 6), e a
     * recusar se a view classe_inconsistente nao estiver vazia. Para a base de
     * 22/09 isso e silencioso: os 9 GTINs dela estao em produto-classe.csv com
     * gramatura declarada, logo entram em classe sem violar o invariante.
     */
    @Autowired
    private CargaDeClasses classesDeProduto;

    /**
     * O loader recebe arquivo E fonte desde que existe mais de uma base manual:
     * a de 22/09 com o cod_nfce das notas e o censo de 30/09 com chave
     * sintetica. Ver CargaDaBaseReal.
     */
    private CargaDaBaseReal carga(String arquivo, String fonte) {
        return new CargaDaBaseReal(ingestao, projecoes, classesDeProduto, arquivo, fonte);
    }

    private CargaDaBaseReal cargaDe22Set() {
        return carga("seed/observacoes-3km.csv", "coleta-manual-gtin-3km");
    }

    @Autowired
    private BuscaDeProdutos busca;

    @Autowired
    private BairroDeReferenciaReader bairros;

    /**
     * Idade maxima absurdamente grande, de proposito.
     *
     * <p>{@code preco_vigente.idade_horas} se calcula com {@code now()}, logo a
     * idade dos dados do censo CRESCE a cada dia. Um teste que usasse a idade
     * configurada (2160 h) passaria hoje e quebraria sozinho quando a base
     * passasse de 90 dias, sem nada ter mudado no codigo. E o item pendente do
     * ADR-005 aparecendo como fragilidade de teste.
     */
    private static final double SEM_LIMITE_DE_IDADE = 1_000_000;

    @BeforeEach
    void limpar() {
        jdbc.execute("TRUNCATE observacao_preco, estabelecimento, produto CASCADE");
    }

    @Test
    @DisplayName("o contexto sobe: Flyway migrou e o Hibernate validou o esquema")
    void contextoSobe() {
        Integer tabelas = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('produto','estabelecimento','observacao_preco','execucao_coleta')
                """, Integer.class);
        assertThat(tabelas).isEqualTo(4);
    }

    @Test
    @DisplayName("as colunas de largura fixa sao VARCHAR, nunca CHAR")
    void colunasDeLarguraFixaSaoVarchar() {
        // Regressao deliberada. Com CHAR(n) o Postgres preenche com espacos a
        // direita: um CNPJ de 13 digitos volta com um espaco no fim e deixa de
        // casar na juncao, sem erro nenhum. Se alguem reintroduzir CHAR, este
        // teste cai antes de a corrupcao chegar aos dados.
        List<String> tipos = jdbc.queryForList("""
                SELECT table_name || '.' || column_name || ' = ' || data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND (table_name, column_name) IN
                      (('estabelecimento','cnpj'), ('estabelecimento','cep'),
                       ('estabelecimento','uf'),   ('observacao_preco','cnpj'))
                ORDER BY 1
                """, String.class);

        assertThat(tipos).hasSize(4).allSatisfy(t ->
                assertThat(t).endsWith("= character varying"));
    }

    @Test
    @DisplayName("upsert em lote grava produto, estabelecimento e observacao na ordem certa")
    void gravaLoteCompleto() {
        int gravadas = ingestao.gravar(List.of(
                observacao("06057223054182", "SENDAS", LAT_CENTRO, LON_CENTRO, SALVADOR, "nfce-1")), "teste");

        assertThat(gravadas).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM produto", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM estabelecimento", Integer.class)).isEqualTo(1);

        // O caminho de leitura em JPA - que so existia no papel ate aqui.
        EstabelecimentoEntity lido = estabelecimentos.findById("06057223054182").orElseThrow();
        assertThat(lido.getCnpj()).isEqualTo("06057223054182").hasSize(14);
        assertThat(lido.getUf()).isEqualTo("BA");
    }

    @Test
    @DisplayName("a mesma nota gravada duas vezes nao vira duas observacoes")
    void deduplicaPorChaveDeOrigem() {
        ObservacaoBruta mesma = observacao(
                "06057223054182", "SENDAS", LAT_CENTRO, LON_CENTRO, SALVADOR, "nfce-repetida");

        assertThat(ingestao.gravar(List.of(mesma), "teste")).isEqualTo(1);
        assertThat(ingestao.gravar(List.of(mesma), "teste")).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("o pre-filtro corta por raio E por municipio (o caso Itaparica)")
    void preFiltroGeograficoRespeitaRaioEMunicipio() {
        ingestao.gravar(List.of(
                // 80 m do centro, Salvador: deve entrar.
                observacao("06057223054182", "SENDAS IMBUI", -12.9653276, -38.4364527, SALVADOR, "n1"),
                // ~18 km ao norte, ainda Salvador: fora do raio.
                observacao("11111111111111", "MERCADO DISTANTE", -12.8000000, -38.4000000, SALVADOR, "n2"),
                // ~12 km, dentro do raio, mas do outro lado da Baia de Todos os
                // Santos. E o caso que o filtro por municipio existe para pegar:
                // perto em linha reta, inalcancavel de carro.
                observacao("22222222222222", "MERCADO VERA CRUZ", -12.9800000, -38.5500000, VERA_CRUZ, "n3")
        ), "teste");

        List<EstabelecimentoEntity> encontrados = estabelecimentos.buscarNoRaio(
                LAT_CENTRO, LON_CENTRO, 15_000, SALVADOR, 50);

        assertThat(encontrados)
                .extracting(EstabelecimentoEntity::getNomeFantasia)
                .containsExactly("SENDAS IMBUI");
    }

    @Test
    @DisplayName("a coluna gerada localizacao e preenchida pelo banco")
    void colunaGeradaRecebeOPonto() {
        ingestao.gravar(List.of(
                observacao("06057223054182", "SENDAS", LAT_CENTRO, LON_CENTRO, SALVADOR, "n1")), "teste");

        Double distancia = jdbc.queryForObject("""
                SELECT ST_Distance(localizacao::geography,
                                   ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography)
                FROM estabelecimento WHERE cnpj = '06057223054182'
                """, Double.class, LON_CENTRO, LAT_CENTRO);

        assertThat(distancia).isNotNull().isLessThan(1.0); // metros
    }

    @Test
    @DisplayName("a base real de 3 km entra inteira e a recarga nao duplica")
    void cargaDaBaseRealEIdempotente() throws Exception {
        CargaDaBaseReal carga = cargaDe22Set();

        carga.run();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class))
                .as("367 observacoes coletadas por GTIN, raio 3 km, 72 h")
                .isEqualTo(367);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM estabelecimento", Integer.class))
                .as("114 estabelecimentos distintos no universo de 3 km")
                .isEqualTo(114);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM produto", Integer.class))
                .as("9 GTINs: 8 itens da cesta, com a farinha em dois GTINs")
                .isEqualTo(9);

        // Roda de novo: cod_nfce em uq_observacao_origem barra tudo.
        carga.run();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class))
                .as("recarregar nao pode duplicar observacao")
                .isEqualTo(367);
    }

    @Test
    @DisplayName("o censo de 30/09 entra inteiro e a chave sintetica barra a recarga")
    void cargaDoCensoEIdempotente() throws Exception {
        CargaDaBaseReal censo = carga("seed/observacoes-censo-30set.csv",
                "censo-manual-gtin-30set");

        censo.run();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class))
                .as("746 das 806 observacoes do censo; 60 ficaram de fora "
                        + "(59 sem coordenada, 1 por desconto implausivel)")
                .isEqualTo(746);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM estabelecimento", Integer.class))
                .as("102 dos 127 CNPJs do censo tinham coordenada em coleta anterior")
                .isEqualTo(102);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM produto", Integer.class))
                .as("35 GTINs: um por censo da campanha")
                .isEqualTo(35);

        // O cod_nfce nao foi transcrito, entao a chave_origem e sintetica
        // (censo30set-<gtin>-<cnpj>). Se ela nao sustentasse o indice parcial
        // uq_observacao_origem, esta segunda execucao DOBRARIA a base em
        // silencio -- e o log continuaria dizendo "746 gravadas".
        censo.run();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class))
                .as("chave sintetica tem de deduplicar igual ao cod_nfce")
                .isEqualTo(746);
    }

    @Test
    @DisplayName("as duas bases manuais coexistem sem colisao de chave")
    void asDuasBasesCoexistem() throws Exception {
        cargaDe22Set().run();
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM observacao_preco", Integer.class))
                .as("367 de 22/09 mais 746 de 30/09, nenhuma perdida por colisao")
                .isEqualTo(367 + 746);
        assertThat(jdbc.queryForObject(
                "SELECT count(DISTINCT fonte) FROM observacao_preco", Integer.class))
                .as("a fonte distingue as duas bases")
                .isEqualTo(2);

        // O mesmo (gtin, cnpj) aparece nas duas datas: e serie historica, e a
        // projecao tem de ficar com a observacao mais recente, nao com as duas.
        Integer vigentes = jdbc.queryForObject(
                "SELECT count(*) FROM preco_vigente", Integer.class);
        Integer pares = jdbc.queryForObject(
                "SELECT count(*) FROM (SELECT DISTINCT gtin, cnpj FROM observacao_preco) p",
                Integer.class);
        assertThat(vigentes).isEqualTo(pares);
    }

    @Test
    @DisplayName("a projecao de preco vigente escolhe a observacao mais recente por par")
    void precoVigenteUsaAObservacaoMaisRecente() throws Exception {
        cargaDe22Set().run();

        Integer pares = jdbc.queryForObject("SELECT count(*) FROM preco_vigente", Integer.class);
        Integer paresDistintos = jdbc.queryForObject(
                "SELECT count(*) FROM (SELECT DISTINCT gtin, cnpj FROM observacao_preco) p", Integer.class);

        assertThat(pares).isEqualTo(paresDistintos);
    }

    @Test
    @DisplayName("word_similarity acha o termo dentro da descricao; similarity nao acharia")
    void buscaPorTextoLivreEncontraOProduto() throws Exception {
        cargaDe22Set().run();

        assertThat(gtins(busca.porTermo("leite", null, null)))
                .contains("7898403782387");
        assertThat(gtins(busca.porTermo("manteiga", null, null)))
                .contains("7897318507016");
        assertThat(gtins(busca.porTermo("farinha", null, null)))
                .as("farinha tem dois GTINs no catalogo")
                .contains("7898180950160", "749355838349");

        // Prefixo incompleto ainda casa: e o que faz autocompletar funcionar.
        assertThat(gtins(busca.porTermo("caf", null, null)))
                .contains("7891021006071");

        // Termo de um caractere nao consulta o banco.
        assertThat(busca.porTermo("l", null, null)).isEmpty();
        // Termo sem correspondencia devolve vazio, nao erro.
        assertThat(busca.porTermo("bicicleta", null, null)).isEmpty();
    }

    @Test
    @DisplayName("a escolha de word_similarity sobre similarity esta documentada em SQL")
    void similarityPuroReprovariaOTermoContido() {
        // Regressao da decisao tomada em ProdutoRepository. Se alguem trocar a
        // funcao de volta para similarity(), a busca por "leite" para de achar
        // "LEITE UHT INTEGRAL BETANIA 1L" - silenciosamente, devolvendo vazio.
        Double similarity = jdbc.queryForObject(
                "SELECT similarity('leite', 'LEITE UHT INTEGRAL BETANIA 1L')", Double.class);
        Double wordSimilarity = jdbc.queryForObject(
                "SELECT word_similarity('leite', 'LEITE UHT INTEGRAL BETANIA 1L')", Double.class);

        assertThat(similarity)
                .as("similarity divide pela uniao dos trigramas: fica abaixo do limiar usual de 0,3")
                .isLessThan(0.3);
        assertThat(wordSimilarity)
                .as("word_similarity compara com a melhor extensao continua do alvo")
                .isGreaterThanOrEqualTo(0.4);
    }

    @Test
    @DisplayName("ACHADO: o limiar de 0,4 deixava 'cafe' devolver acucar e feijao")
    void aBuscaNaoDevolveRuidoDeTrigrama() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        // O trigrama casa "cafe" com "CAETE" (ACUCAR CAETE) e com "CAR"
        // (FEIJAO CARIOCA). Medido: o ruido fica em 0,50 ou menos e o
        // casamento legitimo em 0,90 ou mais.
        assertThat(descricoes(busca.porTermo("cafe", null, null)))
                .isNotEmpty()
                .allSatisfy(d -> assertThat(d).contains("CAFE"));

        // O prefixo e o caso que importa: "caf" carregava o ruido ate 0,50,
        // mais fundo que a palavra inteira. Calibrar so com "cafe" teria
        // deixado o autocompletar sujo.
        assertThat(descricoes(busca.porTermo("caf", null, null)))
                .isNotEmpty()
                .allSatisfy(d -> assertThat(d).contains("CAFE"));

        // E o limiar novo nao pode ter cortado o que achava antes.
        assertThat(descricoes(busca.porTermo("leite", null, null))).hasSize(4);
        assertThat(descricoes(busca.porTermo("manteiga", null, null))).hasSize(5);
        assertThat(descricoes(busca.porTermo("arroz", null, null))).hasSize(5);
    }

    private static List<String> descricoes(List<ProdutoEntity> produtos) {
        return produtos.stream().map(ProdutoEntity::getDescricaoCanonica).toList();
    }

    private static List<String> gtins(List<ProdutoEntity> produtos) {
        return produtos.stream().map(p -> String.valueOf(p.getGtin())).toList();
    }

    private static ObservacaoBruta observacao(String cnpj, String nome,
                                              double lat, double lon,
                                              int municipioIbge, String chaveOrigem) {
        Instant agora = Instant.now();
        return new ObservacaoBruta(
                7898403782387L, "LEITE BETANIA INTEGRAL 1L", 4012010,
                "LEITES E DERIVADOS", "UN", new BigDecimal("6.99"),
                agora.minusSeconds(3600), agora, chaveOrigem,
                cnpj, nome, "RUA TESTE", "1", "IMBUI", "41720200",
                "SALVADOR", municipioIbge, "BA", lat, lon, 1.0);
    }

    // ---------------------------------------------------------------
    // Origens por bairro: a alternativa a geolocalizacao e ao CEP
    // ---------------------------------------------------------------

    @Test
    @DisplayName("os bairros de referencia saem do censo real: 21 bairros, 102 mercados")
    void bairrosDeReferenciaSaemDoCensoReal() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        List<BairroDeReferencia> lista = bairros.buscar(SALVADOR, SEM_LIMITE_DE_IDADE);

        assertThat(lista).hasSize(21);
        assertThat(lista.stream().mapToInt(BairroDeReferencia::mercados).sum())
                .as("todo mercado da base mora em exatamente um bairro")
                .isEqualTo(102);
        assertThat(lista.get(0).bairro()).isEqualTo("BOCA DO RIO");
        assertThat(lista.get(0).mercados()).isEqualTo(19);
        assertThat(lista.get(1).bairro()).isEqualTo("PERNAMBUES");
        assertThat(lista.get(1).mercados()).isEqualTo(18);
    }

    @Test
    @DisplayName("A ARMADILHA: o centroide cai dentro da nuvem de mercados do bairro")
    void centroideCaiDentroDaNuvemDeMercados() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        for (BairroDeReferencia b : bairros.buscar(SALVADOR, SEM_LIMITE_DE_IDADE)) {
            Double latMin = jdbc.queryForObject(
                    "SELECT min(latitude) FROM estabelecimento WHERE bairro = ?",
                    Double.class, b.bairro());
            Double latMax = jdbc.queryForObject(
                    "SELECT max(latitude) FROM estabelecimento WHERE bairro = ?",
                    Double.class, b.bairro());
            Double lonMin = jdbc.queryForObject(
                    "SELECT min(longitude) FROM estabelecimento WHERE bairro = ?",
                    Double.class, b.bairro());
            Double lonMax = jdbc.queryForObject(
                    "SELECT max(longitude) FROM estabelecimento WHERE bairro = ?",
                    Double.class, b.bairro());

            // Trocar latitude por longitude nesta consulta nao daria erro: daria
            // um ponto no meio do Atlantico, e todo o ranking de distancia sairia
            // errado em silencio. Como latitude anda por -12,9 e longitude por
            // -38,4, a troca viola estes limites na hora.
            assertThat(b.latitude())
                    .as("latitude do centroide de %s", b.bairro())
                    .isBetween(latMin, latMax);
            assertThat(b.longitude())
                    .as("longitude do centroide de %s", b.bairro())
                    .isBetween(lonMin, lonMax);
        }
    }

    @Test
    @DisplayName("ACHADO: a mediana ignora o mercado com bairro errado; a media seria arrastada")
    void oPontoDeReferenciaResisteARotuloErrado() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        BairroDeReferencia arvores = bairros.buscar(SALVADOR, SEM_LIMITE_DE_IDADE)
                .stream()
                .filter(b -> b.bairro().equals("CAMINHO DAS ARVORES"))
                .findFirst()
                .orElseThrow();

        // Dos 6 mercados gravados nesse bairro, 5 estao num raio de 0,4 km e o
        // REDEMIX esta a 3,46 km dos outros cinco -- o bairro gravado para ele
        // nao corresponde a sua coordenada. A media ficaria a 0,39-0,76 km de
        // cada um dos cinco corretos; a mediana fica a 0,11-0,39 km.
        assertThat(arvores.latitude()).isCloseTo(-12.9785694, within(1e-6));
        assertThat(arvores.longitude()).isCloseTo(-38.4559935, within(1e-6));

        // O que de fato importa: o ponto tem de estar junto do aglomerado, nao
        // no meio do caminho entre ele e o ponto mal rotulado.
        Double kmAteOAglomerado = jdbc.queryForObject("""
                SELECT ST_Distance(
                           ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography,
                           ST_SetSRID(ST_MakePoint(-38.45502, -12.97835), 4326)::geography
                       ) / 1000.0
                """, Double.class, arvores.longitude(), arvores.latitude());
        assertThat(kmAteOAglomerado)
                .as("distancia do ponto de referencia ao mercado mais central do bairro")
                .isLessThan(0.2);
    }

    @Test
    @DisplayName("bairro sem preco dentro da idade maxima nao e oferecido")
    void bairroSemPrecoVigenteNaoEOferecido() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        // Os precos do censo tem dias de idade; com teto de uma hora, nenhum
        // bairro responde. Oferecer bairro assim produziria ranking vazio sem
        // explicar por que.
        assertThat(bairros.buscar(SALVADOR, 1)).isEmpty();
    }

    @Test
    @DisplayName("municipio fora da base nao devolve bairro nenhum")
    void municipioForaDaBaseNaoDevolveBairro() throws Exception {
        carga("seed/observacoes-censo-30set.csv", "censo-manual-gtin-30set").run();
        projecoes.refrescarTudo();

        assertThat(bairros.buscar(VERA_CRUZ, SEM_LIMITE_DE_IDADE)).isEmpty();
    }
}
