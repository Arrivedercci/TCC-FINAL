package br.mercador.ingestion.seed;

import br.mercador.ingestion.persistence.ClasseDeProdutoRepository;
import br.mercador.ingestion.persistence.ClasseDeProdutoRepository.ClasseSeed;
import br.mercador.ingestion.persistence.ClasseDeProdutoRepository.ProdutoClasseSeed;
import br.mercador.shared.csv.Csv;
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
 * modo SKU, em vez de entrar com apresentacao nula. Apresentacao nao confirmada
 * e exatamente o risco que o invariante da 2.3 existe para barrar, e deixar
 * passar com campo nulo seria desligar a verificacao justamente nos casos
 * duvidosos.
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
        List<ClasseSeed> classes = lerClasses();
        Map<String, ClasseSeed> porSlug = new HashMap<>();
        for (ClasseSeed c : classes) {
            if (porSlug.put(c.slug(), c) != null) {
                throw new IllegalArgumentException("slug repetido em classes.csv: " + c.slug());
            }
        }

        List<ProdutoClasseSeed> mapeamento = new ArrayList<>();
        int semGramatura = 0;
        int foraDoOrcamento = 0;

        try (BufferedReader leitor = abrir(ARQUIVO_MAPEAMENTO)) {
            leitor.readLine();
            String linha;
            int n = 1;
            while ((linha = leitor.readLine()) != null) {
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
                String unidade = c.get(4).trim();
                String quantidade = c.get(5).trim();
                if (unidade.isEmpty() || quantidade.isEmpty()) {
                    log.warn("GTIN {} fica sem classe: a descricao nao declara gramatura ({})",
                            c.get(0).trim(), c.get(3).trim());
                    semGramatura++;
                    continue;
                }
                long gtin = Long.parseLong(c.get(0).trim());
                mapeamento.add(new ProdutoClasseSeed(gtin, slug, vazioEhNulo(c.get(2)),
                        unidade, new BigDecimal(quantidade)));
            }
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

    private List<ClasseSeed> lerClasses() throws IOException {
        List<ClasseSeed> classes = new ArrayList<>();
        try (BufferedReader leitor = abrir(ARQUIVO_CLASSES)) {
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
        }
        return classes;
    }

    private static BufferedReader abrir(String recurso) throws IOException {
        return new BufferedReader(new InputStreamReader(
                new ClassPathResource(recurso).getInputStream(), StandardCharsets.UTF_8));
    }

    private static String vazioEhNulo(String valor) {
        String limpo = valor == null ? "" : valor.trim();
        return limpo.isEmpty() ? null : limpo;
    }
}
