package br.mercador.ingestion.seed;

import br.mercador.ingestion.persistence.ClasseDeProdutoRepository;
import br.mercador.ingestion.persistence.ClasseDeProdutoRepository.ClasseSeed;
import br.mercador.ingestion.persistence.ClasseDeProdutoRepository.ProdutoClasseSeed;
import br.mercador.shared.csv.Csv;
import br.mercador.shared.texto.Texto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Carrega {@code classes.csv} e {@code produto-classe.csv} (ADR-013 6).
 *
 * <h2>A ordem, e por que ela nao e exatamente a da especificacao</h2>
 *
 * <p>A ADR-013 6 diz que as duas planilhas entram "antes das observacoes". As
 * CLASSES entram antes mesmo: elas sao o alvo da chave estrangeira. O
 * MAPEAMENTO nao pode: ele e um {@code UPDATE} em {@code produto}, e produto
 * nasce de observacao — antes dela nao existe linha para atualizar, e criar uma
 * exigiria inventar a {@code descricao_canonica}, que e NOT NULL e nao seria
 * substituida depois.
 *
 * <p>O que de fato acontece antes das observacoes e o que importava: as duas
 * planilhas sao LIDAS e VALIDADAS primeiro, e a carga morre ali se um slug nao
 * existir ou um numero nao converter. Depois as observacoes entram, depois o
 * mapeamento, e por fim o invariante e conferido.
 *
 * <h2>Quem entra numa classe</h2>
 *
 * <p>Somente as linhas com {@code no_orcamento = sim} — a curadoria registrada
 * no proprio arquivo, com o motivo da exclusao ao lado. E somente as que
 * declaram gramatura: GTIN cuja descricao nao diz o tamanho fica sem classe, em
 * modo SKU, em vez de entrar com gramatura nula. Gramatura nao confirmada e
 * exatamente o risco que o invariante da 2.3 existe para barrar, e deixar
 * passar com campo nulo seria desligar a verificacao justamente nos casos
 * duvidosos.
 *
 * <h2>A apresentacao e gravada, e nao pode se repetir dentro da classe</h2>
 *
 * <p>A coluna {@code apresentacao} ("integral 1 L com tampa", "IQF zip 1 kg")
 * era lida somente para derivar unidade e quantidade, e o texto era descartado.
 * Agora ele vai para {@code produto.apresentacao} (migracao V3), porque e a
 * UNICA coisa capaz de distinguir dois GTINs da mesma marca numa classe: as
 * outras duas colunas descritivas sao obrigatoriamente iguais entre membros,
 * pela propria 2.3.
 *
 * <p>Por isso duas verificacoes novas, as duas antes de tocar o banco:
 * gramatura declarada sem apresentacao e contradicao (a primeira e derivada da
 * segunda), e (marca, apresentacao) repetida dentro de uma classe deixaria o
 * app com duas linhas identicas, onde desmarcar uma e escolher no escuro.
 */
@Component
public class CargaDeClasses {

    private static final Logger log = LoggerFactory.getLogger(CargaDeClasses.class);

    private static final String ARQUIVO_CLASSES = "seed/classes.csv";
    private static final String ARQUIVO_MAPEAMENTO = "seed/produto-classe.csv";

    private final ClasseDeProdutoRepository repositorio;

    public CargaDeClasses(ClasseDeProdutoRepository repositorio) {
        this.repositorio = repositorio;
    }

    /** O que foi lido dos dois arquivos, ja validado entre si. */
    public record Catalogo(List<ClasseSeed> classes, List<ProdutoClasseSeed> mapeamento,
                           int semGramatura, int foraDoOrcamento) {
    }

    /** Le e valida as duas planilhas. Nao toca no banco. */
    public Catalogo ler() throws IOException {
        try (BufferedReader fonteDeClasses = abrir(ARQUIVO_CLASSES);
             BufferedReader fonteDoMapeamento = abrir(ARQUIVO_MAPEAMENTO)) {
            return lerDe(fonteDeClasses, fonteDoMapeamento);
        }
    }

    /**
     * A leitura em si, sobre leitores quaisquer.
     *
     * <p>Separado de {@link #ler()} para que as recusas possam ser testadas sem
     * banco e sem adulterar os CSVs do projeto: elas sao a parte deste codigo
     * que mais importa estar certa, porque o que elas barram so reapareceria
     * depois, como numero errado na analise.
     */
    static Catalogo lerDe(BufferedReader fonteDeClasses, BufferedReader fonteDoMapeamento)
            throws IOException {
        List<ClasseSeed> classes = lerClasses(fonteDeClasses);
        Map<String, ClasseSeed> porSlug = new HashMap<>();
        for (ClasseSeed c : classes) {
            if (porSlug.put(c.slug(), c) != null) {
                throw new IllegalArgumentException("slug repetido em classes.csv: " + c.slug());
            }
        }

        List<ProdutoClasseSeed> mapeamento = new ArrayList<>();
        // (classe, marca, apresentacao) -> primeiro GTIN visto com essa chave.
        Map<String, Long> apresentacoes = new HashMap<>();
        int semGramatura = 0;
        int foraDoOrcamento = 0;

        fonteDoMapeamento.readLine();
        String linha;
        int n = 1;
        while ((linha = fonteDoMapeamento.readLine()) != null) {
            n++;
            if (linha.isBlank()) {
                continue;
            }
            List<String> c = Csv.dividir(linha);
            if (c.size() != 9) {
                throw new IllegalArgumentException(
                        "produto-classe.csv linha %d tem %d colunas, esperado 9"
                                .formatted(n, c.size()));
            }
            String slug = c.get(1).trim();
            if (!porSlug.containsKey(slug)) {
                throw new IllegalArgumentException(
                        "produto-classe.csv linha %d: classe '%s' nao existe em classes.csv"
                                .formatted(n, slug));
            }
            if (!"sim".equalsIgnoreCase(c.get(6).trim())) {
                foraDoOrcamento++;
                continue;
            }
            String apresentacao = c.get(3).trim();
            String unidade = c.get(4).trim();
            String quantidade = c.get(5).trim();
            if (unidade.isEmpty() || quantidade.isEmpty()) {
                log.warn("GTIN {} fica sem classe: a descricao nao declara gramatura ({})",
                        c.get(0).trim(), apresentacao);
                semGramatura++;
                continue;
            }
            if (apresentacao.isEmpty()) {
                throw new IllegalArgumentException(
                        ("produto-classe.csv linha %d: o GTIN %s declara gramatura "
                                + "(%s %s) e nao tem apresentacao. A gramatura E DERIVADA "
                                + "da apresentacao: sem o texto de origem nao ha o que a "
                                + "view classe_inconsistente confira, e e ele que distingue "
                                + "dois codigos da mesma marca na classe.")
                                .formatted(n, c.get(0).trim(), unidade, quantidade));
            }
            long gtin = Long.parseLong(c.get(0).trim());
            String marca = vazioEhNulo(c.get(2));
            Long repetido = apresentacoes.putIfAbsent(
                    chaveDeApresentacao(slug, marca, apresentacao), gtin);
            if (repetido != null) {
                throw new IllegalArgumentException(
                        ("produto-classe.csv linha %d: os GTINs %d e %d tem a mesma marca "
                                + "(%s) e a mesma apresentacao ('%s') na classe '%s'. "
                                + "Dentro de uma classe a apresentacao e o que distingue "
                                + "dois codigos da mesma marca; repetida, o app mostra duas "
                                + "linhas identicas e desmarcar uma delas e escolher no "
                                + "escuro. Transcreva o que diferencia os dois, ou exclua um "
                                + "com motivo registrado.")
                                .formatted(n, repetido, gtin,
                                        marca == null ? "sem marca" : marca,
                                        apresentacao, slug));
            }
            mapeamento.add(new ProdutoClasseSeed(gtin, slug, marca, apresentacao,
                    unidade, new BigDecimal(quantidade)));
        }
        return new Catalogo(classes, mapeamento, semGramatura, foraDoOrcamento);
    }

    /** Grava as classes. Idempotente: {@code ON CONFLICT (slug) DO UPDATE}. */
    public void gravarClasses(Catalogo catalogo) {
        repositorio.gravarClasses(catalogo.classes());
        log.info("Catalogo de classes: {} classes, {} GTINs no orcamento "
                        + "({} fora do corte, {} sem gramatura declarada).",
                catalogo.classes().size(), catalogo.mapeamento().size(),
                catalogo.foraDoOrcamento(), catalogo.semGramatura());
    }

    /**
     * Atribui classe aos produtos que existem, e RECUSA a carga se o invariante
     * de substituibilidade estiver violado.
     *
     * <p>Idempotente: e {@code UPDATE} por GTIN, e rodar duas vezes escreve o
     * mesmo valor.
     */
    public void aplicarMapeamento(Catalogo catalogo) {
        int atribuidos = repositorio.atribuirClasses(catalogo.mapeamento());

        List<String> violacoes = repositorio.inconsistencias();
        if (!violacoes.isEmpty()) {
            throw new IllegalStateException(
                    ("A carga foi recusada: %d GTIN(s) violam o invariante de "
                            + "substituibilidade da ADR-013 2.3. Todo membro de uma classe "
                            + "tem de ter a mesma unidade de medida e a mesma quantidade de "
                            + "embalagem dela, senao a comparacao de preco passa a misturar "
                            + "apresentacoes.%n%s")
                            .formatted(violacoes.size(), String.join(System.lineSeparator(),
                                    violacoes)));
        }

        log.info("Classes atribuidas a {} de {} GTINs do orcamento; "
                        + "os demais nao tem observacao na base e seguem sem classe. "
                        + "Invariante de substituibilidade: nenhuma violacao.",
                atribuidos, catalogo.mapeamento().size());
    }

    private static List<ClasseSeed> lerClasses(BufferedReader leitor) throws IOException {
        List<ClasseSeed> classes = new ArrayList<>();
        leitor.readLine();
        String linha;
        int n = 1;
        while ((linha = leitor.readLine()) != null) {
            n++;
            if (linha.isBlank()) {
                continue;
            }
            List<String> c = Csv.dividir(linha);
            if (c.size() != 4) {
                throw new IllegalArgumentException(
                        "classes.csv linha %d tem %d colunas, esperado 4"
                                .formatted(n, c.size()));
            }
            classes.add(new ClasseSeed(c.get(0).trim(), c.get(1).trim(),
                    c.get(2).trim(), new BigDecimal(c.get(3).trim())));
        }
        return classes;
    }

    private static BufferedReader abrir(String recurso) throws IOException {
        return new BufferedReader(new InputStreamReader(
                new ClassPathResource(recurso).getInputStream(), StandardCharsets.UTF_8));
    }

    /**
     * Sem acento nem caixa: "Betânia" e "BETANIA" sao a mesma marca para quem
     * olha a tela, e e a tela que o par (marca, apresentacao) existe para
     * desambiguar. Comparar os textos crus deixaria passar justamente o caso
     * que esta verificacao existe para pegar.
     */
    private static String chaveDeApresentacao(String slug, String marca, String apresentacao) {
        return slug + '|' + Texto.chaveDeComparacao(marca)
                + '|' + Texto.chaveDeComparacao(apresentacao);
    }

    private static String vazioEhNulo(String valor) {
        String limpo = valor == null ? "" : valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
